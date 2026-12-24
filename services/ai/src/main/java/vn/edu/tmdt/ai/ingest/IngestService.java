package vn.edu.tmdt.ai.ingest;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;
import vn.edu.tmdt.ai.cache.AnswerCache;
import vn.edu.tmdt.ai.common.ApiException;
import vn.edu.tmdt.ai.common.TextNormalizer;
import vn.edu.tmdt.ai.domain.EventCard;
import vn.edu.tmdt.ai.domain.KnowledgeDocument;
import vn.edu.tmdt.ai.domain.TourCard;
import vn.edu.tmdt.ai.provider.EmbeddingRouter;
import vn.edu.tmdt.ai.repository.EventCardRepository;
import vn.edu.tmdt.ai.repository.KnowledgeDocumentRepository;
import vn.edu.tmdt.ai.repository.KnowledgeRepository;
import vn.edu.tmdt.ai.repository.TourCardRepository;

/**
 * Ingest: published events/tours from catalog plus admin-managed policy documents -> chunk -> embedding -> pgvector.
 * Also replaces the MongoDB cards used by recommendation.
 */
@Service
public class IngestService {

    private static final Logger log = LoggerFactory.getLogger(IngestService.class);
    private static final NumberFormat MONEY = NumberFormat.getIntegerInstance(new Locale("vi", "VN"));

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("HH:mm 'ngày' dd/MM/yyyy");
    /** Width of knowledge_chunks.title and knowledge_chunks.url. */
    private static final int MAX_COLUMN_LENGTH = 300;
    private static final int DEFAULT_POPULARITY = 60;
    private static final Map<String, String> CATEGORY_TAGS = Map.of(
            "music", "âm nhạc", "theater", "sân khấu", "sport", "thể thao", "workshop", "workshop");
    /** Interest keywords looked up in the text of content that has no curated tags. */
    private static final List<String> KNOWN_INTERESTS = List.of(
            "âm nhạc", "biển đảo", "núi", "ẩm thực", "nghỉ dưỡng", "khám phá", "gia đình");

    private final SeedLoader seedLoader;
    private final CatalogClient catalog;
    private final KnowledgeRepository knowledge;
    private final KnowledgeDocumentRepository documents;
    private final EmbeddingRouter embedding;
    private final EventCardRepository eventCards;
    private final TourCardRepository tourCards;
    private final AnswerCache answerCache;
    private final AtomicBoolean running = new AtomicBoolean(false);

    private final AtomicBoolean pending = new AtomicBoolean(false);

    public IngestService(SeedLoader seedLoader, CatalogClient catalog, KnowledgeRepository knowledge,
                         KnowledgeDocumentRepository documents, EmbeddingRouter embedding, EventCardRepository eventCards,
                         TourCardRepository tourCards, AnswerCache answerCache) {
        this.seedLoader = seedLoader;
        this.catalog = catalog;
        this.knowledge = knowledge;
        this.documents = documents;
        this.embedding = embedding;
        this.eventCards = eventCards;
        this.tourCards = tourCards;
        this.answerCache = answerCache;
    }

    public Mono<Integer> reindexAll() {
        return reindex().map(Summary::chunks);
    }

    /** Rebuilds the whole index. Nothing is removed until the new content is fetched and embedded. */
    public Mono<Summary> reindex() {
        return Mono.defer(() -> {
            if (!running.compareAndSet(false, true)) {
                return Mono.error(ApiException.badRequest("Đang lập chỉ mục lại, vui lòng đợi"));
            }
            // This run reads the catalog from now on, so it covers every earlier request.
            pending.set(false);
            return Mono.zip(seedLoader.load(), catalog.published(), documents.findActive().collectList())
                    .flatMap(tuple -> rebuild(tuple.getT1(), tuple.getT2(), tuple.getT3()))
                    .doFinally(signal -> {
                        running.set(false);
                        runPending();
                    });
        });
    }

    /** Asks for a reindex; requests arriving while one is running are merged into a single follow-up. */
    public void requestReindex() {
        pending.set(true);
        runPending();
    }

    private void runPending() {
        if (!pending.get() || running.get()) {
            return;
        }
        reindex()
                .retryWhen(Retry.backoff(3, Duration.ofSeconds(5)))
                .subscribe(
                        summary -> log.info("Reindex theo yeu cau xong: {} chunk", summary.chunks()),
                        error -> log.warn("Reindex theo yeu cau loi: {}", error.getMessage()));
    }

    /** Copies the bundled policies into the database once, only while the table is empty. */
    public Mono<Void> seedDocumentsIfEmpty() {
        return documents.count().flatMap(total -> {
            if (total > 0) {
                return Mono.<Void>empty();
            }
            return seedLoader.load()
                    .flatMapMany(seed -> Flux.fromIterable(seed.policies()))
                    .concatMap(policy -> documents.insert(policy.slug(), policy.title(), policy.content(),
                            policy.tags(), true))
                    .doOnComplete(() -> log.info("Da nap chinh sach mac dinh vao knowledge_documents"))
                    .then();
        });
    }

    public Mono<Long> count() {
        return knowledge.count();
    }

    public String provider() {
        return embedding.providerName();
    }

    private Mono<Summary> rebuild(SeedLoader.Loaded seed, CatalogClient.Content content,
                                  List<KnowledgeDocument> policies) {
        return buildRows(seed, content, policies)
                .flatMap(rows -> replaceCards(seed, content)
                        .then(knowledge.deleteAll())
                        .thenMany(Flux.fromIterable(rows)
                                .concatMap(row -> knowledge.insert(row.sourceType(), row.sourceId(), row.title(),
                                        row.url(), row.content(), row.contentHash(), row.provider(), row.vector())))
                        .then(answerCache.invalidate())
                        .thenReturn(new Summary(rows.size(), content.events().size(), content.tours().size())))
                .doOnSuccess(summary -> log.info("Reindex xong: {} chunk, {} su kien, {} tour (provider={})",
                        summary.chunks(), summary.events(), summary.tours(), embedding.providerName()));
    }

    private Mono<Void> replaceCards(SeedLoader.Loaded seed, CatalogClient.Content content) {
        Map<String, SeedLoader.EventSeed> eventSeeds = seed.events().stream()
                .collect(Collectors.toMap(SeedLoader.EventSeed::slug, Function.identity()));
        Map<String, SeedLoader.TourSeed> tourSeeds = seed.tours().stream()
                .collect(Collectors.toMap(SeedLoader.TourSeed::slug, Function.identity()));

        List<EventCard> events = content.events().stream()
                .map(value -> eventCard(value, eventSeeds.get(value.slug())))
                .toList();
        List<TourCard> tours = content.tours().stream()
                .map(value -> tourCard(value, tourSeeds.get(value.slug())))
                .toList();

        Set<Long> eventIds = events.stream().map(card -> card.id).collect(Collectors.toSet());
        Set<Long> tourIds = tours.stream().map(card -> card.id).collect(Collectors.toSet());

        // Save first, then drop the stale ones, so recommendation never sees an empty collection.
        return eventCards.saveAll(events)
                .thenMany(eventCards.findAll().filter(card -> !eventIds.contains(card.id)))
                .concatMap(eventCards::delete)
                .thenMany(tourCards.saveAll(tours))
                .thenMany(tourCards.findAll().filter(card -> !tourIds.contains(card.id)))
                .concatMap(tourCards::delete)
                .then()
                .onErrorResume(error -> {
                    log.warn("Khong dong bo duoc card sang MongoDB: {}", error.getMessage());
                    return Mono.empty();
                });
    }

    private EventCard eventCard(CatalogClient.EventItem value, SeedLoader.EventSeed seed) {
        EventCard card = new EventCard();
        card.id = value.id();
        card.title = value.title();
        card.slug = value.slug();
        card.category = value.category();
        card.description = value.description();
        card.venue = value.venueName();
        card.city = value.city();
        card.startAt = value.startAt() == null ? null : value.startAt().toString();
        card.priceFrom = amount(value.minPrice());
        card.coverImageUrl = value.coverImageUrl();
        card.tags = eventTags(value, seed);
        card.popularity = seed == null ? DEFAULT_POPULARITY : seed.popularity();
        return card;
    }

    private TourCard tourCard(CatalogClient.TourItem value, SeedLoader.TourSeed seed) {
        TourCard card = new TourCard();
        card.id = value.id();
        card.title = value.title();
        card.slug = value.slug();
        card.destination = value.destination();
        card.departureCity = value.departureCity();
        card.durationDays = value.durationDays();
        card.durationNights = value.durationNights();
        card.basePrice = amount(value.basePrice());
        card.coverImageUrl = value.coverImageUrl();
        card.tags = tourTags(value, seed);
        card.popularity = seed == null ? DEFAULT_POPULARITY : seed.popularity();
        card.departureDates = schedules(value).stream()
                .map(CatalogClient.ScheduleItem::departureDate)
                .filter(Objects::nonNull)
                .map(LocalDate::toString)
                .toList();
        return card;
    }

    private static List<String> eventTags(CatalogClient.EventItem event, SeedLoader.EventSeed seed) {
        if (seed != null && seed.tags() != null) {
            return seed.tags();
        }
        String category = event.category() == null ? null : CATEGORY_TAGS.get(event.category());
        return deriveTags(event.title() + " " + event.description(), category, event.city());
    }

    private static List<String> tourTags(CatalogClient.TourItem tour, SeedLoader.TourSeed seed) {
        if (seed != null && seed.tags() != null) {
            return seed.tags();
        }
        return deriveTags(tour.title() + " " + tour.description() + " " + join(tour.highlights()),
                tour.destination());
    }

    private static List<String> deriveTags(String text, String... values) {
        Set<String> tags = new LinkedHashSet<>();
        for (String value : values) {
            // A blank tag would match every interest.
            if (value != null && !value.isBlank()) {
                tags.add(value.toLowerCase(Locale.ROOT));
            }
        }
        String folded = " " + TextNormalizer.fold(text) + " ";
        KNOWN_INTERESTS.stream()
                .filter(interest -> folded.contains(" " + TextNormalizer.fold(interest) + " "))
                .forEach(tags::add);
        return List.copyOf(tags);
    }

    private Mono<List<ChunkRow>> buildRows(SeedLoader.Loaded seed, CatalogClient.Content published,
                                           List<KnowledgeDocument> policies) {
        List<SourceDoc> docs = new ArrayList<>();
        Map<String, SeedLoader.EventSeed> eventSeeds = seed.events().stream()
                .collect(Collectors.toMap(SeedLoader.EventSeed::slug, Function.identity()));
        Map<String, SeedLoader.TourSeed> tourSeeds = seed.tours().stream()
                .collect(Collectors.toMap(SeedLoader.TourSeed::slug, Function.identity()));
        for (CatalogClient.EventItem event : published.events()) {
            docs.add(new SourceDoc("EVENT", event.id(), clip(event.title()), clip("/events/" + event.slug()),
                    eventText(event, eventTags(event, eventSeeds.get(event.slug())))));
        }
        for (CatalogClient.TourItem tour : published.tours()) {
            docs.add(new SourceDoc("TOUR", tour.id(), clip(tour.title()), clip("/tours/" + tour.slug()),
                    tourText(tour, tourTags(tour, tourSeeds.get(tour.slug())))));
        }
        for (KnowledgeDocument policy : policies) {
            docs.add(new SourceDoc("POLICY", policy.id(), clip(policy.title()), null, policyText(policy)));
        }

        String provider = embedding.providerName();
        return Flux.fromIterable(docs)
                .concatMap(doc -> {
                    List<Chunker.Chunk> chunks = Chunker.split(doc.text());
                    return Flux.range(0, chunks.size())
                            .concatMap(index -> {
                                Chunker.Chunk chunk = chunks.get(index);
                                String content = doc.title() + "\n" + chunk.content();
                                String hash = sha256(provider + "|" + doc.type() + "|" + doc.id()
                                        + "|" + index + "|" + content);
                                return embedding.embed(content)
                                        .map(vector -> new ChunkRow(doc.type(), doc.id(), doc.title(),
                                                doc.url(), content, hash, provider, fit(vector)));
                            });
                })
                .collectList()
                .flatMap(rows -> {
                    if (rows.isEmpty()) {
                        return Mono.error(new IllegalStateException("Khong tao duoc chunk nao"));
                    }
                    return Mono.just(rows);
                });
    }

    private float[] fit(float[] vector) {
        int dimension = embedding.active().dimension();
        if (vector.length == dimension) {
            return vector;
        }
        float[] fitted = new float[dimension];
        System.arraycopy(vector, 0, fitted, 0, Math.min(vector.length, dimension));
        return fitted;
    }

    private String eventText(CatalogClient.EventItem event, List<String> tags) {
        String tickets = event.tickets() == null ? "" : event.tickets().stream()
                .map(ticket -> ticket.name() + " " + money(ticket.price()) + " VND")
                .collect(Collectors.joining(", "));
        return """
                Sự kiện: %s
                Danh mục: %s
                Thời gian: %s
                Địa điểm: %s, %s, %s
                Giá vé từ: %s VND
                Hạng vé: %s
                Mô tả:
                %s
                Từ khóa: %s
                """.formatted(event.title(), text(event.category()), dateTime(event.startAt()),
                text(event.venueName()), text(event.address()), text(event.city()), money(event.minPrice()),
                tickets, text(event.description()), join(tags));
    }

    private String tourText(CatalogClient.TourItem tour, List<String> tags) {
        String departures = schedules(tour).stream()
                .filter(schedule -> schedule.departureDate() != null)
                .map(schedule -> DATE.format(schedule.departureDate()) + " giá "
                        + money(schedule.price()) + " VND")
                .collect(Collectors.joining(", "));
        return """
                Tour: %s
                Điểm đến: %s
                Khởi hành từ: %s
                Thời lượng: %d ngày %d đêm
                Giá cơ bản: %s VND
                Mô tả:
                %s
                Điểm nhấn: %s
                Bao gồm: %s
                Không bao gồm: %s
                Lịch khởi hành: %s
                Từ khóa: %s
                """.formatted(tour.title(), text(tour.destination()), text(tour.departureCity()),
                tour.durationDays(), tour.durationNights(), money(tour.basePrice()),
                text(tour.description()), join(tour.highlights()), join(tour.included()),
                join(tour.excluded()), departures, join(tags));
    }

    private String policyText(KnowledgeDocument policy) {
        return """
                Chính sách: %s
                %s
                Từ khóa: %s
                """.formatted(policy.title(), policy.content(), join(policy.tags()));
    }

    private static List<CatalogClient.ScheduleItem> schedules(CatalogClient.TourItem tour) {
        return tour.schedules() == null ? List.of() : tour.schedules();
    }

    private static String money(BigDecimal value) {
        return MONEY.format(value == null ? BigDecimal.ZERO : value);
    }

    private static long amount(BigDecimal value) {
        return value == null ? 0 : value.longValue();
    }

    private static String dateTime(Instant value) {
        return value == null ? "" : DATE_TIME.format(value.atZone(ZONE));
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private static String clip(String value) {
        if (value == null || value.length() <= MAX_COLUMN_LENGTH) {
            return value;
        }
        return value.substring(0, MAX_COLUMN_LENGTH);
    }

    private static String join(List<String> values) {
        return values == null ? "" : String.join(", ", values);
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            return Integer.toHexString(value.hashCode());
        }
    }

    public record Summary(int chunks, int events, int tours) {

        /** False while the catalog may still be seeding its demo content. */
        public boolean complete() {
            return events > 0 && tours > 0;
        }
    }

    private record SourceDoc(String type, Long id, String title, String url, String text) {
    }

    private record ChunkRow(String sourceType, Long sourceId, String title, String url, String content,
                            String contentHash, String provider, float[] vector) {
    }
}

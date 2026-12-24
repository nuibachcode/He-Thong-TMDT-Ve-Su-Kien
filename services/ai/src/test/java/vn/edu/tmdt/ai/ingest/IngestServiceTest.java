package vn.edu.tmdt.ai.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import vn.edu.tmdt.ai.cache.AnswerCache;
import vn.edu.tmdt.ai.config.AiProperties;
import vn.edu.tmdt.ai.domain.EventCard;
import vn.edu.tmdt.ai.domain.KnowledgeDocument;
import vn.edu.tmdt.ai.domain.Recommendation;
import vn.edu.tmdt.ai.domain.TourCard;
import vn.edu.tmdt.ai.provider.EmbeddingRouter;
import vn.edu.tmdt.ai.provider.LexicalEmbeddingProvider;
import vn.edu.tmdt.ai.recommendation.RecommendationService;
import vn.edu.tmdt.ai.repository.EventCardRepository;
import vn.edu.tmdt.ai.repository.KnowledgeDocumentRepository;
import vn.edu.tmdt.ai.repository.KnowledgeRepository;
import vn.edu.tmdt.ai.repository.TourCardRepository;
import vn.edu.tmdt.ai.repository.UserInterestsRepository;

class IngestServiceTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));

    private final CatalogClient catalog = mock(CatalogClient.class);
    private final KnowledgeRepository knowledge = mock(KnowledgeRepository.class);
    private final KnowledgeDocumentRepository documents = mock(KnowledgeDocumentRepository.class);
    private final EventCardRepository eventCards = mock(EventCardRepository.class);
    private final TourCardRepository tourCards = mock(TourCardRepository.class);
    private final AnswerCache answerCache = mock(AnswerCache.class);
    private final Map<Long, EventCard> storedEvents = new LinkedHashMap<>();
    private final Map<Long, TourCard> storedTours = new LinkedHashMap<>();
    private final List<String> titles = new ArrayList<>();
    private IngestService ingest;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        AiProperties properties = new AiProperties("mock", 768, null, null,
                new AiProperties.Cache(false, 900), null);
        EmbeddingRouter embedding = new EmbeddingRouter(properties, null,
                new LexicalEmbeddingProvider(properties), null);
        ingest = new IngestService(new SeedLoader(new ObjectMapper()), catalog, knowledge, documents,
                embedding, eventCards, tourCards, answerCache);

        when(documents.findActive()).thenReturn(Flux.just(document(1L, "chinh-sach-hoan-ve", "Chính sách hoàn vé",
                "Hoàn vé trước 7 ngày.", List.of("hoàn vé"))));
        when(knowledge.deleteAll()).thenReturn(Mono.empty());
        when(knowledge.insert(anyString(), anyLong(), anyString(), any(), anyString(), anyString(),
                anyString(), any())).thenAnswer(call -> {
                    titles.add(call.getArgument(2));
                    return Mono.empty();
                });
        when(answerCache.invalidate()).thenReturn(Mono.empty());

        when(eventCards.saveAll(any(Iterable.class))).thenAnswer(call -> {
            ((Iterable<EventCard>) call.getArgument(0)).forEach(card -> storedEvents.put(card.id, card));
            return Flux.empty();
        });
        when(eventCards.findAll()).thenAnswer(call -> Flux.defer(
                () -> Flux.fromIterable(List.copyOf(storedEvents.values()))));
        when(eventCards.delete(any())).thenAnswer(call -> {
            storedEvents.remove(call.<EventCard>getArgument(0).id);
            return Mono.empty();
        });
        when(tourCards.saveAll(any(Iterable.class))).thenAnswer(call -> {
            ((Iterable<TourCard>) call.getArgument(0)).forEach(card -> storedTours.put(card.id, card));
            return Flux.empty();
        });
        when(tourCards.findAll()).thenAnswer(call -> Flux.defer(
                () -> Flux.fromIterable(List.copyOf(storedTours.values()))));
        when(tourCards.delete(any())).thenAnswer(call -> {
            storedTours.remove(call.<TourCard>getArgument(0).id);
            return Mono.empty();
        });
    }

    @Test
    void keepsIndexAndCardsWhenCatalogDoesNotAnswer() {
        storedEvents.put(99L, new EventCard());
        when(catalog.published()).thenReturn(Mono.error(new IllegalStateException("down")));

        assertThatThrownBy(() -> ingest.reindexAll().block()).hasMessageContaining("down");

        verify(knowledge, never()).deleteAll();
        verify(eventCards, never()).delete(any());
        assertThat(storedEvents).containsKey(99L);
    }

    @Test
    void replacesCardsSoHiddenContentDisappears() {
        content(List.of(event(1L, "dem-nhac", "Đêm nhạc", 10)), List.of(tour(1L, "tour-a", "Tour A", 10),
                tour(2L, "tour-b", "Tour B", 10)));
        ingest.reindexAll().block();
        assertThat(storedTours).containsOnlyKeys(1L, 2L);

        content(List.of(), List.of(tour(2L, "tour-b", "Tour B", 10)));
        ingest.reindexAll().block();

        assertThat(storedEvents).isEmpty();
        assertThat(storedTours).containsOnlyKeys(2L);
        verify(knowledge, times(2)).deleteAll();
    }

    @Test
    void takesTagsFromSeedBySlugAndDerivesThemForNewContent() {
        content(List.of(), List.of(
                tour(1L, "tour-phu-quoc-4n3d", "Tour Phú Quốc", 10),
                new CatalogClient.TourItem(2L, "Tour Côn Đảo", "tour-con-dao-2", "Côn Đảo", "TP. Hồ Chí Minh",
                        3, 2, BigDecimal.TEN, null, "Nghỉ ngơi giữa biển đảo hoang sơ.",
                        List.of("Ẩm thực hải sản"), List.of(), List.of(), List.of())));

        ingest.reindexAll().block();

        assertThat(storedTours.get(1L).tags).contains("biển đảo");
        assertThat(storedTours.get(1L).popularity).isEqualTo(93);
        assertThat(storedTours.get(2L).tags).contains("côn đảo", "biển đảo", "ẩm thực").doesNotContain("núi");
    }

    @Test
    void clipsTitleToColumnWidth() {
        content(List.of(), List.of(tour(1L, "t".repeat(400), "T".repeat(400), 10)));

        ingest.reindexAll().block();

        assertThat(titles).allMatch(title -> title.length() <= 300);
        verify(knowledge).insert(org.mockito.ArgumentMatchers.eq("TOUR"), anyLong(), anyString(),
                org.mockito.ArgumentMatchers.argThat((String url) -> url.length() == 300), anyString(),
                anyString(), anyString(), any());
        verify(knowledge, org.mockito.Mockito.atLeastOnce()).insert(org.mockito.ArgumentMatchers.eq("POLICY"),
                anyLong(), anyString(), isNull(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void buildsPolicyRowsFromActiveDatabaseDocuments() {
        content(List.of(), List.of(tour(1L, "tour-a", "Tour A", 10)));
        List<String> contents = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        when(knowledge.insert(org.mockito.ArgumentMatchers.eq("POLICY"), anyLong(), anyString(), isNull(),
                anyString(), anyString(), anyString(), any())).thenAnswer(call -> {
                    ids.add(call.getArgument(1));
                    contents.add(call.getArgument(4));
                    return Mono.empty();
                });

        ingest.reindexAll().block();

        assertThat(ids).containsOnly(1L);
        assertThat(contents).isNotEmpty().allMatch(text -> text.startsWith("Chính sách hoàn vé\n"));
        assertThat(String.join("\n", contents)).contains("Chính sách: Chính sách hoàn vé",
                "Hoàn vé trước 7 ngày.", "Từ khóa: hoàn vé");
    }

    @Test
    void reindexReadsOnlyActiveDocuments() {
        content(List.of(), List.of(tour(1L, "tour-a", "Tour A", 10)));

        ingest.reindexAll().block();

        verify(documents).findActive();
        verify(documents, never()).findAll();
    }

    @Test
    void seedsPoliciesOnlyWhenTableIsEmpty() {
        when(documents.count()).thenReturn(Mono.just(0L));
        when(documents.insert(anyString(), anyString(), anyString(), any(), org.mockito.ArgumentMatchers.eq(true)))
                .thenReturn(Mono.empty());

        ingest.seedDocumentsIfEmpty().block();

        verify(documents, times(4)).insert(anyString(), anyString(), anyString(), any(),
                org.mockito.ArgumentMatchers.eq(true));
    }

    @Test
    void doesNotSeedWhenDocumentsExist() {
        when(documents.count()).thenReturn(Mono.just(2L));

        ingest.seedDocumentsIfEmpty().block();

        verify(documents, never()).insert(anyString(), anyString(), anyString(), any(),
                org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void mergesRequestsArrivingDuringARunIntoOneFollowUp() {
        Sinks.One<CatalogClient.Content> first = Sinks.one();
        CatalogClient.Content empty = new CatalogClient.Content(List.of(), List.of());
        when(catalog.published()).thenReturn(first.asMono(), Mono.just(empty));

        ingest.requestReindex();
        ingest.requestReindex();
        ingest.requestReindex();
        verify(catalog, times(1)).published();

        first.tryEmitValue(empty);

        verify(catalog, times(2)).published();
        verify(knowledge, times(2)).deleteAll();
    }

    @Test
    void recommendationSkipsContentThatAlreadyStarted() {
        content(List.of(event(1L, "su-kien-cu", "Cũ", -1), event(2L, "su-kien-moi", "Mới", 5)),
                List.of(tour(1L, "tour-cu", "Tour cũ", 0), tour(2L, "tour-moi", "Tour mới", 1)));
        ingest.reindexAll().block();

        List<Recommendation> result = recommendations().recommend(null, List.of(), 12).block();

        assertThat(result).extracting(Recommendation::title).containsExactlyInAnyOrder("Mới", "Tour mới");
    }

    @Test
    void recommendationMatchesDemoInterests() {
        content(List.of(event(1L, "dem-nhac-trinh-cong-son", "Đêm nhạc", 30)), List.of(
                tour(1L, "tour-da-lat-3n2d", "Tour Đà Lạt", 10),
                tour(3L, "tour-phu-quoc-4n3d", "Tour Phú Quốc", 10),
                tour(5L, "tour-hoi-an-2n1d", "Tour Hội An", 10)));
        ingest.reindexAll().block();

        List<Recommendation> result = recommendations()
                .recommend(null, List.of("biển đảo", "ẩm thực"), 2).block();

        assertThat(result).extracting(Recommendation::title).containsExactly("Tour Phú Quốc", "Tour Hội An");
        assertThat(result).allMatch(item -> item.reason().startsWith("Phù hợp sở thích"));
    }

    static KnowledgeDocument document(Long id, String slug, String title, String content, List<String> tags) {
        return new KnowledgeDocument(id, slug, title, content, tags, true, null, null);
    }

    private RecommendationService recommendations() {
        return new RecommendationService(eventCards, tourCards, mock(UserInterestsRepository.class));
    }

    private void content(List<CatalogClient.EventItem> events, List<CatalogClient.TourItem> tours) {
        when(catalog.published()).thenReturn(Mono.just(new CatalogClient.Content(events, tours)));
    }

    private static CatalogClient.EventItem event(Long id, String slug, String title, int daysAhead) {
        Instant start = Instant.now().plus(daysAhead, ChronoUnit.DAYS);
        return new CatalogClient.EventItem(id, title, slug, "music", "Mô tả", "Nhà hát", "1 Tràng Tiền",
                "Hà Nội", start, start, BigDecimal.TEN, null, List.of());
    }

    private static CatalogClient.TourItem tour(Long id, String slug, String title, int daysAhead) {
        return new CatalogClient.TourItem(id, title, slug, "Nơi đến", "Hà Nội", 3, 2, BigDecimal.TEN, null,
                "Mô tả", List.of(), List.of(), List.of(), List.of(new CatalogClient.ScheduleItem(
                        TODAY.plusDays(daysAhead), TODAY.plusDays(daysAhead + 2), BigDecimal.TEN)));
    }
}

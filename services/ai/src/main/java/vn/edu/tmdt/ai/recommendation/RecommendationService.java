package vn.edu.tmdt.ai.recommendation;

import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import vn.edu.tmdt.ai.domain.EventCard;
import vn.edu.tmdt.ai.domain.Recommendation;
import vn.edu.tmdt.ai.domain.TourCard;
import vn.edu.tmdt.ai.domain.UserInterests;
import vn.edu.tmdt.ai.repository.EventCardRepository;
import vn.edu.tmdt.ai.repository.TourCardRepository;
import vn.edu.tmdt.ai.repository.UserInterestsRepository;

@Service
public class RecommendationService {

    private static final Logger log = LoggerFactory.getLogger(RecommendationService.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final EventCardRepository eventCards;
    private final TourCardRepository tourCards;
    private final UserInterestsRepository interestsRepository;

    public RecommendationService(EventCardRepository eventCards, TourCardRepository tourCards,
                                 UserInterestsRepository interestsRepository) {
        this.eventCards = eventCards;
        this.tourCards = tourCards;
        this.interestsRepository = interestsRepository;
    }

    public Mono<List<Recommendation>> recommend(Long userId, List<String> requestedInterests, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 12));
        Mono<List<String>> effectiveInterests = requestedInterests == null || requestedInterests.isEmpty()
                ? savedInterests(userId)
                : Mono.just(normalizeInterests(requestedInterests));

        return Mono.zip(effectiveInterests, loadEvents(), loadTours())
                .map(tuple -> rank(tuple.getT1(), tuple.getT2(), tuple.getT3(), safeLimit));
    }

    public Mono<List<String>> savedInterests(Long userId) {
        if (userId == null) {
            return Mono.just(List.of());
        }
        return interestsRepository.findById(userId)
                .map(value -> value.interests == null ? List.<String>of() : value.interests)
                .defaultIfEmpty(List.of())
                .onErrorResume(error -> Mono.just(List.of()));
    }

    public Mono<List<String>> saveInterests(Long userId, List<String> input) {
        UserInterests document = new UserInterests();
        document.userId = userId;
        document.interests = normalizeInterests(input);
        document.updatedAt = Instant.now();
        return interestsRepository.save(document).map(saved -> saved.interests);
    }

    private Mono<List<EventCard>> loadEvents() {
        return eventCards.findAll()
                .filter(card -> !hasStarted(card.startAt))
                .collectList()
                .onErrorResume(error -> {
                    log.warn("Khong doc duoc event card: {}", error.getMessage());
                    return Mono.just(List.of());
                });
    }

    private Mono<List<TourCard>> loadTours() {
        return tourCards.findAll()
                .filter(card -> !hasDeparted(card.departureDates))
                .collectList()
                .onErrorResume(error -> {
                    log.warn("Khong doc duoc tour card: {}", error.getMessage());
                    return Mono.just(List.of());
                });
    }

    private static boolean hasStarted(String startAt) {
        return startAt != null && !OffsetDateTime.parse(startAt).toInstant().isAfter(Instant.now());
    }

    // A tour without any schedule is not "past", it simply has no date yet.
    private static boolean hasDeparted(List<String> departureDates) {
        if (departureDates == null || departureDates.isEmpty()) {
            return false;
        }
        LocalDate today = LocalDate.now(ZONE);
        return departureDates.stream().noneMatch(date -> LocalDate.parse(date).isAfter(today));
    }

    private List<Recommendation> rank(List<String> interests, List<EventCard> events,
                                      List<TourCard> tours, int limit) {
        List<Scored> scored = new ArrayList<>();
        for (EventCard event : events) {
            int overlap = overlap(interests, event.tags);
            scored.add(new Scored(new Recommendation("EVENT", event.id, event.title, event.slug,
                    event.venue + " · " + event.city, event.priceFrom, event.coverImageUrl,
                    reason(interests, overlap, event.tags, event.bookings), "/events/" + event.slug,
                    tags(event.tags)),
                    overlap * 1000 + event.popularity + bookingBonus(event.bookings)));
        }
        for (TourCard tour : tours) {
            int overlap = overlap(interests, tour.tags);
            String subtitle = tour.destination + " · " + tour.durationDays + "N" + tour.durationNights + "Đ";
            scored.add(new Scored(new Recommendation("TOUR", tour.id, tour.title, tour.slug,
                    subtitle, tour.basePrice, tour.coverImageUrl,
                    reason(interests, overlap, tour.tags, tour.bookings), "/tours/" + tour.slug,
                    tags(tour.tags)),
                    overlap * 1000 + tour.popularity + bookingBonus(tour.bookings)));
        }
        return scored.stream()
                .sorted(Comparator.comparingInt(Scored::score).reversed())
                .limit(limit)
                .map(Scored::recommendation)
                .toList();
    }

    /**
     * Real purchases (order.confirmed messages) raise an item, capped so they reorder items of
     * similar interest but never beat a better interest match (each match is worth 1000).
     */
    static int bookingBonus(long bookings) {
        return (int) Math.min(bookings * 10, 300);
    }

    private String reason(List<String> interests, int overlap, List<String> tags, long bookings) {
        if (interests.isEmpty()) {
            return bookings > 0 ? "Đã có " + bookings + " lượt đặt trên TicketGo" : "Đang được nhiều người quan tâm";
        }
        if (overlap > 0) {
            return "Phù hợp sở thích: " + String.join(", ", matched(interests, tags));
        }
        return "Gợi ý thêm để bạn khám phá";
    }

    private int overlap(List<String> interests, List<String> tags) {
        if (interests.isEmpty() || tags == null) {
            return 0;
        }
        List<String> normalizedTags = tags.stream().map(this::fold).toList();
        int count = 0;
        for (String interest : interests) {
            String folded = fold(interest);
            if (normalizedTags.stream().anyMatch(tag -> tag.contains(folded) || folded.contains(tag))) {
                count++;
            }
        }
        return count;
    }

    private List<String> matched(List<String> interests, List<String> tags) {
        List<String> result = new ArrayList<>();
        if (tags == null) {
            return result;
        }
        List<String> normalizedTags = tags.stream().map(this::fold).toList();
        for (String interest : interests) {
            String folded = fold(interest);
            if (normalizedTags.stream().anyMatch(tag -> tag.contains(folded) || folded.contains(tag))) {
                result.add(interest);
            }
        }
        return result.isEmpty() ? interests : result;
    }

    private List<String> tags(List<String> tags) {
        return tags == null ? List.of() : tags.stream().limit(4).toList();
    }

    private List<String> normalizeInterests(List<String> input) {
        if (input == null) {
            return List.of();
        }
        return input.stream()
                .filter(value -> value != null && !value.isBlank())
                .map(String::trim)
                .map(value -> value.length() > 40 ? value.substring(0, 40) : value)
                .distinct()
                .limit(10)
                .toList();
    }

    private String fold(String value) {
        return Normalizer.normalize(value == null ? "" : value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toLowerCase(Locale.ROOT)
                .trim();
    }

    private record Scored(Recommendation recommendation, int score) {
    }
}

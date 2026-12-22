package vn.edu.tmdt.catalog.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import vn.edu.tmdt.catalog.domain.Event;
import vn.edu.tmdt.catalog.domain.Review;
import vn.edu.tmdt.catalog.domain.ScheduleDef;
import vn.edu.tmdt.catalog.domain.Tour;
import vn.edu.tmdt.catalog.repository.EventRepository;
import vn.edu.tmdt.catalog.repository.ReviewRepository;
import vn.edu.tmdt.catalog.repository.TourRepository;
import vn.edu.tmdt.catalog.service.InventoryClient;
import vn.edu.tmdt.catalog.service.SequenceService;

/**
 * Fills the order history and reviews of the demo data set. Orders live in the order service,
 * which may still be starting, so this runs in the background and retries. Reviews are written
 * only after their bookings exist, and every reviewer holds a confirmed booking for something
 * that already took place: the same rule ReviewService applies to real customers.
 */
@Configuration
public class DemoHistorySeeder {

    private static final Logger log = LoggerFactory.getLogger(DemoHistorySeeder.class);
    private static final int ATTEMPTS = 60;
    private static final Duration PAUSE = Duration.ofSeconds(5);
    private static final int CHUNK = 15;

    /** Matches DemoHistoryService.DemoBooking in the order service. */
    record DemoBooking(String key, String bookingType, Long userId, List<DemoItem> items, String contactName,
                       String contactEmail, String contactPhone, String note, Instant createdAt, String status,
                       Instant checkedInAt) {
    }

    record DemoItem(Long refId, int quantity) {
    }

    record Plan(List<DemoBooking> bookings, List<Review> reviews) {
    }

    private static final String[] NOTES = {
        null, null, "Cho mình xin hóa đơn điện tử", null, "Đi cùng người lớn tuổi, nhờ hỗ trợ chỗ ngồi gần lối đi",
        null, "Mình ăn chay", null,
    };

    @Bean
    @Order(2)
    public ApplicationRunner seedDemoHistory(EventRepository events, TourRepository tours, ReviewRepository reviews,
                                             SequenceService sequence, InventoryClient inventory,
                                             ObjectMapper mapper, RestClient.Builder builder,
                                             @Value("${app.services.order-url}") String orderUrl) {
        return args -> {
            // Reviews are written last, so having any means the history is complete.
            if (reviews.count() > 0 || events.count() == 0) {
                return;
            }
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(3000);
            factory.setReadTimeout(120_000);
            RestClient order = builder.clone().baseUrl(orderUrl).requestFactory(factory).build();

            Thread worker = new Thread(() -> run(events, tours, reviews, sequence, inventory, mapper, order),
                    "demo-history");
            worker.setDaemon(true);
            worker.start();
        };
    }

    private void run(EventRepository events, TourRepository tours, ReviewRepository reviews,
                     SequenceService sequence, InventoryClient inventory, ObjectMapper mapper, RestClient order) {
        Plan plan = plan(DemoData.load(mapper), events, tours, Instant.now());
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            try {
                DataSeeder.ensureStock(events, tours, inventory);
                for (int from = 0; from < plan.bookings().size(); from += CHUNK) {
                    List<DemoBooking> chunk = plan.bookings().subList(from,
                            Math.min(from + CHUNK, plan.bookings().size()));
                    order.post().uri("/internal/demo/bookings").body(chunk).retrieve().toBodilessEntity();
                }
                plan.reviews().forEach(review -> review.id = sequence.next("review"));
                reviews.saveAll(plan.reviews());
                log.info("Da tao lich su demo: {} don, {} danh gia", plan.bookings().size(), plan.reviews().size());
                return;
            } catch (RuntimeException ex) {
                log.info("Chua tao duoc lich su demo (lan {}/{}): {}", attempt, ATTEMPTS, ex.getMessage());
                try {
                    Thread.sleep(PAUSE.toMillis());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
        log.warn("Bo qua lich su demo: order service khong san sang");
    }

    /**
     * Turns the JSON into bookings and reviews, anchored on the dates stored in the database so
     * the history stays consistent even if it is created a day after the catalog.
     */
    static Plan plan(DemoData data, EventRepository events, TourRepository tours, Instant now) {
        List<DemoBooking> bookings = new ArrayList<>();
        List<Review> reviews = new ArrayList<>();

        for (DemoData.EventDef def : data.events()) {
            Event event = events.findBySlug(def.slug()).orElse(null);
            if (event == null || event.ticketTypes.isEmpty() || !"PUBLISHED".equals(event.status)) {
                continue;
            }
            boolean happened = !now.isBefore(event.startAt);
            Instant gate = event.startAt.minus(20, ChronoUnit.MINUTES);
            for (Map.Entry<Long, String> buyer : buyers(def.sales()).entrySet()) {
                long userId = buyer.getKey();
                int pick = (int) (userId % event.ticketTypes.size());
                var ticket = event.ticketTypes.get(pick);
                int quantity = (int) Math.min(ticket.maxPerOrder, 1 + userId % 3);
                Instant createdAt = bookedAt(event.startAt, userId, now);
                String status = buyer.getValue();
                bookings.add(booking("event:" + def.slug() + ":" + userId + ":" + status, "EVENT", userId,
                        ticket.id, quantity, data, createdAt, status,
                        happened && "CONFIRMED".equals(status) ? gate : null));
            }
            for (DemoData.ReviewDef review : def.sales().reviews()) {
                if (happened) {
                    reviews.add(review("EVENT", event.id, review, data,
                            reviewedAt(event.startAt.plus(def.minutes(), ChronoUnit.MINUTES), review.userId(), now)));
                }
            }
        }

        for (DemoData.TourDef def : data.tours()) {
            Tour tour = tours.findBySlug(def.slug()).orElse(null);
            if (tour == null || !"PUBLISHED".equals(tour.status)) {
                continue;
            }
            for (int i = 0; i < def.schedules().size() && i < tour.schedules.size(); i++) {
                DemoData.DepartureDef departureDef = def.schedules().get(i);
                ScheduleDef schedule = tour.schedules.get(i);
                Instant departure = schedule.departureDate.atTime(LocalTime.of(6, 30))
                        .atZone(DataSeeder.ZONE).toInstant();
                boolean departed = !now.isBefore(departure);
                for (Map.Entry<Long, String> buyer : buyers(departureDef.sales()).entrySet()) {
                    long userId = buyer.getKey();
                    int quantity = (int) (1 + userId % 3);
                    String status = buyer.getValue();
                    bookings.add(booking("tour:" + def.slug() + ":" + i + ":" + userId + ":" + status, "TOUR",
                            userId, schedule.id, quantity, data, bookedAt(departure, userId, now), status,
                            departed && "CONFIRMED".equals(status) ? departure.minus(15, ChronoUnit.MINUTES) : null));
                }
                Instant back = schedule.returnDate.atTime(LocalTime.of(18, 0)).atZone(DataSeeder.ZONE).toInstant();
                for (DemoData.ReviewDef review : departureDef.sales().reviews()) {
                    if (departed) {
                        reviews.add(review("TOUR", tour.id, review, data, reviewedAt(back, review.userId(), now)));
                    }
                }
            }
        }
        return new Plan(bookings, reviews);
    }

    /** Reviewers always bought (and attended); the others only bought, cancelled or let it expire. */
    private static Map<Long, String> buyers(DemoData.Sales sales) {
        Map<Long, String> out = new LinkedHashMap<>();
        sales.reviews().forEach(review -> out.put(review.userId(), "CONFIRMED"));
        sales.buyers().forEach(id -> out.putIfAbsent(id, "CONFIRMED"));
        sales.cancelled().forEach(id -> out.putIfAbsent(id, "CANCELLED"));
        sales.expired().forEach(id -> out.putIfAbsent(id, "EXPIRED"));
        return out;
    }

    private static DemoBooking booking(String key, String type, long userId, Long refId, int quantity,
                                       DemoData data, Instant createdAt, String status, Instant checkedInAt) {
        DemoData.Customer customer = data.customers().get(userId);
        return new DemoBooking(key, type, userId, List.of(new DemoItem(refId, quantity)),
                customer == null ? "Khách hàng" : customer.name(),
                customer == null ? null : customer.email(),
                customer == null ? null : customer.phone(),
                NOTES[(int) (userId % NOTES.length)], createdAt, status, checkedInAt);
    }

    private static Review review(String type, Long targetId, DemoData.ReviewDef def, DemoData data,
                                 Instant createdAt) {
        DemoData.Customer customer = data.customers().get(def.userId());
        Review review = new Review();
        review.targetType = type;
        review.targetId = targetId;
        review.userId = def.userId();
        review.userName = customer == null ? "Khách hàng" : customer.name();
        review.rating = def.rating();
        review.comment = def.comment();
        review.createdAt = createdAt;
        return review;
    }

    /** Bought 3..19 days before it starts, never in the future, at a daytime hour. */
    static Instant bookedAt(Instant startsAt, long userId, Instant now) {
        Instant candidate = startsAt.minus(3 + (userId * 5) % 17, ChronoUnit.DAYS)
                .minus((userId * 7) % 9, ChronoUnit.HOURS);
        Instant latest = now.minus(1 + userId % 5, ChronoUnit.HOURS).minus(userId * 3 % 6, ChronoUnit.DAYS);
        Instant chosen = candidate.isBefore(latest) ? candidate : latest;
        return chosen.isBefore(startsAt) ? chosen : startsAt.minus(1, ChronoUnit.DAYS);
    }

    /** Written 1..3 days after the experience, and never in the future. */
    static Instant reviewedAt(Instant endedAt, long userId, Instant now) {
        Instant candidate = endedAt.plus(1 + userId % 3, ChronoUnit.DAYS).plus(userId % 7, ChronoUnit.HOURS);
        Instant latest = now.minus(30, ChronoUnit.MINUTES);
        if (candidate.isBefore(latest)) {
            return candidate;
        }
        return endedAt.isBefore(latest) ? latest : endedAt;
    }
}

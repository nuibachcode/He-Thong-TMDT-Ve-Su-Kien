package vn.edu.tmdt.catalog.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import vn.edu.tmdt.catalog.domain.Event;
import vn.edu.tmdt.catalog.domain.Review;
import vn.edu.tmdt.catalog.domain.ScheduleDef;
import vn.edu.tmdt.catalog.domain.TicketTypeDef;
import vn.edu.tmdt.catalog.domain.Tour;
import vn.edu.tmdt.catalog.repository.EventRepository;
import vn.edu.tmdt.catalog.repository.TourRepository;

class DemoDataTest {

    private final DemoData data = DemoData.load(new ObjectMapper());

    @Test
    void demoFileIsCompleteAndConsistent() {
        assertTrue(data.events().size() >= 20, "events: " + data.events().size());
        assertTrue(data.tours().size() >= 12, "tours: " + data.tours().size());
        Set<String> slugs = new HashSet<>();
        for (DemoData.EventDef event : data.events()) {
            assertTrue(slugs.add(event.slug()), "duplicate slug " + event.slug());
            assertNotNull(data.venues().get(event.venue()), "unknown venue " + event.venue());
            assertFalse(event.tickets().isEmpty(), event.slug());
            if ("REJECTED".equals(event.status())) {
                assertNotNull(event.reviewNote(), event.slug() + " needs the reason it was rejected");
            }
            assertKnownPeople(event.slug(), event.sales());
            if (event.day() > 0) {
                assertTrue(event.sales().reviews().isEmpty(), event.slug() + " has not happened yet");
            }
        }
        for (DemoData.TourDef tour : data.tours()) {
            assertTrue(slugs.add(tour.slug()), "duplicate slug " + tour.slug());
            assertTrue(tour.schedules().stream().anyMatch(s -> s.day() > 0), tour.slug() + " has nothing on sale");
            for (DemoData.DepartureDef departure : tour.schedules()) {
                assertKnownPeople(tour.slug(), departure.sales());
                if (departure.day() > 0) {
                    assertTrue(departure.sales().reviews().isEmpty(), tour.slug() + " departure not taken yet");
                }
            }
        }
    }

    @Test
    void everyReviewerHasAConfirmedBookingForSomethingThatAlreadyHappened() {
        LocalDate today = LocalDate.now(DataSeeder.ZONE);
        Instant now = Instant.now();
        AtomicLong ids = new AtomicLong(1);
        Map<String, Event> events = new HashMap<>();
        Map<String, Tour> tours = new HashMap<>();
        Map<Long, Instant> startOfRef = new HashMap<>();
        for (DemoData.EventDef def : data.events()) {
            Event event = new Event();
            event.id = ids.getAndIncrement();
            event.slug = def.slug();
            event.status = def.status();
            event.startAt = today.plusDays(def.day()).atTime(LocalTime.parse(def.time()))
                    .atZone(DataSeeder.ZONE).toInstant();
            for (DemoData.TicketDef ticketDef : def.tickets()) {
                TicketTypeDef ticket = new TicketTypeDef();
                ticket.id = ids.getAndIncrement();
                ticket.price = BigDecimal.valueOf(ticketDef.price());
                ticket.maxPerOrder = ticketDef.maxPerOrder();
                event.ticketTypes.add(ticket);
                startOfRef.put(ticket.id, event.startAt);
            }
            events.put(def.slug(), event);
        }
        for (DemoData.TourDef def : data.tours()) {
            Tour tour = new Tour();
            tour.id = ids.getAndIncrement();
            tour.slug = def.slug();
            tour.status = def.status();
            for (DemoData.DepartureDef departure : def.schedules()) {
                ScheduleDef schedule = new ScheduleDef();
                schedule.id = ids.getAndIncrement();
                schedule.departureDate = today.plusDays(departure.day());
                schedule.returnDate = schedule.departureDate.plusDays(Math.max(0, def.days() - 1));
                tour.schedules.add(schedule);
                startOfRef.put(schedule.id, schedule.departureDate.atStartOfDay(DataSeeder.ZONE).toInstant());
            }
            tours.put(def.slug(), tour);
        }
        EventRepository eventRepo = mock(EventRepository.class);
        TourRepository tourRepo = mock(TourRepository.class);
        when(eventRepo.findBySlug(anyString())).thenAnswer(inv -> Optional.ofNullable(events.get(inv.getArgument(0))));
        when(tourRepo.findBySlug(anyString())).thenAnswer(inv -> Optional.ofNullable(tours.get(inv.getArgument(0))));

        DemoHistorySeeder.Plan plan = DemoHistorySeeder.plan(data, eventRepo, tourRepo, now);

        assertTrue(plan.bookings().size() >= 100, "bookings: " + plan.bookings().size());
        assertTrue(plan.reviews().size() >= 40, "reviews: " + plan.reviews().size());
        assertEquals(plan.bookings().size(),
                plan.bookings().stream().map(DemoHistorySeeder.DemoBooking::key).distinct().count());
        for (DemoHistorySeeder.DemoBooking booking : plan.bookings()) {
            Instant start = startOfRef.get(booking.items().get(0).refId());
            assertTrue(booking.createdAt().isBefore(start), booking.key() + " booked after it started");
            assertTrue(booking.createdAt().isBefore(now), booking.key() + " booked in the future");
        }
        for (Review review : plan.reviews()) {
            assertTrue(review.createdAt.isBefore(now), "review in the future");
            List<Long> refs = "EVENT".equals(review.targetType)
                    ? events.values().stream().filter(e -> e.id.equals(review.targetId))
                            .flatMap(e -> e.ticketTypes.stream().map(t -> t.id)).toList()
                    : tours.values().stream().filter(t -> t.id.equals(review.targetId))
                            .flatMap(t -> t.schedules.stream().map(s -> s.id)).toList();
            boolean attended = plan.bookings().stream().anyMatch(b -> b.userId().equals(review.userId)
                    && "CONFIRMED".equals(b.status())
                    && refs.contains(b.items().get(0).refId())
                    && startOfRef.get(b.items().get(0).refId()).isBefore(now)
                    && review.createdAt.isAfter(startOfRef.get(b.items().get(0).refId())));
            assertTrue(attended, review.userName + " reviewed without attending " + review.targetId);
        }
    }

    private void assertKnownPeople(String slug, DemoData.Sales sales) {
        sales.buyers().forEach(id -> assertNotNull(data.customers().get(id), slug + " unknown buyer " + id));
        sales.cancelled().forEach(id -> assertNotNull(data.customers().get(id), slug + " unknown buyer " + id));
        sales.expired().forEach(id -> assertNotNull(data.customers().get(id), slug + " unknown buyer " + id));
        sales.reviews().forEach(r -> {
            assertNotNull(data.customers().get(r.userId()), slug + " unknown reviewer " + r.userId());
            assertTrue(r.rating() >= 1 && r.rating() <= 5, slug + " rating");
        });
    }
}

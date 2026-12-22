package vn.edu.tmdt.catalog.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import vn.edu.tmdt.catalog.domain.Event;
import vn.edu.tmdt.catalog.domain.ScheduleDef;
import vn.edu.tmdt.catalog.domain.TicketTypeDef;
import vn.edu.tmdt.catalog.domain.Tour;
import vn.edu.tmdt.catalog.domain.Venue;
import vn.edu.tmdt.catalog.repository.EventRepository;
import vn.edu.tmdt.catalog.repository.TourRepository;
import vn.edu.tmdt.catalog.repository.VenueRepository;
import vn.edu.tmdt.catalog.service.InventoryClient;
import vn.edu.tmdt.catalog.service.SequenceService;

/**
 * Seeds venues, events and tours from resources/demo/catalog.json on an empty database.
 * Past events and departures are included so customers have something they can review;
 * the public pages only list what is still on sale.
 */
@Configuration
public class DataSeeder {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);
    static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Bean
    @Order(1)
    public ApplicationRunner seedCatalog(EventRepository events, TourRepository tours, VenueRepository venues,
                                         SequenceService sequence, InventoryClient inventory, ObjectMapper mapper) {
        return args -> {
            if (events.count() > 0) {
                return;
            }
            DemoData data = DemoData.load(mapper);
            LocalDate today = LocalDate.now(ZONE);
            Instant now = Instant.now();

            Map<String, Venue> venueByKey = new HashMap<>();
            data.venues().forEach((key, def) -> venueByKey.put(key, venue(venues, sequence, def)));

            List<Event> newEvents = new ArrayList<>();
            for (DemoData.EventDef def : data.events()) {
                Venue venue = venueByKey.get(def.venue());
                Event event = new Event();
                event.id = sequence.next("event");
                event.organizerId = def.organizerId();
                event.title = def.title();
                event.slug = def.slug();
                event.category = def.category();
                event.description = def.description();
                event.coverImageUrl = def.cover();
                event.venueName = venue.name;
                event.address = venue.address;
                event.city = venue.city;
                event.startAt = today.plusDays(def.day()).atTime(LocalTime.parse(def.time())).atZone(ZONE).toInstant();
                event.endAt = event.startAt.plus(def.minutes(), ChronoUnit.MINUTES);
                // Listed a few weeks before it happens, like a real organizer would.
                event.createdAt = earliest(event.startAt.minus(45, ChronoUnit.DAYS), now.minus(3, ChronoUnit.DAYS));
                event.status = def.status();
                event.reviewNote = def.reviewNote();
                for (DemoData.TicketDef ticketDef : def.tickets()) {
                    TicketTypeDef ticket = new TicketTypeDef();
                    ticket.id = sequence.next("ticket");
                    ticket.name = ticketDef.name();
                    ticket.price = BigDecimal.valueOf(ticketDef.price());
                    ticket.quota = ticketDef.quota();
                    ticket.maxPerOrder = ticketDef.maxPerOrder();
                    event.ticketTypes.add(ticket);
                }
                newEvents.add(event);
            }

            List<Tour> newTours = new ArrayList<>();
            for (DemoData.TourDef def : data.tours()) {
                Tour tour = new Tour();
                tour.id = sequence.next("tour");
                tour.organizerId = def.organizerId();
                tour.title = def.title();
                tour.slug = def.slug();
                tour.destination = def.destination();
                tour.departureCity = def.departureCity();
                tour.durationDays = def.days();
                tour.durationNights = def.nights();
                tour.basePrice = BigDecimal.valueOf(def.price());
                tour.description = def.description();
                tour.coverImageUrl = def.cover();
                tour.status = def.status();
                tour.highlights = def.highlights();
                tour.included = def.included();
                tour.excluded = def.excluded();
                int firstDay = def.schedules().stream().mapToInt(DemoData.DepartureDef::day).min().orElse(0);
                tour.createdAt = earliest(today.plusDays(firstDay - 40L).atStartOfDay(ZONE).toInstant(),
                        now.minus(3, ChronoUnit.DAYS));
                for (DemoData.DepartureDef departure : def.schedules()) {
                    ScheduleDef schedule = new ScheduleDef();
                    schedule.id = sequence.next("schedule");
                    schedule.departureDate = today.plusDays(departure.day());
                    // A 1-day tour comes back the same day; a 3-day tour two days later.
                    schedule.returnDate = schedule.departureDate.plusDays(Math.max(0, def.days() - 1));
                    schedule.price = BigDecimal.valueOf(departure.price());
                    schedule.seatsTotal = departure.seats();
                    tour.schedules.add(schedule);
                }
                newTours.add(tour);
            }

            events.saveAll(newEvents);
            tours.saveAll(newTours);
            ensureStock(events, tours, inventory);
            log.info("Da seed {} dia diem, {} su kien, {} tour", venues.count(), events.count(), tours.count());
        };
    }

    /** Registers every ticket type and departure in inventory; safe to call again. */
    static void ensureStock(EventRepository events, TourRepository tours, InventoryClient inventory) {
        events.findAll().forEach(event -> inventory.ensure(event.ticketTypes.stream()
                .map(ticket -> new InventoryClient.StockDef("TICKET", ticket.id,
                        event.title + " - " + ticket.name, ticket.price, ticket.quota,
                        ticket.maxPerOrder, event.organizerId))
                .toList()));
        tours.findAll().forEach(tour -> inventory.ensure(tour.schedules.stream()
                .map(schedule -> new InventoryClient.StockDef("SCHEDULE", schedule.id,
                        tour.title + " - " + schedule.departureDate, schedule.price,
                        schedule.seatsTotal, 10, tour.organizerId))
                .toList()));
    }

    private static Venue venue(VenueRepository venues, SequenceService sequence, DemoData.VenueDef def) {
        Venue venue = new Venue();
        venue.id = sequence.next("venue");
        venue.name = def.name();
        venue.address = def.address();
        venue.city = def.city();
        venue.capacity = def.capacity();
        return venues.save(venue);
    }

    private static Instant earliest(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }
}

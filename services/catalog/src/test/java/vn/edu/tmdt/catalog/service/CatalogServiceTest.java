package vn.edu.tmdt.catalog.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.HttpStatus;
import vn.edu.tmdt.catalog.common.AppException;
import vn.edu.tmdt.catalog.domain.Event;
import vn.edu.tmdt.catalog.domain.ScheduleDef;
import vn.edu.tmdt.catalog.domain.TicketTypeDef;
import vn.edu.tmdt.catalog.domain.Tour;
import vn.edu.tmdt.catalog.repository.EventRepository;
import vn.edu.tmdt.catalog.repository.TourRepository;
import vn.edu.tmdt.catalog.service.CatalogService.EventInput;
import vn.edu.tmdt.catalog.service.CatalogService.ScheduleInput;
import vn.edu.tmdt.catalog.service.CatalogService.TicketInput;
import vn.edu.tmdt.catalog.service.CatalogService.TourInput;

class CatalogServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final long ORGANIZER = 2L;
    private static final LocalDate TODAY = LocalDate.now(ZONE);
    private static final LocalDateTime START = TODAY.plusDays(7).atTime(20, 0);

    private final EventRepository events = mock(EventRepository.class);
    private final TourRepository tours = mock(TourRepository.class);
    private final SequenceService sequence = mock(SequenceService.class);
    private final InventoryClient inventory = mock(InventoryClient.class);
    private final CatalogService service = new CatalogService(events, tours, sequence, inventory,
            mock(RabbitTemplate.class));

    private final Event event = event();
    private final Tour tour = tour();

    @BeforeEach
    void stubRepositories() {
        when(events.findById(5L)).thenReturn(Optional.of(event));
        when(tours.findById(6L)).thenReturn(Optional.of(tour));
    }

    // ---------- re-approval ----------

    @Test
    void changingTicketPriceOfPublishedEventRequiresApproval() {
        var view = service.updateEvent(ORGANIZER, 5L, tickets(ticket("Standard", 250000, 10, 4)));

        assertEquals("PENDING", view.status());
        verify(events).save(event);
    }

    @Test
    void resendingSameEventValuesKeepsItPublished() {
        event.startAt = event.startAt.plusNanos(123_456);
        var input = new EventInput("Show", "music", "Mo ta", START.toString(), START.plusHours(2).toString(),
                null, "Venue", "Address", "Ha Noi",
                List.of(new TicketInput("Standard", new BigDecimal("200000.00"), 10, 4)));

        assertEquals("PUBLISHED", service.updateEvent(ORGANIZER, 5L, input).status());
    }

    @Test
    void changingCategoryAndCoverKeepsEventPublished() {
        var input = new EventInput(null, "sport", null, null, null, "https://img", null, null, null, null);

        assertEquals("PUBLISHED", service.updateEvent(ORGANIZER, 5L, input).status());
    }

    @Test
    void eachReviewedEventFieldRequiresApproval() {
        List<EventInput> changes = List.of(
                eventPatch("New title", null, null, null, null, null, null),
                eventPatch(null, "New description", null, null, null, null, null),
                eventPatch(null, null, START.plusMinutes(30).toString(), null, null, null, null),
                eventPatch(null, null, null, START.plusHours(3).toString(), null, null, null),
                eventPatch(null, null, null, null, "Other venue", null, null),
                eventPatch(null, null, null, null, null, "Other address", null),
                eventPatch(null, null, null, null, null, null, "Da Nang"),
                tickets(ticket("Standard", 200000, 10, 4), ticket("VIP", 900000, 5, 2)));

        for (EventInput change : changes) {
            Event fresh = event();
            when(events.findById(5L)).thenReturn(Optional.of(fresh));
            assertEquals("PENDING", service.updateEvent(ORGANIZER, 5L, change).status(), change.toString());
        }
    }

    @Test
    void editingRejectedEventResubmitsItForReview() {
        event.status = "REJECTED";

        var view = service.updateEvent(ORGANIZER, 5L, tickets(ticket("Standard", 250000, 10, 4)));

        assertEquals("PENDING", view.status());
    }

    @Test
    void editingRejectedTourResubmitsItForReview() {
        tour.status = "REJECTED";

        var view = service.updateTour(ORGANIZER, 6L, new TourInput(null, null, null, null, null, null,
                "Mo ta moi", null, null, null, null, null));

        assertEquals("PENDING", view.status());
    }

    @Test
    void rejectingOrTakingDownNeedsAReasonThatTheOrganizerSees() {
        AppException ex = assertThrows(AppException.class,
                () -> service.setContentStatus("EVENT", 5L, "REJECTED", "  "));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());

        assertEquals("HIDDEN", service.setContentStatus("EVENT", 5L, "HIDDEN", "Ảnh bìa vi phạm bản quyền"));
        assertEquals("Ảnh bìa vi phạm bản quyền", event.reviewNote);
        assertEquals("Ảnh bìa vi phạm bản quyền", service.organizerEvent(ORGANIZER, 5L).reviewNote());

        // Fixing and saving sends it back for review and clears the old reason.
        var view = service.updateEvent(ORGANIZER, 5L, tickets(ticket("Standard", 250000, 10, 4)));
        assertEquals("PENDING", view.status());
        assertEquals(null, view.reviewNote());
    }

    @Test
    void publishingClearsTheReasonAndCancelledContentStaysCancelled() {
        event.reviewNote = "Thiếu địa chỉ";
        assertEquals("PUBLISHED", service.setContentStatus("EVENT", 5L, "PUBLISHED", null));
        assertEquals(null, event.reviewNote);

        tour.status = "CANCELLED";
        assertEquals(HttpStatus.CONFLICT, assertThrows(AppException.class,
                () -> service.setContentStatus("TOUR", 6L, "PUBLISHED", null)).getStatus());
    }

    @Test
    void organizerCannotOpenAnotherOrganizersContent() {
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(AppException.class, () -> service.organizerEvent(999L, 5L)).getStatus());
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(AppException.class, () -> service.organizerTour(999L, 6L)).getStatus());
    }

    @Test
    void changingScheduleOfPublishedTourRequiresApproval() {
        var input = schedules(new ScheduleInput(TODAY.plusDays(10), TODAY.plusDays(12),
                BigDecimal.valueOf(1_500_000), 20));

        assertEquals("PENDING", service.updateTour(ORGANIZER, 6L, input).status());
    }

    @Test
    void resendingSameTourValuesKeepsItPublished() {
        tour.schedules.get(0).returnDate = TODAY.plusDays(15);
        var input = new TourInput("Tour", "Da Lat", "HCM", 3, 2, new BigDecimal("1000000.0"), "Mo ta",
                "New highlight", "Hotel", "Flight", "https://img",
                List.of(new ScheduleInput(TODAY.plusDays(10), null, BigDecimal.valueOf(1_000_000), 20)));

        assertEquals("PUBLISHED", service.updateTour(ORGANIZER, 6L, input).status());
        assertEquals(TODAY.plusDays(15), tour.schedules.get(0).returnDate);
    }

    @Test
    void eachReviewedTourFieldRequiresApproval() {
        List<UnaryOperator<TourPatch>> changes = List.of(
                p -> p.with("title", "New title"),
                p -> p.with("destination", "Hue"),
                p -> p.with("departureCity", "Da Nang"),
                p -> p.with("durationDays", 4),
                p -> p.with("durationNights", 3),
                p -> p.with("basePrice", BigDecimal.TEN),
                p -> p.with("description", "Other"),
                p -> p.with("included", "Meals"),
                p -> p.with("excluded", "Drinks"));

        for (UnaryOperator<TourPatch> change : changes) {
            Tour fresh = tour();
            when(tours.findById(6L)).thenReturn(Optional.of(fresh));
            TourInput input = change.apply(new TourPatch()).input();
            assertEquals("PENDING", service.updateTour(ORGANIZER, 6L, input).status(), input.toString());
        }
    }

    // ---------- validation ----------

    @Test
    void createEventAcceptsSmokeScriptAndDatetimeLocalValues() {
        var input = new EventInput("Smoke", "music", "d", START.toString(), null, null, "V", "A", "C",
                List.of(ticket("Standard", 200000, 3, 2), ticket("Last seat", 100000, 1, 1)));

        assertEquals("PENDING", service.createEvent(ORGANIZER, input).status());
        verify(events).save(any(Event.class));
    }

    @Test
    void createEventRejectsInvalidDataWithoutSaving() {
        TicketInput ok = ticket("Standard", 1, 1, 1);
        String start = START.toString();
        List<EventInput> invalid = List.of(
                newEvent(" ", start, null, ok),
                newEvent("x".repeat(201), start, null, ok),
                newEvent("T", start, null, ticket("A", -1, 1, 1)),
                newEvent("T", start, null, ticket("A", 10_000_000_000L, 1, 1)),
                newEvent("T", start, null, ticket("A", 1, 0, 1)),
                newEvent("T", start, null, new TicketInput("A", BigDecimal.ONE, null, 1)),
                newEvent("T", start, null, ticket("A", 1, 1, 0)),
                newEvent("T", start, null, ok, null),
                newEvent("T", TODAY.minusDays(1).atTime(20, 0).toString(), null, ok),
                newEvent("T", start, start, ok),
                newEvent("T", start, START.minusHours(1).toString(), ok));

        for (EventInput input : invalid) {
            assertBadRequest(() -> service.createEvent(ORGANIZER, input), input.toString());
        }
        verify(events, never()).save(any());
        verifyNoInteractions(sequence, inventory);
    }

    @Test
    void updateEventRejectsInvalidDataWithoutSaving() {
        List<EventInput> invalid = Arrays.asList(
                eventPatch(" ", null, null, null, null, null, null),
                eventPatch(null, null, TODAY.minusDays(1).atTime(20, 0).toString(), null, null, null, null),
                eventPatch(null, null, null, START.minusHours(1).toString(), null, null, null),
                eventPatch(null, null, START.plusDays(1).toString(), null, null, null, null),
                tickets(ticket("Standard", -5, 10, 4)),
                tickets(ticket("Standard", 200000, 10, 4), null));

        for (EventInput input : invalid) {
            when(events.findById(5L)).thenReturn(Optional.of(event()));
            assertBadRequest(() -> service.updateEvent(ORGANIZER, 5L, input), input.toString());
        }
        verify(events, never()).save(any());
        verifyNoInteractions(sequence);
    }

    @Test
    void pastEventTitleCanStillBeEdited() {
        event.startAt = Instant.now().minus(2, ChronoUnit.DAYS);
        event.endAt = event.startAt.plus(2, ChronoUnit.HOURS);

        var view = service.updateEvent(ORGANIZER, 5L,
                eventPatch("New title", null, null, null, null, null, null));

        assertEquals("PENDING", view.status());
    }

    @Test
    void quotaCannotDropBelowSold() {
        when(inventory.sold("TICKET", List.of(11L))).thenReturn(Map.of(11L, 6));

        assertBadRequest(() -> service.updateEvent(ORGANIZER, 5L,
                tickets(ticket("Standard", 200000, 5, 4))), "quota 5 < sold 6");
        verify(events, never()).save(any());

        service.updateEvent(ORGANIZER, 5L, tickets(ticket("Standard", 200000, 6, 4)));
        verify(events).save(event);
    }

    @Test
    void quotaReductionIsRefusedWhenSoldCountIsUnavailable() {
        when(inventory.sold("TICKET", List.of(11L))).thenReturn(Map.of());

        AppException ex = assertThrows(AppException.class, () -> service.updateEvent(ORGANIZER, 5L,
                tickets(ticket("Standard", 200000, 5, 4))));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        verify(events, never()).save(any());
    }

    @Test
    void seatsCannotDropBelowSold() {
        when(inventory.sold("SCHEDULE", List.of(21L))).thenReturn(Map.of(21L, 8));

        assertBadRequest(() -> service.updateTour(ORGANIZER, 6L,
                schedules(new ScheduleInput(null, null, null, 7))), "seats 7 < sold 8");
        verify(tours, never()).save(any());
    }

    @Test
    void createTourAllowsEmptyScheduleList() {
        var input = new TourInput("Tour", "Hue", "HCM", 3, 2, BigDecimal.ONE, null, null, null, null, null,
                List.of());

        assertEquals("PENDING", service.createTour(ORGANIZER, input).status());
        verify(tours).save(any(Tour.class));
    }

    @Test
    void createTourRejectsInvalidDataWithoutSaving() {
        LocalDate later = TODAY.plusDays(5);
        List<TourInput> invalid = List.of(
                newTour(" ", 3, 2, 1),
                newTour("T", 0, 0, 1),
                newTour("T", 1, -1, 1),
                newTour("T", 3, 2, -1),
                newTour("T", 3, 2, 1, new ScheduleInput(null, null, null, 5)),
                newTour("T", 3, 2, 1, new ScheduleInput(TODAY, null, null, 5)),
                newTour("T", 3, 2, 1, new ScheduleInput(later, later.minusDays(1), null, 5)),
                newTour("T", 3, 2, 1, new ScheduleInput(later, null, null, 0)),
                newTour("T", 3, 2, 1, new ScheduleInput(later, null, null, null)),
                newTour("T", 3, 2, 1, new ScheduleInput(later, null, BigDecimal.valueOf(-1), 5)),
                newTour("T", 3, 2, 1, (ScheduleInput) null));

        for (TourInput input : invalid) {
            assertBadRequest(() -> service.createTour(ORGANIZER, input), input.toString());
        }
        verify(tours, never()).save(any());
        verifyNoInteractions(sequence, inventory);
    }

    @Test
    void updateTourRejectsInvalidDataWithoutSaving() {
        List<TourInput> invalid = List.of(
                new TourPatch().with("durationDays", 0).input(),
                new TourPatch().with("basePrice", BigDecimal.valueOf(-1)).input(),
                schedules(new ScheduleInput(TODAY.minusDays(1), null, null, null)),
                schedules(new ScheduleInput(null, TODAY.plusDays(9), null, null)),
                schedules((ScheduleInput) null),
                schedules(new ScheduleInput(null, null, null, null),
                        new ScheduleInput(null, null, null, 5)));

        for (TourInput input : invalid) {
            when(tours.findById(6L)).thenReturn(Optional.of(tour()));
            assertBadRequest(() -> service.updateTour(ORGANIZER, 6L, input), input.toString());
        }
        verify(tours, never()).save(any());
        verifyNoInteractions(sequence);
    }

    // ---------- delete ----------

    @Test
    void deleteIsRefusedWhenSoldCountsAreUnavailable() {
        for (org.junit.jupiter.api.function.Executable delete : List.<org.junit.jupiter.api.function.Executable>of(
                () -> service.deleteEvent(ORGANIZER, 5L), () -> service.deleteTour(ORGANIZER, 6L))) {
            assertEquals(HttpStatus.CONFLICT, assertThrows(AppException.class, delete).getStatus());
        }
        verify(events, never()).deleteById(any());
        verify(tours, never()).deleteById(any());
        verify(events, never()).save(any());
        verify(tours, never()).save(any());
    }

    @Test
    void soldContentIsCancelledAndUnsoldContentIsDeleted() {
        when(inventory.sold("TICKET", List.of(11L))).thenReturn(Map.of(11L, 1));
        when(inventory.sold("SCHEDULE", List.of(21L))).thenReturn(Map.of(21L, 0));

        assertEquals("CANCELLED", service.deleteEvent(ORGANIZER, 5L));
        assertEquals("DELETED", service.deleteTour(ORGANIZER, 6L));
        verify(events, never()).deleteById(any());
        verify(tours).deleteById(6L);
    }

    @Test
    void contentWithoutStockCanBeDeletedWhileInventoryIsDown() {
        event.ticketTypes = new ArrayList<>();
        tour.schedules = new ArrayList<>();

        assertEquals("DELETED", service.deleteEvent(ORGANIZER, 5L));
        assertEquals("DELETED", service.deleteTour(ORGANIZER, 6L));
    }

    // ---------- only what can still be booked is listed ----------

    @Test
    void listingsAndAiFeedHidePastEventsAndDepartures() {
        Event past = new Event();
        past.id = 9L;
        past.title = "Da dien ra";
        past.status = "PUBLISHED";
        past.startAt = Instant.now().minus(1, ChronoUnit.DAYS);
        when(events.findByStatusOrderByStartAtAsc("PUBLISHED")).thenReturn(List.of(event, past));
        ScheduleDef gone = new ScheduleDef();
        gone.id = 99L;
        gone.departureDate = TODAY;
        gone.price = BigDecimal.ONE;
        tour.schedules.add(gone);
        when(tours.findByStatusOrderByCreatedAtDesc("PUBLISHED")).thenReturn(List.of(tour));

        assertEquals(List.of(event.id), service.listEvents(null, null).stream().map(e -> e.id()).toList());
        var feed = service.publishedContent();
        assertEquals(List.of(event.id), feed.events().stream().map(e -> e.id()).toList());
        assertEquals(1, feed.tours().get(0).schedules().size());
        assertEquals(TODAY.plusDays(10), feed.tours().get(0).schedules().get(0).departureDate());
    }

    @Test
    void tourWithOnlyPastDeparturesIsNotListed() {
        tour.schedules.forEach(schedule -> schedule.departureDate = TODAY.minusDays(1));
        when(tours.findByStatusOrderByCreatedAtDesc("PUBLISHED")).thenReturn(List.of(tour));

        assertEquals(0, service.listTours(null, null).size());
        assertEquals(0, service.publishedContent().tours().size());
    }

    // ---------- search ----------

    @Test
    void tourSearchMatchesTitleOrDestination() {
        when(tours.findByStatusOrderByCreatedAtDesc("PUBLISHED")).thenReturn(List.of(tour));

        assertEquals(1, service.listTours("da lat", null).size());
        assertEquals(1, service.listTours("TOUR", null).size());
        assertEquals(0, service.listTours("hue", null).size());
        assertEquals(0, service.listTours("tour", "hue").size());
        verify(inventory, never()).ensure(anyList());
    }

    // ---------- fixtures ----------

    private static void assertBadRequest(org.junit.jupiter.api.function.Executable call, String label) {
        AppException ex = assertThrows(AppException.class, call, label);
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus(), label);
    }

    private static TicketInput ticket(String name, long price, int quota, int maxPerOrder) {
        return new TicketInput(name, BigDecimal.valueOf(price), quota, maxPerOrder);
    }

    private static EventInput tickets(TicketInput... items) {
        return new EventInput(null, null, null, null, null, null, null, null, null, Arrays.asList(items));
    }

    private static EventInput newEvent(String title, String startAt, String endAt, TicketInput... items) {
        return new EventInput(title, "music", null, startAt, endAt, null, null, null, null,
                Arrays.asList(items));
    }

    private static EventInput eventPatch(String title, String description, String startAt, String endAt,
                                         String venueName, String address, String city) {
        return new EventInput(title, null, description, startAt, endAt, null, venueName, address, city, null);
    }

    private static TourInput newTour(String title, int days, int nights, long price, ScheduleInput... items) {
        return new TourInput(title, "Hue", "HCM", days, nights, BigDecimal.valueOf(price), null, null, null,
                null, null, Arrays.asList(items));
    }

    private static TourInput schedules(ScheduleInput... items) {
        return new TourInput(null, null, null, null, null, null, null, null, null, null, null,
                Arrays.asList(items));
    }

    private static final class TourPatch {
        private final Map<String, Object> values = new java.util.HashMap<>();

        TourPatch with(String key, Object value) {
            values.put(key, value);
            return this;
        }

        TourInput input() {
            return new TourInput((String) values.get("title"), (String) values.get("destination"),
                    (String) values.get("departureCity"), (Integer) values.get("durationDays"),
                    (Integer) values.get("durationNights"), (BigDecimal) values.get("basePrice"),
                    (String) values.get("description"), null, (String) values.get("included"),
                    (String) values.get("excluded"), null, null);
        }
    }

    private static Event event() {
        Event event = new Event();
        event.id = 5L;
        event.organizerId = ORGANIZER;
        event.title = "Show";
        event.category = "music";
        event.description = "Mo ta";
        event.venueName = "Venue";
        event.address = "Address";
        event.city = "Ha Noi";
        event.startAt = START.atZone(ZONE).toInstant();
        event.endAt = START.plusHours(2).atZone(ZONE).toInstant();
        event.status = "PUBLISHED";
        TicketTypeDef def = new TicketTypeDef();
        def.id = 11L;
        def.name = "Standard";
        def.price = BigDecimal.valueOf(200000);
        def.quota = 10;
        def.maxPerOrder = 4;
        event.ticketTypes = new ArrayList<>(List.of(def));
        return event;
    }

    private static Tour tour() {
        Tour tour = new Tour();
        tour.id = 6L;
        tour.organizerId = ORGANIZER;
        tour.title = "Tour";
        tour.destination = "Da Lat";
        tour.departureCity = "HCM";
        tour.durationDays = 3;
        tour.durationNights = 2;
        tour.basePrice = BigDecimal.valueOf(1_000_000);
        tour.description = "Mo ta";
        tour.included = List.of("Hotel");
        tour.excluded = List.of("Flight");
        tour.status = "PUBLISHED";
        ScheduleDef def = new ScheduleDef();
        def.id = 21L;
        def.departureDate = TODAY.plusDays(10);
        def.returnDate = TODAY.plusDays(12);
        def.price = BigDecimal.valueOf(1_000_000);
        def.seatsTotal = 20;
        tour.schedules = new ArrayList<>(List.of(def));
        return tour;
    }
}

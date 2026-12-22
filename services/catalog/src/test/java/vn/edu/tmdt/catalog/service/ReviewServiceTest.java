package vn.edu.tmdt.catalog.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;
import vn.edu.tmdt.catalog.common.AppException;
import vn.edu.tmdt.catalog.domain.Event;
import vn.edu.tmdt.catalog.domain.Review;
import vn.edu.tmdt.catalog.domain.ScheduleDef;
import vn.edu.tmdt.catalog.domain.TicketTypeDef;
import vn.edu.tmdt.catalog.domain.Tour;
import vn.edu.tmdt.catalog.repository.EventRepository;
import vn.edu.tmdt.catalog.repository.ReviewRepository;
import vn.edu.tmdt.catalog.repository.TourRepository;

class ReviewServiceTest {

    // 10:00 on 20/12/2026 in Vietnam.
    private static final Instant NOW = Instant.parse("2026-12-20T03:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    private final ReviewRepository repo = mock(ReviewRepository.class);
    private final SequenceService seq = mock(SequenceService.class);
    private final EventRepository events = mock(EventRepository.class);
    private final TourRepository tours = mock(TourRepository.class);
    private final OrderClient orders = mock(OrderClient.class);
    private final ReviewService service = new ReviewService(repo, seq, events, tours, orders,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void customerWhoAttendedCanReviewAndTheAverageIsShown() {
        when(events.findById(5L)).thenReturn(Optional.of(event(NOW.minusSeconds(86400))));
        when(orders.hasPurchased(2L, "EVENT", List.of(11L))).thenReturn(true);
        when(seq.next("review")).thenReturn(1L);
        when(repo.findByTargetTypeAndTargetIdAndUserId("EVENT", 5L, 2L)).thenReturn(Optional.empty());
        when(repo.save(any(Review.class))).thenAnswer(inv -> inv.getArgument(0));

        ReviewService.ReviewView saved = service.submit(2L, "CUSTOMER", "Nguyễn Văn An", "khach@demo.vn",
                new ReviewService.ReviewInput("EVENT", 5L, 5, " Rất hay "));
        assertEquals("Nguyễn Văn An", saved.userName());
        assertEquals("Rất hay", saved.comment());

        Review r1 = new Review();
        r1.rating = 5;
        Review r2 = new Review();
        r2.rating = 4;
        when(repo.findByTargetTypeAndTargetIdOrderByCreatedAtDesc("EVENT", 5L)).thenReturn(List.of(r1, r2));

        ReviewService.ReviewSummary summary = service.list("EVENT", 5L);
        assertEquals(4.5, summary.averageRating());
        assertEquals(2, summary.totalReviews());
    }

    @Test
    void ticketHolderMustWaitUntilTheEventHappens() {
        when(events.findById(5L)).thenReturn(Optional.of(event(NOW.plusSeconds(7 * 86400))));
        when(orders.hasPurchased(2L, "EVENT", List.of(11L))).thenReturn(true);

        AppException error = assertRejected(HttpStatus.FORBIDDEN, "EVENT", 5L);
        assertTrue(error.getMessage().contains("sau khi sự kiện diễn ra"), error.getMessage());

        ReviewService.Eligibility check = service.eligibility(2L, "CUSTOMER", "EVENT", 5L);
        assertFalse(check.canReview());
        assertTrue(check.reason().contains("27/12/2026"), check.reason());
    }

    @Test
    void onlyDepartedTourSchedulesCount() {
        Tour tour = new Tour();
        tour.schedules.add(schedule(21L, TODAY.minusDays(10)));
        tour.schedules.add(schedule(22L, TODAY.plusDays(5)));
        when(tours.findById(8L)).thenReturn(Optional.of(tour));
        // Booked the future departure only.
        when(orders.hasPurchased(2L, "TOUR", List.of(21L))).thenReturn(false);
        when(orders.hasPurchased(2L, "TOUR", List.of(21L, 22L))).thenReturn(true);

        AppException error = assertRejected(HttpStatus.FORBIDDEN, "TOUR", 8L);
        assertTrue(error.getMessage().contains("25/12/2026"), error.getMessage());

        // Booked the departure that already left.
        when(orders.hasPurchased(2L, "TOUR", List.of(21L))).thenReturn(true);
        assertTrue(service.eligibility(2L, "CUSTOMER", "TOUR", 8L).canReview());
    }

    @Test
    void rejectsUserWithoutPurchase() {
        Tour tour = new Tour();
        tour.schedules.add(schedule(21L, TODAY.minusDays(3)));
        when(tours.findById(8L)).thenReturn(Optional.of(tour));
        when(orders.hasPurchased(any(), any(), any())).thenReturn(false);

        AppException error = assertRejected(HttpStatus.FORBIDDEN, "TOUR", 8L);
        assertTrue(error.getMessage().contains("đi tour"), error.getMessage());
    }

    @Test
    void staffAccountsCannotReview() {
        AppException error = assertThrows(AppException.class, () -> service.submit(2L, "ORGANIZER", null,
                "org@demo.vn", new ReviewService.ReviewInput("EVENT", 5L, 5, "")));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
        assertFalse(service.eligibility(2L, "ADMIN", "EVENT", 5L).canReview());
        verifyNoInteractions(orders);
    }

    @Test
    void rejectsUnknownTarget() {
        when(events.findById(404L)).thenReturn(Optional.empty());

        assertRejected(HttpStatus.NOT_FOUND, "EVENT", 404L);
        verifyNoInteractions(orders);
    }

    @Test
    void rejectsReviewWhenOrderServiceIsUnreachable() {
        when(events.findById(5L)).thenReturn(Optional.of(event(NOW.minusSeconds(3600))));
        // Port 1 is never listening, so the real client fails to connect.
        ReviewService offline = new ReviewService(repo, seq, events, tours,
                new OrderClient(RestClient.builder(), "http://127.0.0.1:1"), Clock.fixed(NOW, ZoneOffset.UTC));

        AppException error = assertThrows(AppException.class, () -> offline.submit(2L, "CUSTOMER", null,
                "khach@demo.vn", new ReviewService.ReviewInput("EVENT", 5L, 5, "Rat hay")));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(repo, never()).save(any(Review.class));
    }

    private AppException assertRejected(HttpStatus status, String type, Long targetId) {
        AppException error = assertThrows(AppException.class, () -> service.submit(2L, "CUSTOMER", null,
                "khach@demo.vn", new ReviewService.ReviewInput(type, targetId, 5, "Rat hay")));

        assertEquals(status, error.getStatus());
        verify(repo, never()).save(any(Review.class));
        return error;
    }

    private static Event event(Instant startAt) {
        TicketTypeDef ticket = new TicketTypeDef();
        ticket.id = 11L;
        Event event = new Event();
        event.startAt = startAt;
        event.ticketTypes.add(ticket);
        return event;
    }

    private static ScheduleDef schedule(Long id, LocalDate departure) {
        ScheduleDef schedule = new ScheduleDef();
        schedule.id = id;
        schedule.departureDate = departure;
        return schedule;
    }
}

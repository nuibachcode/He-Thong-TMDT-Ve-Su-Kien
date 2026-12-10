package vn.edu.tmdt.catalog.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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

    private final ReviewRepository repo = mock(ReviewRepository.class);
    private final SequenceService seq = mock(SequenceService.class);
    private final EventRepository events = mock(EventRepository.class);
    private final TourRepository tours = mock(TourRepository.class);
    private final OrderClient orders = mock(OrderClient.class);
    private final ReviewService service = new ReviewService(repo, seq, events, tours, orders);

    @Test
    void submitAndSummarizeReviews() {
        when(events.findById(5L)).thenReturn(Optional.of(event()));
        when(orders.hasPurchased(2L, "EVENT", List.of(11L))).thenReturn(true);
        when(seq.next("review")).thenReturn(1L);
        when(repo.findByTargetTypeAndTargetIdAndUserId("EVENT", 5L, 2L)).thenReturn(Optional.empty());
        when(repo.save(any(Review.class))).thenAnswer(inv -> inv.getArgument(0));

        ReviewService.ReviewView saved = service.submit(2L, "khach@demo.vn",
                new ReviewService.ReviewInput("EVENT", 5L, 5, "Rat hay"));
        assertEquals("khach", saved.userName());
        assertEquals(5, saved.rating());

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
    void rejectsUserWithoutPurchase() {
        ScheduleDef schedule = new ScheduleDef();
        schedule.id = 21L;
        Tour tour = new Tour();
        tour.schedules.add(schedule);
        when(tours.findById(8L)).thenReturn(Optional.of(tour));
        when(orders.hasPurchased(2L, "TOUR", List.of(21L))).thenReturn(false);

        assertRejected(HttpStatus.FORBIDDEN, "TOUR", 8L);
    }

    @Test
    void rejectsUnknownTarget() {
        when(events.findById(404L)).thenReturn(Optional.empty());

        assertRejected(HttpStatus.NOT_FOUND, "EVENT", 404L);
        verifyNoInteractions(orders);
    }

    @Test
    void rejectsReviewWhenOrderServiceIsUnreachable() {
        when(events.findById(5L)).thenReturn(Optional.of(event()));
        // Port 1 is never listening, so the real client fails to connect.
        ReviewService offline = new ReviewService(repo, seq, events, tours,
                new OrderClient(RestClient.builder(), "http://127.0.0.1:1"));

        AppException error = assertThrows(AppException.class, () -> offline.submit(2L, "khach@demo.vn",
                new ReviewService.ReviewInput("EVENT", 5L, 5, "Rat hay")));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(repo, never()).save(any(Review.class));
    }

    private void assertRejected(HttpStatus status, String type, Long targetId) {
        AppException error = assertThrows(AppException.class, () -> service.submit(2L, "khach@demo.vn",
                new ReviewService.ReviewInput(type, targetId, 5, "Rat hay")));

        assertEquals(status, error.getStatus());
        verify(repo, never()).save(any(Review.class));
    }

    private static Event event() {
        TicketTypeDef ticket = new TicketTypeDef();
        ticket.id = 11L;
        Event event = new Event();
        event.ticketTypes.add(ticket);
        return event;
    }
}

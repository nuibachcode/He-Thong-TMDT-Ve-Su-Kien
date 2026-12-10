package vn.edu.tmdt.catalog.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import vn.edu.tmdt.catalog.domain.Review;
import vn.edu.tmdt.catalog.repository.ReviewRepository;

class ReviewServiceTest {

    @Test
    void submitAndSummarizeReviews() {
        ReviewRepository repo = mock(ReviewRepository.class);
        SequenceService seq = mock(SequenceService.class);
        ReviewService service = new ReviewService(repo, seq);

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
}

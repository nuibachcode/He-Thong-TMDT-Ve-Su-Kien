package vn.edu.tmdt.catalog.service;

import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import vn.edu.tmdt.catalog.common.AppException;
import vn.edu.tmdt.catalog.domain.Review;
import vn.edu.tmdt.catalog.repository.ReviewRepository;

@Service
public class ReviewService {

    public record ReviewInput(String targetType, Long targetId, int rating, String comment) {
    }

    public record ReviewView(Long id, String userName, int rating, String comment, Instant createdAt) {
    }

    public record ReviewSummary(double averageRating, int totalReviews, List<ReviewView> items) {
    }

    private final ReviewRepository reviews;
    private final SequenceService sequence;

    public ReviewService(ReviewRepository reviews, SequenceService sequence) {
        this.reviews = reviews;
        this.sequence = sequence;
    }

    public ReviewSummary list(String targetType, Long targetId) {
        String normalized = normalizeType(targetType);
        List<Review> rows = reviews.findByTargetTypeAndTargetIdOrderByCreatedAtDesc(normalized, targetId);
        double avg = rows.isEmpty() ? 0.0
                : Math.round(rows.stream().mapToInt(r -> r.rating).average().orElse(0.0) * 10.0) / 10.0;
        List<ReviewView> views = rows.stream()
                .map(r -> new ReviewView(r.id, r.userName, r.rating, r.comment, r.createdAt))
                .toList();
        return new ReviewSummary(avg, rows.size(), views);
    }

    public ReviewView submit(Long userId, String email, ReviewInput input) {
        if (userId == null) {
            throw AppException.unauthorized("Ban can dang nhap de danh gia");
        }
        String normalized = normalizeType(input.targetType());
        if (input.targetId() == null) {
            throw AppException.badRequest("Thieu doi tuong danh gia");
        }
        if (input.rating() < 1 || input.rating() > 5) {
            throw AppException.badRequest("So sao phai tu 1 den 5");
        }
        Review review = reviews.findByTargetTypeAndTargetIdAndUserId(normalized, input.targetId(), userId)
                .orElseGet(() -> {
                    Review r = new Review();
                    r.id = sequence.next("review");
                    r.targetType = normalized;
                    r.targetId = input.targetId();
                    r.userId = userId;
                    return r;
                });
        review.userName = email != null && email.contains("@") ? email.substring(0, email.indexOf('@')) : "Khach hang";
        review.rating = input.rating();
        review.comment = input.comment() == null ? "" : input.comment().trim();
        review.createdAt = Instant.now();
        reviews.save(review);
        return new ReviewView(review.id, review.userName, review.rating, review.comment, review.createdAt);
    }

    private static String normalizeType(String type) {
        String normalized = type == null ? "" : type.trim().toUpperCase();
        if (!"EVENT".equals(normalized) && !"TOUR".equals(normalized)) {
            throw AppException.badRequest("Loai danh gia khong hop le");
        }
        return normalized;
    }
}

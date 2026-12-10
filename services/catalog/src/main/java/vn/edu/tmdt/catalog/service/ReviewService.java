package vn.edu.tmdt.catalog.service;

import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import vn.edu.tmdt.catalog.common.AppException;
import vn.edu.tmdt.catalog.domain.Review;
import vn.edu.tmdt.catalog.repository.EventRepository;
import vn.edu.tmdt.catalog.repository.ReviewRepository;
import vn.edu.tmdt.catalog.repository.TourRepository;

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
    private final EventRepository events;
    private final TourRepository tours;
    private final OrderClient orders;

    public ReviewService(ReviewRepository reviews, SequenceService sequence, EventRepository events,
                         TourRepository tours, OrderClient orders) {
        this.reviews = reviews;
        this.sequence = sequence;
        this.events = events;
        this.tours = tours;
        this.orders = orders;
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
            throw AppException.unauthorized("Bạn cần đăng nhập để đánh giá");
        }
        String normalized = normalizeType(input.targetType());
        if (input.targetId() == null) {
            throw AppException.badRequest("Thiếu đối tượng đánh giá");
        }
        if (input.rating() < 1 || input.rating() > 5) {
            throw AppException.badRequest("Số sao phải từ 1 đến 5");
        }
        List<Long> refIds = bookableIds(normalized, input.targetId());
        if (refIds.isEmpty() || !orders.hasPurchased(userId, normalized, refIds)) {
            throw AppException.forbidden("Bạn cần mua vé/tour này trước khi đánh giá");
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
        review.userName = email != null && email.contains("@") ? email.substring(0, email.indexOf('@')) : "Khách hàng";
        review.rating = input.rating();
        review.comment = input.comment() == null ? "" : input.comment().trim();
        review.createdAt = Instant.now();
        reviews.save(review);
        return new ReviewView(review.id, review.userName, review.rating, review.comment, review.createdAt);
    }

    // Orders reference ticket types or tour schedules, not the event/tour itself.
    private List<Long> bookableIds(String targetType, Long targetId) {
        if ("EVENT".equals(targetType)) {
            return events.findById(targetId)
                    .orElseThrow(() -> AppException.notFound("Không tìm thấy sự kiện"))
                    .ticketTypes.stream().map(ticket -> ticket.id).toList();
        }
        return tours.findById(targetId)
                .orElseThrow(() -> AppException.notFound("Không tìm thấy tour"))
                .schedules.stream().map(schedule -> schedule.id).toList();
    }

    private static String normalizeType(String type) {
        String normalized = type == null ? "" : type.trim().toUpperCase();
        if (!"EVENT".equals(normalized) && !"TOUR".equals(normalized)) {
            throw AppException.badRequest("Loại đánh giá không hợp lệ");
        }
        return normalized;
    }
}

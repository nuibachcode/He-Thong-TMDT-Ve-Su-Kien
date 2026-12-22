package vn.edu.tmdt.catalog.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import vn.edu.tmdt.catalog.common.AppException;
import vn.edu.tmdt.catalog.domain.Event;
import vn.edu.tmdt.catalog.domain.Review;
import vn.edu.tmdt.catalog.domain.Tour;
import vn.edu.tmdt.catalog.repository.EventRepository;
import vn.edu.tmdt.catalog.repository.ReviewRepository;
import vn.edu.tmdt.catalog.repository.TourRepository;

/**
 * Reviews can only come from customers who paid for the event/tour AND have already
 * experienced it: the event has started, or the tour departure day has come. Someone who
 * only holds a ticket for next month has nothing to review yet, so ratings stay honest.
 */
@Service
public class ReviewService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final int MAX_COMMENT = 1000;

    public record ReviewInput(String targetType, Long targetId, int rating, String comment) {
    }

    public record ReviewView(Long id, String userName, int rating, String comment, Instant createdAt) {
    }

    public record ReviewSummary(double averageRating, int totalReviews, List<ReviewView> items) {
    }

    /** What the review box should show this user: the form, or the reason it is closed. */
    public record Eligibility(boolean canReview, String reason, ReviewView mine) {
    }

    private final ReviewRepository reviews;
    private final SequenceService sequence;
    private final EventRepository events;
    private final TourRepository tours;
    private final OrderClient orders;
    private final Clock clock;

    @Autowired
    public ReviewService(ReviewRepository reviews, SequenceService sequence, EventRepository events,
                         TourRepository tours, OrderClient orders) {
        this(reviews, sequence, events, tours, orders, Clock.systemUTC());
    }

    ReviewService(ReviewRepository reviews, SequenceService sequence, EventRepository events,
                  TourRepository tours, OrderClient orders, Clock clock) {
        this.reviews = reviews;
        this.sequence = sequence;
        this.events = events;
        this.tours = tours;
        this.orders = orders;
        this.clock = clock;
    }

    public ReviewSummary list(String targetType, Long targetId) {
        String normalized = normalizeType(targetType);
        List<Review> rows = reviews.findByTargetTypeAndTargetIdOrderByCreatedAtDesc(normalized, targetId);
        double avg = rows.isEmpty() ? 0.0
                : Math.round(rows.stream().mapToInt(r -> r.rating).average().orElse(0.0) * 10.0) / 10.0;
        return new ReviewSummary(avg, rows.size(), rows.stream().map(ReviewService::view).toList());
    }

    public Eligibility eligibility(Long userId, String role, String targetType, Long targetId) {
        if (userId == null) {
            return new Eligibility(false, "Đăng nhập bằng tài khoản đã mua để viết đánh giá.", null);
        }
        if (role != null && !"CUSTOMER".equals(role)) {
            return new Eligibility(false, "Chỉ khách hàng đã mua và trải nghiệm mới viết được đánh giá.", null);
        }
        String normalized = normalizeType(targetType);
        Target target = target(normalized, targetId);
        String blocked = blockedReason(userId, normalized, target);
        ReviewView mine = reviews.findByTargetTypeAndTargetIdAndUserId(normalized, targetId, userId)
                .map(ReviewService::view).orElse(null);
        return new Eligibility(blocked == null, blocked, mine);
    }

    public ReviewView submit(Long userId, String role, String displayName, String email, ReviewInput input) {
        if (userId == null) {
            throw AppException.unauthorized("Bạn cần đăng nhập để đánh giá");
        }
        if (role != null && !"CUSTOMER".equals(role)) {
            throw AppException.forbidden("Chỉ khách hàng đã mua và trải nghiệm mới viết được đánh giá");
        }
        String normalized = normalizeType(input.targetType());
        if (input.targetId() == null) {
            throw AppException.badRequest("Thiếu đối tượng đánh giá");
        }
        if (input.rating() < 1 || input.rating() > 5) {
            throw AppException.badRequest("Số sao phải từ 1 đến 5");
        }
        String comment = input.comment() == null ? "" : input.comment().trim();
        if (comment.length() > MAX_COMMENT) {
            throw AppException.badRequest("Nội dung đánh giá tối đa " + MAX_COMMENT + " ký tự");
        }
        Target target = target(normalized, input.targetId());
        String blocked = blockedReason(userId, normalized, target);
        if (blocked != null) {
            throw AppException.forbidden(blocked);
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
        review.userName = displayName(displayName, email);
        review.rating = input.rating();
        review.comment = comment;
        review.createdAt = Instant.now(clock);
        reviews.save(review);
        return view(review);
    }

    /** Null when the user may review; otherwise the message explaining what is missing. */
    private String blockedReason(Long userId, String type, Target target) {
        if (target.allRefs().isEmpty()) {
            return "Nội dung này chưa có vé để mua nên chưa thể đánh giá.";
        }
        if (!target.experiencedRefs().isEmpty() && orders.hasPurchased(userId, type, target.experiencedRefs())) {
            return null;
        }
        if (orders.hasPurchased(userId, type, target.allRefs())) {
            return "EVENT".equals(type)
                    ? "Bạn đã có vé. Bạn có thể đánh giá sau khi sự kiện diễn ra"
                            + (target.nextDate() == null ? "." : " (" + DAY.format(target.nextDate()) + ").")
                    : "Bạn đã đặt tour. Bạn có thể đánh giá từ ngày khởi hành"
                            + (target.nextDate() == null ? "." : " (" + DAY.format(target.nextDate()) + ").");
        }
        return "EVENT".equals(type)
                ? "Chỉ khách đã mua vé và tham dự sự kiện mới viết được đánh giá."
                : "Chỉ khách đã đặt và đi tour này mới viết được đánh giá.";
    }

    /**
     * Orders reference ticket types or tour schedules, not the event/tour itself. A ticket type
     * counts as experienced once the event starts; a schedule once its departure day begins.
     */
    private Target target(String type, Long targetId) {
        if (targetId == null) {
            throw AppException.badRequest("Thiếu đối tượng đánh giá");
        }
        Instant now = Instant.now(clock);
        if ("EVENT".equals(type)) {
            Event event = events.findById(targetId)
                    .orElseThrow(() -> AppException.notFound("Không tìm thấy sự kiện"));
            List<Long> all = event.ticketTypes.stream().map(ticket -> ticket.id).toList();
            boolean happened = event.startAt != null && !now.isBefore(event.startAt);
            LocalDate date = event.startAt == null ? null : event.startAt.atZone(ZONE).toLocalDate();
            return new Target(all, happened ? all : List.of(), happened ? null : date);
        }
        Tour tour = tours.findById(targetId)
                .orElseThrow(() -> AppException.notFound("Không tìm thấy tour"));
        LocalDate today = now.atZone(ZONE).toLocalDate();
        List<Long> all = tour.schedules.stream().map(schedule -> schedule.id).toList();
        List<Long> departed = tour.schedules.stream()
                .filter(schedule -> schedule.departureDate != null && !schedule.departureDate.isAfter(today))
                .map(schedule -> schedule.id).toList();
        LocalDate next = tour.schedules.stream()
                .map(schedule -> schedule.departureDate)
                .filter(Objects::nonNull)
                .filter(date -> date.isAfter(today))
                .min(Comparator.naturalOrder()).orElse(null);
        return new Target(all, departed, next);
    }

    private record Target(List<Long> allRefs, List<Long> experiencedRefs, LocalDate nextDate) {
    }

    private static String displayName(String name, String email) {
        if (name != null && !name.isBlank()) {
            return name.trim();
        }
        return email != null && email.contains("@") ? email.substring(0, email.indexOf('@')) : "Khách hàng";
    }

    private static ReviewView view(Review review) {
        return new ReviewView(review.id, review.userName, review.rating, review.comment, review.createdAt);
    }

    private static String normalizeType(String type) {
        String normalized = type == null ? "" : type.trim().toUpperCase();
        if (!"EVENT".equals(normalized) && !"TOUR".equals(normalized)) {
            throw AppException.badRequest("Loại đánh giá không hợp lệ");
        }
        return normalized;
    }
}

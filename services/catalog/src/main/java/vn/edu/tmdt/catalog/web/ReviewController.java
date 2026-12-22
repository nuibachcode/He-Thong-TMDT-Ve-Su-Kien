package vn.edu.tmdt.catalog.web;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.tmdt.catalog.common.ApiResponse;
import vn.edu.tmdt.catalog.service.ReviewService;

@RestController
public class ReviewController {

    private final ReviewService reviews;

    public ReviewController(ReviewService reviews) {
        this.reviews = reviews;
    }

    @GetMapping("/api/public/reviews")
    public ApiResponse<ReviewService.ReviewSummary> list(@RequestParam String targetType,
                                                         @RequestParam Long targetId) {
        return ApiResponse.ok(reviews.list(targetType, targetId));
    }

    /** Tells the page whether to show the review form or why it is closed for this user. */
    @GetMapping("/api/reviews/eligibility")
    public ApiResponse<ReviewService.Eligibility> eligibility(
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestParam String targetType,
            @RequestParam Long targetId) {
        return ApiResponse.ok(reviews.eligibility(userId, role, targetType, targetId));
    }

    @PostMapping("/api/reviews")
    public ApiResponse<ReviewService.ReviewView> submit(
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestHeader(value = "X-User-Name", required = false) String name,
            @RequestHeader(value = "X-User-Email", required = false) String email,
            @RequestBody ReviewService.ReviewInput input) {
        String displayName = name == null ? null : URLDecoder.decode(name, StandardCharsets.UTF_8);
        return ApiResponse.ok("Đã gửi đánh giá", reviews.submit(userId, role, displayName, email, input));
    }
}

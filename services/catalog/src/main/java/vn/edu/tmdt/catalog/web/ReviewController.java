package vn.edu.tmdt.catalog.web;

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

    @PostMapping("/api/reviews")
    public ApiResponse<ReviewService.ReviewView> submit(
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @RequestHeader(value = "X-User-Email", required = false) String email,
            @RequestBody ReviewService.ReviewInput input) {
        return ApiResponse.ok("Da gui danh gia", reviews.submit(userId, email, input));
    }
}

package vn.edu.tmdt.ai.web;

import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import vn.edu.tmdt.ai.common.ApiException;
import vn.edu.tmdt.ai.common.ApiResponse;
import vn.edu.tmdt.ai.rag.DescriptionService;

@RestController
@RequestMapping("/api/organizer/ai")
public class OrganizerAiController {

    private final DescriptionService descriptions;

    public OrganizerAiController(DescriptionService descriptions) {
        this.descriptions = descriptions;
    }

    public record DescribeRequest(String destination, Integer days, String interests) {
    }

    @PostMapping("/describe")
    public Mono<ApiResponse<Map<String, String>>> describe(
            @RequestBody DescribeRequest request,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {
        if (!"ORGANIZER".equals(role) && !"ADMIN".equals(role)) {
            return Mono.error(ApiException.forbidden("Chỉ nhà tổ chức hoặc quản trị viên được dùng chức năng này"));
        }
        return descriptions.describe("u" + userId, request.destination(), request.days(), request.interests())
                .map(description -> ApiResponse.ok(Map.of("description", description)));
    }
}

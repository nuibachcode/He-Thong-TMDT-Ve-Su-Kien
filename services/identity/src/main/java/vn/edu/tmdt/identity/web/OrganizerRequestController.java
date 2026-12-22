package vn.edu.tmdt.identity.web;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.tmdt.identity.common.ApiResponse;
import vn.edu.tmdt.identity.service.AccountAdminService;

/** A signed-in customer applies to sell on TicketGo and follows the decision. */
@RestController
@RequestMapping("/api/auth/organizer-request")
public class OrganizerRequestController {

    private final AccountAdminService accounts;

    public OrganizerRequestController(AccountAdminService accounts) {
        this.accounts = accounts;
    }

    @PostMapping
    public ApiResponse<AccountAdminService.RequestView> apply(
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @Valid @RequestBody AccountAdminService.ApplyRequest request) {
        return ApiResponse.ok("Đã gửi yêu cầu, quản trị viên sẽ xét duyệt sớm", accounts.apply(userId, request));
    }

    @GetMapping
    public ApiResponse<AccountAdminService.RequestView> mine(
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        return ApiResponse.ok(accounts.myLatest(userId));
    }
}

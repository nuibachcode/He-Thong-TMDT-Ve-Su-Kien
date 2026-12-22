package vn.edu.tmdt.identity.web;

import jakarta.validation.Valid;
import java.util.Comparator;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.tmdt.identity.common.ApiResponse;
import vn.edu.tmdt.identity.domain.UserRepository;
import vn.edu.tmdt.identity.service.AccountAdminService;
import vn.edu.tmdt.identity.service.AuthService;

@RestController
@RequestMapping("/api/admin")
public class AdminUserController {

    private final UserRepository users;
    private final AuthService auth;
    private final AccountAdminService accounts;

    public AdminUserController(UserRepository users, AuthService auth, AccountAdminService accounts) {
        this.users = users;
        this.auth = auth;
        this.accounts = accounts;
    }

    @GetMapping("/users")
    public ApiResponse<List<AuthService.UserView>> list(@RequestParam(required = false) String q,
                                                        @RequestParam(required = false) String role) {
        String needle = q == null ? "" : q.trim().toLowerCase();
        String wantedRole = role == null ? "" : role.trim().toUpperCase();
        return ApiResponse.ok(users.findAll().stream()
                .filter(user -> needle.isBlank()
                        || user.email.toLowerCase().contains(needle)
                        || user.fullName.toLowerCase().contains(needle))
                .filter(user -> wantedRole.isBlank() || user.role.name().equals(wantedRole))
                .sorted(Comparator.comparing((vn.edu.tmdt.identity.domain.User u) -> u.id))
                .map(auth::view)
                .toList());
    }

    public record StatusRequest(boolean enabled) {
    }

    @PatchMapping("/users/{id}/status")
    public ApiResponse<String> setStatus(@RequestHeader(value = "X-User-Id", required = false) Long adminId,
                                         @PathVariable Long id, @RequestBody StatusRequest request) {
        accounts.setEnabled(adminId, id, request.enabled());
        return ApiResponse.ok(request.enabled() ? "Đã mở khoá tài khoản" : "Đã khoá tài khoản", "OK");
    }

    @PatchMapping("/users/{id}/role")
    public ApiResponse<AuthService.UserView> setRole(@RequestHeader(value = "X-User-Id", required = false) Long adminId,
                                                     @PathVariable Long id,
                                                     @RequestBody AccountAdminService.RoleRequest request) {
        return ApiResponse.ok("Đã cập nhật vai trò", accounts.changeRole(adminId, id, request.role()));
    }

    @GetMapping("/organizer-requests")
    public ApiResponse<List<AccountAdminService.RequestView>> requests(@RequestParam(required = false) String status) {
        return ApiResponse.ok(accounts.list(status));
    }

    @PatchMapping("/organizer-requests/{id}")
    public ApiResponse<AccountAdminService.RequestView> review(@PathVariable Long id,
                                                               @Valid @RequestBody AccountAdminService.ReviewRequest request) {
        return ApiResponse.ok(request.approve() ? "Đã duyệt, tài khoản trở thành nhà tổ chức" : "Đã từ chối yêu cầu",
                accounts.review(id, request));
    }
}

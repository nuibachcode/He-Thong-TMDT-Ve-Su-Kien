package vn.edu.tmdt.identity.web;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.tmdt.identity.common.ApiResponse;
import vn.edu.tmdt.identity.service.AuthService;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/register")
    public ApiResponse<AuthService.AuthView> register(@Valid @RequestBody AuthService.RegisterRequest request) {
        return ApiResponse.ok("Đăng ký thành công", auth.register(request));
    }

    @PostMapping("/login")
    public ApiResponse<AuthService.AuthView> login(@Valid @RequestBody AuthService.LoginRequest request) {
        return ApiResponse.ok("Đăng nhập thành công", auth.login(request));
    }

    @GetMapping("/me")
    public ApiResponse<AuthService.UserView> me(
            @RequestHeader(value = "X-User-Email", required = false) String email) {
        return ApiResponse.ok(auth.me(email));
    }

    @PutMapping("/me")
    public ApiResponse<AuthService.UserView> updateProfile(
            @RequestHeader(value = "X-User-Email", required = false) String email,
            @Valid @RequestBody AuthService.UpdateProfileRequest request) {
        return ApiResponse.ok("Đã cập nhật hồ sơ", auth.updateProfile(email, request));
    }

    @PostMapping("/change-password")
    public ApiResponse<String> changePassword(
            @RequestHeader(value = "X-User-Email", required = false) String email,
            @Valid @RequestBody AuthService.ChangePasswordRequest request) {
        auth.changePassword(email, request);
        return ApiResponse.ok("Đã đổi mật khẩu", "ok");
    }

    @PostMapping("/become-organizer")
    public ApiResponse<AuthService.AuthView> becomeOrganizer(
            @RequestHeader(value = "X-User-Email", required = false) String email) {
        return ApiResponse.ok("Đã kích hoạt quyền nhà tổ chức", auth.becomeOrganizer(email));
    }
}

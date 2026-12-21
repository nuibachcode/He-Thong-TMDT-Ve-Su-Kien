package vn.edu.tmdt.identity.service;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.tmdt.identity.common.AppException;
import vn.edu.tmdt.identity.domain.Role;
import vn.edu.tmdt.identity.domain.User;
import vn.edu.tmdt.identity.domain.UserRepository;

@Service
public class AuthService {

    private static final String EMAIL_INVALID = "Email không hợp lệ";
    private static final String EMAIL_REQUIRED = "Vui lòng nhập email";
    private static final String NAME_REQUIRED = "Vui lòng nhập họ tên";
    private static final String PASSWORD_LENGTH = "Mật khẩu phải có từ 8 đến 72 ký tự";
    private static final String EMAIL_LENGTH = "Email tối đa 160 ký tự";
    private static final String NAME_LENGTH = "Họ tên tối đa 120 ký tự";
    private static final String PHONE_LENGTH = "Số điện thoại tối đa 20 ký tự";

    public record RegisterRequest(@Email(message = EMAIL_INVALID) @NotBlank(message = EMAIL_REQUIRED)
                                  @Size(max = 160, message = EMAIL_LENGTH) String email,
                                  @NotBlank(message = "Vui lòng nhập mật khẩu")
                                  @Size(min = 8, max = 72, message = PASSWORD_LENGTH) String password,
                                  @NotBlank(message = NAME_REQUIRED) @Size(max = 120, message = NAME_LENGTH) String fullName,
                                  @Size(max = 20, message = PHONE_LENGTH) String phone) {
    }

    public record LoginRequest(@Email(message = EMAIL_INVALID) @NotBlank(message = EMAIL_REQUIRED) String email,
                               @NotBlank(message = "Vui lòng nhập mật khẩu") String password) {
    }

    public record UserView(Long id, String email, String fullName, String phone, String role,
                           boolean enabled, String createdAt) {
    }

    public record AuthView(String accessToken, String tokenType, long expiresIn, UserView user) {
    }

    public record UpdateProfileRequest(@NotBlank(message = NAME_REQUIRED) @Size(max = 120, message = NAME_LENGTH) String fullName,
                                       @Size(max = 20, message = PHONE_LENGTH) String phone) {
    }

    public record ChangePasswordRequest(@NotBlank(message = "Vui lòng nhập mật khẩu hiện tại") String currentPassword,
                                        @NotBlank(message = "Vui lòng nhập mật khẩu mới")
                                        @Size(min = 8, max = 72, message = PASSWORD_LENGTH) String newPassword) {
    }

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtService jwt;

    public AuthService(UserRepository users, PasswordEncoder encoder, JwtService jwt) {
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
    }

    @Transactional
    public AuthView register(RegisterRequest request) {
        String email = request.email().trim().toLowerCase();
        if (users.existsByEmailIgnoreCase(email)) {
            throw AppException.conflict("Email đã được đăng ký");
        }
        User user = new User();
        user.email = email;
        user.password = encoder.encode(request.password());
        user.fullName = request.fullName().trim();
        user.phone = request.phone();
        user.role = Role.CUSTOMER;
        user.enabled = true;
        users.save(user);
        return auth(user);
    }

    @Transactional(readOnly = true)
    public AuthView login(LoginRequest request) {
        User user = users.findByEmailIgnoreCase(request.email().trim())
                .orElseThrow(() -> AppException.unauthorized("Email hoặc mật khẩu không đúng"));
        if (!user.enabled) {
            throw AppException.forbidden("Tài khoản đã bị khoá");
        }
        if (!encoder.matches(request.password(), user.password)) {
            throw AppException.unauthorized("Email hoặc mật khẩu không đúng");
        }
        return auth(user);
    }

    @Transactional(readOnly = true)
    public UserView me(String email) {
        return view(requireByEmail(email));
    }

    @Transactional
    public UserView updateProfile(String email, UpdateProfileRequest request) {
        User user = requireByEmail(email);
        user.fullName = request.fullName().trim();
        user.phone = request.phone() == null || request.phone().isBlank() ? null : request.phone().trim();
        users.save(user);
        return view(user);
    }

    @Transactional
    public void changePassword(String email, ChangePasswordRequest request) {
        User user = requireByEmail(email);
        if (!encoder.matches(request.currentPassword(), user.password)) {
            throw AppException.badRequest("Mật khẩu hiện tại không đúng");
        }
        user.password = encoder.encode(request.newPassword());
        users.save(user);
    }

    @Transactional
    public AuthView becomeOrganizer(String email) {
        User user = requireByEmail(email);
        if (user.role == Role.CUSTOMER) {
            user.role = Role.ORGANIZER;
            users.save(user);
        }
        return auth(user);
    }

    private User requireByEmail(String email) {
        if (email == null || email.isBlank()) {
            throw AppException.unauthorized("Bạn cần đăng nhập");
        }
        return users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> AppException.unauthorized("Không tìm thấy người dùng"));
    }

    private AuthView auth(User user) {
        return new AuthView(jwt.generate(user), "Bearer", jwt.getExpirationSeconds(), view(user));
    }

    public UserView view(User user) {
        return new UserView(user.id, user.email, user.fullName, user.phone, user.role.name(),
                user.enabled, user.createdAt == null ? null : user.createdAt.toString());
    }
}

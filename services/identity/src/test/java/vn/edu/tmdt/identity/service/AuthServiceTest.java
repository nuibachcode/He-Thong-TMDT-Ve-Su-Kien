package vn.edu.tmdt.identity.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import vn.edu.tmdt.identity.common.AppException;
import vn.edu.tmdt.identity.domain.Role;
import vn.edu.tmdt.identity.domain.User;
import vn.edu.tmdt.identity.domain.UserRepository;

class AuthServiceTest {

    @Test
    void invalidRegistrationIsExplainedInVietnamese() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            Set<String> messages = factory.getValidator()
                    .validate(new AuthService.RegisterRequest("x", "1", "", null)).stream()
                    .map(ConstraintViolation::getMessage)
                    .collect(Collectors.toSet());

            assertEquals(Set.of("Email không hợp lệ", "Mật khẩu phải có từ 8 đến 72 ký tự",
                    "Vui lòng nhập họ tên"), messages);
        }
    }

    @Test
    void becomeOrganizerUpgradesCustomerAndIssuesNewToken() {
        UserRepository repo = mock(UserRepository.class);
        JwtService jwt = new JwtService("dev-only-secret-key-change-me-please-32bytes-min", 3600);
        AuthService service = new AuthService(repo, new BCryptPasswordEncoder(), jwt);

        User user = new User();
        user.id = 10L;
        user.email = "user@demo.vn";
        user.fullName = "Demo User";
        user.role = Role.CUSTOMER;
        user.enabled = true;

        when(repo.findByEmailIgnoreCase("user@demo.vn")).thenReturn(Optional.of(user));
        when(repo.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AuthService.AuthView auth = service.becomeOrganizer("user@demo.vn");
        assertEquals("ORGANIZER", auth.user().role());
        assertEquals("Bearer", auth.tokenType());
    }

    @Test
    void changePasswordRejectsWrongCurrentPassword() {
        UserRepository repo = mock(UserRepository.class);
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        JwtService jwt = new JwtService("dev-only-secret-key-change-me-please-32bytes-min", 3600);
        AuthService service = new AuthService(repo, encoder, jwt);

        User user = new User();
        user.id = 10L;
        user.email = "user@demo.vn";
        user.password = encoder.encode("CorrectPass1!");
        user.role = Role.CUSTOMER;
        user.enabled = true;

        when(repo.findByEmailIgnoreCase("user@demo.vn")).thenReturn(Optional.of(user));

        assertThrows(AppException.class,
                () -> service.changePassword("user@demo.vn",
                        new AuthService.ChangePasswordRequest("WrongPass", "NewPass123!")));
    }
}

package vn.edu.tmdt.identity.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import vn.edu.tmdt.identity.common.AppException;
import vn.edu.tmdt.identity.domain.OrganizerRequest;
import vn.edu.tmdt.identity.domain.OrganizerRequestRepository;
import vn.edu.tmdt.identity.domain.Role;
import vn.edu.tmdt.identity.domain.User;
import vn.edu.tmdt.identity.domain.UserRepository;

class AccountAdminServiceTest {

    private UserRepository users;
    private OrganizerRequestRepository requests;
    private AccountAdminService service;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        requests = mock(OrganizerRequestRepository.class);
        JwtService jwt = new JwtService("dev-only-secret-key-change-me-please-32bytes-min", 3600);
        service = new AccountAdminService(users, requests, new AuthService(users, new BCryptPasswordEncoder(), jwt));
        when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(requests.save(any(OrganizerRequest.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private User user(long id, Role role) {
        User user = new User();
        user.id = id;
        user.email = "u" + id + "@demo.vn";
        user.fullName = "User " + id;
        user.role = role;
        when(users.findById(id)).thenReturn(Optional.of(user));
        return user;
    }

    private OrganizerRequest pending(long id, long userId) {
        OrganizerRequest request = new OrganizerRequest();
        request.id = id;
        request.userId = userId;
        request.organizationName = "Công ty A";
        request.phone = "0900000000";
        when(requests.findById(id)).thenReturn(Optional.of(request));
        return request;
    }

    @Test
    void applyingDoesNotChangeTheRoleUntilAnAdminApproves() {
        User customer = user(10, Role.CUSTOMER);

        AccountAdminService.RequestView view = service.apply(10L,
                new AccountAdminService.ApplyRequest(" Công ty A ", "0900000000", ""));

        assertEquals("PENDING", view.status());
        assertEquals("Công ty A", view.organizationName());
        assertEquals(Role.CUSTOMER, customer.role);
    }

    @Test
    void aSecondApplicationWhileOneIsPendingIsRefused() {
        user(10, Role.CUSTOMER);
        when(requests.existsByUserIdAndStatus(10L, "PENDING")).thenReturn(true);

        AppException ex = assertThrows(AppException.class, () -> service.apply(10L,
                new AccountAdminService.ApplyRequest("Công ty A", "0900000000", null)));
        assertEquals("Bạn đã gửi yêu cầu, vui lòng chờ quản trị viên xét duyệt", ex.getMessage());
    }

    @Test
    void organizersCannotApplyAgain() {
        user(11, Role.ORGANIZER);

        assertThrows(AppException.class, () -> service.apply(11L,
                new AccountAdminService.ApplyRequest("Công ty A", "0900000000", null)));
    }

    @Test
    void approvingMakesTheApplicantAnOrganizer() {
        User customer = user(10, Role.CUSTOMER);
        pending(1, 10);

        AccountAdminService.RequestView view = service.review(1L, new AccountAdminService.ReviewRequest(true, null));

        assertEquals("APPROVED", view.status());
        assertEquals(Role.ORGANIZER, customer.role);
    }

    @Test
    void rejectingNeedsAReasonAndKeepsTheRole() {
        User customer = user(10, Role.CUSTOMER);
        pending(1, 10);

        assertThrows(AppException.class, () -> service.review(1L, new AccountAdminService.ReviewRequest(false, " ")));

        AccountAdminService.RequestView view = service.review(1L,
                new AccountAdminService.ReviewRequest(false, "Thiếu giấy phép kinh doanh"));
        assertEquals("REJECTED", view.status());
        assertEquals("Thiếu giấy phép kinh doanh", view.reviewNote());
        assertEquals(Role.CUSTOMER, customer.role);
    }

    @Test
    void aDecidedRequestCannotBeDecidedAgain() {
        user(10, Role.CUSTOMER);
        pending(1, 10).status = "APPROVED";

        assertThrows(AppException.class, () -> service.review(1L, new AccountAdminService.ReviewRequest(false, "x")));
    }

    @Test
    void adminsCannotBeLockedOrDemotedAndNobodyBecomesAdminThroughTheApi() {
        User admin = user(1, Role.ADMIN);
        user(10, Role.CUSTOMER);

        assertThrows(AppException.class, () -> service.setEnabled(1L, 1L, false));
        assertThrows(AppException.class, () -> service.changeRole(2L, 1L, "CUSTOMER"));
        assertThrows(AppException.class, () -> service.changeRole(1L, 10L, "ADMIN"));
        assertThrows(AppException.class, () -> service.changeRole(1L, 10L, "BOSS"));
        assertEquals(Role.ADMIN, admin.role);
        verify(users, never()).save(admin);
    }

    @Test
    void adminCanTurnAnOrganizerBackIntoACustomerAndLockAccounts() {
        User organizer = user(11, Role.ORGANIZER);

        assertEquals("CUSTOMER", service.changeRole(1L, 11L, "customer").role());
        service.setEnabled(1L, 11L, false);
        assertEquals(false, organizer.enabled);
    }
}

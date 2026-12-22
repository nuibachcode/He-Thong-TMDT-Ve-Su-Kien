package vn.edu.tmdt.identity.service;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.tmdt.identity.common.AppException;
import vn.edu.tmdt.identity.domain.OrganizerRequest;
import vn.edu.tmdt.identity.domain.OrganizerRequestRepository;
import vn.edu.tmdt.identity.domain.Role;
import vn.edu.tmdt.identity.domain.User;
import vn.edu.tmdt.identity.domain.UserRepository;

/**
 * Who may sell and who may manage: customers apply to become organizers, admins decide,
 * and admins change roles or lock accounts. The gateway reads the role from here on every
 * request, so a decision takes effect immediately without signing in again.
 */
@Service
public class AccountAdminService {

    public record ApplyRequest(
            @NotBlank(message = "Vui lòng nhập tên đơn vị tổ chức")
            @Size(max = 160, message = "Tên đơn vị tối đa 160 ký tự") String organizationName,
            @NotBlank(message = "Vui lòng nhập số điện thoại liên hệ")
            @Size(max = 20, message = "Số điện thoại tối đa 20 ký tự") String phone,
            @Size(max = 1000, message = "Giới thiệu tối đa 1000 ký tự") String description) {
    }

    public record ReviewRequest(boolean approve,
                                @Size(max = 500, message = "Lý do tối đa 500 ký tự") String note) {
    }

    public record RoleRequest(String role) {
    }

    public record RequestView(Long id, Long userId, String userEmail, String userName, String organizationName,
                              String phone, String description, String status, String reviewNote,
                              Instant createdAt, Instant reviewedAt) {
    }

    private final UserRepository users;
    private final OrganizerRequestRepository requests;
    private final AuthService auth;

    public AccountAdminService(UserRepository users, OrganizerRequestRepository requests, AuthService auth) {
        this.users = users;
        this.requests = requests;
        this.auth = auth;
    }

    @Transactional
    public RequestView apply(Long userId, ApplyRequest input) {
        User user = requireUser(userId);
        if (user.role != Role.CUSTOMER) {
            throw AppException.conflict("Tài khoản của bạn đã là " + roleName(user.role));
        }
        if (requests.existsByUserIdAndStatus(userId, OrganizerRequest.Status.PENDING.name())) {
            throw AppException.conflict("Bạn đã gửi yêu cầu, vui lòng chờ quản trị viên xét duyệt");
        }
        OrganizerRequest request = new OrganizerRequest();
        request.userId = userId;
        request.organizationName = input.organizationName().trim();
        request.phone = input.phone().trim();
        request.description = blankToNull(input.description());
        requests.save(request);
        return view(request, user);
    }

    @Transactional(readOnly = true)
    public RequestView myLatest(Long userId) {
        User user = requireUser(userId);
        return requests.findFirstByUserIdOrderByCreatedAtDesc(userId).map(r -> view(r, user)).orElse(null);
    }

    @Transactional(readOnly = true)
    public List<RequestView> list(String status) {
        List<OrganizerRequest> rows = status == null || status.isBlank()
                ? requests.findAllByOrderByCreatedAtDesc()
                : requests.findByStatusOrderByCreatedAtAsc(status.trim().toUpperCase());
        Map<Long, User> owners = users.findAllById(rows.stream().map(r -> r.userId).distinct().toList())
                .stream().collect(Collectors.toMap(u -> u.id, Function.identity()));
        return rows.stream().map(r -> view(r, owners.get(r.userId))).toList();
    }

    @Transactional
    public RequestView review(Long id, ReviewRequest input) {
        OrganizerRequest request = requests.findById(id)
                .orElseThrow(() -> AppException.notFound("Không tìm thấy yêu cầu"));
        if (!OrganizerRequest.Status.PENDING.name().equals(request.status)) {
            throw AppException.conflict("Yêu cầu này đã được xử lý");
        }
        User user = requireUser(request.userId);
        if (input.approve()) {
            if (user.role == Role.CUSTOMER) {
                user.role = Role.ORGANIZER;
                users.save(user);
            }
            request.status = OrganizerRequest.Status.APPROVED.name();
            request.reviewNote = blankToNull(input.note());
        } else {
            String note = blankToNull(input.note());
            if (note == null) {
                throw AppException.badRequest("Vui lòng ghi lý do từ chối để người gửi biết cần bổ sung gì");
            }
            request.status = OrganizerRequest.Status.REJECTED.name();
            request.reviewNote = note;
        }
        request.reviewedAt = Instant.now();
        requests.save(request);
        return view(request, user);
    }

    @Transactional
    public AuthService.UserView changeRole(Long adminId, Long userId, String role) {
        Role target = parseRole(role);
        if (target == Role.ADMIN) {
            throw AppException.badRequest("Không thể cấp quyền quản trị qua giao diện");
        }
        User user = requireUser(userId);
        if (user.role == Role.ADMIN || userId.equals(adminId)) {
            throw AppException.forbidden("Không thể đổi vai trò của tài khoản quản trị");
        }
        user.role = target;
        users.save(user);
        return auth.view(user);
    }

    @Transactional
    public void setEnabled(Long adminId, Long userId, boolean enabled) {
        User user = requireUser(userId);
        if (user.role == Role.ADMIN || userId.equals(adminId)) {
            throw AppException.forbidden("Không thể khoá tài khoản quản trị");
        }
        user.setEnabled(enabled);
        users.save(user);
    }

    @Transactional(readOnly = true)
    public long pendingCount() {
        return requests.countByStatus(OrganizerRequest.Status.PENDING.name());
    }

    private static Role parseRole(String role) {
        try {
            return Role.valueOf(role == null ? "" : role.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw AppException.badRequest("Vai trò không hợp lệ");
        }
    }

    private static String roleName(Role role) {
        return switch (role) {
            case ORGANIZER -> "nhà tổ chức";
            case ADMIN -> "quản trị viên";
            case CUSTOMER -> "khách hàng";
        };
    }

    private User requireUser(Long id) {
        if (id == null) {
            throw AppException.unauthorized("Bạn cần đăng nhập");
        }
        return users.findById(id).orElseThrow(() -> AppException.notFound("Không tìm thấy người dùng"));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static RequestView view(OrganizerRequest r, User user) {
        return new RequestView(r.id, r.userId, user == null ? null : user.email, user == null ? null : user.fullName,
                r.organizationName, r.phone, r.description, r.status, r.reviewNote, r.createdAt, r.reviewedAt);
    }
}

package vn.edu.tmdt.identity.web;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.tmdt.identity.domain.UserRepository;
import vn.edu.tmdt.identity.service.AccountAdminService;

@RestController
@RequestMapping("/internal/users")
public class InternalUserController {

    private final UserRepository users;
    private final AccountAdminService accounts;

    public InternalUserController(UserRepository users, AccountAdminService accounts) {
        this.users = users;
        this.accounts = accounts;
    }

    @GetMapping("/count")
    public Map<String, Long> count() {
        return Map.of("users", users.count(), "pendingOrganizerRequests", accounts.pendingCount());
    }

    /**
     * Read by the gateway on every signed-in request: whether the account may act and with
     * which role right now, so a lock or a role change applies without signing in again.
     */
    @GetMapping("/{id}/active")
    public Map<String, Object> active(@PathVariable Long id) {
        return users.findById(id)
                .<Map<String, Object>>map(u -> Map.of("active", u.enabled, "role", u.role.name()))
                .orElse(Map.of("active", false));
    }
}

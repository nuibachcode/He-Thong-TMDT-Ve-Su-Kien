package vn.edu.tmdt.gateway;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * Asks identity whether an account is still active and which role it holds right now.
 * Deliberately uncached so that locking an account, approving an organizer or changing a
 * role takes effect on the very next request, without signing in again.
 */
@Component
public class UserStatusClient {

    private static final Duration TIMEOUT = Duration.ofSeconds(2);

    private final WebClient client;

    public UserStatusClient(WebClient.Builder builder,
                            @Value("${app.services.identity-uri}") String identityUri) {
        this.client = builder.baseUrl(identityUri).build();
    }

    /** Errors (or completes empty) when the status cannot be determined. */
    public Mono<Status> status(long userId) {
        return client.get()
                .uri("/internal/users/{id}/active", userId)
                .retrieve()
                .bodyToMono(ActiveResponse.class)
                .filter(response -> response.active() != null)
                .map(response -> new Status(response.active(), response.role()))
                .timeout(TIMEOUT);
    }

    /** {@code role} is null for an account that no longer exists. */
    public record Status(boolean active, String role) {
    }

    // Boxed so that a missing field is a lookup failure, not "inactive".
    private record ActiveResponse(Boolean active, String role) {
    }
}

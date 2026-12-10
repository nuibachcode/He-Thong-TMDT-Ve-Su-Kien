package vn.edu.tmdt.gateway;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * Asks identity whether an account is still active. Deliberately uncached so that
 * locking an account takes effect on the very next request.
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
    public Mono<Boolean> isActive(long userId) {
        return client.get()
                .uri("/internal/users/{id}/active", userId)
                .retrieve()
                .bodyToMono(ActiveResponse.class)
                .map(ActiveResponse::active)
                .timeout(TIMEOUT);
    }

    // Boxed so that a missing field is a lookup failure, not "inactive".
    private record ActiveResponse(Boolean active) {
    }
}

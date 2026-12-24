package vn.edu.tmdt.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

class JwtAuthFilterTest {

    private static final String SECRET = "test-secret-key-at-least-32-bytes-long";
    private static final String PROTECTED = "/api/bookings/mine";
    private static final String PUBLIC = "/api/ai/recommendations";

    private final List<String> lookups = new ArrayList<>();
    private HttpHeaders forwarded;

    private final GatewayFilterChain chain = exchange -> {
        forwarded = exchange.getRequest().getHeaders();
        return Mono.empty();
    };

    @Test
    void activeUserIsForwardedWithIdentityFromToken() {
        MockServerWebExchange exchange = run(identity("{\"active\":true}"), PROTECTED, token("CUSTOMER"));

        assertNull(exchange.getResponse().getStatusCode());
        assertEquals("7", forwarded.getFirst("X-User-Id"));
        assertEquals("a@example.com", forwarded.getFirst("X-User-Email"));
        assertEquals("CUSTOMER", forwarded.getFirst("X-User-Role"));
        assertEquals(List.of("http://identity.test/internal/users/7/active"), lookups);
    }

    @Test
    void lockedUserGets401AndUnlockingRestoresAccess() {
        String[] body = {"{\"active\":false}"};
        JwtAuthFilter filter = filter(request -> json(body[0]));
        String token = token("CUSTOMER");

        MockServerWebExchange locked = run(filter, PROTECTED, token);
        assertEquals(HttpStatus.UNAUTHORIZED, locked.getResponse().getStatusCode());
        assertTrue(locked.getResponse().getBodyAsString().block().contains("\"code\":\"UNAUTHORIZED\""));
        assertNull(forwarded);

        body[0] = "{\"active\":true}";
        assertNull(run(filter, PROTECTED, token).getResponse().getStatusCode());
        assertNotNull(forwarded);
    }

    @Test
    void lockedAdminGets401OnAdminApi() {
        MockServerWebExchange exchange = run(identity("{\"active\":false}"), "/api/admin/users", token("ADMIN"));

        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        assertNull(forwarded);
    }

    @Test
    void wrongRoleStillGets403() {
        MockServerWebExchange exchange = run(identity("{\"active\":true}"), "/api/admin/users", token("CUSTOMER"));

        assertEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode());
        assertNull(forwarded);
    }

    @Test
    void missingOrInvalidTokenGets401WithoutLookup() {
        JwtAuthFilter filter = identity("{\"active\":true}");

        assertEquals(HttpStatus.UNAUTHORIZED, run(filter, PROTECTED, null).getResponse().getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, run(filter, PROTECTED, "garbage").getResponse().getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED,
                run(filter, PROTECTED, tokenWithoutUid()).getResponse().getStatusCode());
        assertTrue(lookups.isEmpty());
        assertNull(forwarded);
    }

    @Test
    void identityErrorGives503() {
        assertUnavailable(request -> Mono.just(ClientResponse.create(HttpStatus.INTERNAL_SERVER_ERROR).build()));
    }

    @Test
    void identityConnectionFailureGives503() {
        assertUnavailable(request -> Mono.error(new IllegalStateException("connection refused")));
    }

    @Test
    void emptyOrIncompleteIdentityResponseGives503() {
        assertUnavailable(request -> Mono.just(ClientResponse.create(HttpStatus.OK).build()));
        assertUnavailable(request -> json("{}"));
    }

    @Test
    void slowIdentityTimesOutWith503() {
        assertUnavailable(request -> Mono.never());
    }

    @Test
    void publicApiForwardsIdentityOfActiveUser() {
        run(identity("{\"active\":true}"), PUBLIC, token("CUSTOMER"));

        assertEquals("7", forwarded.getFirst("X-User-Id"));
    }

    @Test
    void publicApiTreatsLockedUserAsGuest() {
        MockServerWebExchange exchange = run(identity("{\"active\":false}"), PUBLIC, token("CUSTOMER"));

        assertForwardedAsGuest(exchange);
    }

    @Test
    void publicApiTreatsUnverifiableUserAsGuest() {
        JwtAuthFilter filter = filter(request -> Mono.error(new IllegalStateException("down")));

        assertForwardedAsGuest(run(filter, PUBLIC, token("CUSTOMER")));
    }

    @Test
    void publicApiStripsSpoofedHeadersWithoutLookup() {
        assertForwardedAsGuest(run(identity("{\"active\":true}"), PUBLIC, null));
        assertTrue(lookups.isEmpty());
    }

    @Test
    void vnpayCallbacksArePublicAndNeverCarryIdentity() {
        for (String path : List.of("/api/payments/vnpay/return", "/api/payments/vnpay/ipn")) {
            assertForwardedAsGuest(run(identity("{\"active\":true}"), path, null));
            assertForwardedAsGuest(run(identity("{\"active\":true}"), path, token("CUSTOMER")));
        }
        assertTrue(lookups.isEmpty());
    }

    @Test
    void otherPaymentEndpointsStayProtected() {
        JwtAuthFilter filter = identity("{\"active\":true,\"role\":\"CUSTOMER\"}");

        assertEquals(HttpStatus.UNAUTHORIZED,
                run(filter, "/api/payments/methods", null).getResponse().getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED,
                run(filter, "/api/payments/TG1/pay", null).getResponse().getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED,
                run(filter, "/api/payments/vnpay/other", null).getResponse().getStatusCode());
    }

    @Test
    void downstreamErrorsAreNotReportedAsLookupFailure() {
        JwtAuthFilter filter = identity("{\"active\":true}");
        MockServerWebExchange exchange = exchange(PROTECTED, token("CUSTOMER"));
        int[] calls = {0};
        GatewayFilterChain failing = ignored -> {
            calls[0]++;
            return Mono.error(new UnsupportedOperationException("downstream"));
        };

        Mono<Void> result = filter.filter(exchange, failing);

        assertThrows(UnsupportedOperationException.class, () -> result.block(Duration.ofSeconds(5)));
        assertEquals(1, calls[0]);
        assertNull(exchange.getResponse().getStatusCode());
    }

    @Test
    void liveRoleFromIdentityWinsOverTheRoleInTheToken() {
        // Approved as organizer after signing in: the old CUSTOMER token works as ORGANIZER at once.
        MockServerWebExchange promoted = run(identity("{\"active\":true,\"role\":\"ORGANIZER\"}"),
                "/api/organizer/events", token("CUSTOMER"));
        assertNull(promoted.getResponse().getStatusCode());
        assertEquals("ORGANIZER", forwarded.getFirst("X-User-Role"));

        // Demoted back to customer: the old ORGANIZER token loses organizer pages at once.
        MockServerWebExchange demoted = run(identity("{\"active\":true,\"role\":\"CUSTOMER\"}"),
                "/api/organizer/events", token("ORGANIZER"));
        assertEquals(HttpStatus.FORBIDDEN, demoted.getResponse().getStatusCode());
        assertNull(forwarded);
    }

    @Test
    void aiChatNeedsSignIn() {
        JwtAuthFilter filter = identity("{\"active\":true,\"role\":\"CUSTOMER\"}");

        assertEquals(HttpStatus.UNAUTHORIZED, run(filter, "/api/ai/chat", null).getResponse().getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED,
                run(filter, "/api/ai/chat/sessions", null).getResponse().getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, run(filter, "/api/ai/feedback", null).getResponse().getStatusCode());
        assertNull(run(filter, "/api/ai/chat", token("CUSTOMER")).getResponse().getStatusCode());
        assertEquals("7", forwarded.getFirst("X-User-Id"));
    }

    @Test
    void rolesAreSeparated() {
        assertNull(JwtAuthFilter.denial(HttpMethod.POST, "/api/bookings", "CUSTOMER"));
        assertNotNull(JwtAuthFilter.denial(HttpMethod.POST, "/api/bookings", "ORGANIZER"));
        assertNotNull(JwtAuthFilter.denial(HttpMethod.POST, "/api/bookings", "ADMIN"));
        assertNotNull(JwtAuthFilter.denial(HttpMethod.POST, "/api/payments/TG1/pay", "ADMIN"));
        assertNotNull(JwtAuthFilter.denial(HttpMethod.POST, "/api/reviews", "ORGANIZER"));
        assertNull(JwtAuthFilter.denial(HttpMethod.POST, "/api/reviews", "CUSTOMER"));

        assertNull(JwtAuthFilter.denial(HttpMethod.GET, "/api/organizer/bookings", "ORGANIZER"));
        assertNotNull(JwtAuthFilter.denial(HttpMethod.GET, "/api/organizer/bookings", "ADMIN"));
        assertNotNull(JwtAuthFilter.denial(HttpMethod.GET, "/api/organizer/bookings", "CUSTOMER"));

        assertNull(JwtAuthFilter.denial(HttpMethod.GET, "/api/admin/bookings", "ADMIN"));
        assertNotNull(JwtAuthFilter.denial(HttpMethod.GET, "/api/admin/bookings", "ORGANIZER"));
        assertNotNull(JwtAuthFilter.denial(HttpMethod.GET, "/api/ai/metrics/feedback", "CUSTOMER"));

        assertNull(JwtAuthFilter.denial(HttpMethod.POST, "/api/ai/chat", "ORGANIZER"));
        assertNull(JwtAuthFilter.denial(HttpMethod.GET, "/api/auth/me", "ADMIN"));
        assertNotEquals(null, JwtAuthFilter.denial(HttpMethod.GET, "/api/auth/me", null));
    }

    private void assertUnavailable(ExchangeFunction identity) {
        MockServerWebExchange exchange = run(filter(identity), PROTECTED, token("CUSTOMER"));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exchange.getResponse().getStatusCode());
        assertTrue(exchange.getResponse().getBodyAsString().block().contains("\"code\":\"INTERNAL_ERROR\""));
        assertNull(forwarded);
    }

    private void assertForwardedAsGuest(MockServerWebExchange exchange) {
        assertNull(exchange.getResponse().getStatusCode());
        assertNotNull(forwarded);
        assertNull(forwarded.getFirst("X-User-Id"));
        assertNull(forwarded.getFirst("X-User-Email"));
        assertNull(forwarded.getFirst("X-User-Role"));
    }

    private JwtAuthFilter identity(String body) {
        return filter(request -> json(body));
    }

    private JwtAuthFilter filter(ExchangeFunction identity) {
        WebClient.Builder builder = WebClient.builder().exchangeFunction(request -> {
            lookups.add(request.url().toString());
            return identity.exchange(request);
        });
        return new JwtAuthFilter(SECRET, new UserStatusClient(builder, "http://identity.test"));
    }

    private static Mono<ClientResponse> json(String body) {
        return Mono.just(ClientResponse.create(HttpStatus.OK)
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .body(body)
                .build());
    }

    private MockServerWebExchange run(JwtAuthFilter filter, String path, String token) {
        forwarded = null;
        MockServerWebExchange exchange = exchange(path, token);
        filter.filter(exchange, chain).block(Duration.ofSeconds(5));
        return exchange;
    }

    /** Every request carries spoofed X-User-* headers that must never survive. */
    private static MockServerWebExchange exchange(String path, String token) {
        MockServerHttpRequest.BaseBuilder<?> request = MockServerHttpRequest.get(path)
                .header("X-User-Id", "999")
                .header("X-User-Email", "evil@example.com")
                .header("X-User-Role", "ADMIN");
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        return MockServerWebExchange.from(request.build());
    }

    private static String token(String role) {
        return jwt().claim("uid", 7L).claim("role", role).compact();
    }

    private static String tokenWithoutUid() {
        return jwt().claim("role", "CUSTOMER").compact();
    }

    private static io.jsonwebtoken.JwtBuilder jwt() {
        return Jwts.builder()
                .subject("a@example.com")
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)));
    }
}

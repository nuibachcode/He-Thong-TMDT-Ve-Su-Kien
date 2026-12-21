package vn.edu.tmdt.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ResponseStatusException;

class BackendErrorHandlerTest {

    private final BackendErrorHandler handler = new BackendErrorHandler();

    @Test
    void unreachableServiceIsServiceUnavailable() {
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE,
                BackendErrorHandler.classify(new ConnectException("Connection refused")));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE,
                BackendErrorHandler.classify(new RuntimeException(new UnknownHostException("order"))));
    }

    @Test
    void slowServiceIsGatewayTimeout() {
        assertEquals(HttpStatus.GATEWAY_TIMEOUT, BackendErrorHandler.classify(new TimeoutException()));
        assertEquals(HttpStatus.GATEWAY_TIMEOUT, BackendErrorHandler.classify(
                new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "Response took longer than timeout")));
    }

    @Test
    void otherErrorsAreLeftToSpring() {
        assertNull(BackendErrorHandler.classify(new IllegalStateException("bug")));
        assertNull(BackendErrorHandler.classify(new ResponseStatusException(HttpStatus.NOT_FOUND)));
    }

    @Test
    void writesVietnameseJsonWithRetryAfter() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/public/events"));

        handler.handle(exchange, new ConnectException("refused")).block();

        var response = exchange.getResponse();
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertEquals("5", response.getHeaders().getFirst("Retry-After"));
        String body = response.getBodyAsString().block();
        assertTrue(body.contains("SERVICE_UNAVAILABLE"), body);
        assertTrue(new String(body.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8)
                .contains(BackendErrorHandler.UNAVAILABLE), body);
    }

    @Test
    void unknownErrorIsPassedOn() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/x"));
        var error = new IllegalStateException("bug");

        var thrown = org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> handler.handle(exchange, error).block());
        assertEquals(error, thrown);
    }
}

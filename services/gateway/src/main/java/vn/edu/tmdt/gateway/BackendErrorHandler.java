package vn.edu.tmdt.gateway;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.PrematureCloseException;

/**
 * Turns "the service behind this route is down, restarting or too slow" into a clear Vietnamese
 * 503/504 in the same JSON shape as the services, instead of Spring's generic 500. This is what
 * users see for a few seconds while a service is being updated.
 * Runs before Spring's default handler (order -1); anything else is passed on unchanged.
 */
@Component
@Order(-2)
public class BackendErrorHandler implements WebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(BackendErrorHandler.class);

    static final String UNAVAILABLE = "Dịch vụ đang khởi động hoặc cập nhật, vui lòng thử lại sau vài giây";
    static final String TIMEOUT = "Dịch vụ phản hồi quá lâu, vui lòng thử lại";

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        HttpStatus status = classify(ex);
        ServerHttpResponse response = exchange.getResponse();
        if (status == null || response.isCommitted()) {
            return Mono.error(ex);
        }
        log.warn("{} {} -> {}: {}", exchange.getRequest().getMethod(), exchange.getRequest().getPath(),
                status.value(), ex.toString());
        String message = status == HttpStatus.GATEWAY_TIMEOUT ? TIMEOUT : UNAVAILABLE;
        String code = status == HttpStatus.GATEWAY_TIMEOUT ? "SERVICE_TIMEOUT" : "SERVICE_UNAVAILABLE";
        response.setStatusCode(status);
        response.getHeaders().setContentType(new MediaType(MediaType.APPLICATION_JSON, StandardCharsets.UTF_8));
        if (status == HttpStatus.SERVICE_UNAVAILABLE) {
            response.getHeaders().set("Retry-After", "5");
        }
        String json = "{\"success\":false,\"code\":\"" + code + "\",\"message\":\"" + message
                + "\",\"status\":" + status.value() + "}";
        DataBuffer buffer = response.bufferFactory().wrap(json.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }

    /** 503 when the service cannot be reached, 504 when it is too slow, null for anything else. */
    static HttpStatus classify(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConnectException || cause instanceof UnknownHostException
                    || cause instanceof PrematureCloseException) {
                return HttpStatus.SERVICE_UNAVAILABLE;
            }
            if (cause instanceof TimeoutException) {
                return HttpStatus.GATEWAY_TIMEOUT;
            }
            if (cause instanceof ResponseStatusException rse
                    && rse.getStatusCode().value() == HttpStatus.GATEWAY_TIMEOUT.value()) {
                return HttpStatus.GATEWAY_TIMEOUT;
            }
            if (cause.getCause() == cause) {
                break;
            }
        }
        return null;
    }
}

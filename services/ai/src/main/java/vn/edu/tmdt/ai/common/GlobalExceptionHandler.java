package vn.edu.tmdt.ai.common;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Map<String, Object>> handleApi(ApiException ex, ServerWebExchange exchange) {
        return build(ex.getStatus(), ex.getCode(), ex.getMessage(), exchange);
    }

    /**
     * Bad JSON, wrong content type, wrong method or unknown path: WebFlux raises these as
     * ResponseStatusException with a 4xx status, which must not be reported as a server error.
     */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleStatus(ResponseStatusException ex, ServerWebExchange exchange) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null || status.is5xxServerError()) {
            return handleUnexpected(ex, exchange);
        }
        String message = switch (status) {
            case NOT_FOUND -> "Không tìm thấy đường dẫn";
            case METHOD_NOT_ALLOWED -> "Thao tác này không được hỗ trợ";
            case UNSUPPORTED_MEDIA_TYPE -> "Định dạng dữ liệu không được hỗ trợ";
            default -> "Dữ liệu gửi lên không hợp lệ";
        };
        return build(status, status.name(), message, exchange);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleUnexpected(Exception ex, ServerWebExchange exchange) {
        log.error("Loi khong luong truoc tai {}", exchange.getRequest().getURI().getPath(), ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "Hệ thống AI đang gặp sự cố, vui lòng thử lại", exchange);
    }

    private ResponseEntity<Map<String, Object>> build(HttpStatus status, String code, String message,
                                                      ServerWebExchange exchange) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", false);
        body.put("code", code);
        body.put("message", message);
        body.put("status", status.value());
        body.put("path", exchange.getRequest().getURI().getPath());
        body.put("timestamp", Instant.now().toString());
        return ResponseEntity.status(status).body(body);
    }
}

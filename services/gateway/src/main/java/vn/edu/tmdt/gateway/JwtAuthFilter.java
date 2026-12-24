package vn.edu.tmdt.gateway;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import javax.crypto.SecretKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Xac thuc JWT tai bien gioi he thong.
 * - Request public di thang.
 * - Request protected phai co Bearer token hop le.
 * - Tai khoan trong token phai con hoat dong (hoi identity o moi request).
 * - Gan X-User-Id / X-User-Email / X-User-Role cho service phia sau.
 * - Chan header gia mao do client gui len.
 */
@Component
public class JwtAuthFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthFilter.class);

    private static final Set<String> PUBLIC_EXACT = Set.of(
            "/api/auth/register",
            "/api/auth/login",
            "/api/health",
            "/api/ai/chat",
            "/api/ai/chat/sessions",
            "/api/ai/recommendations",
            "/api/ai/health",
            "/api/ai/feedback",
            "/api/payments/mock-return",
            "/actuator/health",
            "/actuator/info",
            "/v3/api-docs",
            "/swagger-ui.html"
    );

    private static final List<String> PUBLIC_PREFIXES = List.of(
            "/api/public/",
            "/api/ai/chat/",
            "/actuator/health/",
            "/v3/api-docs/",
            "/swagger-ui/"
    );

    private enum AccountStatus { ACTIVE, INACTIVE, UNKNOWN }

    private final SecretKey key;
    private final UserStatusClient userStatus;

    public JwtAuthFilter(@Value("${app.jwt.secret}") String secret, UserStatusClient userStatus) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.userStatus = userStatus;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();
        String authorization = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);

        if (HttpMethod.OPTIONS.equals(exchange.getRequest().getMethod())) {
            return chain.filter(exchange);
        }
        if (isPublic(path)) {
            // API public nhung neu khach da dang nhap thi van chuyen danh tinh
            // de AI gan phien chat / so thich dung nguoi dung.
            if (authorization != null && authorization.startsWith("Bearer ")) {
                try {
                    Claims claims = parse(authorization);
                    if (claims.get("uid") instanceof Number uid) {
                        // Locked or unverifiable accounts continue as guests.
                        return accountStatus(uid.longValue()).flatMap(status -> chain.filter(
                                status == AccountStatus.ACTIVE
                                        ? withUserHeaders(exchange, claims)
                                        : stripSpoofedHeaders(exchange)));
                    }
                } catch (JwtException | IllegalArgumentException ex) {
                    log.debug("Token khong hop le tren API public {}: {}", path, ex.getMessage());
                }
            }
            return chain.filter(stripSpoofedHeaders(exchange));
        }

        if (authorization == null || !authorization.startsWith("Bearer ")) {
            return error(exchange, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED",
                    "Bạn cần đăng nhập để tiếp tục");
        }

        Claims claims;
        try {
            claims = parse(authorization);
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("JWT khong hop le tren {}: {}", path, ex.getMessage());
            return invalidToken(exchange);
        }
        if (!(claims.get("uid") instanceof Number uid)) {
            return invalidToken(exchange);
        }

        return accountStatus(uid.longValue()).flatMap(status -> switch (status) {
            case ACTIVE -> authorize(exchange, chain, path, claims);
            case INACTIVE -> error(exchange, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED",
                    "Tài khoản đã bị khoá hoặc không còn tồn tại");
            case UNKNOWN -> error(exchange, HttpStatus.SERVICE_UNAVAILABLE, "INTERNAL_ERROR",
                    "Chưa xác minh được tài khoản, vui lòng thử lại sau");
        });
    }

    /** Resolves lookup failures here so that downstream errors are never caught. */
    private Mono<AccountStatus> accountStatus(long userId) {
        return userStatus.isActive(userId)
                .map(active -> active ? AccountStatus.ACTIVE : AccountStatus.INACTIVE)
                .defaultIfEmpty(AccountStatus.UNKNOWN)
                .onErrorResume(ex -> {
                    log.warn("Khong kiem tra duoc trang thai user {}: {}", userId, ex.toString());
                    return Mono.just(AccountStatus.UNKNOWN);
                });
    }

    private Mono<Void> authorize(ServerWebExchange exchange, GatewayFilterChain chain,
                                 String path, Claims claims) {
        String role = claims.get("role", String.class);
        if (!allowedByRole(path, role)) {
            return error(exchange, HttpStatus.FORBIDDEN, "FORBIDDEN",
                    "Bạn không có quyền thực hiện thao tác này");
        }

        return chain.filter(withUserHeaders(exchange, claims));
    }

    private Mono<Void> invalidToken(ServerWebExchange exchange) {
        return error(exchange, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED",
                "Token không hợp lệ hoặc đã hết hạn");
    }

    private Claims parse(String authorization) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(authorization.substring(7).trim())
                .getPayload();
    }

    private ServerWebExchange withUserHeaders(ServerWebExchange exchange, Claims claims) {
        Object uid = claims.get("uid");
        String email = claims.getSubject();
        String role = claims.get("role", String.class);

        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.remove("X-User-Id");
                    headers.remove("X-User-Email");
                    headers.remove("X-User-Role");
                    if (uid != null) {
                        headers.set("X-User-Id", String.valueOf(uid));
                    }
                    if (email != null) {
                        headers.set("X-User-Email", email);
                    }
                    if (role != null) {
                        headers.set("X-User-Role", role);
                    }
                })
                .build();

        return exchange.mutate().request(request).build();
    }

    private ServerWebExchange stripSpoofedHeaders(ServerWebExchange exchange) {
        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.remove("X-User-Id");
                    headers.remove("X-User-Email");
                    headers.remove("X-User-Role");
                })
                .build();
        return exchange.mutate().request(request).build();
    }

    private boolean isPublic(String path) {
        return PUBLIC_EXACT.contains(path)
                || PUBLIC_PREFIXES.stream().anyMatch(path::startsWith);
    }

    private boolean allowedByRole(String path, String role) {
        if (path.startsWith("/api/admin/") || path.startsWith("/api/ai/metrics")
                || path.startsWith("/api/ai/reindex") || path.startsWith("/api/ai/documents")) {
            return "ADMIN".equals(role);
        }
        if (path.startsWith("/api/organizer/")) {
            return "ORGANIZER".equals(role) || "ADMIN".equals(role);
        }
        return role != null;
    }

    private Mono<Void> error(ServerWebExchange exchange, HttpStatus status, String code, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(new MediaType(MediaType.APPLICATION_JSON, StandardCharsets.UTF_8));
        String json = "{\"success\":false,\"code\":\"" + code + "\",\"message\":\"" + message
                + "\",\"status\":" + status.value() + "}";
        DataBuffer buffer = response.bufferFactory().wrap(json.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        return -100;
    }
}

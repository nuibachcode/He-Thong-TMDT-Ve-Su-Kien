package vn.edu.tmdt.gateway;

import java.net.URLEncoder;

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
 * Xac thuc va phan quyen tai bien gioi he thong.
 * - Request public di thang (xem san pham, dang ky, dang nhap).
 * - Request protected phai co Bearer token hop le.
 * - Moi request hoi identity: tai khoan con hoat dong khong va vai tro HIEN TAI la gi,
 *   nen admin duyet nha to chuc / doi vai tro / khoa tai khoan co hieu luc ngay.
 * - Phan quyen theo vai tro (xem {@link #denial}).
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
            "/api/ai/recommendations",
            "/api/ai/health",
            "/api/payments/mock-return",
            "/api/payments/vnpay/return",
            "/api/payments/vnpay/ipn",
            "/actuator/health",
            "/actuator/info",
            "/v3/api-docs",
            "/swagger-ui.html"
    );

    /** Called by VNPay or by the browser coming back from it: trusted by the VNPay signature, never by identity. */
    private static final Set<String> VNPAY_CALLBACKS = Set.of(
            "/api/payments/vnpay/return",
            "/api/payments/vnpay/ipn"
    );

    private static final List<String> PUBLIC_PREFIXES = List.of(
            "/api/public/",
            "/actuator/health/",
            "/v3/api-docs/",
            "/swagger-ui/"
    );

    private enum AccountState { ACTIVE, INACTIVE, UNKNOWN }

    /** What identity says about the account right now; {@code role} is set only when ACTIVE. */
    private record Account(AccountState state, String role) {
        static final Account INACTIVE = new Account(AccountState.INACTIVE, null);
        static final Account UNKNOWN = new Account(AccountState.UNKNOWN, null);
    }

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
        if (VNPAY_CALLBACKS.contains(path)) {
            // Identity is irrelevant here (the payment service checks the VNPay signature), so any
            // token is ignored and spoofed identity headers are always dropped.
            return chain.filter(stripSpoofedHeaders(exchange));
        }
        if (isPublic(path)) {
            // API public nhung neu khach da dang nhap thi van chuyen danh tinh
            // de AI gan phien chat / so thich dung nguoi dung.
            if (authorization != null && authorization.startsWith("Bearer ")) {
                try {
                    Claims claims = parse(authorization);
                    if (claims.get("uid") instanceof Number uid) {
                        // Locked or unverifiable accounts continue as guests.
                        return account(uid.longValue(), claims).flatMap(account -> chain.filter(
                                account.state() == AccountState.ACTIVE
                                        ? withUserHeaders(exchange, claims, account.role())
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

        return account(uid.longValue(), claims).flatMap(account -> switch (account.state()) {
            case ACTIVE -> authorize(exchange, chain, path, claims, account.role());
            case INACTIVE -> error(exchange, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED",
                    "Tài khoản đã bị khoá hoặc không còn tồn tại");
            case UNKNOWN -> error(exchange, HttpStatus.SERVICE_UNAVAILABLE, "INTERNAL_ERROR",
                    "Chưa xác minh được tài khoản, vui lòng thử lại sau");
        });
    }

    /** Resolves lookup failures here so that downstream errors are never caught. */
    private Mono<Account> account(long userId, Claims claims) {
        return userStatus.status(userId)
                .map(status -> status.active()
                        // The live role wins; the token's role is only a fallback for an identity
                        // service that does not report one.
                        ? new Account(AccountState.ACTIVE,
                                status.role() != null ? status.role() : claims.get("role", String.class))
                        : Account.INACTIVE)
                .defaultIfEmpty(Account.UNKNOWN)
                .onErrorResume(ex -> {
                    log.warn("Khong kiem tra duoc trang thai user {}: {}", userId, ex.toString());
                    return Mono.just(Account.UNKNOWN);
                });
    }

    private Mono<Void> authorize(ServerWebExchange exchange, GatewayFilterChain chain,
                                 String path, Claims claims, String role) {
        String denial = denial(exchange.getRequest().getMethod(), path, role);
        if (denial != null) {
            return error(exchange, HttpStatus.FORBIDDEN, "FORBIDDEN", denial);
        }

        return chain.filter(withUserHeaders(exchange, claims, role));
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

    private ServerWebExchange withUserHeaders(ServerWebExchange exchange, Claims claims, String role) {
        Object uid = claims.get("uid");
        String email = claims.getSubject();
        Object name = claims.get("name");

        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.remove("X-User-Id");
                    headers.remove("X-User-Email");
                    headers.remove("X-User-Role");
                    headers.remove("X-User-Name");
                    if (uid != null) {
                        headers.set("X-User-Id", String.valueOf(uid));
                    }
                    if (email != null) {
                        headers.set("X-User-Email", email);
                    }
                    if (role != null) {
                        headers.set("X-User-Role", role);
                    }
                    // Header values are ASCII-only, so the Vietnamese display name travels URL-encoded.
                    if (name != null) {
                        headers.set("X-User-Name", URLEncoder.encode(String.valueOf(name), StandardCharsets.UTF_8));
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
                    headers.remove("X-User-Name");
                })
                .build();
        return exchange.mutate().request(request).build();
    }

    private boolean isPublic(String path) {
        return PUBLIC_EXACT.contains(path)
                || PUBLIC_PREFIXES.stream().anyMatch(path::startsWith);
    }

    /**
     * Who may do what, decided at the edge so each service only checks ownership.
     * Returns null when allowed, otherwise the reason shown to the user.
     * <ul>
     *   <li>Quan tri: /api/admin/**, chat luong AI, cap nhat du lieu AI.</li>
     *   <li>Nha to chuc: /api/organizer/** (noi dung, don hang, check-in cua minh).</li>
     *   <li>Khach hang: dat ve, thanh toan, viet danh gia. Nha to chuc va quan tri khong mua ve.</li>
     *   <li>Moi tai khoan da dang nhap: tro ly AI, ho so, gui yeu cau tro thanh nha to chuc.</li>
     * </ul>
     */
    static String denial(HttpMethod method, String path, String role) {
        if (role == null) {
            return "Bạn không có quyền thực hiện thao tác này";
        }
        if (path.startsWith("/api/admin/") || path.startsWith("/api/ai/metrics")
                || path.startsWith("/api/ai/reindex")) {
            return "ADMIN".equals(role) ? null : "Chức năng này chỉ dành cho quản trị viên";
        }
        if (path.startsWith("/api/organizer/")) {
            return "ORGANIZER".equals(role) ? null : "Chức năng này chỉ dành cho nhà tổ chức";
        }
        boolean buying = path.equals("/api/bookings") || path.startsWith("/api/bookings/")
                || path.startsWith("/api/payments/");
        if (buying) {
            return "CUSTOMER".equals(role) ? null
                    : "Chỉ tài khoản khách hàng mới đặt vé và thanh toán. Hãy dùng tài khoản khách hàng để mua vé.";
        }
        boolean reviewing = HttpMethod.POST.equals(method)
                && (path.equals("/api/reviews") || path.startsWith("/api/reviews/"));
        if (reviewing) {
            return "CUSTOMER".equals(role) ? null : "Chỉ khách hàng đã mua vé mới viết đánh giá";
        }
        return null;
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

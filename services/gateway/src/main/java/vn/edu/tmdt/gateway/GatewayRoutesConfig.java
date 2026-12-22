package vn.edu.tmdt.gateway;

import java.io.IOException;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.builder.Buildable;
import org.springframework.cloud.gateway.route.builder.BooleanSpec;
import org.springframework.cloud.gateway.support.RouteMetadataUtils;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Dinh tuyen theo bounded context. Thu tu route duoc giu theo thu tu khai bao:
 * route cu the phai dung truoc route tong quat.
 */
@Configuration
public class GatewayRoutesConfig {

    /** Normal API calls answer in well under a second; 15s means a service is stuck. */
    static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(15);
    /** The AI may try up to three Gemini models (15s each) before falling back. */
    static final Duration AI_TIMEOUT = Duration.ofSeconds(60);

    /**
     * Every route: a response timeout, and up to two retries for GET when the service refuses the
     * connection (it is restarting during an update). POST/PUT are never retried, so an order or a
     * payment cannot be sent twice.
     */
    static Buildable<Route> forward(BooleanSpec route, String uri, Duration timeout) {
        return route
                .filters(f -> f.retry(retry -> retry
                        .setRetries(2)
                        .setMethods(HttpMethod.GET)
                        .setSeries()
                        .setStatuses(HttpStatus.SERVICE_UNAVAILABLE, HttpStatus.BAD_GATEWAY)
                        .setExceptions(IOException.class)
                        .setBackoff(Duration.ofMillis(500), Duration.ofSeconds(2), 2, false)))
                .metadata(RouteMetadataUtils.RESPONSE_TIMEOUT_ATTR, timeout.toMillis())
                .metadata(RouteMetadataUtils.CONNECT_TIMEOUT_ATTR, 2000)
                .uri(uri);
    }

    @Bean
    public RouteLocator routes(RouteLocatorBuilder builder,
                               @Value("${app.services.identity-uri}") String identity,
                               @Value("${app.services.catalog-uri}") String catalog,
                               @Value("${app.services.inventory-uri}") String inventory,
                               @Value("${app.services.order-uri}") String order,
                               @Value("${app.services.payment-uri}") String payment,
                               @Value("${app.services.ai-uri}") String ai) {
        return builder.routes()
                .route("ai", route -> forward(route.path("/api/ai/**"), ai, AI_TIMEOUT))
                .route("identity", route -> forward(route.path("/api/auth/**"), identity, DEFAULT_TIMEOUT))
                .route("admin-users", route -> forward(route
                        .path("/api/admin/users", "/api/admin/users/**",
                                "/api/admin/organizer-requests", "/api/admin/organizer-requests/**"), identity, DEFAULT_TIMEOUT))
                .route("catalog-admin", route -> forward(route
                        .path("/api/admin/pending", "/api/admin/content", "/api/admin/content/**",
                                "/api/admin/venues", "/api/admin/venues/**"), catalog, DEFAULT_TIMEOUT))
                .route("order-admin", route -> forward(route
                        .path("/api/admin/stats/**", "/api/admin/vouchers", "/api/admin/vouchers/**",
                                "/api/admin/bookings", "/api/admin/bookings/**"), order, DEFAULT_TIMEOUT))
                .route("reviews", route -> forward(route.path("/api/reviews", "/api/reviews/**"), catalog, DEFAULT_TIMEOUT))
                .route("inventory-checkin", route -> forward(route
                        .path("/api/organizer/checkin"), inventory, DEFAULT_TIMEOUT))
                .route("organizer-ai", route -> forward(route
                        .path("/api/organizer/ai/**"), ai, AI_TIMEOUT))
                .route("organizer-order", route -> forward(route
                        .path("/api/organizer/bookings", "/api/organizer/bookings/**", "/api/organizer/stats/**"), order, DEFAULT_TIMEOUT))
                .route("organizer-catalog", route -> forward(route
                        .path("/api/organizer/events", "/api/organizer/events/**",
                                "/api/organizer/tours", "/api/organizer/tours/**"), catalog, DEFAULT_TIMEOUT))
                .route("public-catalog", route -> forward(route.path("/api/public/**"), catalog, DEFAULT_TIMEOUT))
                .route("bookings", route -> forward(route.path("/api/bookings/**"), order, DEFAULT_TIMEOUT))
                .route("payments", route -> forward(route.path("/api/payments/**"), payment, DEFAULT_TIMEOUT))
                .build();
    }
}

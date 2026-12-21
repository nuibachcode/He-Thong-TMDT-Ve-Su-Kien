package vn.edu.tmdt.ai.ingest;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import vn.edu.tmdt.ai.common.ApiException;

/** Reads the published events and tours owned by the catalog service. */
@Component
public class CatalogClient {

    private static final Logger log = LoggerFactory.getLogger(CatalogClient.class);
    private static final int MAX_RESPONSE_BYTES = 5 * 1024 * 1024;
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final WebClient http;

    public CatalogClient(WebClient.Builder builder, @Value("${app.services.catalog-url}") String baseUrl) {
        this.http = builder.baseUrl(baseUrl)
                .codecs(codecs -> codecs.defaultCodecs().maxInMemorySize(MAX_RESPONSE_BYTES))
                .build();
    }

    /** Fails rather than returning a partial answer, so callers never wipe data because of an outage. */
    public Mono<Content> published() {
        return http.get()
                .uri("/internal/content/published")
                .retrieve()
                .bodyToMono(Content.class)
                .timeout(TIMEOUT)
                .filter(content -> content.events() != null && content.tours() != null)
                .switchIfEmpty(Mono.error(new IllegalStateException("Catalog tra ve du lieu khong hop le")))
                .onErrorMap(error -> {
                    log.warn("Khong lay duoc noi dung tu catalog: {}", error.getMessage());
                    return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "INTERNAL_ERROR",
                            "Chưa lấy được dữ liệu danh mục, vui lòng thử lại sau");
                });
    }

    public record Content(List<EventItem> events, List<TourItem> tours) {
    }

    /** id is the ticket type id that orders refer to. */
    public record TicketItem(String name, BigDecimal price, Long id) {
    }

    public record EventItem(Long id, String title, String slug, String category, String description,
                            String venueName, String address, String city, Instant startAt, Instant endAt,
                            BigDecimal minPrice, String coverImageUrl, List<TicketItem> tickets) {
    }

    /** id is the schedule id that orders refer to. */
    public record ScheduleItem(LocalDate departureDate, LocalDate returnDate, BigDecimal price, Long id) {
    }

    public record TourItem(Long id, String title, String slug, String destination, String departureCity,
                           int durationDays, int durationNights, BigDecimal basePrice, String coverImageUrl,
                           String description, List<String> highlights, List<String> included,
                           List<String> excluded, List<ScheduleItem> schedules) {
    }
}

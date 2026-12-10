package vn.edu.tmdt.payment.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import vn.edu.tmdt.payment.common.AppException;

@Service
public class OrderClient {

    private static final Logger log = LoggerFactory.getLogger(OrderClient.class);

    public record InternalBooking(String code, Long userId, String status, BigDecimal totalAmount,
                                  Instant expiresAt, Instant confirmedAt) {
    }

    private final RestClient http;
    private final ObjectMapper mapper;

    public OrderClient(RestClient.Builder builder, ObjectMapper mapper,
                       @Value("${app.services.order-url}") String orderUrl) {
        this.http = builder.baseUrl(orderUrl).build();
        this.mapper = mapper;
    }

    public InternalBooking get(String code) {
        try {
            InternalBooking booking = http.get().uri("/internal/bookings/{code}", code)
                    .retrieve().body(InternalBooking.class);
            if (booking == null) {
                throw AppException.notFound("Không tìm thấy đơn hàng");
            }
            return booking;
        } catch (RestClientResponseException ex) {
            throw AppException.notFound(readMessage(ex, "Không tìm thấy đơn hàng"));
        } catch (RestClientException ex) {
            log.warn("Khong lay duoc don {}: {}", code, ex.getMessage());
            throw AppException.conflict("Không kết nối được hệ thống đơn hàng, vui lòng thử lại");
        }
    }

    public InternalBooking confirm(String code, Long userId, String txnRef, String provider) {
        try {
            InternalBooking booking = http.post()
                    .uri(uriBuilder -> uriBuilder.path("/internal/bookings/{code}/confirm")
                            .queryParam("userId", userId)
                            .queryParam("txnRef", txnRef)
                            .queryParam("provider", provider)
                            .build(code))
                    .retrieve().body(InternalBooking.class);
            if (booking == null) {
                throw AppException.conflict("Xác nhận đơn hàng thất bại");
            }
            return booking;
        } catch (RestClientResponseException ex) {
            throw AppException.conflict(readMessage(ex,
                    "Không xác nhận được đơn hàng"));
        } catch (RestClientException ex) {
            log.warn("Khong xac nhan duoc don {}: {}", code, ex.getMessage());
            throw AppException.conflict("Không kết nối được hệ thống đơn hàng, vui lòng thử lại");
        }
    }

    private String readMessage(RestClientResponseException ex, String fallback) {
        try {
            // JSON without an explicit charset would otherwise be decoded as ISO-8859-1.
            JsonNode node = mapper.readTree(ex.getResponseBodyAsString(StandardCharsets.UTF_8));
            String message = node.path("message").asText("");
            return message.isBlank() ? fallback : message;
        } catch (Exception parseError) {
            return fallback;
        }
    }
}

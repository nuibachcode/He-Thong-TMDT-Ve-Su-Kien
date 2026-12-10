package vn.edu.tmdt.catalog.service;

import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vn.edu.tmdt.catalog.common.AppException;

@Service
public class OrderClient {

    private static final Logger log = LoggerFactory.getLogger(OrderClient.class);
    private static final int TIMEOUT_MILLIS = 3000;

    private final RestClient http;

    public OrderClient(RestClient.Builder builder, @Value("${app.services.order-url}") String orderUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(TIMEOUT_MILLIS);
        factory.setReadTimeout(TIMEOUT_MILLIS);
        this.http = builder.baseUrl(orderUrl).requestFactory(factory).build();
    }

    // Fails closed: an unreachable order service must never be read as "purchased".
    public boolean hasPurchased(Long userId, String bookingType, List<Long> refIds) {
        try {
            Map<String, Boolean> body = http.get()
                    .uri(uri -> uri.path("/internal/bookings/purchased")
                            .queryParam("userId", userId)
                            .queryParam("bookingType", bookingType)
                            .queryParam("refIds", refIds.toArray())
                            .build())
                    .retrieve()
                    .body(new ParameterizedTypeReference<Map<String, Boolean>>() {
                    });
            if (body == null || body.get("purchased") == null) {
                throw unavailable();
            }
            return body.get("purchased");
        } catch (RestClientException ex) {
            log.warn("Khong kiem tra duoc lich su mua: {}", ex.getMessage());
            throw unavailable();
        }
    }

    private static AppException unavailable() {
        return AppException.conflict("Chưa kiểm tra được lịch sử mua, vui lòng thử lại");
    }
}

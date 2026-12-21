package vn.edu.tmdt.order.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import vn.edu.tmdt.order.domain.Booking;

class ConfirmedMessageTest {

    @Test
    void listsWhatWasBoughtSoTheAiServiceCanCountIt() throws Exception {
        Instant created = Instant.parse("2026-12-21T00:00:00Z");
        Booking booking = new Booking("TKTDEMO", 1L, "TOUR",
                List.of(new Booking.Item(100L, "Tour A", 2, new BigDecimal("1000000"), 20L)),
                BigDecimal.ZERO, null, "Demo", "khach@example.com", null, null, created,
                created.plusSeconds(600));

        JsonNode body = new ObjectMapper().readTree(BookingService.confirmedMessage(booking, "MOCK-1", null));

        assertThat(body.path("code").asText()).isEqualTo("TKTDEMO");
        assertThat(body.path("bookingType").asText()).isEqualTo("TOUR");
        assertThat(body.path("provider").asText()).isEqualTo("MOCK");
        assertThat(body.path("items").get(0).path("refId").asLong()).isEqualTo(100L);
        assertThat(body.path("items").get(0).path("quantity").asInt()).isEqualTo(2);
        // No personal data travels to the AI service.
        assertThat(body.toString()).doesNotContain("khach@example.com");
    }
}

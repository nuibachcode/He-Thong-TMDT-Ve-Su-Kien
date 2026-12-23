package vn.edu.tmdt.order.config;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.annotation.Configuration;
import vn.edu.tmdt.order.domain.BookingStatus;
import vn.edu.tmdt.order.repository.BookingRepository;

/**
 * Business numbers for Grafana, read from the database at each Prometheus scrape (every 15 s).
 * Gauges instead of counters: the values stay right after a restart or an update, and a
 * payment retried twice is still one confirmed booking.
 */
@Configuration
public class OrderMetrics {

    public OrderMetrics(MeterRegistry registry, BookingRepository bookings) {
        for (BookingStatus status : BookingStatus.values()) {
            Gauge.builder("ticketgo.bookings", bookings, repo -> repo.countByStatus(status))
                    .description("Số đơn theo trạng thái")
                    .tag("status", status.name())
                    .register(registry);
        }
        Gauge.builder("ticketgo.revenue", bookings,
                        repo -> repo.sumTotalByStatus(BookingStatus.CONFIRMED).doubleValue())
                .description("Tổng tiền các đơn đã thanh toán (VND)")
                .baseUnit("vnd")
                .register(registry);
    }
}

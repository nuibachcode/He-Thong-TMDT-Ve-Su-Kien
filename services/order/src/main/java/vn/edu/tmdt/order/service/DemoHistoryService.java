package vn.edu.tmdt.order.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;
import vn.edu.tmdt.order.client.InventoryClient;
import vn.edu.tmdt.order.common.AppException;
import vn.edu.tmdt.order.config.RabbitConfig;
import vn.edu.tmdt.order.domain.Booking;
import vn.edu.tmdt.order.repository.BookingRepository;

/**
 * Builds the order history of the demo data set (past concerts, finished tours...) so a fresh
 * install does not look empty. Each booking goes through the same steps as a real purchase:
 * seats are held in inventory, the booking is confirmed, tickets with QR codes are issued and
 * order.confirmed is published so the AI service counts the sale. Only the timestamps are in
 * the past. Calling it again with the same keys changes nothing.
 */
@Service
public class DemoHistoryService {

    private static final Logger log = LoggerFactory.getLogger(DemoHistoryService.class);
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    public record DemoItem(Long refId, int quantity) {
    }

    /** status: CONFIRMED, CANCELLED or EXPIRED. checkedInAt only for confirmed bookings. */
    public record DemoBooking(String key, String bookingType, Long userId, List<DemoItem> items,
                              String contactName, String contactEmail, String contactPhone, String note,
                              Instant createdAt, String status, Instant checkedInAt) {
    }

    public record Result(int created, int skipped) {
    }

    private final BookingRepository bookings;
    private final InventoryClient inventory;
    private final RabbitTemplate rabbit;

    public DemoHistoryService(BookingRepository bookings, InventoryClient inventory, RabbitTemplate rabbit) {
        this.bookings = bookings;
        this.inventory = inventory;
        this.rabbit = rabbit;
    }

    public Result load(List<DemoBooking> rows) {
        int created = 0;
        int skipped = 0;
        for (DemoBooking row : rows) {
            String code = codeFor(row.key());
            if (bookings.findByCode(code).isPresent()) {
                skipped++;
                continue;
            }
            try {
                create(code, row);
            } catch (RuntimeException ex) {
                // Give the seats back so a retry with the same code starts clean.
                try {
                    inventory.release(code);
                } catch (RuntimeException releaseFailure) {
                    ex.addSuppressed(releaseFailure);
                }
                throw ex;
            }
            created++;
        }
        log.info("Lich su don demo: tao {} don, bo qua {} don da co", created, skipped);
        return new Result(created, skipped);
    }

    private void create(String code, DemoBooking row) {
        String refType = "EVENT".equals(row.bookingType()) ? "TICKET" : "SCHEDULE";
        List<InventoryClient.HoldItem> holdItems = row.items().stream()
                .map(item -> new InventoryClient.HoldItem(refType, item.refId(), item.quantity()))
                .toList();
        // The hold itself must expire in the future for inventory to accept it.
        InventoryClient.HoldResult held = inventory.hold(code, Instant.now().plus(10, ChronoUnit.MINUTES), holdItems);
        List<Booking.Item> items = held.items().stream()
                .map(line -> new Booking.Item(line.refId(), line.itemName(), line.quantity(), line.unitPrice(),
                        line.organizerId()))
                .toList();
        Instant createdAt = row.createdAt();
        Instant expiresAt = createdAt.plus(15, ChronoUnit.MINUTES);
        Booking booking = new Booking(code, row.userId(), row.bookingType(), items, BigDecimal.ZERO, null,
                row.contactName(), row.contactEmail(), row.contactPhone(), row.note(), createdAt, expiresAt);

        switch (row.status() == null ? "CONFIRMED" : row.status()) {
            case "CONFIRMED" -> {
                booking.confirm(createdAt.plus(3, ChronoUnit.MINUTES));
                bookings.saveAndFlush(booking);
                inventory.confirm(code);
                if (row.checkedInAt() != null) {
                    inventory.markCheckedIn(code, row.checkedInAt());
                }
                publishConfirmed(booking);
            }
            case "CANCELLED" -> {
                booking.cancel(createdAt.plus(2, ChronoUnit.HOURS));
                bookings.saveAndFlush(booking);
                inventory.release(code);
            }
            case "EXPIRED" -> {
                booking.expire(expiresAt);
                bookings.saveAndFlush(booking);
                inventory.release(code);
            }
            default -> throw AppException.badRequest("Trạng thái đơn demo không hợp lệ: " + row.status());
        }
    }

    private void publishConfirmed(Booking booking) {
        try {
            rabbit.convertAndSend(RabbitConfig.EXCHANGE, "order.confirmed",
                    BookingService.confirmedMessage(booking, "DEMO-" + booking.getCode(), "MOCK"));
        } catch (RuntimeException ex) {
            log.warn("Khong gui duoc order.confirmed cho don demo {}: {}", booking.getCode(), ex.getMessage());
        }
    }

    /** Same shape as real codes (TKT + 7 characters), derived from the key so reruns find it. */
    static String codeFor(String key) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder("TKT");
            for (int i = 0; i < 7; i++) {
                sb.append(ALPHABET.charAt((hash[i] & 0xFF) % ALPHABET.length()));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}

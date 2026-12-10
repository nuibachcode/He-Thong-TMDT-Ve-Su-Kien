package vn.edu.tmdt.order.domain;

import jakarta.persistence.Column;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "bookings")
public class Booking {

    public record Item(Long refId, String name, int quantity, BigDecimal unitPrice, Long organizerId) {
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 32)
    private String code;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false, length = 16)
    private String bookingType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private BookingStatus status;

    @Embedded
    private BookingPrice price;

    @OneToMany(mappedBy = "booking", cascade = CascadeType.PERSIST)
    @OrderBy("id ASC")
    private List<BookingItem> items = new ArrayList<>();

    private Long voucherId;

    @Column(length = 160)
    private String contactName;

    @Column(length = 160)
    private String contactEmail;

    @Column(length = 32)
    private String contactPhone;

    @Column(columnDefinition = "TEXT")
    private String note;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant confirmedAt;
    private Instant cancelledAt;
    private Instant expiresAt;

    protected Booking() {
    }

    public Booking(String code, Long userId, String bookingType, List<Item> items, BigDecimal discount,
                   Long voucherId, String contactName, String contactEmail, String contactPhone,
                   String note, Instant createdAt, Instant expiresAt) {
        if (!"EVENT".equals(bookingType) && !"TOUR".equals(bookingType)) {
            throw new IllegalArgumentException("Loại đơn không hợp lệ");
        }
        if (items.isEmpty()) {
            throw new IllegalArgumentException("Đơn hàng phải có ít nhất 1 vé");
        }
        if (!expiresAt.isAfter(createdAt)) {
            throw new IllegalArgumentException("Hạn giữ chỗ phải sau thời điểm tạo đơn");
        }
        this.code = code;
        this.userId = userId;
        this.bookingType = bookingType;
        this.status = BookingStatus.PENDING;
        this.voucherId = voucherId;
        this.contactName = contactName;
        this.contactEmail = contactEmail;
        this.contactPhone = contactPhone;
        this.note = note;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        String itemType = "EVENT".equals(bookingType) ? "TICKET" : "TOUR";
        for (Item item : items) {
            this.items.add(new BookingItem(this, itemType, item));
        }
        BigDecimal subtotal = this.items.stream().map(BookingItem::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        price = BookingPrice.of(subtotal, discount);
    }

    public boolean confirm(Instant now) {
        if (status == BookingStatus.CONFIRMED) {
            return false;
        }
        if (status != BookingStatus.PENDING) {
            throw new IllegalStateException("Đơn hàng không ở trạng thái chờ thanh toán");
        }
        if (hasExpired(now)) {
            throw new IllegalStateException("Đơn hàng đã hết thời gian giữ chỗ");
        }
        status = BookingStatus.CONFIRMED;
        confirmedAt = now;
        return true;
    }

    public boolean cancel(Instant now) {
        if (status == BookingStatus.CANCELLED || status == BookingStatus.EXPIRED) {
            return false;
        }
        status = BookingStatus.CANCELLED;
        cancelledAt = now;
        return true;
    }

    public boolean expire(Instant now) {
        if (status != BookingStatus.PENDING || !hasExpired(now)) {
            return false;
        }
        status = BookingStatus.EXPIRED;
        cancelledAt = now;
        return true;
    }

    private boolean hasExpired(Instant now) {
        return expiresAt != null && !now.isBefore(expiresAt);
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public Long getUserId() { return userId; }
    public String getBookingType() { return bookingType; }
    public BookingStatus getStatus() { return status; }
    public BookingPrice getPrice() { return price; }
    public Long getVoucherId() { return voucherId; }
    public String getContactName() { return contactName; }
    public String getContactEmail() { return contactEmail; }
    public String getContactPhone() { return contactPhone; }
    public String getNote() { return note; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getConfirmedAt() { return confirmedAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public List<BookingItem> getItems() { return List.copyOf(items); }
}

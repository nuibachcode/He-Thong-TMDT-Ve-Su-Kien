package vn.edu.tmdt.order.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;

@Entity
@Table(name = "booking_items")
public class BookingItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "booking_id", nullable = false)
    private Booking booking;

    @Column(nullable = false, length = 16)
    private String itemType;

    @Column(nullable = false)
    private Long refId;

    @Column(nullable = false, length = 300)
    private String itemName;

    @Column(nullable = false)
    private int quantity;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false)
    private Long organizerId;

    protected BookingItem() {
    }

    BookingItem(Booking booking, String itemType, Booking.Item item) {
        if (item.quantity() < 1 || item.unitPrice().signum() < 0) {
            throw new IllegalArgumentException("Số lượng hoặc đơn giá không hợp lệ");
        }
        this.booking = booking;
        this.itemType = itemType;
        this.refId = item.refId();
        this.itemName = item.name();
        this.quantity = item.quantity();
        this.unitPrice = item.unitPrice();
        this.amount = unitPrice.multiply(BigDecimal.valueOf(quantity));
        this.organizerId = item.organizerId() == null ? 0L : item.organizerId();
    }

    public Long getId() { return id; }
    public Long getRefId() { return refId; }
    public String getItemName() { return itemName; }
    public int getQuantity() { return quantity; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public BigDecimal getAmount() { return amount; }
    public Long getOrganizerId() { return organizerId; }
}

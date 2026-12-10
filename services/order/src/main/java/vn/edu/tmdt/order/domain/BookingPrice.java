package vn.edu.tmdt.order.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import java.math.RoundingMode;

@Embeddable
public record BookingPrice(
        @Column(nullable = false, precision = 12, scale = 2) BigDecimal subtotal,
        @Column(nullable = false, precision = 12, scale = 2) BigDecimal discountAmount,
        @Column(nullable = false, precision = 12, scale = 2) BigDecimal totalAmount) {

    public BookingPrice {
        subtotal = subtotal.setScale(2, RoundingMode.HALF_UP);
        discountAmount = discountAmount.setScale(2, RoundingMode.HALF_UP);
        totalAmount = totalAmount.setScale(2, RoundingMode.HALF_UP);
        if (subtotal.signum() < 0 || discountAmount.signum() < 0 || totalAmount.signum() < 0
                || subtotal.subtract(discountAmount).compareTo(totalAmount) != 0) {
            throw new IllegalArgumentException("Tong tien don hang khong hop le");
        }
    }

    public static BookingPrice of(BigDecimal subtotal, BigDecimal discount) {
        BigDecimal roundedSubtotal = subtotal.setScale(2, RoundingMode.HALF_UP);
        BigDecimal roundedDiscount = discount.setScale(2, RoundingMode.HALF_UP);
        return new BookingPrice(roundedSubtotal, roundedDiscount, roundedSubtotal.subtract(roundedDiscount));
    }
}

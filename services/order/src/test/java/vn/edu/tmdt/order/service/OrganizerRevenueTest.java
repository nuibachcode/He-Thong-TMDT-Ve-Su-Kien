package vn.edu.tmdt.order.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.junit.jupiter.api.Test;
import vn.edu.tmdt.order.domain.BookingPrice;

class OrganizerRevenueTest {

    @Test
    void singleOrganizerEarnsWhatTheCustomerPaid() {
        BookingPrice price = BookingPrice.of(new BigDecimal("1000000"), new BigDecimal("100000"));

        assertEquals(money("900000"), round(BookingService.afterDiscount(new BigDecimal("1000000"), price)));
    }

    @Test
    void discountIsSharedInProportionAndSharesAddUpToTheTotal() {
        BookingPrice price = BookingPrice.of(new BigDecimal("300000"), new BigDecimal("100000"));

        BigDecimal first = BookingService.afterDiscount(new BigDecimal("100000"), price);
        BigDecimal second = BookingService.afterDiscount(new BigDecimal("200000"), price);

        assertEquals(money("66666.67"), round(first));
        assertEquals(money("133333.33"), round(second));
        assertEquals(money("200000"), round(first.add(second)));
    }

    @Test
    void noVoucherMeansFullAmountAndNoItemsMeansZero() {
        BookingPrice price = BookingPrice.of(new BigDecimal("500000"), BigDecimal.ZERO);

        assertEquals(money("500000"), round(BookingService.afterDiscount(new BigDecimal("500000"), price)));
        assertEquals(BigDecimal.ZERO, BookingService.afterDiscount(BigDecimal.ZERO, price));
    }

    private static BigDecimal round(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal money(String value) {
        return new BigDecimal(value).setScale(2, RoundingMode.HALF_UP);
    }
}

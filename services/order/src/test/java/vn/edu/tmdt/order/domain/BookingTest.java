package vn.edu.tmdt.order.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class BookingTest {

    private static final Instant CREATED = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant DEADLINE = CREATED.plusSeconds(600);
    private static final Booking.Item LINE = new Booking.Item(10L, "Standard", 2, new BigDecimal("250000"), 20L);

    @Test
    void ownsLineItemsAndCalculatesItsPrice() {
        Booking booking = booking(List.of(LINE), new BigDecimal("50000"));

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(booking.getItems()).singleElement().satisfies(item ->
                assertThat(item.getAmount()).isEqualByComparingTo("500000"));
        assertThat(booking.getPrice()).isEqualTo(new BookingPrice(
                new BigDecimal("500000"), new BigDecimal("50000"), new BigDecimal("450000")));
    }

    @Test
    void rejectsEmptyBookingsAndDiscountsAboveSubtotal() {
        assertThatIllegalArgumentException().isThrownBy(() -> booking(List.of(), BigDecimal.ZERO));
        assertThatIllegalArgumentException().isThrownBy(() -> booking(List.of(LINE), new BigDecimal("500001")));
    }

    @Test
    void confirmsOnceBeforeDeadline() {
        Booking booking = booking(List.of(LINE), BigDecimal.ZERO);
        Instant confirmedAt = DEADLINE.minusSeconds(1);

        assertThat(booking.confirm(confirmedAt)).isTrue();
        assertThat(booking.confirm(DEADLINE.plusSeconds(1))).isFalse();
        assertThat(booking.expire(DEADLINE)).isFalse();
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(booking.getConfirmedAt()).isEqualTo(confirmedAt);
    }

    @Test
    void rejectsConfirmationAtDeadlineAndExpiresOnlyOnce() {
        Booking booking = booking(List.of(LINE), BigDecimal.ZERO);

        assertThat(booking.expire(DEADLINE.minusSeconds(1))).isFalse();
        assertThatIllegalStateException().isThrownBy(() -> booking.confirm(DEADLINE));
        assertThat(booking.expire(DEADLINE)).isTrue();
        assertThat(booking.expire(DEADLINE.plusSeconds(1))).isFalse();
        assertThat(booking.cancel(DEADLINE.plusSeconds(1))).isFalse();
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.EXPIRED);
    }

    @Test
    void cancellationPreservesItsTerminalState() {
        Booking booking = booking(List.of(LINE), BigDecimal.ZERO);
        booking.confirm(CREATED.plusSeconds(1));

        assertThat(booking.cancel(CREATED.plusSeconds(2))).isTrue();
        assertThat(booking.cancel(CREATED.plusSeconds(3))).isFalse();
        assertThatIllegalStateException().isThrownBy(() -> booking.confirm(CREATED.plusSeconds(4)));
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
    }

    private Booking booking(List<Booking.Item> items, BigDecimal discount) {
        return new Booking("TKTDEMO", 1L, "EVENT", items, discount,
                null, "Demo", "test@example.com", null, null, CREATED, DEADLINE);
    }
}

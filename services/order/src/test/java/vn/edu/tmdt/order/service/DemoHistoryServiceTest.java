package vn.edu.tmdt.order.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import vn.edu.tmdt.order.client.InventoryClient;
import vn.edu.tmdt.order.domain.Booking;
import vn.edu.tmdt.order.domain.BookingStatus;
import vn.edu.tmdt.order.repository.BookingRepository;

class DemoHistoryServiceTest {

    private final BookingRepository bookings = mock(BookingRepository.class);
    private final InventoryClient inventory = mock(InventoryClient.class);
    private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
    private final DemoHistoryService service = new DemoHistoryService(bookings, inventory, rabbit);

    private static final Instant BOOKED = Instant.parse("2026-11-20T02:00:00Z");
    private static final Instant GATE = Instant.parse("2026-12-02T12:40:00Z");

    @Test
    void pastBookingGoesThroughHoldConfirmAndCheckIn() {
        when(bookings.findByCode(anyString())).thenReturn(Optional.empty());
        when(inventory.hold(anyString(), any(), anyList())).thenAnswer(inv -> new InventoryClient.HoldResult(
                inv.getArgument(0), List.of(new InventoryClient.HoldLine("TICKET", 11L, "Đêm nhạc - VIP", 2,
                        new BigDecimal("500000"), new BigDecimal("1000000"), 2L)), new BigDecimal("1000000")));

        DemoHistoryService.Result result = service.load(List.of(row("CONFIRMED", GATE)));

        assertEquals(1, result.created());
        ArgumentCaptor<Booking> saved = ArgumentCaptor.forClass(Booking.class);
        verify(bookings).saveAndFlush(saved.capture());
        Booking booking = saved.getValue();
        assertEquals(BookingStatus.CONFIRMED, booking.getStatus());
        assertEquals(BOOKED, booking.getCreatedAt());
        assertTrue(booking.getConfirmedAt().isAfter(BOOKED));
        assertTrue(booking.getCode().matches("TKT[A-Z2-9]{7}"), booking.getCode());
        verify(inventory).confirm(booking.getCode());
        verify(inventory).markCheckedIn(booking.getCode(), GATE);
        verify(rabbit).convertAndSend(anyString(), eq("order.confirmed"), anyString());
    }

    @Test
    void cancelledAttemptGivesTheSeatsBack() {
        when(bookings.findByCode(anyString())).thenReturn(Optional.empty());
        when(inventory.hold(anyString(), any(), anyList())).thenAnswer(inv -> new InventoryClient.HoldResult(
                inv.getArgument(0), List.of(new InventoryClient.HoldLine("TICKET", 11L, "Đêm nhạc - VIP", 1,
                        new BigDecimal("500000"), new BigDecimal("500000"), 2L)), new BigDecimal("500000")));

        service.load(List.of(row("CANCELLED", null)));

        ArgumentCaptor<Booking> saved = ArgumentCaptor.forClass(Booking.class);
        verify(bookings).saveAndFlush(saved.capture());
        assertEquals(BookingStatus.CANCELLED, saved.getValue().getStatus());
        verify(inventory).release(saved.getValue().getCode());
        verify(inventory, never()).confirm(anyString());
    }

    @Test
    void runningAgainCreatesNothing() {
        when(bookings.findByCode(DemoHistoryService.codeFor("event:a:7:CONFIRMED")))
                .thenReturn(Optional.of(mock(Booking.class)));

        DemoHistoryService.Result result = service.load(List.of(row("CONFIRMED", GATE)));

        assertEquals(0, result.created());
        assertEquals(1, result.skipped());
        verify(inventory, never()).hold(anyString(), any(), anyList());
    }

    private static DemoHistoryService.DemoBooking row(String status, Instant checkedInAt) {
        return new DemoHistoryService.DemoBooking("event:a:7:" + ("CANCELLED".equals(status) ? "CANCELLED" : "CONFIRMED"),
                "EVENT", 7L, List.of(new DemoHistoryService.DemoItem(11L, 2)), "Nguyễn Minh Anh",
                "minhanh.nguyen@demo.vn", "0901234567", null, BOOKED, status, checkedInAt);
    }
}

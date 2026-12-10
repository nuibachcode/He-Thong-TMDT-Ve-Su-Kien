package vn.edu.tmdt.inventory.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.repository.query.parser.PartTree;
import org.springframework.http.HttpStatus;
import vn.edu.tmdt.inventory.common.AppException;
import vn.edu.tmdt.inventory.domain.Hold;
import vn.edu.tmdt.inventory.domain.Ticket;
import vn.edu.tmdt.inventory.repository.HoldRepository;
import vn.edu.tmdt.inventory.repository.StockRepository;
import vn.edu.tmdt.inventory.repository.TicketRepository;

class InventoryServiceTest {

    private static final String LEGACY_PAYLOAD = "TICKET|TKT1|42|Đêm nhạc - VIP";

    private final StockRepository stocks = mock(StockRepository.class);
    private final HoldRepository holds = mock(HoldRepository.class);
    private final TicketRepository tickets = mock(TicketRepository.class);
    private InventoryService service;

    @BeforeEach
    void setUp() {
        service = new InventoryService(stocks, holds, tickets, mock(QrService.class),
                mock(StringRedisTemplate.class));
    }

    @Test
    void releaseRejectsCheckedInTicketBeforeAnyChange() {
        Hold hold = hold();
        Ticket ticket = ticket();
        ticket.checkedInAt = Instant.now();
        when(holds.findByBookingCodeOrderByIdAsc("TKT1")).thenReturn(List.of(hold));
        when(tickets.findLockedByBookingCodeOrderByIdAsc("TKT1")).thenReturn(List.of(ticket));

        AppException error = assertThrows(AppException.class, () -> service.release("TKT1"));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("CONFIRMED", hold.status);
        verifyNoInteractions(stocks);
        verify(tickets, never()).deleteByBookingCode("TKT1");
    }

    @Test
    void releaseReturnsStockWhenNoTicketWasCheckedIn() {
        Hold hold = hold();
        when(holds.findByBookingCodeOrderByIdAsc("TKT1")).thenReturn(List.of(hold));
        when(tickets.findLockedByBookingCodeOrderByIdAsc("TKT1")).thenReturn(List.of(ticket()));

        service.release("TKT1");

        assertEquals("RELEASED", hold.status);
        verify(stocks).release("TICKET", 11L, 2);
        verify(tickets).deleteByBookingCode("TKT1");
    }

    @Test
    void qrPayloadChecksInExactlyOnce() {
        Ticket ticket = ticket();
        when(tickets.findByBookingCodeAndQrPayloadStartingWith("TKT1", "TICKET|TKT1|42|"))
                .thenReturn(Optional.of(ticket));

        // The item name may be decoded differently by a scanner, only the prefix identifies the ticket.
        service.checkinByQr("TICKET|TKT1|42|Dem nhac ??", "TKT1", 2L);
        assertNotNull(ticket.checkedInAt);

        AppException error = assertThrows(AppException.class,
                () -> service.checkinByQr(LEGACY_PAYLOAD, null, 2L));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
    }

    @Test
    void qrPayloadKeepsOwnershipCheck() {
        Ticket ticket = ticket();
        when(tickets.findByBookingCodeAndQrPayloadStartingWith("TKT1", "TICKET|TKT1|42|"))
                .thenReturn(Optional.of(ticket));

        AppException error = assertThrows(AppException.class,
                () -> service.checkinByQr(LEGACY_PAYLOAD, "TKT1", 99L));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
    }

    @Test
    void qrPayloadRejectsMalformedOrMismatchedInput() {
        for (String payload : List.of("TICKET|TKT1", "OTHER|TKT1|42|x", "TICKET||42|x", "TICKET|TKT1|4a|x")) {
            AppException error = assertThrows(AppException.class, () -> service.checkinByQr(payload, null, 2L));
            assertEquals(HttpStatus.BAD_REQUEST, error.getStatus(), payload);
        }
        AppException error = assertThrows(AppException.class,
                () -> service.checkinByQr(LEGACY_PAYLOAD, "TKT2", 2L));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        verifyNoInteractions(tickets);
    }

    @Test
    void derivedTicketQueriesMatchEntityProperties() {
        assertNotNull(new PartTree("findLockedByBookingCodeOrderByIdAsc", Ticket.class));
        assertNotNull(new PartTree("findByBookingCodeAndQrPayloadStartingWith", Ticket.class));
    }

    private static Hold hold() {
        Hold hold = new Hold();
        hold.bookingCode = "TKT1";
        hold.refType = "TICKET";
        hold.refId = 11L;
        hold.quantity = 2;
        hold.status = "CONFIRMED";
        return hold;
    }

    private static Ticket ticket() {
        Ticket ticket = new Ticket();
        ticket.id = 1L;
        ticket.bookingCode = "TKT1";
        ticket.organizerId = 2L;
        ticket.qrPayload = LEGACY_PAYLOAD;
        return ticket;
    }
}

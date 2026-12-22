package vn.edu.tmdt.order.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.repository.query.parser.PartTree;
import org.springframework.http.HttpStatus;
import vn.edu.tmdt.order.client.CatalogClient;
import vn.edu.tmdt.order.client.IdentityClient;
import vn.edu.tmdt.order.client.InventoryClient;
import vn.edu.tmdt.order.common.AppException;
import vn.edu.tmdt.order.domain.Booking;
import vn.edu.tmdt.order.domain.BookingStatus;
import vn.edu.tmdt.order.repository.BookingRepository;
import vn.edu.tmdt.order.repository.VoucherRepository;

class BookingServiceTest {

    private static final Instant FUTURE = Instant.now().plus(10, ChronoUnit.DAYS);
    private static final Instant PAST = Instant.now().minus(1, ChronoUnit.DAYS);

    private final BookingRepository bookings = mock(BookingRepository.class);
    private final VoucherRepository vouchers = mock(VoucherRepository.class);
    private final InventoryClient inventory = mock(InventoryClient.class);
    private final CatalogClient catalog = mock(CatalogClient.class);
    private BookingService service;

    @BeforeEach
    void setUp() {
        service = new BookingService(bookings, vouchers, inventory, catalog, mock(IdentityClient.class),
                mock(RabbitTemplate.class), mock(NotificationService.class));
    }

    @Test
    void createRejectsStartedItemWithoutHolding() {
        when(catalog.items("TICKET", List.of(11L))).thenReturn(List.of(meta("TICKET", 11L, "PUBLISHED", PAST)));

        AppException error = assertThrows(AppException.class, () -> service.create(7L, "a@demo.vn", "EVENT",
                List.of(new BookingService.ItemInput(11L, 1)), null, null, null, null, null));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verifyNoInteractions(inventory);
    }

    @Test
    void cancelRejectsConfirmedBookingWhoseItemHasStarted() {
        Booking booking = stored("EVENT", true);
        when(catalog.items("TICKET", List.of(11L))).thenReturn(List.of(meta("TICKET", 11L, "PUBLISHED", PAST)));

        assertCancelRejected(booking);
    }

    @Test
    void cancelRejectsDepartedTourSchedule() {
        Booking booking = stored("TOUR", true);
        when(catalog.items("SCHEDULE", List.of(11L)))
                .thenReturn(List.of(meta("SCHEDULE", 11L, "PUBLISHED", PAST)));

        assertCancelRejected(booking);
    }

    @Test
    void cancelRejectsConfirmedBookingWhenMetadataIsMissing() {
        Booking booking = stored("EVENT", true);
        when(catalog.items("TICKET", List.of(11L))).thenReturn(List.of());

        assertCancelRejected(booking);
    }

    @Test
    void cancelAllowsStartedItemWhenContentWasCancelled() {
        stored("EVENT", true);
        when(catalog.items("TICKET", List.of(11L))).thenReturn(List.of(meta("TICKET", 11L, "CANCELLED", PAST)));

        assertEquals("CANCELLED", service.cancel(7L, "TKT1").status());
        verify(inventory).release("TKT1");
        verify(vouchers).releaseUsage(5L);
    }

    @Test
    void cancelAllowsUpcomingConfirmedBooking() {
        stored("EVENT", true);
        when(catalog.items("TICKET", List.of(11L))).thenReturn(List.of(meta("TICKET", 11L, "PUBLISHED", FUTURE)));

        assertEquals("CANCELLED", service.cancel(7L, "TKT1").status());
        verify(inventory).release("TKT1");
    }

    @Test
    void cancelOfPendingBookingDoesNotConsultCatalog() {
        stored("EVENT", false);

        assertEquals("CANCELLED", service.cancel(7L, "TKT1").status());
        verifyNoInteractions(catalog);
        verify(inventory).release("TKT1");
        verify(vouchers, never()).releaseUsage(any());
    }

    @Test
    void cancelIsIdempotentForCancelledBooking() {
        Booking booking = stored("EVENT", true);
        booking.cancel(Instant.now());

        assertEquals("CANCELLED", service.cancel(7L, "TKT1").status());
        verifyNoInteractions(catalog, inventory, vouchers);
    }

    @Test
    void purchasedOnlyCountsConfirmedBookings() {
        when(bookings.existsByUserIdAndBookingTypeAndStatusAndItemsRefIdIn(7L, "EVENT", BookingStatus.CONFIRMED,
                List.of(11L))).thenReturn(true);

        assertTrue(service.hasPurchased(7L, "EVENT", List.of(11L)));
        assertFalse(service.hasPurchased(7L, "EVENT", List.of()));
    }

    @Test
    void derivedPurchaseQueryMatchesEntityProperties() {
        assertNotNull(new PartTree("existsByUserIdAndBookingTypeAndStatusAndItemsRefIdIn", Booking.class));
    }

    @Test
    void expiryContinuesWhenOneReleaseFails() {
        Booking stuck = overdue("TKT1");
        Booking other = overdue("TKT2");
        when(bookings.findByStatusAndExpiresAtLessThanEqualOrderById(eq(BookingStatus.PENDING), any()))
                .thenReturn(List.of(stuck, other));
        doThrow(AppException.conflict("checked in")).when(inventory).release("TKT1");

        service.expireBookings();

        assertEquals(BookingStatus.PENDING, stuck.getStatus());
        assertEquals(BookingStatus.EXPIRED, other.getStatus());
        verify(inventory).release("TKT2");
    }

    @Test
    void cancelExplainsThatDeletedContentNeedsSupport() {
        stored("EVENT", true);
        when(catalog.items("TICKET", List.of(11L))).thenReturn(List.of());

        AppException error = assertThrows(AppException.class, () -> service.cancel(7L, "TKT1"));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertTrue(error.getMessage().contains("không còn tồn tại"));
    }

    @Test
    void createRejectsOverflowingTotalAndReleasesHold() {
        when(catalog.items("TICKET", List.of(11L))).thenReturn(List.of(meta("TICKET", 11L, "PUBLISHED", FUTURE)));
        BigDecimal price = new BigDecimal("9999999999");
        BigDecimal total = price.multiply(BigDecimal.valueOf(2));
        when(inventory.hold(anyString(), any(), anyList())).thenReturn(new InventoryClient.HoldResult("TKT1",
                List.of(new InventoryClient.HoldLine("TICKET", 11L, "Item", 2, price, total, 2L)), total));

        AppException error = assertThrows(AppException.class, () -> service.create(7L, "a@demo.vn", "EVENT",
                List.of(new BookingService.ItemInput(11L, 2)), null, null, null, null, null));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        verify(inventory).release(anyString());
        verify(bookings, never()).saveAndFlush(any());
    }

    private static Booking overdue(String code) {
        Instant created = Instant.now().minusSeconds(1200);
        return new Booking(code, 7L, "EVENT",
                List.of(new Booking.Item(11L, "Item", 1, new BigDecimal("100"), 2L)), BigDecimal.ZERO, null,
                "A", "a@demo.vn", null, null, created, created.plusSeconds(600));
    }

    private void assertCancelRejected(Booking booking) {
        AppException error = assertThrows(AppException.class, () -> service.cancel(7L, "TKT1"));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals(BookingStatus.CONFIRMED, booking.getStatus());
        verifyNoInteractions(inventory, vouchers);
    }

    private Booking stored(String bookingType, boolean confirmed) {
        Instant now = Instant.now();
        Booking booking = new Booking("TKT1", 7L, bookingType,
                List.of(new Booking.Item(11L, "Item", 1, new BigDecimal("100"), 2L)), BigDecimal.ZERO, 5L,
                "A", "a@demo.vn", null, null, now, now.plusSeconds(600));
        if (confirmed) {
            booking.confirm(now);
        }
        when(bookings.findLockedByCodeAndUserId("TKT1", 7L)).thenReturn(Optional.of(booking));
        return booking;
    }

    private static CatalogClient.ItemMeta meta(String refType, Long refId, String status, Instant startsAt) {
        return new CatalogClient.ItemMeta(refType, refId, "Item", new BigDecimal("100"), 4, 2L, 1L, "Content",
                status, startsAt, "content-slug");
    }
}

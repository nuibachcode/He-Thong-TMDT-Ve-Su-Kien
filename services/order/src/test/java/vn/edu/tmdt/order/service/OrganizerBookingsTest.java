package vn.edu.tmdt.order.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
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
import vn.edu.tmdt.order.repository.BookingRepository;
import vn.edu.tmdt.order.repository.VoucherRepository;

/** Organizers see only their own lines of a booking, plus how to contact the buyer. */
class OrganizerBookingsTest {

    private static final long ORGANIZER = 2L;
    private static final long OTHER = 3L;

    private final BookingRepository bookings = mock(BookingRepository.class);
    private final InventoryClient inventory = mock(InventoryClient.class);
    private BookingService service;
    private Booking mixed;

    @BeforeEach
    void setUp() {
        service = new BookingService(bookings, mock(VoucherRepository.class), inventory, mock(CatalogClient.class),
                mock(IdentityClient.class), mock(RabbitTemplate.class), mock(NotificationService.class));
        Instant now = Instant.now();
        // 300k subtotal, 30k voucher: this organizer sold 100k of it, another organizer 200k.
        mixed = new Booking("TKTMIX", 7L, "EVENT", List.of(
                new Booking.Item(11L, "Vé VIP", 1, new BigDecimal("100000"), ORGANIZER),
                new Booking.Item(12L, "Vé khác", 2, new BigDecimal("100000"), OTHER)),
                new BigDecimal("30000"), null, "Nguyễn An", "an@demo.vn", "0901234567", "Cần ghế gần lối đi",
                now, now.plusSeconds(600));
        mixed.confirm(now);
        when(bookings.findDistinctByItemsOrganizerIdOrderByCreatedAtDesc(ORGANIZER)).thenReturn(List.of(mixed));
        when(bookings.findByCode("TKTMIX")).thenReturn(Optional.of(mixed));
        when(inventory.tickets("TKTMIX")).thenReturn(List.of(
                new InventoryClient.TicketView(1L, "Vé VIP", 1, "qr-a", now, ORGANIZER),
                new InventoryClient.TicketView(2L, "Vé khác", 2, "qr-b", null, OTHER)));
    }

    @Test
    void listShowsBuyerContactAndOnlyTheOrganizersShare() {
        List<BookingService.OrgBooking> rows = service.organizerBookings(ORGANIZER, null, null);

        assertEquals(1, rows.size());
        BookingService.OrgBooking row = rows.get(0);
        assertEquals("Nguyễn An", row.contactName());
        assertEquals("0901234567", row.contactPhone());
        assertEquals("Vé VIP × 1", row.itemSummary());
        assertEquals(1, row.quantity());
        assertEquals(new BigDecimal("90000.00"), row.totalAmount());
    }

    @Test
    void listCanBeFilteredByStatusAndSearch() {
        assertEquals(1, service.organizerBookings(ORGANIZER, "confirmed", "0901").size());
        assertEquals(0, service.organizerBookings(ORGANIZER, "PENDING", null).size());
        assertEquals(0, service.organizerBookings(ORGANIZER, null, "Vé khác").size());
    }

    @Test
    void detailListsOnlyTheOrganizersTicketsWithoutQrImages() {
        BookingService.OrgBookingDetail detail = service.organizerBooking(ORGANIZER, "TKTMIX");

        assertEquals(1, detail.items().size());
        assertEquals("Vé VIP", detail.items().get(0).itemName());
        assertEquals(1, detail.tickets().size());
        assertNotNull(detail.tickets().get(0).checkedInAt());
        assertEquals("Cần ghế gần lối đi", detail.note());
    }

    @Test
    void anotherOrganizersBookingIsNotFound() {
        AppException error = assertThrows(AppException.class, () -> service.organizerBooking(99L, "TKTMIX"));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatus());
    }

    @Test
    void adminSeesTheWholeBookingAndEveryTicket() {
        when(bookings.findTop300ByOrderByCreatedAtDesc()).thenReturn(List.of(mixed));

        BookingService.AdminBooking row = service.adminBookings("CONFIRMED", "an@demo").get(0);
        assertEquals(new BigDecimal("270000.00"), row.totalAmount().setScale(2));
        assertEquals(7L, row.userId());

        BookingService.AdminBookingDetail detail = service.adminBooking("TKTMIX");
        assertEquals(2, detail.items().size());
        assertEquals(2, detail.tickets().size());
        assertNull(detail.tickets().get(1).checkedInAt());
    }

    @Test
    void derivedQueriesMatchEntityProperties() {
        assertNotNull(new PartTree("findDistinctByItemsOrganizerIdOrderByCreatedAtDesc", Booking.class));
        assertNotNull(new PartTree("findTop300ByOrderByCreatedAtDesc", Booking.class));
    }
}

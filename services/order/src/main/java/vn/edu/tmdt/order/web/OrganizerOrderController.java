package vn.edu.tmdt.order.web;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.tmdt.order.common.ApiResponse;
import vn.edu.tmdt.order.service.BookingService;

/** Orders for the signed-in organizer's own events and tours (the gateway admits ORGANIZER only). */
@RestController
@RequestMapping("/api/organizer")
public class OrganizerOrderController {

    private final BookingService bookings;

    public OrganizerOrderController(BookingService bookings) {
        this.bookings = bookings;
    }

    @GetMapping("/bookings")
    public ApiResponse<List<BookingService.OrgBooking>> bookings(
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q) {
        return ApiResponse.ok(bookings.organizerBookings(userId, status, q));
    }

    @GetMapping("/bookings/{code}")
    public ApiResponse<BookingService.OrgBookingDetail> booking(
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @PathVariable String code) {
        return ApiResponse.ok(bookings.organizerBooking(userId, code));
    }

    @GetMapping("/stats/overview")
    public ApiResponse<BookingService.OrgStats> stats(
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        return ApiResponse.ok(bookings.organizerStats(userId));
    }
}

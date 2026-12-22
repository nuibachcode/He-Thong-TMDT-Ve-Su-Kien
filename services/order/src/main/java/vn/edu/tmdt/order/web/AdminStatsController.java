package vn.edu.tmdt.order.web;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.tmdt.order.common.ApiResponse;
import vn.edu.tmdt.order.service.BookingService;

@RestController
@RequestMapping("/api/admin")
public class AdminStatsController {

    private final BookingService bookings;

    public AdminStatsController(BookingService bookings) {
        this.bookings = bookings;
    }

    @GetMapping("/stats/overview")
    public ApiResponse<BookingService.AdminStats> stats() {
        return ApiResponse.ok(bookings.adminStats());
    }

    @GetMapping("/bookings")
    public ApiResponse<List<BookingService.AdminBooking>> bookings(@RequestParam(required = false) String status,
                                                                  @RequestParam(required = false) String q) {
        return ApiResponse.ok(bookings.adminBookings(status, q));
    }

    @GetMapping("/bookings/{code}")
    public ApiResponse<BookingService.AdminBookingDetail> booking(@PathVariable String code) {
        return ApiResponse.ok(bookings.adminBooking(code));
    }
}

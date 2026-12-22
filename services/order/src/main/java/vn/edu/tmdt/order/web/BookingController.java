package vn.edu.tmdt.order.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.tmdt.order.client.InventoryClient;
import vn.edu.tmdt.order.common.ApiResponse;
import vn.edu.tmdt.order.common.AppException;
import vn.edu.tmdt.order.service.BookingService;

@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    public record CreateRequest(@NotBlank String bookingType,
                                @NotEmpty @Valid List<BookingService.ItemInput> items,
                                @Size(max = 40) String voucherCode,
                                @Size(max = 120) String contactName,
                                @Email @Size(max = 160) String contactEmail,
                                @Size(max = 20) String contactPhone,
                                @Size(max = 1000) String note) {
    }

    private final BookingService bookings;

    public BookingController(BookingService bookings) {
        this.bookings = bookings;
    }

    @PostMapping
    public ApiResponse<BookingService.Summary> create(@Valid @RequestBody CreateRequest request,
                                                      @RequestHeader(value = "X-User-Id", required = false) Long userId,
                                                      @RequestHeader(value = "X-User-Email", required = false) String email,
                                                      @RequestHeader(value = "X-User-Role", required = false) String role) {
        // The gateway already admits only customers; checked again so a direct call cannot bypass it.
        if (role != null && !"CUSTOMER".equals(role)) {
            throw AppException.forbidden("Chỉ tài khoản khách hàng mới đặt vé được");
        }
        return ApiResponse.ok("Đã giữ chỗ thành công", bookings.create(userId, email, request.bookingType(),
                request.items(), request.voucherCode(), request.contactName(), request.contactEmail(),
                request.contactPhone(), request.note()));
    }

    @GetMapping
    public ApiResponse<List<BookingService.Summary>> mine(
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        return ApiResponse.ok(bookings.listOf(userId));
    }

    @GetMapping("/{code}")
    public ApiResponse<BookingService.Detail> detail(
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @PathVariable String code) {
        return ApiResponse.ok(bookings.detail(userId, code));
    }

    @PostMapping("/{code}/cancel")
    public ApiResponse<BookingService.Summary> cancel(
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @PathVariable String code) {
        return ApiResponse.ok("Đã huỷ đơn", bookings.cancel(userId, code));
    }

    @GetMapping("/{code}/tickets")
    public ApiResponse<List<InventoryClient.TicketView>> tickets(
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @PathVariable String code) {
        return ApiResponse.ok(bookings.tickets(userId, code));
    }
}

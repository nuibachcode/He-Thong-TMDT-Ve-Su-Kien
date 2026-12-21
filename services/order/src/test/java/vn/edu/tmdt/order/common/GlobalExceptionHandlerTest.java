package vn.edu.tmdt.order.common;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.edu.tmdt.order.service.BookingService;
import vn.edu.tmdt.order.web.BookingController;

class GlobalExceptionHandlerTest {

    private static final String ITEMS = "\"items\":[{\"refId\":1,\"quantity\":1}]";

    private final BookingService bookings = mock(BookingService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new BookingController(bookings))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void invalidBookingBodiesReturnBadRequestInVietnamese() throws Exception {
        assertRejected("{\"bookingType\":\"EVENT\",\"items\":[]}", "Đơn hàng phải có ít nhất 1 vé");
        assertRejected("{\"bookingType\":\"\"," + ITEMS + "}", "Loại đơn không hợp lệ");
        assertRejected("{\"bookingType\":\"EVENT\"," + ITEMS + ",\"contactEmail\":\"x\"}",
                "Email liên hệ không hợp lệ");
        assertRejected("{\"bookingType\":\"EVENT\"," + ITEMS + ",\"contactName\":\"" + "A".repeat(121) + "\"}",
                "Họ tên liên hệ tối đa 120 ký tự");
        assertRejected("{\"bookingType\":\"EVENT\"," + ITEMS + ",\"contactPhone\":\"" + "9".repeat(21) + "\"}",
                "Số điện thoại liên hệ tối đa 20 ký tự");
        assertRejected("{", "Dữ liệu gửi lên không hợp lệ");
        assertRejected("{\"bookingType\":\"EVENT\",\"items\":\"x\"}", "Dữ liệu gửi lên không hợp lệ");
        verifyNoInteractions(bookings);
    }

    @Test
    void wrongContentTypeAndMethodAreNotServerErrors() throws Exception {
        mvc.perform(post("/api/bookings").contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.message").value("Định dạng dữ liệu không được hỗ trợ"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/bookings"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.message").value("Thao tác này không được hỗ trợ"));
    }

    @Test
    void mistypedHeaderReturnsBadRequest() throws Exception {
        mvc.perform(get("/api/bookings").header("X-User-Id", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
    }

    private void assertRejected(String body, String message) throws Exception {
        mvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.message").value(message));
    }
}

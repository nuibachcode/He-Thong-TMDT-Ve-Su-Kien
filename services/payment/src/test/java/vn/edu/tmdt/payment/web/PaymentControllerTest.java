package vn.edu.tmdt.payment.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import vn.edu.tmdt.payment.service.PaymentService;
import vn.edu.tmdt.payment.service.PaymentService.CallbackOutcome;
import vn.edu.tmdt.payment.service.PaymentService.CallbackResult;

class PaymentControllerTest {

    @Test
    void clientIpUsesFirstForwardedEntryThenPeerThenLoopback() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.5");
        assertEquals("10.0.0.5", PaymentController.clientIp(request));

        request.addHeader("X-Forwarded-For", "203.0.113.9, 10.0.0.1");
        assertEquals("203.0.113.9", PaymentController.clientIp(request));

        MockHttpServletRequest garbage = new MockHttpServletRequest();
        garbage.addHeader("X-Forwarded-For", "<script>");
        garbage.setRemoteAddr("not an ip");
        assertEquals("127.0.0.1", PaymentController.clientIp(garbage));
    }

    @Test
    void ipnMapsOutcomesToVnpayCodesAndNeverThrows() {
        PaymentService service = mock(PaymentService.class);
        PaymentController controller = new PaymentController(service);
        Map<CallbackOutcome, String> expected = Map.of(
                CallbackOutcome.CONFIRMED, "00",
                CallbackOutcome.ALREADY_CONFIRMED, "02",
                CallbackOutcome.FAILED, "00",
                CallbackOutcome.CANCELLED, "00",
                CallbackOutcome.NOT_FOUND, "01",
                CallbackOutcome.INVALID_AMOUNT, "04",
                CallbackOutcome.INVALID_SIGNATURE, "97",
                CallbackOutcome.PAID_UNCONFIRMED, "99",
                CallbackOutcome.BUSY, "99");
        expected.forEach((outcome, code) -> {
            when(service.handleVnpayCallback(any())).thenReturn(new CallbackResult(outcome, "TG-1", null));
            assertEquals(code, controller.vnpayIpn(Map.of()).get("RspCode"), outcome.name());
        });

        when(service.handleVnpayCallback(any())).thenThrow(new IllegalStateException("boom"));
        assertEquals("99", controller.vnpayIpn(Map.of()).get("RspCode"));
    }
}

package vn.edu.tmdt.payment.web;

import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.tmdt.payment.common.ApiResponse;
import vn.edu.tmdt.payment.service.PaymentService;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private static final Logger log = LoggerFactory.getLogger(PaymentController.class);
    private static final Pattern IP_ADDRESS = Pattern.compile("[0-9a-fA-F:.]{7,45}");
    private static final String FALLBACK_IP = "127.0.0.1";

    private final PaymentService payments;

    public PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    @PostMapping("/{code}/pay")
    public ApiResponse<PaymentService.PaymentView> pay(
            @PathVariable String code,
            @RequestParam(required = false, defaultValue = "MOCK") String method,
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @RequestHeader(value = "X-User-Email", required = false) String email,
            HttpServletRequest request) {
        PaymentService.PaymentView view = payments.pay(code, userId, email, method, clientIp(request));
        return ApiResponse.ok(view.redirectUrl() != null
                ? "Chuyển sang cổng thanh toán" : "Thanh toán thành công", view);
    }

    @GetMapping("/methods")
    public ApiResponse<List<PaymentService.MethodView>> methods() {
        return ApiResponse.ok(payments.methods());
    }

    @GetMapping("/mock-return")
    public ApiResponse<PaymentService.PaymentView> mockReturn(@RequestParam String txnRef) {
        return ApiResponse.ok(payments.mockReturn(txnRef));
    }

    /** The customer coming back from VNPay; the frontend page forwards the raw query string. */
    @GetMapping("/vnpay/return")
    public ApiResponse<PaymentService.ReturnView> vnpayReturn(@RequestParam Map<String, String> params) {
        PaymentService.ReturnView view = payments.returnView(payments.handleVnpayCallback(params));
        return ApiResponse.ok(view.message(), view);
    }

    /** Server-to-server notification: always HTTP 200, the outcome is in RspCode. */
    @GetMapping("/vnpay/ipn")
    public Map<String, String> vnpayIpn(@RequestParam Map<String, String> params) {
        try {
            return switch (payments.handleVnpayCallback(params).outcome()) {
                case CONFIRMED -> ipn("00", "Confirm Success");
                case ALREADY_CONFIRMED -> ipn("02", "Order already confirmed");
                case FAILED, CANCELLED -> ipn("00", "Confirm Success");
                // Asking VNPay to retry gives the order service another chance to accept the payment.
                case PAID_UNCONFIRMED, BUSY -> ipn("99", "Unknown error");
                case NOT_FOUND -> ipn("01", "Order not found");
                case INVALID_AMOUNT -> ipn("04", "Invalid amount");
                case INVALID_SIGNATURE -> ipn("97", "Invalid signature");
            };
        } catch (RuntimeException ex) {
            log.error("Loi xu ly IPN VNPay: {}", ex.toString());
            return ipn("99", "Unknown error");
        }
    }

    private static Map<String, String> ipn(String code, String message) {
        Map<String, String> body = new LinkedHashMap<>();
        body.put("RspCode", code);
        body.put("Message", message);
        return body;
    }

    /** First X-Forwarded-For entry when it looks like an address, else the socket peer, else loopback. */
    static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null) {
            String first = forwarded.split(",")[0].trim();
            if (IP_ADDRESS.matcher(first).matches()) {
                return first;
            }
        }
        String remote = request.getRemoteAddr();
        return remote != null && IP_ADDRESS.matcher(remote).matches() ? remote : FALLBACK_IP;
    }
}

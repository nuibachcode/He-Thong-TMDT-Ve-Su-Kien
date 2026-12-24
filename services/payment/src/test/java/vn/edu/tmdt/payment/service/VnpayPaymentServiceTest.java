package vn.edu.tmdt.payment.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.transaction.PlatformTransactionManager;
import vn.edu.tmdt.payment.client.OrderClient;
import vn.edu.tmdt.payment.common.AppException;
import vn.edu.tmdt.payment.domain.Payment;
import vn.edu.tmdt.payment.gateway.MockPaymentGateway;
import vn.edu.tmdt.payment.gateway.VnpayGateway;
import vn.edu.tmdt.payment.repository.PaymentRepository;
import vn.edu.tmdt.payment.service.PaymentService.CallbackOutcome;

class VnpayPaymentServiceTest {

    private static final String CODE = "TG-ABC";
    private static final Long USER = 7L;
    private static final String SECRET = "TESTSECRET123456";
    private static final String TMN = "TESTTMN1";
    private static final String IP = "203.0.113.9";

    private final PaymentRepository repo = mock(PaymentRepository.class);
    private final OrderClient orders = mock(OrderClient.class);
    private Payment stored;
    private PaymentService service;

    @BeforeEach
    void setUp() {
        service = serviceWith(new VnpayGateway(TMN, SECRET, "https://pay.test/vpc", "http://front.test/return"));
        when(orders.get(CODE)).thenReturn(booking("PENDING", Instant.now().plusSeconds(600)));
        when(repo.findByBookingCode(CODE)).thenAnswer(inv -> Optional.ofNullable(stored));
        when(repo.findLockedByBookingCode(CODE)).thenAnswer(inv -> Optional.ofNullable(stored));
        when(repo.findLockedById(42L)).thenAnswer(inv -> Optional.ofNullable(stored));
        when(repo.saveAndFlush(any())).thenAnswer(inv -> {
            stored = inv.getArgument(0);
            if (stored.id == null) {
                stored.id = 42L;
            }
            return stored;
        });
        when(repo.save(any())).thenAnswer(inv -> stored = inv.getArgument(0));
    }

    private PaymentService serviceWith(VnpayGateway vnpay) {
        return new PaymentService(repo, orders, List.of(new MockPaymentGateway()), List.of(vnpay),
                mock(PlatformTransactionManager.class));
    }

    @Test
    void vnpayPaymentStaysPendingAndReturnsRedirectUrl() {
        var view = service.pay(CODE, USER, null, "VNPAY", IP);

        assertEquals("PENDING", view.status());
        assertEquals("P42A1", view.txnRef());
        assertTrue(view.txnRef().matches("[A-Za-z0-9]+"));
        assertTrue(view.redirectUrl().contains("vnp_TxnRef=P42A1&"));
        assertTrue(view.redirectUrl().contains("vnp_OrderInfo=Thanh+toan+don+TGABC"));
        assertEquals("VNPAY", view.provider());
        assertTrue(view.redirectUrl().startsWith("https://pay.test/vpc?vnp_Amount=50000000&"));
        assertTrue(view.redirectUrl().contains("vnp_IpAddr=203.0.113.9"));
        assertNull(view.paidAt());
        assertEquals(1, stored.attempts);
        verify(orders, never()).confirm(any(), any(), any(), any());
    }

    @Test
    void legacySandboxNameIsAnAliasOfVnpay() {
        var view = service.pay(CODE, USER, null, "vnpay_sandbox", IP);

        assertEquals("VNPAY", view.provider());
        assertNotNull(view.redirectUrl());
    }

    @Test
    void unknownMethodIsRejectedWithoutMockFallback() {
        var ex = assertThrows(AppException.class, () -> service.pay(CODE, USER, null, "PAYPAL", IP));

        assertEquals(400, ex.getStatus().value());
        assertNull(stored);
        verify(orders, never()).confirm(any(), any(), any(), any());
    }

    @Test
    void unconfiguredVnpayIsRejectedWithClearMessageAndNotListed() {
        PaymentService off = serviceWith(new VnpayGateway("", "", "https://pay.test/vpc", "http://front.test/r"));

        var ex = assertThrows(AppException.class, () -> off.pay(CODE, USER, null, "VNPAY", IP));

        assertEquals(400, ex.getStatus().value());
        assertTrue(ex.getMessage().contains("VNPay"));
        assertNull(stored);
        assertEquals(List.of("MOCK"), off.methods().stream().map(PaymentService.MethodView::id).toList());
        assertEquals(List.of("MOCK", "VNPAY"), service.methods().stream().map(PaymentService.MethodView::id).toList());
    }

    @Test
    void abandonedAttemptCanBeRestartedWithNewTxnRef() {
        String first = service.pay(CODE, USER, null, "VNPAY", IP).txnRef();
        var second = service.pay(CODE, USER, null, "VNPAY", IP);

        assertNotEquals(first, second.txnRef());
        assertEquals("P42A2", second.txnRef());
        assertEquals("PENDING", second.status());
        assertNotNull(second.redirectUrl());
    }

    @Test
    void pendingMockPaymentStillBlocksAndExpiredBookingCannotRestart() {
        service.pay(CODE, USER, null, "VNPAY", IP);
        assertThrows(AppException.class, () -> service.pay(CODE, USER, null, "MOCK", IP));

        when(orders.get(CODE)).thenReturn(booking("PENDING", Instant.now().minusSeconds(5)));
        assertThrows(AppException.class, () -> service.pay(CODE, USER, null, "VNPAY", IP));
    }

    @Test
    void rowCreatedBeforeAttemptsColumnGetsFirstAttempt() {
        stored = payment("FAILED", "VNPAY_SANDBOX", null);

        var view = service.pay(CODE, USER, null, "VNPAY", IP);

        assertEquals("P42A1", view.txnRef());
        assertEquals(1, stored.attempts);
    }

    @Test
    void successCallbackConfirmsOrderOnce() {
        service.pay(CODE, USER, null, "VNPAY", IP);
        Map<String, String> params = vnpCallback("P42A1", "50000000", "00", "00");

        var first = service.handleVnpayCallback(params);
        var second = service.handleVnpayCallback(params);

        assertEquals(CallbackOutcome.CONFIRMED, first.outcome());
        assertEquals(CallbackOutcome.ALREADY_CONFIRMED, second.outcome());
        assertEquals("SUCCESS", stored.status);
        assertNotNull(stored.paidAt);
        verify(orders, times(1)).confirm(eq(CODE), eq(USER), eq("P42A1"), eq("VNPAY"));
        assertEquals("SUCCESS", service.returnView(second).status());
    }

    @Test
    void lateCallbackForOlderAttemptStillConfirms() {
        service.pay(CODE, USER, null, "VNPAY", IP);
        service.pay(CODE, USER, null, "VNPAY", IP);

        var result = service.handleVnpayCallback(vnpCallback("P42A1", "50000000", "00", "00"));

        assertEquals(CallbackOutcome.CONFIRMED, result.outcome());
        verify(orders).confirm(eq(CODE), eq(USER), eq("P42A1"), eq("VNPAY"));
    }

    @Test
    void unknownAttemptOrBookingIsNotFound() {
        service.pay(CODE, USER, null, "VNPAY", IP);

        assertEquals(CallbackOutcome.NOT_FOUND,
                service.handleVnpayCallback(vnpCallback("P42A9", "50000000", "00", "00")).outcome());
        assertEquals(CallbackOutcome.NOT_FOUND,
                service.handleVnpayCallback(vnpCallback("P99A1", "50000000", "00", "00")).outcome());
        for (String bad : List.of("NOPE", "ABC-1", "P12A", "P0A1", "P42A0", "P42A1x", "p42A1", "TG-ABC-1",
                "P99999999999999999999A1")) {
            assertEquals(CallbackOutcome.NOT_FOUND,
                    service.handleVnpayCallback(vnpCallback(bad, "50000000", "00", "00")).outcome(), bad);
        }
        verify(orders, never()).confirm(any(), any(), any(), any());
    }

    @Test
    void badSignatureWrongMerchantAndWrongAmountAreRejected() {
        service.pay(CODE, USER, null, "VNPAY", IP);

        Map<String, String> tampered = vnpCallback("P42A1", "50000000", "00", "00");
        tampered.put("vnp_Amount", "100");
        var bad = service.handleVnpayCallback(tampered);
        assertEquals(CallbackOutcome.INVALID_SIGNATURE, bad.outcome());
        assertEquals("INVALID", service.returnView(bad).status());
        assertNull(service.returnView(bad).bookingCode());

        Map<String, String> otherMerchant = unsigned("P42A1", "50000000", "00", "00");
        otherMerchant.put("vnp_TmnCode", "EVIL");
        sign(otherMerchant);
        assertEquals(CallbackOutcome.INVALID_SIGNATURE, service.handleVnpayCallback(otherMerchant).outcome());

        var wrongAmount = service.handleVnpayCallback(vnpCallback("P42A1", "10000000", "00", "00"));
        assertEquals(CallbackOutcome.INVALID_AMOUNT, wrongAmount.outcome());

        assertEquals("PENDING", stored.status);
        verify(orders, never()).confirm(any(), any(), any(), any());
    }

    @Test
    void userCancelledMarksFailedAndReportsCancelled() {
        service.pay(CODE, USER, null, "VNPAY", IP);

        var result = service.handleVnpayCallback(vnpCallback("P42A1", "50000000", "24", "02"));

        assertEquals(CallbackOutcome.CANCELLED, result.outcome());
        assertEquals("CANCELLED", service.returnView(result).status());
        assertEquals("FAILED", stored.status);
        verify(orders, never()).confirm(any(), any(), any(), any());
    }

    @Test
    void responseOkButTransactionStatusNotOkIsFailure() {
        service.pay(CODE, USER, null, "VNPAY", IP);

        var result = service.handleVnpayCallback(vnpCallback("P42A1", "50000000", "00", "01"));

        assertEquals(CallbackOutcome.FAILED, result.outcome());
        assertEquals("FAILED", stored.status);
    }

    @Test
    void failureOfAnOldAttemptDoesNotSpoilTheNewOne() {
        service.pay(CODE, USER, null, "VNPAY", IP);
        service.pay(CODE, USER, null, "VNPAY", IP);

        service.handleVnpayCallback(vnpCallback("P42A1", "50000000", "24", "02"));

        assertEquals("PENDING", stored.status);
    }

    @Test
    void failureNeverDowngradesSuccess() {
        service.pay(CODE, USER, null, "VNPAY", IP);
        service.handleVnpayCallback(vnpCallback("P42A1", "50000000", "00", "00"));

        var late = service.handleVnpayCallback(vnpCallback("P42A1", "50000000", "24", "02"));

        assertEquals(CallbackOutcome.ALREADY_CONFIRMED, late.outcome());
        assertEquals("SUCCESS", stored.status);
    }

    @Test
    void paidButExpiredBookingBecomesPaidUnconfirmed() {
        service.pay(CODE, USER, null, "VNPAY", IP);
        when(orders.confirm(anyString(), any(), anyString(), anyString()))
                .thenThrow(AppException.conflict("Đơn hàng đã hết hạn"));

        var result = service.handleVnpayCallback(vnpCallback("P42A1", "50000000", "00", "00"));

        assertEquals(CallbackOutcome.PAID_UNCONFIRMED, result.outcome());
        assertEquals("PAID_UNCONFIRMED", service.returnView(result).status());
        assertEquals("PAID_UNCONFIRMED", stored.status);
        assertNull(stored.paidAt);
        // The customer must not be able to start a second payment for the same booking.
        assertThrows(AppException.class, () -> service.pay(CODE, USER, null, "VNPAY", IP));
    }

    @Test
    void paidUnconfirmedIsRetriedWhenVnpaySendsTheNotificationAgain() {
        service.pay(CODE, USER, null, "VNPAY", IP);
        when(orders.confirm(anyString(), any(), anyString(), anyString()))
                .thenThrow(AppException.conflict("down"))
                .thenReturn(null);
        Map<String, String> params = vnpCallback("P42A1", "50000000", "00", "00");

        assertEquals(CallbackOutcome.PAID_UNCONFIRMED, service.handleVnpayCallback(params).outcome());
        assertEquals(CallbackOutcome.CONFIRMED, service.handleVnpayCallback(params).outcome());
        assertEquals("SUCCESS", stored.status);
    }

    @Test
    void mockPaymentsAreNotConfirmableThroughVnpayCallbacks() {
        stored = payment("PENDING", "MOCK", 1);

        var result = service.handleVnpayCallback(vnpCallback("P42A1", "50000000", "00", "00"));

        assertEquals(CallbackOutcome.NOT_FOUND, result.outcome());
        verify(orders, never()).confirm(any(), any(), any(), any());
        assertFalse("SUCCESS".equals(stored.status));
    }

    @Test
    void confirmTimeoutButOrderAlreadyConfirmedMarksSuccess() {
        service.pay(CODE, USER, null, "VNPAY", IP);
        when(orders.confirm(anyString(), any(), anyString(), anyString()))
                .thenThrow(AppException.conflict("timeout"));
        when(orders.get(CODE)).thenReturn(booking("CONFIRMED", Instant.now().plusSeconds(600)));

        var result = service.handleVnpayCallback(vnpCallback("P42A1", "50000000", "00", "00"));

        assertEquals(CallbackOutcome.CONFIRMED, result.outcome());
        assertEquals("SUCCESS", stored.status);
        assertNotNull(stored.paidAt);
    }

    @Test
    void lockTimeoutIsRetryableAndNeverConfirms() {
        service.pay(CODE, USER, null, "VNPAY", IP);
        when(repo.findLockedById(42L)).thenThrow(new CannotAcquireLockException("lock timeout"));

        var result = service.handleVnpayCallback(vnpCallback("P42A1", "50000000", "00", "00"));

        assertEquals(CallbackOutcome.BUSY, result.outcome());
        var ex = assertThrows(AppException.class, () -> service.returnView(result));
        assertEquals(409, ex.getStatus().value());
        verify(orders, never()).confirm(any(), any(), any(), any());

        when(repo.findLockedByBookingCode(CODE)).thenThrow(new CannotAcquireLockException("lock timeout"));
        assertEquals(409, assertThrows(AppException.class, () -> service.pay(CODE, USER, null, "VNPAY", IP))
                .getStatus().value());
    }

    @Test
    void secondPaymentForAnAlreadyPaidOrderStillAnswersAlreadyConfirmed() {
        stored = payment("SUCCESS", "MOCK", 1);
        stored.txnRef = "MOCK-" + CODE;

        var result = service.handleVnpayCallback(vnpCallback("P42A1", "50000000", "00", "00"));

        assertEquals(CallbackOutcome.ALREADY_CONFIRMED, result.outcome());
        assertEquals("MOCK-" + CODE, stored.txnRef);
        verify(orders, never()).confirm(any(), any(), any(), any());
    }

    // --- helpers ---

    private static OrderClient.InternalBooking booking(String status, Instant expiresAt) {
        return new OrderClient.InternalBooking(CODE, USER, status, new BigDecimal("500000"), expiresAt, null);
    }

    private static Payment payment(String status, String provider, Integer attempts) {
        Payment payment = new Payment();
        payment.id = 42L;
        payment.bookingCode = CODE;
        payment.userId = USER;
        payment.amount = new BigDecimal("500000");
        payment.txnRef = "OLD-" + status;
        payment.status = status;
        payment.provider = provider;
        payment.attempts = attempts;
        return payment;
    }

    private static Map<String, String> unsigned(String txnRef, String amount, String response, String status) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("vnp_TmnCode", TMN);
        params.put("vnp_Amount", amount);
        params.put("vnp_BankCode", "NCB");
        params.put("vnp_PayDate", "20261224100500");
        params.put("vnp_OrderInfo", "Thanh toan don TGABC");
        params.put("vnp_TransactionNo", "14012345");
        params.put("vnp_ResponseCode", response);
        params.put("vnp_TransactionStatus", status);
        params.put("vnp_TxnRef", txnRef);
        return params;
    }

    private static Map<String, String> vnpCallback(String txnRef, String amount, String response, String status) {
        Map<String, String> params = unsigned(txnRef, amount, response, status);
        sign(params);
        return params;
    }

    /** Independent re-implementation of the VNPay signing rules, so the test does not trust the code under test. */
    private static void sign(Map<String, String> params) {
        StringBuilder data = new StringBuilder();
        new TreeMap<>(params).forEach((key, value) -> {
            if (!data.isEmpty()) {
                data.append('&');
            }
            data.append(key).append('=').append(URLEncoder.encode(value, StandardCharsets.US_ASCII));
        });
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            params.put("vnp_SecureHash",
                    HexFormat.of().formatHex(mac.doFinal(data.toString().getBytes(StandardCharsets.UTF_8))));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}

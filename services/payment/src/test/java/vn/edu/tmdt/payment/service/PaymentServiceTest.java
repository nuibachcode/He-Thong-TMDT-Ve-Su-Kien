package vn.edu.tmdt.payment.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import vn.edu.tmdt.payment.client.OrderClient;
import vn.edu.tmdt.payment.common.AppException;
import vn.edu.tmdt.payment.domain.Payment;
import vn.edu.tmdt.payment.gateway.PaymentGateway;
import vn.edu.tmdt.payment.repository.PaymentRepository;

class PaymentServiceTest {

    private static final String CODE = "TG-ABC";
    private static final Long USER = 7L;

    private final PaymentRepository repo = mock(PaymentRepository.class);
    private final OrderClient orders = mock(OrderClient.class);
    private final FakeGateway gateway = new FakeGateway();
    private final List<String> savedStatuses = new ArrayList<>();
    private PaymentService service;

    @BeforeEach
    void setUp() {
        service = new PaymentService(repo, orders, List.of(gateway));
        when(orders.get(CODE)).thenReturn(booking("PENDING"));
        when(repo.findByBookingCode(CODE)).thenReturn(Optional.empty());
        when(repo.save(any())).thenAnswer(inv -> record(inv.getArgument(0)));
        when(repo.saveAndFlush(any())).thenAnswer(inv -> record(inv.getArgument(0)));
    }

    @Test
    void successfulPaymentConfirmsTheOrder() {
        var view = service.pay(CODE, USER, null, "MOCK");

        assertEquals("SUCCESS", view.status());
        assertNotNull(view.paidAt());
        verify(orders).confirm(eq(CODE), eq(USER), anyString(), eq("MOCK"));
    }

    @Test
    void declinedPaymentIsStoredAsFailed() {
        gateway.success = false;

        assertThrows(AppException.class, () -> service.pay(CODE, USER, null, "MOCK"));

        assertEquals(List.of("PENDING", "FAILED"), savedStatuses);
        verify(orders, never()).confirm(any(), any(), any(), any());
    }

    @Test
    void failedOrderConfirmationMarksPaymentFailed() {
        when(orders.confirm(any(), any(), any(), any())).thenThrow(AppException.conflict("down"));

        assertThrows(AppException.class, () -> service.pay(CODE, USER, null, "MOCK"));

        assertEquals("FAILED", savedStatuses.get(savedStatuses.size() - 1));
    }

    @Test
    void failedPaymentCanBeRetriedOnTheSameRow() {
        Payment failed = payment("FAILED");
        when(repo.findByBookingCode(CODE)).thenReturn(Optional.of(failed));

        var view = service.pay(CODE, USER, null, "MOCK");

        assertEquals("SUCCESS", view.status());
        assertEquals(42L, failed.id);
        assertEquals("SUCCESS", failed.status);
    }

    @Test
    void secondCallAfterSuccessReturnsTheSamePayment() {
        Payment done = payment("SUCCESS");
        when(repo.findByBookingCode(CODE)).thenReturn(Optional.of(done));
        when(orders.get(CODE)).thenReturn(booking("CONFIRMED"));

        var view = service.pay(CODE, USER, null, "MOCK");

        assertEquals("SUCCESS", view.status());
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    void paymentInProgressIsNotStartedTwice() {
        when(repo.findByBookingCode(CODE)).thenReturn(Optional.of(payment("PENDING")));

        assertThrows(AppException.class, () -> service.pay(CODE, USER, null, "MOCK"));
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    void concurrentInsertIsReportedAsInProgress() {
        doThrow(new DataIntegrityViolationException("dup")).when(repo).saveAndFlush(any());

        var ex = assertThrows(AppException.class, () -> service.pay(CODE, USER, null, "MOCK"));
        assertEquals("Giao dịch của đơn này đang được xử lý, vui lòng đợi", ex.getMessage());
    }

    @Test
    void otherUsersCannotPay() {
        assertThrows(AppException.class, () -> service.pay(CODE, 99L, null, "MOCK"));
        verify(repo, never()).saveAndFlush(any());
    }

    private Payment record(Payment payment) {
        savedStatuses.add(payment.status);
        return payment;
    }

    private static OrderClient.InternalBooking booking(String status) {
        return new OrderClient.InternalBooking(CODE, USER, status, new BigDecimal("500000"),
                Instant.now().plusSeconds(600), null);
    }

    private static Payment payment(String status) {
        Payment payment = new Payment();
        payment.id = 42L;
        payment.bookingCode = CODE;
        payment.userId = USER;
        payment.amount = new BigDecimal("500000");
        payment.txnRef = "OLD-" + status;
        payment.status = status;
        payment.paidAt = "SUCCESS".equals(status) ? Instant.now() : null;
        return payment;
    }

    private static final class FakeGateway implements PaymentGateway {
        boolean success = true;

        @Override
        public String provider() {
            return "MOCK";
        }

        @Override
        public Result pay(Payment payment) {
            return success ? new Result(true, "MOCK-" + payment.bookingCode, "ok")
                    : new Result(false, null, "Thẻ bị từ chối");
        }
    }
}

package vn.edu.tmdt.payment.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.tmdt.payment.client.OrderClient;
import vn.edu.tmdt.payment.common.AppException;
import vn.edu.tmdt.payment.domain.Payment;
import vn.edu.tmdt.payment.gateway.PaymentGateway;
import vn.edu.tmdt.payment.repository.PaymentRepository;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    public record PaymentView(String status, String txnRef, java.math.BigDecimal amount, Instant paidAt, String provider) {
    }

    private final PaymentRepository payments;
    private final OrderClient orders;
    private final List<PaymentGateway> gateways;

    public PaymentService(PaymentRepository payments, OrderClient orders, List<PaymentGateway> gateways) {
        this.payments = payments;
        this.orders = orders;
        this.gateways = gateways;
    }

    /**
     * Not transactional on purpose: every save commits on its own, so a FAILED attempt stays in the
     * database (for the history and the admin) instead of being rolled back with the exception.
     */
    public PaymentView pay(String code, Long userId, String email, String method) {
        if (userId == null) {
            throw AppException.unauthorized("Bạn cần đăng nhập");
        }
        OrderClient.InternalBooking booking = orders.get(code);
        if (!userId.equals(booking.userId())) {
            throw AppException.unauthorized("Không phải chủ đơn hàng");
        }
        Payment payment = payments.findByBookingCode(code).orElse(null);
        if (payment != null && "SUCCESS".equals(payment.status)) {
            return view(payment);
        }
        if (payment != null && "PENDING".equals(payment.status)) {
            throw AppException.conflict("Giao dịch của đơn này đang được xử lý, vui lòng đợi");
        }
        if (!"PENDING".equals(booking.status())) {
            throw AppException.conflict("Đơn hàng không ở trạng thái chờ thanh toán");
        }
        if (booking.expiresAt() != null && booking.expiresAt().isBefore(Instant.now())) {
            throw AppException.conflict("Đơn hàng đã hết thời gian giữ chỗ");
        }

        PaymentGateway gateway = resolveGateway(method);

        // One row per booking (booking_code is unique): a retry after FAILED reuses that row.
        if (payment == null) {
            payment = new Payment();
            payment.bookingCode = code;
            payment.userId = userId;
        }
        payment.amount = booking.totalAmount();
        payment.provider = gateway.provider();
        payment.txnRef = "PENDING-" + UUID.randomUUID();
        payment.status = "PENDING";
        payment.paidAt = null;
        try {
            payment = payments.saveAndFlush(payment);
        } catch (DataIntegrityViolationException ex) {
            // Two clicks at once: the other request inserted the row first.
            throw AppException.conflict("Giao dịch của đơn này đang được xử lý, vui lòng đợi");
        }

        PaymentGateway.Result result = gateway.pay(payment);
        if (!result.success()) {
            fail(payment, result.message());
            throw AppException.conflict(result.message());
        }
        payment.txnRef = result.txnRef();
        payment.status = "SUCCESS";
        payment.paidAt = Instant.now();
        payments.save(payment);

        try {
            orders.confirm(code, userId, payment.txnRef, payment.provider);
        } catch (RuntimeException ex) {
            fail(payment, ex.getMessage());
            throw ex;
        }
        return view(payment);
    }

    private void fail(Payment payment, String reason) {
        payment.status = "FAILED";
        payment.paidAt = null;
        payments.save(payment);
        log.warn("Thanh toan don {} that bai: {}", payment.bookingCode, reason);
    }

    @Transactional(readOnly = true)
    public PaymentView mockReturn(String txnRef) {
        Payment payment = payments.findByTxnRef(txnRef)
                .orElseThrow(() -> AppException.notFound("Không tìm thấy giao dịch"));
        return view(payment);
    }

    private PaymentGateway resolveGateway(String method) {
        String target = method == null || method.isBlank() ? "MOCK" : method.trim().toUpperCase();
        return gateways.stream()
                .filter(g -> g.provider().equalsIgnoreCase(target))
                .findFirst()
                .orElseGet(() -> gateways.get(0));
    }

    private PaymentView view(Payment payment) {
        return new PaymentView(payment.status, payment.txnRef, payment.amount, payment.paidAt, payment.provider);
    }
}

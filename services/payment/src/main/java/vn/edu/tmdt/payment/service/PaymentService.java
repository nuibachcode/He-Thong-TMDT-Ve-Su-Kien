package vn.edu.tmdt.payment.service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vn.edu.tmdt.payment.client.OrderClient;
import vn.edu.tmdt.payment.common.AppException;
import vn.edu.tmdt.payment.domain.Payment;
import vn.edu.tmdt.payment.gateway.PaymentGateway;
import vn.edu.tmdt.payment.gateway.RedirectPaymentGateway;
import vn.edu.tmdt.payment.repository.PaymentRepository;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private static final Pattern TXN_REF = Pattern.compile("^P(\\d+)A(\\d+)$");
    private static final String MOCK = "MOCK";
    private static final String VNPAY = "VNPAY";
    /** Name written by the old fake gateway; still accepted as a request value. */
    private static final String LEGACY_VNPAY = "VNPAY_SANDBOX";
    private static final Duration DEFAULT_HOLD = Duration.ofMinutes(15);
    private static final String IN_PROGRESS = "Giao dịch của đơn này đang được xử lý, vui lòng đợi";

    /** {@code redirectUrl} is only present while the customer still has to pay at the gateway. */
    public record PaymentView(String status, String txnRef, BigDecimal amount, Instant paidAt, String provider,
                              String redirectUrl) {

        public PaymentView(String status, String txnRef, BigDecimal amount, Instant paidAt, String provider) {
            this(status, txnRef, amount, paidAt, provider, null);
        }
    }

    public record MethodView(String id, String label, boolean available) {
    }

    public enum CallbackOutcome {
        CONFIRMED, ALREADY_CONFIRMED, FAILED, CANCELLED, PAID_UNCONFIRMED,
        INVALID_SIGNATURE, NOT_FOUND, INVALID_AMOUNT,
        /** The payment row stayed locked past the timeout; the caller should retry later. */
        BUSY
    }

    public record CallbackResult(CallbackOutcome outcome, String bookingCode, BigDecimal amount) {
    }

    /** What the frontend return page shows. */
    public record ReturnView(String status, String bookingCode, BigDecimal amount, String message) {
    }

    private final PaymentRepository payments;
    private final OrderClient orders;
    private final List<PaymentGateway> gateways;
    private final List<RedirectPaymentGateway> redirectGateways;
    private final TransactionTemplate tx;
    private final boolean mockEnabled;

    public PaymentService(PaymentRepository payments, OrderClient orders, List<PaymentGateway> gateways,
                          List<RedirectPaymentGateway> redirectGateways, PlatformTransactionManager txManager) {
        this(payments, orders, gateways, redirectGateways, txManager, true);
    }

    @Autowired
    public PaymentService(PaymentRepository payments, OrderClient orders, List<PaymentGateway> gateways,
                          List<RedirectPaymentGateway> redirectGateways, PlatformTransactionManager txManager,
                          @Value("${payment.mock.enabled:true}") boolean mockEnabled) {
        this.mockEnabled = mockEnabled;
        this.payments = payments;
        this.orders = orders;
        this.gateways = gateways;
        this.redirectGateways = redirectGateways;
        this.tx = new TransactionTemplate(txManager);
    }

    /**
     * Not transactional on purpose: every save commits on its own, so a FAILED attempt stays in the
     * database (for the history and the admin) instead of being rolled back with the exception.
     */
    public PaymentView pay(String code, Long userId, String email, String method, String clientIp) {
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
        if (payment != null && "PAID_UNCONFIRMED".equals(payment.status)) {
            throw AppException.conflict("Giao dịch đã được thanh toán nhưng đơn chưa được xác nhận, vui lòng liên hệ hỗ trợ");
        }

        String target = normalize(method);
        if (MOCK.equals(target) && !mockEnabled) {
            throw AppException.badRequest("Thanh toán thử nghiệm đã bị tắt, vui lòng chọn phương thức VNPay");
        }
        RedirectPaymentGateway redirect = redirectGateway(target);
        if (redirect != null && !redirect.enabled()) {
            throw AppException.badRequest("Phương thức thanh toán VNPay hiện chưa được cấu hình");
        }
        PaymentGateway gateway = redirect == null ? syncGateway(target) : null;

        if (payment != null && "PENDING".equals(payment.status)
                && !(redirect != null && redirect.provider().equals(payment.provider))) {
            throw AppException.conflict(IN_PROGRESS);
        }
        if (!"PENDING".equals(booking.status())) {
            throw AppException.conflict("Đơn hàng không ở trạng thái chờ thanh toán");
        }
        if (booking.expiresAt() != null && booking.expiresAt().isBefore(Instant.now())) {
            throw AppException.conflict("Đơn hàng đã hết thời gian giữ chỗ");
        }
        if (redirect != null) {
            return payByRedirect(redirect, code, userId, booking, clientIp);
        }

        // One row per booking (booking_code is unique): a retry after FAILED reuses that row. The row is
        // locked so a VNPay callback being processed right now cannot be overwritten by a MOCK payment.
        final BigDecimal amount = booking.totalAmount();
        final String provider = gateway.provider();
        try {
            payment = tx.execute(status -> {
                Payment current = payments.findLockedByBookingCode(code).orElse(null);
                if (current == null) {
                    current = new Payment();
                    current.bookingCode = code;
                    current.userId = userId;
                } else if ("SUCCESS".equals(current.status)) {
                    return current;
                } else if ("PENDING".equals(current.status) || "PAID_UNCONFIRMED".equals(current.status)) {
                    throw AppException.conflict(IN_PROGRESS);
                }
                current.amount = amount;
                current.provider = provider;
                current.txnRef = "PENDING-" + UUID.randomUUID();
                current.status = "PENDING";
                current.paidAt = null;
                return payments.saveAndFlush(current);
            });
        } catch (DataIntegrityViolationException | PessimisticLockingFailureException ex) {
            // Two clicks at once: the other request inserted or is still holding the row.
            throw AppException.conflict(IN_PROGRESS);
        }
        if ("SUCCESS".equals(payment.status)) {
            return view(payment);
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

    /**
     * Starts (or restarts) a hosted payment. The row stays PENDING until VNPay reports back; every
     * attempt gets its own txnRef so an abandoned page can simply be opened again.
     */
    private PaymentView payByRedirect(RedirectPaymentGateway gateway, String code, Long userId,
                                      OrderClient.InternalBooking booking, String clientIp) {
        Instant now = Instant.now();
        Instant expiresAt = booking.expiresAt() != null ? booking.expiresAt() : now.plus(DEFAULT_HOLD);
        Payment payment;
        try {
            payment = tx.execute(status -> {
            // The lock keeps a callback arriving right now from being overwritten by the new attempt.
            Payment current = payments.findLockedByBookingCode(code).orElse(null);
            if (current == null) {
                current = new Payment();
                current.bookingCode = code;
                current.userId = userId;
            } else if ("SUCCESS".equals(current.status)) {
                return current;
            } else if ("PAID_UNCONFIRMED".equals(current.status)
                    || ("PENDING".equals(current.status) && !gateway.provider().equals(current.provider))) {
                throw AppException.conflict(IN_PROGRESS);
            }
            current.amount = booking.totalAmount();
            current.provider = gateway.provider();
            current.status = "PENDING";
            current.paidAt = null;
            try {
                if (current.id == null) {
                    // The reference is built from the generated id, so the row must exist first.
                    current.txnRef = "PENDING-" + UUID.randomUUID();
                    current.attempts = 0;
                    current = payments.saveAndFlush(current);
                }
                current.attempts = attempts(current) + 1;
                current.txnRef = txnRef(current.id, current.attempts);
                return payments.saveAndFlush(current);
            } catch (DataIntegrityViolationException ex) {
                throw AppException.conflict(IN_PROGRESS);
            }
            });
        } catch (PessimisticLockingFailureException ex) {
            throw AppException.conflict(IN_PROGRESS);
        }
        if ("SUCCESS".equals(payment.status)) {
            return view(payment);
        }
        String url = gateway.buildPayUrl(payment, clientIp, now, expiresAt);
        return new PaymentView(payment.status, payment.txnRef, payment.amount, null, payment.provider, url);
    }

    /**
     * Shared by the browser return and the server notification; both may arrive together, so the
     * payment row is locked and the order is confirmed at most once.
     */
    public CallbackResult handleVnpayCallback(Map<String, String> params) {
        RedirectPaymentGateway gateway = redirectGateway(VNPAY);
        RedirectPaymentGateway.Callback callback = gateway == null ? null : gateway.verify(params).orElse(null);
        if (callback == null) {
            return new CallbackResult(CallbackOutcome.INVALID_SIGNATURE, null, null);
        }
        Matcher ref = TXN_REF.matcher(callback.txnRef() == null ? "" : callback.txnRef());
        if (!ref.matches()) {
            return new CallbackResult(CallbackOutcome.NOT_FOUND, null, null);
        }
        long id;
        int attempt;
        try {
            id = Long.parseLong(ref.group(1));
            attempt = Integer.parseInt(ref.group(2));
        } catch (NumberFormatException ex) {
            return new CallbackResult(CallbackOutcome.NOT_FOUND, null, null);
        }
        if (id < 1 || attempt < 1) {
            return new CallbackResult(CallbackOutcome.NOT_FOUND, null, null);
        }
        try {
            return tx.execute(status -> applyCallback(id, attempt, callback));
        } catch (PessimisticLockingFailureException ex) {
            log.warn("Giao dich VNPay {} dang bi khoa boi tien trinh khac, cho VNPay goi lai", callback.txnRef());
            return new CallbackResult(CallbackOutcome.BUSY, null, null);
        }
    }

    /** Strictly alphanumeric (VNPay vnp_TxnRef), independent of the booking code format. */
    static String txnRef(Long paymentId, int attempt) {
        return "P" + paymentId + "A" + attempt;
    }

    private CallbackResult applyCallback(long id, int attempt, RedirectPaymentGateway.Callback callback) {
        Payment payment = payments.findLockedById(id).orElse(null);
        if (payment == null || attempt > attempts(payment)) {
            return new CallbackResult(CallbackOutcome.NOT_FOUND, null, null);
        }
        String code = payment.bookingCode;
        if (callback.amountMinor() == null
                || payment.amount.movePointRight(2).compareTo(BigDecimal.valueOf(callback.amountMinor())) != 0) {
            return new CallbackResult(CallbackOutcome.INVALID_AMOUNT, code, payment.amount);
        }
        if ("SUCCESS".equals(payment.status)) {
            if (callback.success()
                    && (!VNPAY.equals(payment.provider) || !callback.txnRef().equals(payment.txnRef))) {
                log.error("Khach thanh toan hai lan: don {} da thanh toan (provider={}) nhung VNPay lai bao thanh cong "
                                + "(vnp_TransactionNo={}, so tien={}), can hoan tien thu cong",
                        code, payment.provider, callback.transactionNo(), payment.amount);
            }
            return new CallbackResult(CallbackOutcome.ALREADY_CONFIRMED, code, payment.amount);
        }
        if (!VNPAY.equals(payment.provider)) {
            return new CallbackResult(CallbackOutcome.NOT_FOUND, null, null);
        }

        if (callback.success()) {
            // The attempt that was really paid becomes the reference of the order.
            payment.txnRef = callback.txnRef();
            try {
                orders.confirm(code, payment.userId, payment.txnRef, VNPAY);
            } catch (RuntimeException ex) {
                if (alreadyConfirmed(code)) {
                    // The confirm call timed out on our side but the order service did apply it.
                    payment.status = "SUCCESS";
                    payment.paidAt = Instant.now();
                    payments.save(payment);
                    return new CallbackResult(CallbackOutcome.CONFIRMED, code, payment.amount);
                }
                payment.status = "PAID_UNCONFIRMED";
                payments.save(payment);
                log.error("Khach da thanh toan VNPay nhung don {} chua xac nhan duoc (vnp_TransactionNo={}): {}",
                        code, callback.transactionNo(), ex.getMessage());
                return new CallbackResult(CallbackOutcome.PAID_UNCONFIRMED, code, payment.amount);
            }
            payment.status = "SUCCESS";
            payment.paidAt = Instant.now();
            payments.save(payment);
            return new CallbackResult(CallbackOutcome.CONFIRMED, code, payment.amount);
        }

        // An old attempt failing must not spoil a newer one that is still open.
        if ("PENDING".equals(payment.status) && attempt == attempts(payment)) {
            fail(payment, "VNPay response " + callback.responseCode());
        }
        return new CallbackResult(callback.cancelled() ? CallbackOutcome.CANCELLED : CallbackOutcome.FAILED,
                code, payment.amount);
    }

    private boolean alreadyConfirmed(String code) {
        try {
            return "CONFIRMED".equals(orders.get(code).status());
        } catch (RuntimeException ex) {
            return false;
        }
    }

    public ReturnView returnView(CallbackResult result) {
        String code = result.bookingCode();
        BigDecimal amount = result.amount();
        return switch (result.outcome()) {
            case CONFIRMED, ALREADY_CONFIRMED -> new ReturnView("SUCCESS", code, amount, "Thanh toán thành công");
            case CANCELLED -> new ReturnView("CANCELLED", code, amount, "Bạn đã huỷ giao dịch");
            case FAILED -> new ReturnView("FAILED", code, amount, "Thanh toán không thành công");
            case PAID_UNCONFIRMED -> new ReturnView("PAID_UNCONFIRMED", code, amount,
                    "Đã nhận thanh toán nhưng chưa xác nhận được đơn hàng, vui lòng liên hệ hỗ trợ");
            case BUSY -> throw AppException.conflict("Giao dịch đang được xử lý, vui lòng thử lại sau ít giây");
            case INVALID_SIGNATURE, NOT_FOUND, INVALID_AMOUNT -> new ReturnView("INVALID", null, null,
                    "Kết quả thanh toán không hợp lệ");
        };
    }

    /** Methods the checkout page may offer; VNPay only when its credentials are configured. */
    public List<MethodView> methods() {
        List<MethodView> result = new ArrayList<>();
        if (mockEnabled) {
            result.add(new MethodView(MOCK, "Thanh toán thử nghiệm", true));
        }
        RedirectPaymentGateway vnpay = redirectGateway(VNPAY);
        if (vnpay != null && vnpay.enabled()) {
            result.add(new MethodView(VNPAY, "VNPay (sandbox)", true));
        }
        return result;
    }

    private void fail(Payment payment, String reason) {
        payment.status = "FAILED";
        payment.paidAt = null;
        payments.save(payment);
        log.warn("Thanh toan don {} that bai: {}", payment.bookingCode, reason);
    }

    @Transactional(readOnly = true)
    public PaymentView mockReturn(String txnRef) {
        // Only MOCK references are public: VNPay references are predictable (P<id>A<n>).
        Payment payment = payments.findByTxnRef(txnRef)
                .filter(p -> MOCK.equals(p.provider))
                .orElseThrow(() -> AppException.notFound("Không tìm thấy giao dịch"));
        return view(payment);
    }

    private static String normalize(String method) {
        String target = method == null || method.isBlank() ? MOCK : method.trim().toUpperCase();
        return LEGACY_VNPAY.equals(target) ? VNPAY : target;
    }

    /** The redirect gateway for this method, or null when the method is not a redirect one. */
    private RedirectPaymentGateway redirectGateway(String target) {
        return redirectGateways.stream()
                .filter(g -> g.provider().equalsIgnoreCase(target))
                .findFirst()
                .orElse(null);
    }

    private PaymentGateway syncGateway(String target) {
        return gateways.stream()
                .filter(g -> g.provider().equalsIgnoreCase(target))
                .findFirst()
                .orElseThrow(() -> AppException.badRequest("Phương thức thanh toán không được hỗ trợ"));
    }

    private static int attempts(Payment payment) {
        return payment.attempts == null ? 0 : payment.attempts;
    }

    private PaymentView view(Payment payment) {
        return new PaymentView(payment.status, payment.txnRef, payment.amount, payment.paidAt, payment.provider);
    }
}

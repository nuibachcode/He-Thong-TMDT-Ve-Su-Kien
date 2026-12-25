package vn.edu.tmdt.payment.gateway;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import vn.edu.tmdt.payment.domain.Payment;

/**
 * A gateway that takes the customer to its own page and reports the result later (browser return
 * and server-to-server notification), unlike {@link PaymentGateway} which answers at once.
 */
public interface RedirectPaymentGateway {

    String provider();

    /** False when the merchant credentials are not configured; the method is then not offered. */
    boolean enabled();

    /** URL the customer is sent to; {@code payment.txnRef} must already be the unique attempt reference. */
    String buildPayUrl(Payment payment, String clientIp, Instant now, Instant expiresAt);

    /** Empty when the signature or the merchant code of the callback does not match. */
    Optional<Callback> verify(Map<String, String> params);

    record Callback(String txnRef, Long amountMinor, String responseCode, String transactionStatus,
                    String transactionNo) {

        public boolean success() {
            return "00".equals(responseCode) && "00".equals(transactionStatus);
        }

        public boolean cancelled() {
            return "24".equals(responseCode);
        }
    }
}

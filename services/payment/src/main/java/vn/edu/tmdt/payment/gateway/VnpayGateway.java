package vn.edu.tmdt.payment.gateway;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import vn.edu.tmdt.payment.domain.Payment;

/** VNPay payment gateway (version 2.1.0, HMAC-SHA512), pointed at the sandbox by default. */
@Component
public class VnpayGateway implements RedirectPaymentGateway {

    public static final String PROVIDER = "VNPAY";

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private final String tmnCode;
    private final String hashSecret;
    private final String payUrl;
    private final String returnUrl;

    public VnpayGateway(@Value("${payment.vnpay.tmn-code:}") String tmnCode,
                        @Value("${payment.vnpay.hash-secret:}") String hashSecret,
                        @Value("${payment.vnpay.pay-url}") String payUrl,
                        @Value("${payment.vnpay.return-url}") String returnUrl) {
        this.tmnCode = tmnCode == null ? "" : tmnCode.trim();
        this.hashSecret = hashSecret == null ? "" : hashSecret.trim();
        this.payUrl = payUrl;
        this.returnUrl = returnUrl;
    }

    @Override
    public String provider() {
        return PROVIDER;
    }

    @Override
    public boolean enabled() {
        return !tmnCode.isBlank() && !hashSecret.isBlank();
    }

    @Override
    public String buildPayUrl(Payment payment, String clientIp, Instant now, Instant expiresAt) {
        Map<String, String> params = new TreeMap<>();
        params.put("vnp_Version", "2.1.0");
        params.put("vnp_Command", "pay");
        params.put("vnp_TmnCode", tmnCode);
        params.put("vnp_Amount", payment.amount.movePointRight(2).toBigInteger().toString());
        params.put("vnp_CreateDate", STAMP.format(now));
        params.put("vnp_CurrCode", "VND");
        params.put("vnp_IpAddr", clientIp);
        params.put("vnp_Locale", "vn");
        params.put("vnp_OrderInfo", "Thanh toan don " + payment.bookingCode.replaceAll("[^A-Za-z0-9]", ""));
        params.put("vnp_OrderType", "other");
        params.put("vnp_ReturnUrl", returnUrl);
        params.put("vnp_ExpireDate", STAMP.format(expiresAt));
        params.put("vnp_TxnRef", payment.txnRef);
        String query = canonical(params);
        return payUrl + "?" + query + "&vnp_SecureHash=" + sign(query);
    }

    @Override
    public Optional<Callback> verify(Map<String, String> params) {
        String received = params.get("vnp_SecureHash");
        if (!enabled() || received == null || received.isBlank()) {
            return Optional.empty();
        }
        String expected = sign(canonical(new TreeMap<>(params)));
        boolean signed = MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.US_ASCII),
                received.trim().toLowerCase().getBytes(StandardCharsets.US_ASCII));
        if (!signed || !tmnCode.equals(params.get("vnp_TmnCode"))) {
            return Optional.empty();
        }
        return Optional.of(new Callback(
                params.get("vnp_TxnRef"),
                parseAmount(params.get("vnp_Amount")),
                params.get("vnp_ResponseCode"),
                params.get("vnp_TransactionStatus"),
                params.get("vnp_TransactionNo")));
    }

    /** Package-visible for tests: signs the already canonical query string. */
    String sign(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(hashSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            return java.util.HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot sign VNPay request", ex);
        }
    }

    /** Sorted, URL-encoded {@code vnp_*} pairs without the hash fields and without empty values. */
    static String canonical(Map<String, String> params) {
        StringBuilder out = new StringBuilder();
        new TreeMap<>(params).forEach((key, value) -> {
            if (!key.startsWith("vnp_") || key.equals("vnp_SecureHash") || key.equals("vnp_SecureHashType")
                    || value == null || value.isEmpty()) {
                return;
            }
            if (!out.isEmpty()) {
                out.append('&');
            }
            out.append(key).append('=').append(URLEncoder.encode(value, StandardCharsets.US_ASCII));
        });
        return out.toString();
    }

    private static Long parseAmount(String value) {
        try {
            return value == null ? null : Long.parseLong(value);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}

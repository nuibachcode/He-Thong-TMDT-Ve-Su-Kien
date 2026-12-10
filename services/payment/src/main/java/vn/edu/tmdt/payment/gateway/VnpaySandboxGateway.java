package vn.edu.tmdt.payment.gateway;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;
import vn.edu.tmdt.payment.domain.Payment;

@Component
public class VnpaySandboxGateway implements PaymentGateway {

    @Override
    public String provider() {
        return "VNPAY_SANDBOX";
    }

    @Override
    public Result pay(Payment payment) {
        String txnRef = "VNP-" + payment.bookingCode + "-"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        String signature = hmacSha512("VNPAY_SANDBOX_SECRET", txnRef + "|" + payment.amount);
        return new Result(true, txnRef, "Thanh toan VNPay Sandbox thanh cong (sig=" + signature.substring(0, 12) + ")");
    }

    private static String hmacSha512(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            return "000000000000";
        }
    }
}

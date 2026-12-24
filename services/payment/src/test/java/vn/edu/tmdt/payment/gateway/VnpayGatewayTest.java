package vn.edu.tmdt.payment.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import vn.edu.tmdt.payment.domain.Payment;

class VnpayGatewayTest {

    // Reference values computed independently with Python hmac/hashlib (HMAC-SHA512).
    static final String SECRET = "TESTSECRET123456";
    static final String TMN = "TESTTMN1";
    static final String RETURN_URL = "http://localhost:5173/pay/vnpay-return";
    static final String PAY_URL = "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html";
    static final String PAY_HASH =
            "08db8cda0568a4d45a29cea5adbb7a35289e19fd58de4cab59659b1d3a764a843bd86d8039f8e9404e440ee8e2f0dd0216de74da67b19b03e7f636779b49a141";
    static final String CALLBACK_HASH =
            "80749d3bfeaf39d702a238833a32af41b3e708fa7c47c824ba684b941c6cf6636e60f60a559f1349665c12ea35849f3b333e8624bafe175c496c4a34e3addbaa";

    private final VnpayGateway gateway = new VnpayGateway(TMN, SECRET, PAY_URL, RETURN_URL);

    @Test
    void payUrlIsSortedEncodedAndSignedWithKnownHash() {
        Payment payment = new Payment();
        payment.bookingCode = "TG-ABC";
        payment.txnRef = "P123A1";
        payment.amount = new BigDecimal("500000.00");

        String url = gateway.buildPayUrl(payment, "203.0.113.9",
                Instant.parse("2026-12-24T03:00:00Z"), Instant.parse("2026-12-24T03:15:00Z"));

        assertEquals(PAY_URL + "?vnp_Amount=50000000&vnp_Command=pay&vnp_CreateDate=20261224100000"
                + "&vnp_CurrCode=VND&vnp_ExpireDate=20261224101500&vnp_IpAddr=203.0.113.9&vnp_Locale=vn"
                + "&vnp_OrderInfo=Thanh+toan+don+TGABC&vnp_OrderType=other"
                + "&vnp_ReturnUrl=http%3A%2F%2Flocalhost%3A5173%2Fpay%2Fvnpay-return&vnp_TmnCode=TESTTMN1"
                + "&vnp_TxnRef=P123A1&vnp_Version=2.1.0&vnp_SecureHash=" + PAY_HASH, url);
    }

    @Test
    void verifyAcceptsKnownSignatureCaseInsensitively() {
        assertTrue(gateway.verify(callback(CALLBACK_HASH)).isPresent());
        var verified = gateway.verify(callback(CALLBACK_HASH.toUpperCase())).orElseThrow();
        assertEquals("P123A1", verified.txnRef());
        assertEquals(50000000L, verified.amountMinor());
        assertTrue(verified.success());
    }

    @Test
    void verifyIgnoresHashTypeAndNonVnpParams() {
        Map<String, String> params = callback(CALLBACK_HASH);
        params.put("vnp_SecureHashType", "HmacSHA512");
        params.put("other", "x");
        params.put("vnp_Empty", "");

        assertTrue(gateway.verify(params).isPresent());
    }

    @Test
    void verifyRejectsTamperedMissingOrWrongMerchant() {
        Map<String, String> tampered = callback(CALLBACK_HASH);
        tampered.put("vnp_Amount", "100");
        assertTrue(gateway.verify(tampered).isEmpty());

        assertTrue(gateway.verify(callback(null)).isEmpty());
        assertTrue(gateway.verify(callback("deadbeef")).isEmpty());

        // Valid signature for another merchant code must not pass either.
        VnpayGateway other = new VnpayGateway("OTHERTMN", SECRET, PAY_URL, RETURN_URL);
        assertTrue(other.verify(callback(CALLBACK_HASH)).isEmpty());
    }

    @Test
    void enabledNeedsBothCredentials() {
        assertTrue(gateway.enabled());
        assertFalse(new VnpayGateway("", SECRET, PAY_URL, RETURN_URL).enabled());
        assertFalse(new VnpayGateway(TMN, " ", PAY_URL, RETURN_URL).enabled());
        assertTrue(new VnpayGateway("", "", PAY_URL, RETURN_URL).verify(callback(CALLBACK_HASH)).isEmpty());
    }

    static Map<String, String> callback(String hash) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("vnp_TmnCode", TMN);
        params.put("vnp_Amount", "50000000");
        params.put("vnp_BankCode", "NCB");
        params.put("vnp_BankTranNo", "VNP14012345");
        params.put("vnp_CardType", "ATM");
        params.put("vnp_PayDate", "20261224100500");
        params.put("vnp_OrderInfo", "Thanh toan don TGABC");
        params.put("vnp_TransactionNo", "14012345");
        params.put("vnp_ResponseCode", "00");
        params.put("vnp_TransactionStatus", "00");
        params.put("vnp_TxnRef", "P123A1");
        if (hash != null) {
            params.put("vnp_SecureHash", hash);
        }
        return params;
    }
}

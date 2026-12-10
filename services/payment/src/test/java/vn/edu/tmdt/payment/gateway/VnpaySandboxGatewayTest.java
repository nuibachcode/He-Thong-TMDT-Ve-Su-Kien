package vn.edu.tmdt.payment.gateway;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import vn.edu.tmdt.payment.domain.Payment;

class VnpaySandboxGatewayTest {

    @Test
    void payProducesSignedSandboxTransaction() {
        VnpaySandboxGateway gateway = new VnpaySandboxGateway();
        Payment payment = new Payment();
        payment.bookingCode = "TKT12345";
        payment.amount = new BigDecimal("500000");

        PaymentGateway.Result result = gateway.pay(payment);
        assertTrue(result.success());
        assertTrue(result.txnRef().startsWith("VNP-TKT12345-"));
    }
}

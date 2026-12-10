package vn.edu.tmdt.order.service;

import java.math.BigDecimal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Gui thong bao xac nhan don hang (log/audit noi bo; san sang noi SMTP khi cau hinh).
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    public void sendBookingConfirmation(String email, String bookingCode, BigDecimal totalAmount, String provider) {
        if (email == null || email.isBlank()) {
            return;
        }
        log.info("[EMAIL-CONFIRM] To={} Subject='[TicketGo] Xac nhan don hang {}' Amount={} VND Provider={}",
                email, bookingCode, totalAmount, provider);
    }
}

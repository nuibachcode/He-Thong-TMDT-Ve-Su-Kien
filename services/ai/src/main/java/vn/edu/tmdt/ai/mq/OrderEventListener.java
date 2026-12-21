package vn.edu.tmdt.ai.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import vn.edu.tmdt.ai.config.RabbitConfig;
import vn.edu.tmdt.ai.recommendation.PopularityService;

/**
 * Asynchronous link from the order service: every paid order raises the popularity of what was
 * bought. The order service does not wait for this, so a slow or stopped AI service never blocks
 * a payment; messages wait in the durable queue until the AI service reads them.
 */
@Component
public class OrderEventListener {

    private static final Logger log = LoggerFactory.getLogger(OrderEventListener.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final PopularityService popularity;
    private final ObjectMapper mapper;

    public OrderEventListener(PopularityService popularity, ObjectMapper mapper) {
        this.popularity = popularity;
        this.mapper = mapper;
    }

    @RabbitListener(queues = RabbitConfig.ORDER_QUEUE)
    public void onOrderConfirmed(String message) {
        PopularityService.ConfirmedOrder order;
        try {
            order = mapper.readValue(message, PopularityService.ConfirmedOrder.class);
        } catch (Exception ex) {
            // Older order services sent "code|txnRef|provider", which carries nothing to count.
            log.warn("Bo qua thong diep order.confirmed khong dung dinh dang: {}", message);
            return;
        }
        Boolean counted = popularity.recordConfirmed(order).block(TIMEOUT);
        log.info("Nhan order.confirmed {} ({}): {}", order.code(), order.bookingType(),
                Boolean.TRUE.equals(counted) ? "da cong luot dat" : "khong cong");
    }
}

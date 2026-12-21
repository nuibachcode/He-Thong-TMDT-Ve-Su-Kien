package vn.edu.tmdt.ai.recommendation;

import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.ReactiveMongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import vn.edu.tmdt.ai.domain.EventCard;
import vn.edu.tmdt.ai.domain.TourCard;

/**
 * Counts confirmed purchases per event/tour from the order service's order.confirmed messages,
 * so recommendations reflect what customers actually buy.
 */
@Service
public class PopularityService {

    private static final Logger log = LoggerFactory.getLogger(PopularityService.class);
    /** RabbitMQ delivers at least once; an order is counted once within this window. */
    private static final Duration DEDUP_WINDOW = Duration.ofDays(30);

    public record Item(Long refId, Integer quantity) {
    }

    /** Body of an order.confirmed message published by the order service. */
    public record ConfirmedOrder(String code, String bookingType, List<Item> items) {
    }

    private final ReactiveMongoTemplate mongo;
    private final ReactiveStringRedisTemplate redis;

    public PopularityService(ReactiveMongoTemplate mongo, ReactiveStringRedisTemplate redis) {
        this.mongo = mongo;
        this.redis = redis;
    }

    /** True when the order was counted now, false when it was invalid or already counted. */
    public Mono<Boolean> recordConfirmed(ConfirmedOrder order) {
        if (order == null || order.code() == null || order.code().isBlank() || order.items() == null
                || order.items().isEmpty()) {
            return Mono.just(false);
        }
        Class<?> card = "TOUR".equals(order.bookingType()) ? TourCard.class
                : "EVENT".equals(order.bookingType()) ? EventCard.class : null;
        if (card == null) {
            return Mono.just(false);
        }
        return firstDelivery(order.code())
                .flatMap(first -> {
                    if (!first) {
                        log.info("Don {} da duoc tinh luot dat truoc do, bo qua", order.code());
                        return Mono.just(false);
                    }
                    return Flux.fromIterable(order.items())
                            .filter(item -> item.refId() != null && item.quantity() != null && item.quantity() > 0)
                            .concatMap(item -> mongo.updateFirst(
                                    Query.query(Criteria.where("refIds").is(item.refId())),
                                    new Update().inc("bookings", item.quantity()), card))
                            .then(Mono.just(true));
                });
    }

    private Mono<Boolean> firstDelivery(String code) {
        return redis.opsForValue()
                .setIfAbsent("ai:order-counted:" + code, "1", DEDUP_WINDOW)
                .defaultIfEmpty(Boolean.FALSE)
                .onErrorResume(error -> {
                    // Without Redis a duplicate may be counted twice; losing the purchase would be worse.
                    log.warn("Khong kiem tra duoc don trung qua Redis: {}", error.getMessage());
                    return Mono.just(Boolean.TRUE);
                });
    }
}

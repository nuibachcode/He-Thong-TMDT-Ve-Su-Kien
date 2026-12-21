package vn.edu.tmdt.ai.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mongodb.client.result.UpdateResult;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.ReactiveMongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import reactor.core.publisher.Mono;
import vn.edu.tmdt.ai.domain.EventCard;
import vn.edu.tmdt.ai.domain.TourCard;

class PopularityServiceTest {

    private final ReactiveMongoTemplate mongo = mock(ReactiveMongoTemplate.class);
    private final ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ReactiveValueOperations<String, String> values = mock(ReactiveValueOperations.class);
    private final PopularityService service = new PopularityService(mongo, redis);

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(values);
        when(mongo.updateFirst(any(Query.class), any(Update.class), any(Class.class)))
                .thenReturn(Mono.just(UpdateResult.acknowledged(1, 1L, null)));
    }

    @Test
    void addsQuantityToTheCardSellingEachItem() {
        when(values.setIfAbsent(eq("ai:order-counted:TKT1"), eq("1"), any(Duration.class)))
                .thenReturn(Mono.just(true));

        boolean counted = service.recordConfirmed(new PopularityService.ConfirmedOrder("TKT1", "TOUR",
                List.of(new PopularityService.Item(100L, 2), new PopularityService.Item(101L, 1)))).block();

        assertThat(counted).isTrue();
        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongo, times(2)).updateFirst(query.capture(), update.capture(), eq(TourCard.class));
        assertThat(query.getAllValues().get(0).getQueryObject().get("refIds")).isEqualTo(100L);
        assertThat(update.getAllValues().get(0).getUpdateObject().toJson()).contains("\"bookings\": 2");
    }

    @Test
    void countsARedeliveredOrderOnlyOnce() {
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(Mono.just(false));

        boolean counted = service.recordConfirmed(new PopularityService.ConfirmedOrder("TKT1", "EVENT",
                List.of(new PopularityService.Item(10L, 1)))).block();

        assertThat(counted).isFalse();
        verify(mongo, never()).updateFirst(any(Query.class), any(Update.class), eq(EventCard.class));
    }

    @Test
    void ignoresMessagesWithoutItemsOrWithUnknownType() {
        assertThat(service.recordConfirmed(new PopularityService.ConfirmedOrder("TKT1", "EVENT", List.of()))
                .block()).isFalse();
        assertThat(service.recordConfirmed(new PopularityService.ConfirmedOrder("TKT1", "OTHER",
                List.of(new PopularityService.Item(10L, 1)))).block()).isFalse();
        verify(values, never()).setIfAbsent(anyString(), anyString(), any(Duration.class));
    }
}

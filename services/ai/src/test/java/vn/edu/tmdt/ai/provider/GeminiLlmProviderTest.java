package vn.edu.tmdt.ai.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;
import vn.edu.tmdt.ai.config.AiProperties;

class GeminiLlmProviderTest {

    private static final String ANSWER = """
            {"candidates":[{"content":{"parts":[
              {"text":"suy nghi noi bo","thought":true},
              {"text":"Tour Phu Quoc khong bao gom ve may bay."}]}}]}
            """;

    private final List<String> calledModels = new ArrayList<>();
    private final MutableClock clock = new MutableClock();

    @Test
    void fallsBackToNextModelWhenPrimaryIsOverloaded() {
        GeminiLlmProvider provider = provider(Map.of(
                "primary", HttpStatus.SERVICE_UNAVAILABLE,
                "lite", HttpStatus.OK));

        GeminiLlmProvider.Reply reply = provider.generateWithModel("system", "prompt").block();

        assertThat(reply.model()).isEqualTo("lite");
        assertThat(reply.text()).isEqualTo("Tour Phu Quoc khong bao gom ve may bay.");
        assertThat(calledModels).containsExactly("primary", "lite");
    }

    @Test
    void usesPrimaryModelWhenItAnswers() {
        GeminiLlmProvider provider = provider(Map.of("primary", HttpStatus.OK, "lite", HttpStatus.OK));

        assertThat(provider.generateWithModel("system", "prompt").block().model()).isEqualTo("primary");
        assertThat(calledModels).containsExactly("primary");
    }

    @Test
    void doesNotTryOtherModelsWhenTheRequestItselfIsWrong() {
        GeminiLlmProvider provider = provider(Map.of(
                "primary", HttpStatus.BAD_REQUEST,
                "lite", HttpStatus.OK));

        assertThatThrownBy(() -> provider.generate("system", "prompt").block())
                .isInstanceOf(WebClientResponseException.class);
        assertThat(calledModels).containsExactly("primary");
    }

    @Test
    void failsWhenEveryModelIsOverloaded() {
        GeminiLlmProvider provider = provider(Map.of(
                "primary", HttpStatus.SERVICE_UNAVAILABLE,
                "lite", HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> provider.generate("system", "prompt").block())
                .isInstanceOf(WebClientResponseException.class);
        assertThat(calledModels).containsExactly("primary", "lite");
    }

    @Test
    void skipsAFailedModelDuringItsCooldownThenTriesItAgain() {
        GeminiLlmProvider provider = provider(Map.of(
                "primary", HttpStatus.SERVICE_UNAVAILABLE,
                "lite", HttpStatus.OK));

        provider.generate("system", "first").block();
        provider.generate("system", "second").block();
        assertThat(calledModels).containsExactly("primary", "lite", "lite");

        clock.advance(GeminiLlmProvider.COOLDOWN.plusSeconds(1));
        provider.generate("system", "third").block();
        assertThat(calledModels).containsExactly("primary", "lite", "lite", "primary", "lite");
    }

    @Test
    void triesEveryModelAgainWhenAllAreCoolingDown() {
        GeminiLlmProvider provider = provider(Map.of(
                "primary", HttpStatus.SERVICE_UNAVAILABLE,
                "lite", HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> provider.generate("system", "first").block());
        assertThatThrownBy(() -> provider.generate("system", "second").block());

        assertThat(calledModels).containsExactly("primary", "lite", "primary", "lite");
    }

    @Test
    void stillTriesAModelThatIsCoolingDownWhenTheOthersFail() {
        Map<String, HttpStatus> status = new java.util.HashMap<>(Map.of(
                "primary", HttpStatus.SERVICE_UNAVAILABLE,
                "lite", HttpStatus.OK));
        GeminiLlmProvider provider = provider(status);
        provider.generate("system", "first").block();             // primary fails, lite answers

        clock.advance(java.time.Duration.ofSeconds(30));
        status.put("lite", HttpStatus.SERVICE_UNAVAILABLE);
        assertThatThrownBy(() -> provider.generate("system", "second").block()); // lite now cools longer

        clock.advance(java.time.Duration.ofSeconds(35));          // primary's cooldown is over, lite's is not
        status.put("lite", HttpStatus.OK);
        calledModels.clear();

        assertThat(provider.generateWithModel("system", "third").block().model()).isEqualTo("lite");
        assertThat(calledModels).containsExactly("primary", "lite");
    }

    @Test
    void listsPrimaryThenFallbacksWithoutDuplicates() {
        AiProperties.Gemini gemini = new AiProperties.Gemini("key", "primary", "embed",
                " lite , primary,,other ", null);

        assertThat(gemini.chatModels()).containsExactly("primary", "lite", "other");
        assertThat(gemini.attemptTimeoutSeconds()).isEqualTo(15);
    }

    private GeminiLlmProvider provider(Map<String, HttpStatus> statusByModel) {
        WebClient http = WebClient.builder()
                .exchangeFunction(request -> {
                    String path = request.url().getPath();
                    String model = path.substring(path.indexOf("/models/") + 8, path.indexOf(':'));
                    calledModels.add(model);
                    HttpStatus status = statusByModel.get(model);
                    return Mono.just(ClientResponse.create(status)
                            .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                            .body(status == HttpStatus.OK ? ANSWER : "{\"error\":{}}")
                            .build());
                })
                .build();
        AiProperties properties = new AiProperties("gemini", 768,
                new AiProperties.Gemini("key", "primary", "embed", "lite", 5), null, null, null);
        return new GeminiLlmProvider(http, properties, clock);
    }

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-12-21T00:00:00Z");

        void advance(java.time.Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}

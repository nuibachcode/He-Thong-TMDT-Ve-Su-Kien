package vn.edu.tmdt.ai.provider;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;
import vn.edu.tmdt.ai.config.AiProperties;

/**
 * Calls the Gemini generateContent API. The configured chat model is tried first, then each
 * fallback model, so a model that Google reports as overloaded (503), rate limited (429) or that
 * answers too slowly does not turn every answer into the extractive fallback.
 */
@Component
public class GeminiLlmProvider {

    private static final Logger log = LoggerFactory.getLogger(GeminiLlmProvider.class);

    /** How long a model that just failed is skipped, so each question does not wait on it again. */
    static final Duration COOLDOWN = Duration.ofSeconds(60);

    private final WebClient http;
    private final AiProperties properties;
    private final Clock clock;
    private final Map<String, Instant> coolingUntil = new ConcurrentHashMap<>();

    @Autowired
    public GeminiLlmProvider(WebClient.Builder builder, AiProperties properties) {
        this(builder.baseUrl("https://generativelanguage.googleapis.com/v1beta").build(), properties,
                Clock.systemUTC());
    }

    GeminiLlmProvider(WebClient http, AiProperties properties, Clock clock) {
        this.http = http;
        this.properties = properties;
        this.clock = clock;
    }

    public String name() {
        return "gemini";
    }

    /** Text of the first model that answers; errors only when every model failed. */
    public Mono<String> generate(String system, String prompt) {
        return generateWithModel(system, prompt).map(Reply::text);
    }

    /** Same as {@link #generate} but also tells which model produced the answer. */
    public Mono<Reply> generateWithModel(String system, String prompt) {
        List<String> configured = properties.gemini().chatModels();
        if (configured.isEmpty()) {
            return Mono.error(new IllegalStateException("Chua cau hinh GEMINI_CHAT_MODEL"));
        }
        Instant now = clock.instant();
        // Models that failed a moment ago are not dropped, only tried last: the one that just came out
        // of its cooldown may still be overloaded while another has recovered.
        List<String> models = java.util.stream.Stream.concat(
                configured.stream().filter(model -> !coolingDown(model, now)),
                configured.stream().filter(model -> coolingDown(model, now))).toList();
        Duration timeout = Duration.ofSeconds(properties.gemini().attemptTimeoutSeconds());
        Mono<Reply> chain = Mono.error(new IllegalStateException("Khong model Gemini nao tra loi"));
        // Built back to front: each model falls through to the next one on a transient failure.
        for (int i = models.size() - 1; i >= 0; i--) {
            String model = models.get(i);
            Mono<Reply> next = chain;
            boolean last = i == models.size() - 1;
            chain = call(model, system, prompt, timeout)
                    .doOnError(GeminiLlmProvider::transientFailure,
                            error -> coolingUntil.put(model, clock.instant().plus(COOLDOWN)))
                    .doOnSuccess(reply -> coolingUntil.remove(model))
                    .onErrorResume(error -> !last && transientFailure(error), error -> {
                        log.warn("Gemini model {} khong dung duoc ({}), tam bo qua {}s va thu model tiep theo",
                                model, describe(error), COOLDOWN.toSeconds());
                        return next;
                    });
        }
        return chain;
    }

    private boolean coolingDown(String model, Instant now) {
        return coolingUntil.getOrDefault(model, Instant.MIN).isAfter(now);
    }

    private Mono<Reply> call(String model, String system, String prompt, Duration timeout) {
        Map<String, Object> body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", system))),
                "contents", List.of(Map.of(
                        "role", "user",
                        "parts", List.of(Map.of("text", prompt)))),
                "generationConfig", Map.of(
                        "temperature", 0.2,
                        "maxOutputTokens", properties.rag().maxOutputTokens()));
        return http.post()
                .uri("/models/{model}:generateContent", model)
                .header("x-goog-api-key", properties.gemini().apiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .retrieve()
                .bodyToMono(JsonNode.class)
                .timeout(timeout)
                .map(response -> new Reply(parse(response), model))
                // An empty answer (blocked, or cut off before any text) is worth another model too.
                .flatMap(reply -> reply.text().isBlank()
                        ? Mono.error(new EmptyAnswerException(model))
                        : Mono.just(reply));
    }

    static boolean transientFailure(Throwable error) {
        if (error instanceof WebClientResponseException response) {
            int status = response.getStatusCode().value();
            // 404: a retired model name; 429: quota; 5xx: overloaded or failing.
            return status == 404 || status == 429 || status >= 500;
        }
        return error instanceof TimeoutException
                || error instanceof WebClientRequestException
                || error instanceof EmptyAnswerException;
    }

    private static String describe(Throwable error) {
        if (error instanceof WebClientResponseException response) {
            return "HTTP " + response.getStatusCode().value();
        }
        return error.getClass().getSimpleName();
    }

    static String parse(JsonNode response) {
        JsonNode parts = response == null
                ? null
                : response.path("candidates").path(0).path("content").path("parts");
        if (parts == null || !parts.isArray() || parts.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (JsonNode part : parts) {
            // Parts marked as thoughts are the model's reasoning, not the answer.
            if (part.path("thought").asBoolean(false)) {
                continue;
            }
            String text = part.path("text").asText("");
            if (!text.isBlank()) {
                if (!sb.isEmpty()) {
                    sb.append('\n');
                }
                sb.append(text.trim());
            }
        }
        return sb.toString();
    }

    public record Reply(String text, String model) {
    }

    static final class EmptyAnswerException extends RuntimeException {
        EmptyAnswerException(String model) {
            super("Gemini model " + model + " tra ve cau tra loi rong");
        }
    }
}

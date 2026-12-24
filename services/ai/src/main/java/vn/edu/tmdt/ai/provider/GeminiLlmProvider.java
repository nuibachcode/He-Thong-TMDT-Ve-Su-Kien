package vn.edu.tmdt.ai.provider;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import vn.edu.tmdt.ai.config.AiProperties;

@Component
public class GeminiLlmProvider {

    /** Leaked drafting notes such as "(Checking constraints: Friendly, Vietnamese, ...):**". */
    private static final Pattern SCRATCHPAD = Pattern.compile(
            "\\(\\s*checking constraints[^)]*\\)\\s*:?\\**\\s*", Pattern.CASE_INSENSITIVE);

    private final WebClient http;
    private final AiProperties properties;
    private final String thinkingLevel;

    public GeminiLlmProvider(WebClient.Builder builder, AiProperties properties,
                             @Value("${ai.gemini.thinking-level:low}") String thinkingLevel) {
        this.http = builder.baseUrl("https://generativelanguage.googleapis.com/v1beta").build();
        this.properties = properties;
        this.thinkingLevel = thinkingLevel == null ? "" : thinkingLevel.trim();
    }

    public String name() {
        return "gemini";
    }

    public Mono<String> generate(String system, String prompt) {
        // Thinking tokens count against maxOutputTokens, so a long internal reasoning cuts the answer short.
        Map<String, Object> generation = new HashMap<>();
        generation.put("temperature", 0.2);
        generation.put("maxOutputTokens", properties.rag().maxOutputTokens());
        if (!thinkingLevel.isEmpty()) {
            generation.put("thinkingConfig", Map.of("thinkingLevel", thinkingLevel));
        }
        Map<String, Object> body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", system))),
                "contents", List.of(Map.of(
                        "role", "user",
                        "parts", List.of(Map.of("text", prompt)))),
                "generationConfig", generation);

        return http.post()
                .uri("/models/{model}:generateContent", properties.gemini().chatModel())
                .header("x-goog-api-key", properties.gemini().apiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .retrieve()
                .bodyToMono(JsonNode.class)
                .timeout(Duration.ofSeconds(45))
                .map(GeminiLlmProvider::parse);
    }

    /**
     * Joins the visible answer parts. Thought parts are skipped, and an answer cut off by the token limit
     * is reported as empty so the caller falls back to the extractive answer instead of showing half a sentence.
     */
    static String parse(JsonNode response) {
        JsonNode candidate = response == null ? null : response.path("candidates").path(0);
        if (candidate == null || candidate.isMissingNode()) {
            return "";
        }
        if ("MAX_TOKENS".equals(candidate.path("finishReason").asText(""))) {
            return "";
        }
        JsonNode parts = candidate.path("content").path("parts");
        if (!parts.isArray() || parts.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (JsonNode part : parts) {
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
        return SCRATCHPAD.matcher(sb).replaceAll("").trim();
    }
}

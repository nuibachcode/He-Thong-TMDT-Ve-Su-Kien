package vn.edu.tmdt.ai.config;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import vn.edu.tmdt.ai.domain.Answer;

/**
 * Counters for Grafana: how many questions the assistant answers, through which provider,
 * how often it had to fall back (Gemini unavailable, quota...) or refuse an off-topic question,
 * and the thumbs up/down it receives. Nothing about who asked.
 */
@Component
public class AiMeters {

    private final MeterRegistry registry;

    public AiMeters(MeterRegistry registry) {
        this.registry = registry;
        // Start the thumbs counters at 0 so the dashboard shows "0" instead of "No data".
        feedback("up");
        feedback("down");
    }

    public void answered(Answer answer) {
        Counter.builder("ticketgo.ai.answers")
                .description("Số câu trả lời của trợ lý AI")
                .tag("provider", answer.provider() == null ? "unknown" : answer.provider())
                .tag("fallback", String.valueOf(answer.fallback()))
                .tag("refused", String.valueOf(answer.refused()))
                .register(registry)
                .increment();
    }

    public void rated(int rating) {
        feedback(rating > 0 ? "up" : rating < 0 ? "down" : "neutral").increment();
    }

    private Counter feedback(String rating) {
        return Counter.builder("ticketgo.ai.feedback")
                .description("Đánh giá câu trả lời AI")
                .tag("rating", rating)
                .register(registry);
    }
}

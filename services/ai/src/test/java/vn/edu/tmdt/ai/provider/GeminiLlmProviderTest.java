package vn.edu.tmdt.ai.provider;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class GeminiLlmProviderTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static JsonNode json(String value) throws Exception {
        return MAPPER.readTree(value);
    }

    @Test
    void joinsVisibleParts() throws Exception {
        JsonNode response = json("""
                {"candidates":[{"finishReason":"STOP","content":{"parts":[
                  {"text":"Dạ, tour không bao gồm vé máy bay."},{"text":" Bạn lưu ý nhé."}]}}]}
                """);

        assertThat(GeminiLlmProvider.parse(response))
                .isEqualTo("Dạ, tour không bao gồm vé máy bay.\nBạn lưu ý nhé.");
    }

    @Test
    void skipsThoughtParts() throws Exception {
        JsonNode response = json("""
                {"candidates":[{"finishReason":"STOP","content":{"parts":[
                  {"thought":true,"text":"Planning the reply..."},{"text":"Chào bạn!"}]}}]}
                """);

        assertThat(GeminiLlmProvider.parse(response)).isEqualTo("Chào bạn!");
    }

    @Test
    void truncatedAnswerIsTreatedAsEmpty() throws Exception {
        JsonNode response = json("""
                {"candidates":[{"finishReason":"MAX_TOKENS","content":{"parts":[{"text":"Dạ, tour (N"}]}}]}
                """);

        assertThat(GeminiLlmProvider.parse(response)).isEmpty();
    }

    @Test
    void removesLeakedDraftingNotes() throws Exception {
        JsonNode response = json("""
                {"candidates":[{"finishReason":"STOP","content":{"parts":[
                  {"text":"(Checking constraints: Friendly, Vietnamese, <= 180 words, citations included):** Dạ, giá từ 5.490.000 VND."}]}}]}
                """);

        assertThat(GeminiLlmProvider.parse(response)).isEqualTo("Dạ, giá từ 5.490.000 VND.");
    }

    @Test
    void missingCandidatesGiveEmpty() throws Exception {
        assertThat(GeminiLlmProvider.parse(json("{}"))).isEmpty();
        assertThat(GeminiLlmProvider.parse(null)).isEmpty();
    }
}

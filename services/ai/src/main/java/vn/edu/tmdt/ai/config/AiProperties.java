package vn.edu.tmdt.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ai")
public record AiProperties(
        String provider,
        Integer embeddingDimension,
        Gemini gemini,
        Rag rag,
        Cache cache,
        RateLimit rateLimit) {

    public AiProperties {
        provider = provider == null || provider.isBlank() ? "mock" : provider.toLowerCase();
        embeddingDimension = embeddingDimension == null ? 768 : embeddingDimension;
        gemini = gemini == null ? new Gemini(null, null, null, null, null) : gemini;
        rag = rag == null ? new Rag(5, 0.55, 0.12, 800) : rag;
        cache = cache == null ? new Cache(true, 900) : cache;
        rateLimit = rateLimit == null ? new RateLimit(true, 20) : rateLimit;
    }

    public boolean geminiEnabled() {
        return "gemini".equals(provider)
                && gemini.apiKey() != null && !gemini.apiKey().isBlank();
    }

    /**
     * chatModel is tried first; fallbackModels (comma separated) are tried in order when it is
     * overloaded, out of quota or too slow. Each attempt waits at most attemptTimeoutSeconds.
     */
    public record Gemini(String apiKey, String chatModel, String embeddingModel, String fallbackModels,
                         Integer attemptTimeoutSeconds) {

        public Gemini {
            attemptTimeoutSeconds = attemptTimeoutSeconds == null || attemptTimeoutSeconds <= 0
                    ? 15 : attemptTimeoutSeconds;
        }

        /** The primary model followed by the fallbacks, without blanks or duplicates. */
        public java.util.List<String> chatModels() {
            java.util.LinkedHashSet<String> models = new java.util.LinkedHashSet<>();
            if (chatModel != null && !chatModel.isBlank()) {
                models.add(chatModel.trim());
            }
            if (fallbackModels != null) {
                for (String model : fallbackModels.split(",")) {
                    if (!model.isBlank()) {
                        models.add(model.trim());
                    }
                }
            }
            return java.util.List.copyOf(models);
        }
    }

    public record Rag(Integer topK, Double geminiThreshold, Double lexicalThreshold, Integer maxOutputTokens) {
        public Rag {
            topK = topK == null ? 5 : topK;
            geminiThreshold = geminiThreshold == null ? 0.55 : geminiThreshold;
            lexicalThreshold = lexicalThreshold == null ? 0.12 : lexicalThreshold;
            maxOutputTokens = maxOutputTokens == null ? 800 : maxOutputTokens;
        }
    }

    public record Cache(Boolean enabled, Integer ttlSeconds) {
        public Cache {
            enabled = enabled == null || enabled;
            ttlSeconds = ttlSeconds == null ? 900 : ttlSeconds;
        }
    }

    public record RateLimit(Boolean enabled, Integer perMinute) {
        public RateLimit {
            enabled = enabled == null || enabled;
            perMinute = perMinute == null ? 20 : perMinute;
        }
    }
}

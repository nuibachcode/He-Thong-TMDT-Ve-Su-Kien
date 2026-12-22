package vn.edu.tmdt.ai.rag;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import vn.edu.tmdt.ai.cache.AnswerCache;
import vn.edu.tmdt.ai.cache.AnswerCache.CachedAnswer;
import vn.edu.tmdt.ai.cache.RateLimiter;
import vn.edu.tmdt.ai.common.ApiException;
import vn.edu.tmdt.ai.common.TextNormalizer;
import vn.edu.tmdt.ai.config.AiProperties;
import vn.edu.tmdt.ai.domain.Answer;
import vn.edu.tmdt.ai.domain.ChatMessageRow;
import vn.edu.tmdt.ai.domain.ChatSessionRow;
import vn.edu.tmdt.ai.domain.Citation;
import vn.edu.tmdt.ai.domain.KnowledgeHit;
import vn.edu.tmdt.ai.provider.EmbeddingRouter;
import vn.edu.tmdt.ai.provider.GeminiLlmProvider;
import vn.edu.tmdt.ai.repository.ChatRepository;
import vn.edu.tmdt.ai.repository.KnowledgeRepository;

@Service
public class RagService {

    private static final Logger log = LoggerFactory.getLogger(RagService.class);

    private static final String REFUSAL = "Mình chưa có thông tin về nội dung này trong hệ thống. "
            + "Bạn có thể xem danh sách tour đang mở bán hoặc liên hệ hỗ trợ 1900 0000 nhé.";

    private static final List<String> OFF_DOMAIN = List.of(
            "thoi tiet", "gia vang", "ty gia", "chung khoan", "bong da", "tin tuc",
            "thoi su", "bau cu", "bitcoin", "crypto", "ngoai te", "chinh tri",
            "dien anh", "am nhac the gioi", "lich am");

    private static final Set<String> STOPWORDS = Set.of(
            "tour", "ve", "va", "co", "cua", "cho", "khi", "thi", "la", "cac", "nhung",
            "mot", "ngay", "dem", "gia", "bao", "nhieu", "nay", "hom", "the", "nao", "gi",
            "dau", "ai", "khong", "duoc", "voi", "hay", "hoac", "neu", "truoc", "sau",
            "may", "loai", "nhe", "giup", "toi", "minh", "ban", "em", "anh", "chi",
            "can", "muon", "biet", "hoi", "do", "kia", "rang", "de", "tai", "tu", "den",
            "trong", "ngoai", "cung", "rat", "cach", "ra", "sao");

    /** Folded words that point back to something said earlier in the conversation. */
    private static final List<String> FOLLOW_UP_MARKERS = List.of(
            "do", "nay", "kia", "ay", "no", "tren", "vua roi", "thi sao", "con", "the con",
            "cai do", "tour do", "su kien do", "lich do");
    private static final Pattern MONEY = Pattern.compile("\\d{1,3}(?:\\.\\d{3})+");
    private static final Pattern DATE = Pattern.compile("\\d{1,2}/\\d{1,2}(?:/\\d{4})?");

    private final AiProperties properties;
    private final EmbeddingRouter embedding;
    private final KnowledgeRepository knowledge;
    private final ChatRepository chat;
    private final GeminiLlmProvider geminiLlm;
    private final ExtractiveAnswerer extractive;
    private final AnswerCache answerCache;
    private final RateLimiter rateLimiter;
    private final ObjectMapper mapper;

    public RagService(AiProperties properties, EmbeddingRouter embedding, KnowledgeRepository knowledge,
                      ChatRepository chat, GeminiLlmProvider geminiLlm, ExtractiveAnswerer extractive,
                      AnswerCache answerCache, RateLimiter rateLimiter, ObjectMapper mapper) {
        this.properties = properties;
        this.embedding = embedding;
        this.knowledge = knowledge;
        this.chat = chat;
        this.geminiLlm = geminiLlm;
        this.extractive = extractive;
        this.answerCache = answerCache;
        this.rateLimiter = rateLimiter;
        this.mapper = mapper;
    }

    public Mono<Answer> ask(Long sessionId, String rawMessage, Long userId, String guestKey) {
        long start = System.currentTimeMillis();
        String question = rawMessage == null ? "" : rawMessage.trim();
        if (question.isEmpty()) {
            return Mono.error(ApiException.badRequest("Câu hỏi không được để trống"));
        }
        if (question.length() > 1000) {
            return Mono.error(ApiException.badRequest("Câu hỏi quá dài (tối đa 1000 ký tự)"));
        }

        return rateLimiter.check(identity(userId, guestKey))
                .then(resolveSession(sessionId, userId, guestKey))
                .flatMap(session -> chat.addMessage(session.id(), "USER", question, null, null, 0, false, false)
                        .then(chat.recent(session.id(), 9).collectList())
                        .flatMap(history -> compute(question, previousTurns(history, question)))
                        .flatMap(computed -> saveAnswer(session, question, computed, start)));
    }

    public Mono<List<ChatMessageRow>> history(Long sessionId, Long userId, String guestKey) {
        return resolveSession(sessionId, userId, guestKey)
                .thenMany(chat.history(sessionId))
                .collectList();
    }

    /** Only the person who received an answer may rate it. */
    public Mono<Void> feedback(Long messageId, Long userId, int rating, String comment) {
        if (rating != 1 && rating != -1) {
            return Mono.error(ApiException.badRequest("Đánh giá chỉ nhận 1 hoặc -1"));
        }
        if (comment != null && comment.length() > 500) {
            return Mono.error(ApiException.badRequest("Góp ý tối đa 500 ký tự"));
        }
        return chat.findSessionOfAnswer(messageId)
                .switchIfEmpty(Mono.error(ApiException.notFound("Không tìm thấy câu trả lời")))
                .flatMap(session -> userId != null && userId.equals(session.userId())
                        ? chat.addFeedback(messageId, userId, rating, comment)
                        : Mono.error(ApiException.forbidden("Bạn chỉ đánh giá được câu trả lời trong cuộc trò chuyện của mình")));
    }

    /** Removes a conversation for good; the anonymous quality statistics stay. */
    public Mono<Void> deleteSession(Long sessionId, Long userId) {
        return resolveSession(sessionId, userId, null)
                .flatMap(session -> chat.deleteSession(session.id()))
                .then();
    }

    /** The conversation before this question: the question itself was just stored as the last row. */
    static List<ChatMessageRow> previousTurns(List<ChatMessageRow> recent, String question) {
        if (recent.isEmpty()) {
            return recent;
        }
        ChatMessageRow last = recent.get(recent.size() - 1);
        if ("USER".equals(last.role()) && question.equals(last.content())) {
            return recent.subList(0, recent.size() - 1);
        }
        return recent;
    }

    private Mono<Computed> compute(String question, List<ChatMessageRow> history) {
        String llmProvider = llmProvider();
        String embeddingProvider = embedding.providerName();
        if (!history.isEmpty()) {
            // A follow-up depends on its conversation, so an answer cached for the same words
            // in another conversation could be about something else entirely.
            return retrieve(question, history, llmProvider, embeddingProvider);
        }

        return answerCache.get(TextNormalizer.fold(question), embeddingProvider + ":" + llmProvider)
                .map(cached -> new Computed(cached.answer(), cached.citations(),
                        cached.refused(), cached.fallback(), llmProvider, true))
                .switchIfEmpty(Mono.defer(() -> retrieve(question, history, llmProvider, embeddingProvider)
                        .flatMap(computed -> answerCache.put(TextNormalizer.fold(question),
                                embeddingProvider + ":" + llmProvider,
                                new CachedAnswer(computed.answer(), computed.citations(),
                                        computed.refused(), computed.fallback()))
                                .thenReturn(computed))));
    }

    private Mono<Computed> retrieve(String question, List<ChatMessageRow> history,
                                    String llmProvider, String embeddingProvider) {
        if (isOffDomain(question)) {
            return Mono.just(refusal(llmProvider));
        }

        double threshold = "gemini".equals(embeddingProvider)
                ? properties.rag().geminiThreshold() : properties.rag().lexicalThreshold();

        return searchQuery(question, history, llmProvider).flatMap(query -> embedding.embed(query)
                .flatMapMany(vector -> knowledge.search(embeddingProvider, vector, threshold,
                        properties.rag().topK()))
                .collectList()
                .map(hits -> "lexical".equals(embeddingProvider) ? lexicalFilter(hits, query) : hits)
                .flatMap(hits -> {
                    log.info("RAG q='{}' search='{}' embedding={} hits={}", question, query,
                            embeddingProvider, hits.size());
                    if (hits.isEmpty()) {
                        return Mono.just(refusal(llmProvider));
                    }
                    List<Citation> citations = hits.stream()
                            .map(hit -> new Citation(hit.sourceType(), hit.sourceId(), hit.title(),
                                    hit.url(), Math.round(hit.score() * 1000) / 1000.0))
                            .toList();
                    String prompt = PromptBuilder.build(question, hits, history);
                    return generate(query, hits, prompt, llmProvider)
                            .map(answer -> new Computed(answer.answer(), citations,
                                    answer.refused(), answer.fallback(), llmProvider, false));
                }));
    }

    /**
     * What to search the knowledge base for. "Tour đó giá bao nhiêu?" alone matches nothing useful,
     * so a follow-up is first turned into a standalone question using the conversation.
     */
    Mono<String> searchQuery(String question, List<ChatMessageRow> history, String llmProvider) {
        if (history.isEmpty() || !looksLikeFollowUp(question)) {
            return Mono.just(question);
        }
        String fallback = withPreviousQuestion(question, history);
        if (!"gemini".equals(llmProvider)) {
            return Mono.just(fallback);
        }
        return geminiLlm.generate(PromptBuilder.REWRITE_SYSTEM, PromptBuilder.rewrite(question, history))
                .map(rewritten -> rewritten.lines().findFirst().orElse("").trim())
                .filter(rewritten -> !rewritten.isBlank() && rewritten.length() <= 300)
                .defaultIfEmpty(fallback)
                .onErrorResume(error -> {
                    log.warn("Khong viet lai duoc cau hoi noi tiep: {}", error.getMessage());
                    return Mono.just(fallback);
                });
    }

    /** Short questions or ones pointing back ("đó", "này", "còn ... thì sao") need the conversation. */
    static boolean looksLikeFollowUp(String question) {
        List<String> tokens = TextNormalizer.tokens(question);
        if (tokens.size() <= 4) {
            return true;
        }
        String folded = " " + String.join(" ", tokens) + " ";
        return FOLLOW_UP_MARKERS.stream().anyMatch(marker -> folded.contains(" " + marker + " "));
    }

    private static String withPreviousQuestion(String question, List<ChatMessageRow> history) {
        for (int i = history.size() - 1; i >= 0; i--) {
            ChatMessageRow row = history.get(i);
            if ("USER".equals(row.role())) {
                return row.content() + " " + question;
            }
        }
        return question;
    }

    private Mono<Generated> generate(String question, List<KnowledgeHit> hits, String prompt,
                                     String llmProvider) {
        if (!"gemini".equals(llmProvider)) {
            String answer = extractive.answer(hits, question);
            return Mono.just(new Generated(answer, false, false));
        }
        return geminiLlm.generateWithModel(PromptBuilder.SYSTEM, prompt)
                .map(reply -> {
                    String answer = reply.text();
                    if (answer == null || answer.isBlank() || !numbersGrounded(answer, hits)) {
                        log.warn("Gemini {} tra loi rong hoac co so lieu khong co trong nguon, dung extractive",
                                reply.model());
                        return new Generated(extractive.answer(hits, question), true, false);
                    }
                    log.info("Gemini tra loi bang model {}", reply.model());
                    return new Generated(answer, false, containsRefusal(answer));
                })
                .onErrorResume(error -> {
                    log.warn("Gemini loi, dung extractive: {}", error.getMessage());
                    return Mono.just(new Generated(extractive.answer(hits, question), true, false));
                });
    }

    private Mono<Answer> saveAnswer(ChatSessionRow session, String question, Computed computed, long start) {
        long latency = System.currentTimeMillis() - start;
        String citationsJson;
        try {
            citationsJson = mapper.writeValueAsString(computed.citations());
        } catch (Exception ex) {
            citationsJson = "[]";
        }
        String finalCitations = citationsJson;
        return chat.addMessage(session.id(), "ASSISTANT", computed.answer(), finalCitations,
                        computed.provider(), (int) latency, computed.fallback(), computed.refused())
                .flatMap(messageId -> chat.touchSession(session.id())
                        .thenReturn(new Answer(session.id(), messageId, computed.answer(),
                                computed.citations(), computed.provider(), latency,
                                computed.refused(), computed.fallback())));
    }

    private Mono<ChatSessionRow> resolveSession(Long sessionId, Long userId, String guestKey) {
        if (sessionId == null) {
            return chat.createSession(userId, guestKey)
                    .map(id -> new ChatSessionRow(id, userId, guestKey));
        }
        return chat.findSession(sessionId)
                .switchIfEmpty(Mono.error(ApiException.notFound("Không tìm thấy phiên chat")))
                .flatMap(session -> {
                    boolean allowed = session.userId() != null
                            ? session.userId().equals(userId)
                            : session.guestKey() != null && session.guestKey().equals(guestKey);
                    if (!allowed) {
                        return Mono.error(ApiException.forbidden("Bạn không có quyền truy cập phiên chat này"));
                    }
                    return Mono.just(session);
                });
    }

    private List<KnowledgeHit> lexicalFilter(List<KnowledgeHit> hits, String question) {
        List<String> distinctive = TextNormalizer.tokens(question).stream()
                .filter(token -> !STOPWORDS.contains(token))
                .limit(8)
                .toList();
        if (distinctive.isEmpty()) {
            return hits;
        }
        // Hashing similarity favours long documents repeating common words, so hits whose title names
        // what was asked about (a destination, a policy) go first; the sort keeps score order otherwise.
        return hits.stream()
                .filter(hit -> overlap(hit.content(), distinctive) >= 1)
                .sorted(Comparator.comparingLong((KnowledgeHit hit) -> titleMatches(hit.title(), distinctive))
                        .reversed())
                .toList();
    }

    private long titleMatches(String title, List<String> tokens) {
        List<String> words = TextNormalizer.tokens(title);
        return tokens.stream().filter(words::contains).count();
    }

    private int overlap(String content, List<String> tokens) {
        String folded = TextNormalizer.fold(content);
        int count = 0;
        for (String token : tokens) {
            if (folded.contains(token)) {
                count++;
            }
        }
        return count;
    }

    private boolean isOffDomain(String question) {
        String folded = TextNormalizer.fold(question);
        return OFF_DOMAIN.stream().anyMatch(folded::contains);
    }

    private boolean numbersGrounded(String answer, List<KnowledgeHit> hits) {
        StringBuilder context = new StringBuilder();
        for (KnowledgeHit hit : hits) {
            context.append(hit.content().replace(".", "")).append(' ');
        }
        String normalizedContext = context.toString();

        Matcher money = MONEY.matcher(answer);
        while (money.find()) {
            if (!normalizedContext.contains(money.group().replace(".", ""))) {
                return false;
            }
        }
        Matcher date = DATE.matcher(answer);
        while (date.find()) {
            if (!normalizedContext.contains(date.group())) {
                return false;
            }
        }
        return true;
    }

    private boolean containsRefusal(String answer) {
        String folded = TextNormalizer.fold(answer);
        return folded.contains("chua co thong tin") || folded.contains("khong co thong tin");
    }

    private String llmProvider() {
        return properties.geminiEnabled() ? "gemini" : "mock";
    }

    private String identity(Long userId, String guestKey) {
        if (userId != null) {
            return "u" + userId;
        }
        if (guestKey != null && !guestKey.isBlank()) {
            return "g" + guestKey;
        }
        return "anonymous";
    }

    private Computed refusal(String provider) {
        return new Computed(REFUSAL, List.of(), true, false, provider, false);
    }

    private record Generated(String answer, boolean fallback, boolean refused) {
    }

    private record Computed(String answer, List<Citation> citations, boolean refused, boolean fallback,
                            String provider, boolean cached) {
    }
}

package vn.edu.tmdt.ai.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import vn.edu.tmdt.ai.cache.AnswerCache;
import vn.edu.tmdt.ai.cache.RateLimiter;
import vn.edu.tmdt.ai.common.ApiException;
import vn.edu.tmdt.ai.config.AiProperties;
import vn.edu.tmdt.ai.domain.Answer;
import vn.edu.tmdt.ai.domain.ChatSessionRow;
import vn.edu.tmdt.ai.domain.ChatMessageRow;
import vn.edu.tmdt.ai.domain.Citation;
import vn.edu.tmdt.ai.domain.KnowledgeHit;
import vn.edu.tmdt.ai.ingest.CatalogClient;
import vn.edu.tmdt.ai.ingest.IngestService;
import vn.edu.tmdt.ai.ingest.SeedLoader;
import vn.edu.tmdt.ai.provider.EmbeddingRouter;
import vn.edu.tmdt.ai.provider.GeminiLlmProvider;
import vn.edu.tmdt.ai.provider.LexicalEmbeddingProvider;
import vn.edu.tmdt.ai.repository.ChatRepository;
import vn.edu.tmdt.ai.repository.EventCardRepository;
import vn.edu.tmdt.ai.repository.KnowledgeRepository;
import vn.edu.tmdt.ai.repository.TourCardRepository;

class RagServiceTest {

    private final ChatRepository chat = mock(ChatRepository.class);
    private final RagService rag = new RagService(mock(AiProperties.class), mock(EmbeddingRouter.class),
            mock(KnowledgeRepository.class), chat, mock(GeminiLlmProvider.class), new ExtractiveAnswerer(),
            mock(AnswerCache.class), mock(RateLimiter.class), new ObjectMapper());

    @Test
    void guestSessionRequiresGuestKey() {
        session(null, "guest-a");

        assertForbidden(null, null);
    }

    @Test
    void guestSessionRejectsWrongGuestKey() {
        session(null, "guest-a");

        assertForbidden(null, "guest-b");
    }

    @Test
    void guestSessionWithoutStoredKeyIsNotReadable() {
        session(null, null);

        assertForbidden(null, "guest-a");
        assertForbidden(7L, null);
    }

    @Test
    void guestSessionIsReadableWithItsKey() {
        session(null, "guest-a");

        assertThat(rag.history(1L, null, "guest-a").block()).isEmpty();
    }

    @Test
    void userSessionIsReadableOnlyByItsOwner() {
        session(7L, "guest-a");

        assertThat(rag.history(1L, 7L, null).block()).isEmpty();
        assertForbidden(8L, "guest-a");
        assertForbidden(null, "guest-a");
    }

    @Test
    void onlyTheOwnerOfAConversationCanRateOrDeleteIt() {
        when(chat.findSessionOfAnswer(5L)).thenReturn(Mono.just(new ChatSessionRow(1L, 7L, null)));
        when(chat.addFeedback(5L, 7L, -1, "sai giá")).thenReturn(Mono.empty());
        session(7L, null);
        when(chat.deleteSession(1L)).thenReturn(Mono.just(1L));

        rag.feedback(5L, 7L, -1, "sai giá").block();
        assertThatThrownBy(() -> rag.feedback(5L, 8L, 1, null).block())
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        rag.deleteSession(1L, 7L).block();
        assertThatThrownBy(() -> rag.deleteSession(1L, 8L).block())
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void ratingAnUnknownAnswerIsNotFound() {
        when(chat.findSessionOfAnswer(99L)).thenReturn(Mono.empty());

        assertThatThrownBy(() -> rag.feedback(99L, 7L, 1, null).block())
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    // ---------- demo questions (docs/11) against catalog-shaped data, AI_PROVIDER=mock ----------

    @Test
    void answersRefundQuestionFromPolicy() {
        Answer answer = demo("Huỷ tour trước 5 ngày có được hoàn tiền không?");

        assertThat(answer.answer()).contains("trước ngày khởi hành").doesNotContain("50%");
        assertThat(answer.citations()).extracting(Citation::title)
                .contains("Chính sách hủy đơn vé sự kiện và tour");
    }

    @Test
    void answersPhuQuocFlightQuestionFromCatalogTour() {
        Answer answer = demo("Tour Phú Quốc có bao gồm vé máy bay không?");

        assertThat(answer.answer()).contains("Không bao gồm vé máy bay");
        assertThat(answer.citations()).extracting(Citation::url).contains("/tours/tour-phu-quoc-4n3d");
    }

    @Test
    void comparesBothDaLatTours() {
        Answer answer = demo("Tour Đà Lạt 3 ngày và 4 ngày khác nhau thế nào?");

        assertThat(answer.answer()).contains("Tour Đà Lạt 3N2Đ").contains("Tour Đà Lạt 4N3Đ");
        assertThat(answer.citations()).extracting(Citation::url)
                .contains("/tours/tour-da-lat-3n2d", "/tours/tour-da-lat-4n3d");
    }

    @Test
    void refusesWeatherQuestion() {
        Answer answer = demo("Hôm nay thời tiết Hà Nội thế nào?");

        assertThat(answer.refused()).isTrue();
        assertThat(answer.citations()).isEmpty();
    }

    // ---------- organizer description ----------

    @Test
    void mockDescriptionUsesInputsAndInventsNoPrice() {
        String text = descriptions(mock(RateLimiter.class, call -> Mono.empty()), false,
                mock(GeminiLlmProvider.class)).describe("u2", " Đà Lạt ", 3, "ẩm thực").block();

        assertThat(text).contains("Đà Lạt").contains("3 ngày").contains("ẩm thực")
                .doesNotContainPattern("\\d{1,3}\\.\\d{3}").doesNotContain("đồng/");
    }

    @Test
    void descriptionRejectsMissingDestinationAndDaysOutOfRange() {
        RateLimiter limiter = mock(RateLimiter.class);
        DescriptionService service = descriptions(limiter, false, mock(GeminiLlmProvider.class));

        assertBadRequest(service.describe("u2", " ", 3, null));
        assertBadRequest(service.describe("u2", "Đà Lạt", 0, null));
        assertBadRequest(service.describe("u2", "Đà Lạt", 31, null));
        assertBadRequest(service.describe("u2", "Đà Lạt", null, null));
        verifyNoInteractions(limiter);
    }

    @Test
    void descriptionFallsBackToTemplateWhenGeminiFailsOrInventsAPrice() {
        GeminiLlmProvider gemini = mock(GeminiLlmProvider.class);
        DescriptionService service = descriptions(mock(RateLimiter.class, call -> Mono.empty()), true, gemini);
        when(gemini.generate(anyString(), anyString()))
                .thenReturn(Mono.error(new IllegalStateException("quota")),
                        Mono.just("Chỉ 2.000.000 đồng"), Mono.just("Mô tả từ Gemini"));

        assertThat(service.describe("u2", "Huế", 2, null).block()).contains("Khám phá Huế");
        assertThat(service.describe("u2", "Huế", 2, null).block()).contains("Khám phá Huế");
        assertThat(service.describe("u2", "Huế", 2, null).block()).isEqualTo("Mô tả từ Gemini");
    }

    @Test
    void descriptionIsRateLimited() {
        RateLimiter limiter = mock(RateLimiter.class);
        when(limiter.check("u2")).thenReturn(Mono.error(ApiException.tooManyRequests("limit")));

        assertThatThrownBy(() -> descriptions(limiter, false, mock(GeminiLlmProvider.class))
                .describe("u2", "Huế", 2, null).block()).isInstanceOf(ApiException.class);
    }

    private static DescriptionService descriptions(RateLimiter limiter, boolean useGemini,
                                                   GeminiLlmProvider gemini) {
        AiProperties properties = new AiProperties(useGemini ? "gemini" : "mock", 768,
                new AiProperties.Gemini("test-key", "model", "model", null, null), null, null, null);
        return new DescriptionService(properties, gemini, limiter);
    }

    private static void assertBadRequest(Mono<String> result) {
        assertThatThrownBy(result::block).isInstanceOfSatisfying(ApiException.class,
                error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    /** Runs the real ingest, lexical embedding and extractive answer; only storage is in memory. */
    private static Answer demo(String question) {
        AiProperties properties = new AiProperties("mock", 768, null, null,
                new AiProperties.Cache(false, 900), null);
        EmbeddingRouter embedding = new EmbeddingRouter(properties, null,
                new LexicalEmbeddingProvider(properties), null);
        AnswerCache cache = mock(AnswerCache.class);
        when(cache.invalidate()).thenReturn(Mono.empty());
        when(cache.get(anyString(), anyString())).thenReturn(Mono.empty());
        when(cache.put(anyString(), anyString(), any())).thenReturn(Mono.empty());

        List<KnowledgeHit> rows = new ArrayList<>();
        List<float[]> vectors = new ArrayList<>();
        KnowledgeRepository knowledge = mock(KnowledgeRepository.class);
        when(knowledge.deleteAll()).thenReturn(Mono.empty());
        when(knowledge.insert(anyString(), any(), anyString(), any(), anyString(), anyString(), anyString(),
                any())).thenAnswer(call -> {
                    rows.add(new KnowledgeHit((long) rows.size(), call.getArgument(0), call.getArgument(1),
                            call.getArgument(2), call.getArgument(3), call.getArgument(4), 0));
                    vectors.add(call.getArgument(7));
                    return Mono.empty();
                });
        when(knowledge.search(anyString(), any(), org.mockito.ArgumentMatchers.anyDouble(),
                org.mockito.ArgumentMatchers.anyInt())).thenAnswer(call -> {
                    float[] query = call.getArgument(1);
                    double threshold = call.getArgument(2);
                    int limit = call.getArgument(3);
                    return Flux.fromStream(java.util.stream.IntStream.range(0, rows.size())
                            .mapToObj(i -> scored(rows.get(i), vectors.get(i), query))
                            .sorted(Comparator.comparingDouble(KnowledgeHit::score).reversed())
                            .limit(limit)
                            .filter(hit -> hit.score() >= threshold));
                });

        CatalogClient catalog = mock(CatalogClient.class);
        when(catalog.published()).thenReturn(Mono.just(catalogContent()));
        EventCardRepository eventCards = mock(EventCardRepository.class, call -> Flux.empty());
        TourCardRepository tourCards = mock(TourCardRepository.class, call -> Flux.empty());
        new IngestService(new SeedLoader(new ObjectMapper()), catalog, knowledge, embedding, eventCards,
                tourCards, cache).reindexAll().block();

        ChatRepository chat = mock(ChatRepository.class);
        when(chat.createSession(null, "guest")).thenReturn(Mono.just(1L));
        when(chat.addMessage(any(), anyString(), anyString(), any(), any(), any(),
                org.mockito.ArgumentMatchers.anyBoolean(), org.mockito.ArgumentMatchers.anyBoolean()))
                .thenReturn(Mono.just(1L));
        when(chat.recent(1L, 9)).thenReturn(Flux.empty());
        when(chat.touchSession(1L)).thenReturn(Mono.empty());
        RateLimiter limiter = mock(RateLimiter.class, call -> Mono.empty());

        return new RagService(properties, embedding, knowledge, chat, mock(GeminiLlmProvider.class),
                new ExtractiveAnswerer(), cache, limiter, new ObjectMapper())
                .ask(null, question, null, "guest").block();
    }

    private static KnowledgeHit scored(KnowledgeHit row, float[] vector, float[] query) {
        double score = 0;
        for (int i = 0; i < query.length; i++) {
            score += (double) vector[i] * query[i];
        }
        return new KnowledgeHit(row.id(), row.sourceType(), row.sourceId(), row.title(), row.url(),
                row.content(), score);
    }

    /** Mirrors the catalog DataSeeder, which is much thinner than the AI seed files. */
    private static CatalogClient.Content catalogContent() {
        return new CatalogClient.Content(List.of(
                event(1L, "dem-nhac-trinh-cong-son", "Đêm nhạc Trịnh Công Sơn — Tình yêu và biển", "music",
                        "Nhà hát lớn Hà Nội", "1 Tràng Tiền, Hoàn Kiếm", "Hà Nội", 700000,
                        "Đêm nhạc tưởng nhớ Trịnh Công Sơn với dàn nhạc giao hưởng, hai phần Tình yêu và Biển. "
                                + "Thời lượng 120 phút, phù hợp khán giả từ 12 tuổi."),
                event(2L, "hai-kich-chuyen-nha-ben", "Hài kịch: Chuyện Nhà Bên", "theater",
                        "Nhà hát Bến Thành", "6 Mạc Đĩnh Chi, Quận 1", "TP. Hồ Chí Minh", 350000,
                        "Vở hài kịch tình huống về khu chung cư cũ, dài 105 phút, phù hợp khán giả từ 10 tuổi."),
                event(3L, "workshop-nhiep-anh-duong-pho",
                        "Workshop: Nhiếp ảnh đường phố cùng máy ảnh điện thoại", "workshop",
                        "Nhà hát Bến Thành", "6 Mạc Đĩnh Chi, Quận 1", "TP. Hồ Chí Minh", 450000,
                        "Workshop 3 giờ về bố cục, ánh sáng và đạo đức khi chụp ảnh đường phố. "
                                + "Giới hạn 30 học viên."),
                event(4L, "giai-chay-dem-sai-gon-2026", "Giải chạy đêm Sài Gòn 2026 — 5km và 10km", "sport",
                        "Công viên Ánh Sáng", "Khu đô thị Phú Mỹ Hưng, Quận 7", "TP. Hồ Chí Minh", 250000,
                        "Giải chạy đêm ven sông với cự ly 5km và 10km, có nước uống, y tế và huy chương.")),
                List.of(
                        tour(1L, "tour-da-lat-3n2d", "Tour Đà Lạt 3N2Đ — Săn mây và cà phê giữa núi", "Đà Lạt",
                                "TP. Hồ Chí Minh", 3, 2890000,
                                "Tour 3 ngày 2 đêm: Đồi chè Cầu Đất, hồ Tuyền Lâm, chùa Linh Phước, "
                                        + "chợ đêm Đà Lạt. Khách sạn 3 sao, xe giường nằm khứ hồi, có ăn sáng.",
                                List.of()),
                        tour(2L, "tour-da-lat-4n3d", "Tour Đà Lạt 4N3Đ — Thác Datanla và làng Cù Lần", "Đà Lạt",
                                "TP. Hồ Chí Minh", 4, 3990000,
                                "Tour 4 ngày 3 đêm có thêm thác Datanla, làng Cù Lần, chèo thuyền hồ Tuyền Lâm. "
                                        + "Lịch trình nhẹ nhàng, phù hợp gia đình.",
                                List.of()),
                        tour(3L, "tour-phu-quoc-4n3d", "Tour Phú Quốc 4N3Đ — Lặn ngắm san hô", "Phú Quốc",
                                "TP. Hồ Chí Minh", 4, 5490000,
                                "Tour 4 ngày 3 đêm: lặn san hô Hòn Thơm, cáp treo vượt biển, làng chài Hàm Ninh. "
                                        + "Không bao gồm vé máy bay; resort 3 sao sát biển.",
                                List.of("Vé máy bay")),
                        tour(4L, "tour-ha-giang-3n2d", "Tour Hà Giang 3N2Đ — Cung đường đá và hoa tam giác mạch",
                                "Hà Giang", "Hà Nội", 3, 2490000,
                                "Tour 3 ngày 2 đêm qua Đồng Văn, Mèo Vạc, đèo Mã Pí Lèng và sông Nho Quế. "
                                        + "Nhiều đường đèo, không phù hợp trẻ dưới 5 tuổi.",
                                List.of()),
                        tour(5L, "tour-hoi-an-2n1d", "Tour Hội An 2N1Đ — Phố cổ và rừng dừa Bảy Mẫu", "Hội An",
                                "Đà Nẵng", 2, 1690000,
                                "Tour 2 ngày 1 đêm: phố cổ, thả đèn hoa đăng, rừng dừa Bảy Mẫu. "
                                        + "Khởi hành từ Đà Nẵng, không gồm vé máy bay.",
                                List.of())));
    }

    private static CatalogClient.EventItem event(Long id, String slug, String title, String category,
                                                 String venue, String address, String city, long price,
                                                 String description) {
        Instant start = Instant.now().plus(30, ChronoUnit.DAYS);
        return new CatalogClient.EventItem(id, title, slug, category, description, venue, address, city, start,
                start, BigDecimal.valueOf(price), null,
                List.of(new CatalogClient.TicketItem("Standard", BigDecimal.valueOf(price), id * 10)));
    }

    private static CatalogClient.TourItem tour(Long id, String slug, String title, String destination,
                                               String departureCity, int days, long price, String description,
                                               List<String> extraExcluded) {
        List<String> excluded = new ArrayList<>(extraExcluded);
        excluded.add("Chi phí cá nhân");
        excluded.add("Đồ uống ngoài chương trình");
        LocalDate departure = LocalDate.now().plusDays(11);
        return new CatalogClient.TourItem(id, title, slug, destination, departureCity, days, days - 1,
                BigDecimal.valueOf(price), null, description,
                List.of("Khám phá điểm nổi bật", "Ẩm thực địa phương", "Hướng dẫn viên suốt tuyến"),
                List.of("Khách sạn", "Ăn sáng", "Xe đưa đón", "Vé tham quan"), excluded,
                List.of(new CatalogClient.ScheduleItem(departure, departure.plusDays(days - 1),
                        BigDecimal.valueOf(price), id * 100)));
    }

    private void session(Long userId, String guestKey) {
        when(chat.findSession(1L)).thenReturn(Mono.just(new ChatSessionRow(1L, userId, guestKey)));
        when(chat.history(1L)).thenReturn(Flux.fromIterable(List.of()));
    }

    private void assertForbidden(Long userId, String guestKey) {
        assertThatThrownBy(() -> rag.history(1L, userId, guestKey).block())
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertThat(error.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    // ---------- follow-up questions ----------

    @Test
    void recognisesFollowUpQuestions() {
        assertThat(RagService.looksLikeFollowUp("Còn vé sự kiện thì sao?")).isTrue();
        assertThat(RagService.looksLikeFollowUp("Tour đó giá bao nhiêu?")).isTrue();
        assertThat(RagService.looksLikeFollowUp("Giá bao nhiêu?")).isTrue();
        assertThat(RagService.looksLikeFollowUp("Tour Phú Quốc có bao gồm vé máy bay không?")).isFalse();
    }

    @Test
    void dropsTheJustStoredQuestionFromHistory() {
        ChatMessageRow earlier = new ChatMessageRow(1L, 1L, "USER", "Tour Phú Quốc có gì?", null, null, 0,
                false, false, null);
        ChatMessageRow current = new ChatMessageRow(2L, 1L, "USER", "Giá bao nhiêu?", null, null, 0,
                false, false, null);

        assertThat(RagService.previousTurns(List.of(earlier, current), "Giá bao nhiêu?"))
                .containsExactly(earlier);
        assertThat(RagService.previousTurns(List.of(current), "Giá bao nhiêu?")).isEmpty();
    }
}

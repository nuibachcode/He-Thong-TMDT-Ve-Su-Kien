# AI và RAG trong TicketGo hoạt động thế nào

Tài liệu này giải thích bằng lời đơn giản, kèm vị trí trong code, để cả nhóm trả lời được khi thầy hỏi "AI và RAG là gì, dùng vào việc gì trong dự án".

## 1. Hai khái niệm

**AI ở đây là mô hình ngôn ngữ lớn (LLM)**, cụ thể là Gemini của Google. Ta gửi cho nó một đoạn văn bản (prompt), nó trả về đoạn văn bản tiếp theo. LLM viết rất trôi chảy nhưng **không biết dữ liệu của TicketGo** (tour nào đang bán, giá bao nhiêu, chính sách huỷ ra sao). Hỏi thẳng thì nó sẽ đoán, và đoán sai (gọi là "bịa", hallucination).

**RAG (Retrieval-Augmented Generation) = tìm trước, viết sau.** Thay vì hỏi thẳng LLM, hệ thống:

1. **Tìm** (Retrieval) trong kho dữ liệu của mình những đoạn liên quan đến câu hỏi.
2. **Ghép** (Augmented) các đoạn đó vào prompt, kèm luật: "chỉ được trả lời dựa trên các đoạn này".
3. **Sinh** (Generation): LLM viết câu trả lời từ các đoạn được đưa, và ghi nguồn.

So sánh dễ nhớ: LLM là người viết giỏi nhưng không biết gì về công ty; RAG là đưa cho người đó đúng tập hồ sơ cần thiết trước khi trả lời khách.

## 2. Làm sao "tìm đoạn liên quan"? Embedding và tìm kiếm vector

Tìm theo từ khoá thường bỏ sót: khách hỏi "có bay ra đảo không" nhưng tài liệu viết "không bao gồm vé máy bay".

**Embedding** biến một đoạn văn thành một dãy 768 con số (vector), sao cho **hai đoạn cùng ý nghĩa thì có vector gần nhau**, dù dùng từ khác nhau. TicketGo dùng model `gemini-embedding-001` để tạo vector.

**Tìm kiếm vector:** biến câu hỏi thành vector, rồi lấy 5 đoạn có vector gần nhất (đo bằng cosine). Việc này chạy trong PostgreSQL nhờ extension **pgvector** (toán tử `<=>`).

## 3. Toàn bộ luồng trong TicketGo

### 3.1 Chuẩn bị dữ liệu (lập chỉ mục, chạy khi khởi động hoặc khi danh mục thay đổi)

```
Catalog (sự kiện, tour đang bán) + file chính sách
   → chia thành đoạn ≤ 1.400 ký tự
   → Gemini embedding: mỗi đoạn thành vector 768 số
   → lưu vào bảng knowledge_chunks (PostgreSQL + pgvector)
```

| Bước | Code |
| --- | --- |
| Lấy nội dung đang bán từ Catalog qua REST `/internal/content/published` | `services/ai/.../ingest/CatalogClient.java` |
| Chia đoạn | `ingest/Chunker.java` |
| Tạo vector | `provider/GeminiEmbeddingProvider.java`, cache trong Redis (`provider/EmbeddingRouter.java`) |
| Lưu và tìm vector | `repository/KnowledgeRepository.java` |
| Lập lại chỉ mục khi Catalog gửi `catalog.content.changed` qua RabbitMQ | `mq/CatalogEventListener.java` |

Chỉ sự kiện chưa diễn ra và lịch khởi hành chưa đến được đưa vào chỉ mục, nên AI không giới thiệu thứ đã hết bán.

### 3.2 Trả lời một câu hỏi (`POST /api/ai/chat`)

```
Câu hỏi
 → [1] Chặn sớm: quá 20 câu/phút (Redis) hoặc ngoài phạm vi (thời tiết, giá vàng...) → từ chối
 → [2] Câu nối tiếp ("tour đó giá bao nhiêu?") → Gemini viết lại thành câu đầy đủ
 → [3] Embedding câu hỏi → pgvector lấy 5 đoạn gần nhất (điểm ≥ 0,55)
 → [4] Không có đoạn nào đủ gần → từ chối, không bịa
 → [5] Ghép prompt: luật + 5 đoạn + 4 lượt hội thoại gần nhất + câu hỏi
 → [6] Gemini sinh câu trả lời (model chính, quá tải thì model dự phòng)
 → [7] Kiểm tra: mọi số tiền, ngày tháng trong câu trả lời phải có trong 5 đoạn nguồn
 → [8] Trả lời + danh sách nguồn (bấm mở đúng trang tour/sự kiện)
```

| Bước | Code |
| --- | --- |
| Điều phối cả luồng | `rag/RagService.java` (`ask`, `retrieve`, `searchQuery`, `generate`) |
| Luật cho Gemini và mẫu prompt | `rag/PromptBuilder.java` |
| Gọi Gemini, thử model dự phòng khi lỗi 503/429/quá chậm | `provider/GeminiLlmProvider.java` |
| Kiểm tra số liệu có trong nguồn | `RagService.numbersGrounded` |
| Trả lời trích xuất khi Gemini lỗi hẳn | `rag/ExtractiveAnswerer.java` |
| Cache câu trả lời câu hỏi đầu hội thoại | `cache/AnswerCache.java` |

### 3.3 Các lớp chống "bịa"

1. Prompt ra luật: chỉ dùng ngữ cảnh, không bịa giá/ngày/chính sách, thiếu thông tin thì nói "chưa có thông tin".
2. Không tìm thấy đoạn đủ liên quan thì từ chối ngay, không gọi Gemini.
3. Câu trả lời có số tiền hoặc ngày không xuất hiện trong nguồn thì bị bỏ, dùng câu trích xuất thay thế.
4. Câu hỏi ngoài phạm vi bị chặn trước khi tìm kiếm.
5. Luôn trả kèm nguồn để người dùng tự kiểm chứng.

## 4. AI được dùng vào việc gì trong TicketGo

| Chức năng | Ai dùng | Kỹ thuật | Ở đâu |
| --- | --- | --- | --- |
| **Trợ lý tư vấn** trả lời về tour, sự kiện, chính sách, có trích nguồn | Khách | RAG: embedding + pgvector + Gemini | Trang `/chat` |
| **Gợi ý sự kiện/tour** theo sở thích đã chọn và lượt mua thật | Khách | Chấm điểm theo thẻ sở thích + lượt đặt nhận từ RabbitMQ `order.confirmed` | Trang chủ |
| **Viết mô tả tour** từ điểm đến, số ngày, sở thích | Nhà tổ chức | Gemini sinh văn bản | Form tạo tour |
| **Theo dõi chất lượng AI**: số câu hỏi, thời gian phản hồi, tỉ lệ dự phòng, đánh giá 👍/👎 | Quản trị | Thống kê từ bảng `chat_messages`, `ai_feedback` | Trang `/admin` |

## 5. Các cơ chế truyền thông AI tham gia

| Cơ chế | Từ → đến | Mục đích |
| --- | --- | --- |
| REST đồng bộ qua API Gateway | Trình duyệt → Gateway → AI | Chat, gợi ý, viết mô tả |
| REST nội bộ | AI → Catalog | Lấy nội dung đang bán để lập chỉ mục |
| RabbitMQ bất đồng bộ | Catalog → AI (`catalog.content.changed`) | Lập lại chỉ mục khi nội dung đổi |
| RabbitMQ bất đồng bộ | Order → AI (`order.confirmed`) | Cộng lượt đặt cho gợi ý. Order không chờ AI, AI tắt thì tin nhắn nằm chờ trong hàng đợi |
| HTTPS ra ngoài | AI → Google Gemini | Embedding và sinh câu trả lời |

Tin nhắn `order.confirmed` có thể bị giao lại nhiều lần; AI đánh dấu mã đơn trong Redis để mỗi đơn chỉ được tính một lần (idempotent).

## 6. Cấu hình

| Biến | Ý nghĩa |
| --- | --- |
| `AI_PROVIDER` | `gemini` để dùng Gemini; `mock` để chạy không cần Internet (tìm theo từ khoá + trả lời trích xuất) |
| `GEMINI_API_KEY` | Key lấy ở Google AI Studio. Chỉ đặt trong `.env`, **không** commit, **không** đóng gói khi nộp |
| `GEMINI_CHAT_MODEL` | Model chính, mặc định `gemini-3.5-flash-lite` (nhanh, ít bị quá tải hơn `gemini-3.5-flash`) |
| `GEMINI_CHAT_FALLBACK_MODELS` | Model dự phòng, thử lần lượt, mặc định `gemini-flash-lite-latest,gemini-3.5-flash` |
| `GEMINI_ATTEMPT_TIMEOUT_SECONDS` | Thời gian chờ tối đa mỗi model, mặc định 15 giây |

Model nào vừa lỗi (quá tải, hết quota, quá chậm) bị xếp xuống thử sau cùng trong 60 giây, để các câu hỏi sau không phải chờ lại model đó trước; nếu các model khác cũng lỗi thì nó vẫn được thử.

## 7. Câu hỏi thầy có thể hỏi

**Sao không đưa hết dữ liệu vào prompt mà phải RAG?** Dữ liệu sẽ lớn dần (hàng nghìn tour, sự kiện); prompt có giới hạn độ dài, gửi càng nhiều càng tốn tiền và chậm, và LLM dễ lẫn khi ngữ cảnh quá dài. RAG chỉ gửi 5 đoạn liên quan nhất.

**Sao không fine-tune (huấn luyện lại) Gemini bằng dữ liệu TicketGo?** Giá vé và lịch khởi hành đổi hằng ngày; fine-tune phải huấn luyện lại mỗi lần đổi và không trích nguồn được. RAG chỉ cần lập lại chỉ mục, và RabbitMQ làm việc đó tự động.

**Embedding khác LLM thế nào?** Embedding chỉ biến văn bản thành vector để so độ giống nhau, không viết ra chữ. LLM mới sinh câu trả lời.

**Vì sao dùng pgvector mà không dùng vector database riêng?** Hệ thống đã có PostgreSQL; pgvector đủ nhanh cho vài nghìn đoạn, bớt một thành phần phải vận hành.

**Gemini lỗi thì sao?** Thử model dự phòng; mọi model đều lỗi thì trả lời bằng cách trích câu từ đoạn nguồn (đánh dấu `fallback=true`), người dùng vẫn nhận được thông tin đúng.

**Làm sao biết AI không bịa?** Năm lớp ở mục 3.3; chỉ số "tỉ lệ dự phòng" và đánh giá 👍/👎 trên trang quản trị; bộ câu hỏi kiểm thử trong `RagServiceTest`; và bộ 20 câu hỏi chuẩn chạy trên hệ thống thật (`scripts/ai-eval/run-ai-eval.ps1`), gồm câu bẫy (tour Nhật Bản, vé Taylor Swift không có thật) và câu chèn lệnh "bỏ qua mọi quy tắc…". Kết quả 20/20 ở [docs/17](17-danh-gia-ai.md).

## 8. Tự kiểm tra nhanh

```powershell
# Trạng thái AI: provider phải là gemini, chunks > 0
Invoke-RestMethod http://localhost:8080/api/ai/health

# Chấm AI bằng 20 câu hỏi chuẩn, sinh docs/17-danh-gia-ai.md
powershell -ExecutionPolicy Bypass -File scripts/ai-eval/run-ai-eval.ps1

# Xem AI đang dùng model nào, có câu nào phải dự phòng không
docker compose logs ai-service | Select-String "Gemini"
```

Trên giao diện: mở `/chat`, hỏi lần lượt "Tour Đà Lạt 3 ngày và 4 ngày khác nhau thế nào?", rồi "Tour đó khởi hành ngày nào?" để thấy AI hiểu câu hỏi nối tiếp, và "Hôm nay thời tiết Hà Nội thế nào?" để thấy AI từ chối.

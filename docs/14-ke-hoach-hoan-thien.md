# Kế hoạch hoàn thiện TicketGo trước khi nộp

> 24/12: phần còn lại và cách làm tiếp nằm ở [docs/18-ban-giao-nop-bai.md](18-ban-giao-nop-bai.md).

Hạn nộp: **17h ngày 24/12/2026**, file `Nhóm-lan2.rar` nộp theo link cũ. Bản cứng nộp vào hôm thi, trước giờ thi.

Đánh dấu `[x]` khi xong. Mỗi mục ghi rõ cách kiểm tra để không bỏ sót.

## 0. Yêu cầu của thầy (tóm tắt tin nhắn)

| # | Yêu cầu | Mục trong kế hoạch |
|---|---|---|
| Y1 | Nộp đủ: code, CSDL, báo cáo .doc và .pdf, file phân tích thiết kế hệ thống, hướng dẫn cài đặt và chạy | 5 |
| Y2 | AI và RAG bắt buộc dùng thật với web; nắm bản chất 2 công cụ; chỉ rõ dùng vào việc gì trong dự án | 1, 4.3 |
| Y3 | Khi thi phải chạy được, cập nhật tự động cùng công cụ giám sát, tự thiết kế kịch bản cập nhật trước | 3 |
| Y4 | Báo cáo rõ ràng: (1) yêu cầu chức năng, phi chức năng; (2) phân tích thiết kế microservice Spring Boot + API Gateway, kết hợp nhiều cơ chế truyền thông; (3) chạy mô phỏng và kết quả; (4) hình ảnh kết quả chạy microservice | 4 |
| ? | Ý (4) trong tin nhắn gõ lỗi ("đính hình quả trâm hình thoi"); hiểu là "đính kèm hình ảnh kết quả". **Cần hỏi lại thầy** | 4.5 |

## 1. AI / RAG (ưu tiên cao nhất)

Hiện trạng khi chạy ngày 21/12: embedding Gemini chạy được, model chat `gemini-3.5-flash` trả 503 ở mọi lần thử, nên luôn rơi về trả lời trích xuất.

**Kết quả 21/12 (nhánh `feature/hoan-thien`):** chat trả lời bằng Gemini thật (`fallback=false`), model chính quá tải thì tự chuyển `gemini-3.5-flash-lite`; câu nối tiếp được viết lại đúng; mua tour xong gợi ý hiện "Đã có 3 lượt đặt". 111 test Java đạt, 2 smoke test đạt.

- [x] 1.1 Tìm model chat Gemini dùng được với key hiện tại; cấu hình model chính + model dự phòng, retry khi 503/429.
- [x] 1.2 Chat trả lời bằng Gemini thật, có trích nguồn; chỉ dùng trích xuất khi Gemini lỗi hẳn. Kiểm tra: `provider=gemini`, `fallback=false`.
- [x] 1.3 Sửa `services/ai/src/main/resources/seed/policies.json` cho khớp hệ thống (không có MoMo; huỷ đơn không hoàn tiền thật; thanh toán là mô phỏng).
- [x] 1.4 Cache câu trả lời phải tính cả ngữ cảnh hội thoại (không trả nhầm câu của người khác khi hỏi nối tiếp).
- [x] 1.5 Câu hỏi nối tiếp ("tour đó giá bao nhiêu?") hiểu được ngữ cảnh: viết lại câu hỏi dựa trên lịch sử trước khi tìm kiếm.
- [x] 1.6 AI nhận sự kiện `order.confirmed` qua RabbitMQ để tăng độ phổ biến cho gợi ý (cơ chế truyền thông bất đồng bộ thật).
- [x] 1.7 Bộ 20 câu hỏi chuẩn để kiểm tra AI (đúng nguồn, từ chối ngoài phạm vi, không bịa số); ghi kết quả vào báo cáo. `scripts/ai-eval/run-ai-eval.ps1` + `questions.json` → `docs/17-danh-gia-ai.md`. Kết quả 23/12: **20/20**, toàn bộ qua Gemini, khoảng 1 giây/câu. **Còn lại:** đưa bảng tổng hợp vào báo cáo (mục 4).
- [x] 1.8 Tài liệu giải thích bản chất RAG cho nhóm học để trả lời thầy: `docs/15-ai-rag-hoat-dong-the-nao.md`. **Nui đọc và hỏi lại chỗ chưa hiểu.**

## 2. Sửa lỗi code

- [x] 2.1 Danh sách sự kiện/tour ẩn sự kiện đã diễn ra và tour không còn lịch khởi hành.
- [x] 2.2 Nội dung bị `REJECTED` sửa xong được gửi duyệt lại (về `PENDING`). Test `editingRejectedEventResubmitsItForReview`, `editingRejectedTourResubmitsItForReview`.
- [x] 2.3 Payment lưu được giao dịch `FAILED` (bỏ `@Transactional` bao cả hàm); `FAILED` được thanh toán lại trên cùng dòng; giao dịch đang `PENDING` hoặc bấm 2 lần cùng lúc trả 409. `PaymentServiceTest` 8 test.
- [x] 2.4 Doanh thu nhà tổ chức trừ phần giảm giá voucher (chia theo tỉ lệ nếu đơn có nhiều nhà tổ chức), cộng lại bằng doanh thu admin. `OrganizerRevenueTest`.
- [x] 2.5 Timeout mọi lời gọi giữa service: `spring.http.client.connect-timeout` 2s / `read-timeout` 5s (payment 10s) cho catalog, order, payment; Gateway 15s mỗi route, AI 60s. AI → Catalog và Gemini đã có timeout riêng.
- [x] 2.6 Gateway trả 503 tiếng Việt khi service phía sau ngừng/đang khởi động, 504 khi quá chậm (`BackendErrorHandler`, kèm `Retry-After: 5`). Đã thử thật: stop catalog → 503 sau ~7s; pause catalog → 504 sau 15s.
- [x] 2.7 Ảnh bìa thật, đúng chủ đề, lấy từ Wikimedia Commons, lưu trong `frontend/public/covers/` (chạy không cần Internet); nguồn và giấy phép ở `frontend/public/covers/CREDITS.md`.
- [x] 2.8 Dữ liệu mẫu có ngày trong tương lai. **Đã reset lần cuối tối 23/12 (22 sự kiện, 14 tour, 130 đơn, 48 đánh giá) và xuất CSDL ngay sau đó.** Đã reset lần 2 ngày 21/12 sau khi đổi ảnh bìa (dữ liệu hiện sạch). Đã reset volume ngày 21/12, nhưng sau đó `smoke-booking.ps1` đã tạo thêm sự kiện, voucher và đơn thử. **Reset lần cuối (`docker compose down -v`) trước khi xuất CSDL ở mục 5.2 và trước hôm thi.**
- [ ] 2.9 (Nếu kịp) Mỗi vé một mã QR riêng thay vì một QR cho nhiều vé; ký HMAC cho QR.
- [ ] 2.10 (Nếu kịp) Bỏ `findAll()` trong catalog khi đặt vé; truy vấn theo ID.
- [x] 2.12 Gateway và AI chỉ lưu DNS tối đa 5 giây (`DnsConfig`). Trước đó, container vừa tạo lại có IP mới nhưng Gateway vẫn gọi IP cũ tới 10 phút, làm hỏng kịch bản cập nhật tự động.
- [x] 2.13 Gateway tự thử lại tối đa 2 lần (cách 0,5s rồi 1s) cho request GET khi service từ chối kết nối; POST/PUT không thử lại để không tạo đơn/thanh toán 2 lần. DNS lookup tối đa 1,5s.
- [x] 2.14 Giao diện như trang thật: bỏ "Đồ án cuối học phần", khung trạng thái hệ thống, tài khoản demo, chữ "Sandbox/mô phỏng"; footer, favicon, mô tả trang mới; mọi mã trạng thái (`PENDING`, `CUSTOMER`, `music`...) hiện tiếng Việt qua `frontend/src/lib/labels.ts`; đơn hết hạn/đã hủy không còn nút thanh toán; "Vé của tôi" hiện tên vé/tour; xóa sự kiện/tour có hỏi xác nhận; thông số model/thời gian chat chỉ admin thấy. Tài khoản demo nay chỉ ghi trong README và docs/12.
- [x] 2.15 Dữ liệu nhập sai không còn trả 500: giới hạn độ dài họ tên/email/số điện thoại/thông tin liên hệ (báo lỗi tiếng Việt), sai định dạng → 415, sai phương thức → 405, sai đường dẫn → 404, dữ liệu vượt giới hạn database → 400, ở cả 6 service.
- [x] 2.16 AI: model đang "nghỉ" sau lỗi không bị bỏ hẳn mà xếp thử sau cùng; model chính đổi sang `gemini-3.5-flash-lite` vì `gemini-3.5-flash` quá tải liên tục (trả lời 1,6–2,7s). Chính sách hủy/thanh toán viết lại như trang thật, vẫn đúng hệ thống (không hoàn tiền).
- [x] 2.11 Chạy lại toàn bộ test (`mvn test` 7 service, `npm run build`, `npm run lint`) và 2 script smoke.
  - Lần chạy 23/12: **160 test Java đạt** (identity 10, catalog 37, inventory 6, order 35, payment 9, gateway 22, ai 41); build đạt; lint 0 lỗi, 2 cảnh báo; 2 smoke đạt.
  - Lần chạy 21/12 (sau khi sửa 2.2–2.7, 2.13): 128 test Java đạt (identity 3, catalog 29, inventory 6, order 25, payment 9, gateway 19, ai 37); `npm run build` đạt; lint 2 cảnh báo cũ ở `auth-context.tsx`, 0 lỗi; `smoke.ps1` và `smoke-booking.ps1` đạt. Chạy lại lần cuối trước khi nộp.

## 2B. Phân quyền lại (Nui yêu cầu 22/12)

Quyết định đã chốt: lên nhà tổ chức phải được admin duyệt; chỉ khách hàng được mua vé/đặt tour; nhà tổ chức xem tên, SĐT, email liên hệ của người mua nội dung của mình; admin không đọc chat của người dùng, chỉ xem thống kê và câu trả lời bị 👎 (ẩn người hỏi).

| Chức năng | Khách vãng lai | Khách hàng | Nhà tổ chức | Quản trị |
| --- | --- | --- | --- | --- |
| Xem, tìm sự kiện/tour, đánh giá, gợi ý | ✓ | ✓ | ✓ | ✓ |
| Chat với trợ lý AI, lưu lịch sử theo tài khoản | ✗ (mời đăng nhập) | ✓ | ✓ | ✓ |
| Đặt vé, thanh toán, hủy đơn, xem vé QR | ✗ | ✓ | ✗ | ✗ |
| Đánh giá sau khi mua **và** đã tham gia (sự kiện đã diễn ra / tour đã khởi hành) | ✗ | ✓ | ✗ | ✗ |
| Gửi yêu cầu trở thành nhà tổ chức | ✗ | ✓ | – | – |
| Tạo, sửa đầy đủ, hủy sự kiện/tour của mình | ✗ | ✗ | ✓ | ✗ |
| Xem đơn đặt nội dung của mình (khách, SĐT, email, số vé, đã soát) | ✗ | ✗ | ✓ | ✗ |
| Soát vé (chỉ vé nội dung của mình) | ✗ | ✗ | ✓ | ✗ |
| Duyệt yêu cầu nhà tổ chức, khóa/mở, đổi vai trò người dùng | ✗ | ✗ | ✗ | ✓ |
| Duyệt, từ chối (kèm lý do), gỡ mọi nội dung | ✗ | ✗ | ✗ | ✓ |
| Xem mọi đơn hàng, voucher, địa điểm, thống kê, chất lượng AI | ✗ | ✗ | ✗ | ✓ |

- [x] 2B.1 Gateway lấy vai trò hiện tại từ identity ở mỗi request (đổi vai trò/khóa có hiệu lực ngay); chat AI bắt buộc đăng nhập; `/api/organizer/**` chỉ nhà tổ chức; đặt đơn/thanh toán/đánh giá chỉ khách hàng.
- [x] 2B.2 Identity: yêu cầu trở thành nhà tổ chức (gửi, xem trạng thái), admin duyệt/từ chối; admin đổi vai trò; bỏ lên quyền tức thì.
- [x] 2B.3 AI: lịch sử chat theo tài khoản có tiêu đề, xóa hội thoại; admin xem câu trả lời bị 👎 không kèm người hỏi.
- [x] 2B.4 Order: nhà tổ chức xem đơn đặt nội dung của mình kèm liên hệ và chi tiết vé/soát vé; admin xem mọi đơn; service từ chối đặt đơn của vai trò khác khách hàng.
- [x] 2B.5 Inventory: nhà tổ chức chỉ soát được vé thuộc nội dung của mình.
- [x] 2B.6 Catalog: admin xem mọi nội dung theo trạng thái, từ chối kèm lý do, gỡ nội dung; nhà tổ chức thấy lý do bị từ chối.
- [x] 2B.7 Giao diện: menu và trang theo vai trò, chặn trang không đủ quyền; form sửa đầy đủ cho nhà tổ chức; trang quản trị chia tab.
- [x] 2B.8 Test + smoke script cập nhật theo quyền mới; cập nhật docs/12 và báo cáo (bảng phân quyền).

Yêu cầu bổ sung 22/12 (Nui muốn áp dụng cho mọi web tương tự):

- [x] 2B.9 Hỏi xác nhận bằng hộp thoại trong trang trước khi đăng xuất, xoá, huỷ đơn, khoá tài khoản, từ chối/gỡ nội dung (bỏ `window.confirm/prompt`).
- [x] 2B.10 Chuyển menu thì cuộn lên đầu trang mới (Back/Forward giữ vị trí cũ, link có `#` cuộn tới đúng mục).
- [x] 2B.11 Đánh giá chỉ khi đã mua **và** đã trải nghiệm; trang chi tiết nói rõ lý do; "Vé của tôi" có nút Viết đánh giá; tên thật người đánh giá; thẻ sự kiện/tour hiện điểm sao; mục "Sự kiện đã diễn ra".
- [x] 2B.12 Dữ liệu mẫu phong phú từ `demo/catalog.json`: 3 nhà tổ chức, 13 khách, 22 sự kiện, 14 tour, 130 đơn lịch sử qua luồng thật, 48 đánh giá, ảnh bìa có ghi nguồn (`frontend/public/covers/CREDITS.md`).

## 3. Giám sát và cập nhật tự động (bắt buộc khi thi)

- [x] 3.1 Mỗi service xuất metrics Prometheus (`/actuator/prometheus`, nhãn `application`/`version`, histogram độ trễ). Gateway để actuator ở cổng nội bộ 8091. Metrics nghiệp vụ: `ticketgo_bookings{status}`, `ticketgo_revenue_vnd` (OrderMetrics), `ticketgo_ai_answers_total`, `ticketgo_ai_feedback_total` (AiMeters).
- [x] 3.2 Thêm Prometheus + Grafana vào `docker-compose.yml`; dashboard dựng sẵn: service sống/chết, số request, độ trễ, tỉ lệ lỗi, số đơn, số câu hỏi AI, tỉ lệ fallback AI.
- [x] 3.3 CI: `.github/workflows/ci.yml` chạy test 7 service (matrix) + lint/build frontend mỗi lần push/PR.
- [x] 3.4 CD: `.github/workflows/deploy.yml` (self-hosted runner, label `ticketgo`) gọi `scripts/deploy.ps1` (git diff → chỉ build service đổi, chờ healthy, smoke). Kịch bản demo: `scripts/demo-change.ps1` (giữ chỗ 10 → 15 phút).
- [x] 3.5 Kịch bản cập nhật soạn trước (`docs/16-kich-ban-cap-nhat.md`): mở Grafana → sửa thay đổi nhỏ nhìn thấy được → push → CI test → service tự cập nhật → Grafana thấy service khởi động lại, các service khác vẫn chạy → chạy smoke test.
- [x] 3.0 Giải thích cho Nui "cập nhật tự động" là gì (CI/CD, runner, khởi động lại từng service) trước khi làm 3.3–3.4.
- [ ] 3.6 Diễn tập kịch bản ít nhất 2 lần trên máy sẽ dùng khi thi; ghi thời gian từng bước. Đã diễn tập 4 lần phần deploy cục bộ + kịch bản phụ sự cố (docs/16 mục 6). **Còn lại (Nui):** gộp vào main, cài runner, chạy trọn luồng push → CI → CD 2 lần.

## 4. Báo cáo

- [x] 4.1 Cập nhật số liệu theo code mới nhất (95+ test, không còn "14 bài"); bỏ các câu đã sai (điều kiện huỷ đơn đã có).
- [x] 4.2 Chương yêu cầu: bảng yêu cầu chức năng theo tác nhân; bảng yêu cầu phi chức năng có cách đo.
- [x] 4.3 Chương AI/RAG: bản chất embedding, vector search (pgvector), prompt có ngữ cảnh, chống bịa, trích nguồn; dùng vào 3 việc (chat tư vấn, gợi ý, viết mô tả tour); kết quả 20 câu hỏi chuẩn.
- [x] 4.4 Chương thiết kế: microservice Spring Boot + API Gateway; các cơ chế truyền thông (REST đồng bộ, RabbitMQ bất đồng bộ, JWT qua gateway); giám sát và CI/CD.
- [ ] 4.5 (Còn 12 ảnh chụp, xem docs/18 bước 3) Chương chạy mô phỏng: ảnh chụp thật giao diện, Grafana, RabbitMQ, `docker compose ps`, kết quả test và smoke test.
- [ ] 4.6 Xuất PDF từ bản .docx cuối cùng.
- [ ] 4.7 In bản cứng cho hôm thi.

## 5. Đóng gói nộp `Nhóm-lan2.rar`

- [ ] 5.1 `code/`: mã nguồn sạch, **không có `.env`** (chứa key Gemini), không có `node_modules`, `target`, `.claude`.
- [x] 5.2 (`scripts/export-db.ps1`, `import-db.ps1`) `database/`: dump PostgreSQL (5 database) và MongoDB (`catalog`, `ai`), kèm hướng dẫn khôi phục.
- [ ] 5.3 `bao-cao/`: file .docx và .pdf.
- [ ] 5.4 `phan-tich-thiet-ke/`: sơ đồ UML (use case, lớp, tuần tự, trạng thái, triển khai, context map), file nguồn + ảnh.
- [x] 5.5 (`tools/bao-cao/build_guide.py`, docx + pdf) `huong-dan-cai-dat.md` (Windows): cài Docker, tạo `.env`, chạy, tài khoản demo, xử lý lỗi thường gặp.
- [ ] 5.6 Giải nén thử vào thư mục mới, chạy từ đầu theo hướng dẫn, xác nhận chạy được.
- [ ] 5.7 Nộp trước 17h ngày 24/12/2026 (đặt mục tiêu trưa 24/12).

## 6. Quyết định đã chốt

| Câu hỏi | Lựa chọn |
|---|---|
| Reset dữ liệu mẫu | Reset toàn bộ (`docker compose down -v`), chốt 21/12 |
| Cách cập nhật tự động | GitHub Actions self-hosted runner trên máy demo. **Phải giải thích lại cho Nui hiểu cập nhật tự động là gì** trước khi diễn tập |
| Ai sửa báo cáo | Claude sửa trực tiếp `Bao-cao-cuoi-ky-Nhom11.docx`; **chưa xuất PDF** vì Nui sẽ chỉnh tiếp. PDF xuất ở bước cuối sau khi Nui duyệt |
| Có người khác đang sửa code | Không; làm trên nhánh `feature/hoan-thien`, gộp vào `main` khi xong |

## 7. Lịch

| Thời gian | Việc |
|---|---|
| 21–22/12 | Mục 1, 2 |
| 22–23/12 | Mục 3, 5.2, 5.5 |
| 23 → trưa 24/12 | Mục 4, 5 |

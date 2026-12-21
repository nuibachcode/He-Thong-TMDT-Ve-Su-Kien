# 11 — Kịch bản demo bản Docker/microservices

> Thời lượng gợi ý: 10–12 phút. Chuẩn bị trước: `docker compose up -d --build`,
> mở sẵn 3 tab: ứng dụng, RabbitMQ, terminal.

**Lưu ý dữ liệu mẫu:** volume tạo từ bản cũ vẫn giữ ngày cố định, một số sự kiện/lịch đã qua. Riêng
“Đêm nhạc Trịnh Công Sơn” (dùng ở mục 2) trên volume cũ diễn ra ngày 20/12/2026, sau đó không đặt được.
Database mới tính ngày tương đối từ lúc seed. `docker compose down -v` tạo lại dữ liệu mẫu nhưng
**xoá toàn bộ dữ liệu**.

## 0. Mở đầu (1 phút)

- React gọi API Gateway. Gateway định tuyến sang Identity, Catalog, Inventory, Order, Payment và AI.
- Hình UML lớp và trạng thái trong [thiết kế DDD](09-kien-truc-microservices.md) cho thấy cách `Booking` bảo vệ vòng đời đơn.
- Hạ tầng: PostgreSQL + pgvector, MongoDB, Redis, RabbitMQ — tất cả bằng Docker Compose.
- Điểm nhấn: AI trả lời có nguồn, từ chối ngoài phạm vi; gợi ý theo sở thích; gateway bảo vệ toàn hệ thống.

## 1. Trang chủ + gợi ý (1 phút)

1. Mở http://localhost:5173.
2. Bấm vài sở thích: “biển đảo”, “ẩm thực”.
3. Khu gợi ý đổi ngay: Tour Phú Quốc, Tour Hội An… kèm lý do “Phù hợp sở thích…”.
4. Chỉ ra request đi qua gateway (`/api/ai/recommendations`).

## 2. Mua vé end-to-end (3 phút)

1. Vào Sự kiện → chọn “Đêm nhạc Trịnh Công Sơn”.
2. Chọn hạng vé, số lượng → nhập voucher `WELCOME10` → đặt đơn.
3. Hệ thống giữ chỗ 10 phút; mở thanh toán mô phỏng → thanh toán.
4. Vào “Vé của tôi” → mở QR.
5. Đơn đã `CONFIRMED`. Inventory chuyển lượt giữ chỗ thành vé và giữ nguyên số chỗ đã trừ khi đặt.

## 3. Chat RAG (3 phút)

Mở Trợ lý AI, hỏi lần lượt:

1. “Huỷ tour trước 5 ngày có được hoàn tiền không?”
   - Kỳ vọng: tour hủy được trước ngày khởi hành; bản demo thanh toán mô phỏng nên không hoàn tiền thật; trích dẫn “Chính sách hủy đơn vé sự kiện và tour”.
   - Hỏi tiếp “Còn vé sự kiện thì sao?” để thấy AI hiểu câu hỏi nối tiếp.
2. “Tour Phú Quốc có bao gồm vé máy bay không?”
   - Kỳ vọng: trả lời “không bao gồm”, citation mở đúng tour.
3. “Tour Đà Lạt 3 ngày và 4 ngày khác nhau thế nào?”
   - Kỳ vọng: so sánh 2 tour, có link.
4. “Hôm nay thời tiết Hà Nội thế nào?”
   - Kỳ vọng: từ chối lịch sự, không bịa.

Chỉ vào citation dạng nút → mở trang sự kiện/tour tương ứng.

## 4. Bảo vệ / kỹ thuật (2 phút)

- Gọi API không token: `GET /api/bookings` → 401.
- Customer gọi `/api/ai/metrics` → 403; admin gọi → 200.
- Rate limit: gửi liên tiếp > 20 tin/phút → 429 `RATE_LIMITED`.
- Reindex: admin gọi `POST /api/ai/reindex` hoặc publish message `catalog.changed` trên RabbitMQ.
- Redis: cache câu trả lời/embedding; RabbitMQ management http://localhost:15672.
- `docker compose ps` hiển thị 12 container. Chạy `scripts/smoke-booking.ps1` trên dữ liệu demo riêng để chứng minh hai yêu cầu tranh vé cuối và hủy lặp.

## 5. Organizer + Admin (2 phút)

- Organizer: tạo sự kiện/tour → trạng thái PENDING; xem doanh thu; dùng “AI viết mô tả” (chỉ có ở form tạo tour).
- Admin: duyệt nội dung, xem metrics AI (số câu hỏi, tỷ lệ dự phòng, feedback).

## 6. Kết (1 phút)

- Đã đáp ứng: Gateway, AI/RAG, gợi ý, Docker, PostgreSQL/MongoDB/Redis/RabbitMQ, citation, guardrail.
- Hướng phát triển gồm đối soát thanh toán, xử lý hoàn tiền và phát sự kiện bền vững giữa các ngữ cảnh.

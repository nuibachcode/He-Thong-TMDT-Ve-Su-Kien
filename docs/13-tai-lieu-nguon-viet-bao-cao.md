# Tài liệu nguồn để viết báo cáo cuối kỳ (TicketGo)

> **Cách dùng:** đính kèm file này vào Claude trên web, rồi dán đoạn yêu cầu ở mục 0.
> Mọi số liệu trong file lấy từ mã nguồn dự án (10/12/2026). Claude trên web không đọc được mã, nên chỉ được dựa vào file này.

## 0. Đoạn yêu cầu để dán cho Claude

```text
Bạn là trợ lý giúp tôi viết báo cáo cuối kỳ môn học về hệ thống thương mại điện tử bán vé sự kiện
và tour du lịch (TicketGo). Giảng viên đặc biệt chú trọng PHÂN TÍCH THIẾT KẾ HỆ THỐNG THEO DDD.

Yêu cầu:
1. Viết bằng tiếng Việt, văn phong học thuật, theo đúng dàn ý ở mục 1 của file đính kèm.
2. Phần DDD (chương 3 và 4) chiếm khoảng 50% báo cáo. Với mỗi quyết định thiết kế phải giải thích
   VÌ SAO, nêu phương án khác và lý do không chọn.
3. Chỉ dùng thông tin trong file đính kèm. Không bịa chức năng, số liệu, kết quả kiểm thử.
   Chỗ nào là đề xuất hoặc suy luận của bạn thì ghi rõ "đề xuất". Thiếu thông tin thì hỏi tôi.
4. Trình bày trung thực mức độ áp dụng DDD (mục 5.7): cái gì đã làm, cái gì là hướng phát triển.
5. Vẽ sơ đồ bằng PlantUML hoặc Mermaid, đúng ký pháp UML: use case, activity, class, sequence,
   state, component, deployment, context map, ERD. Mỗi sơ đồ có số hiệu, tên và đoạn giải thích.
6. Trước khi viết, cho tôi xem mục lục chi tiết để duyệt. Sau đó viết từng chương một.
```

**Bạn cần tự bổ sung:** tên trường, môn học, giảng viên, nhóm và thành viên, phân công công việc, mẫu trình bày của khoa (font, lề, số trang), ảnh chụp màn hình giao diện.

## 1. Dàn ý đề xuất

| Chương | Nội dung | Tỷ trọng |
| --- | --- | --- |
| 1 | Tổng quan: bài toán, mục tiêu, phạm vi, công nghệ | 8% |
| 2 | Phân tích yêu cầu: tác nhân, use case, đặc tả, yêu cầu phi chức năng | 12% |
| 3 | **DDD chiến lược:** miền, subdomain, ngôn ngữ chung, bounded context, context map | 22% |
| 4 | **DDD chiến thuật:** aggregate, entity, value object, bất biến, domain service, repository, domain event, vòng đời | 28% |
| 5 | Thiết kế hệ thống: kiến trúc, dữ liệu, API, trình tự, nhất quán, bảo mật | 15% |
| 6 | Cài đặt, kiểm thử, triển khai | 10% |
| 7 | Đánh giá, hạn chế, hướng phát triển | 5% |

## 2. Tổng quan

TicketGo là sàn hai phía: nhà tổ chức đăng bán sự kiện và tour, khách đặt và nhận vé QR, quản trị viên duyệt nội dung. Có trợ lý AI hỏi đáp (RAG) và gợi ý.

- Backend: Java 21, Spring Boot 3.5, Spring Cloud Gateway, JPA, 7 service.
- Dữ liệu: PostgreSQL 16 + pgvector, MongoDB 7, Redis 7, RabbitMQ 3.13.
- Frontend: React 19, Vite, TypeScript, Tailwind.
- Triển khai: Docker Compose, 12 container.
- Ngoài phạm vi: thanh toán thật, hoàn tiền thật, gửi email thật (chỉ ghi log), chọn ghế theo sơ đồ.

## 3. Yêu cầu

### 3.1 Tác nhân và use case

| Tác nhân | Use case |
| --- | --- |
| Khách vãng lai | Xem, tìm sự kiện và tour; xem đánh giá; nhận gợi ý; hỏi trợ lý AI; đăng ký, đăng nhập |
| Khách hàng | Đặt vé sự kiện; đặt tour; áp voucher; thanh toán; xem vé QR; huỷ đơn; đánh giá; sửa hồ sơ; đổi mật khẩu; đăng ký làm nhà tổ chức |
| Nhà tổ chức | Tạo, sửa, xoá sự kiện và tour; viết mô tả tour bằng AI; xem đơn và doanh thu; soát vé |
| Quản trị viên | Duyệt, từ chối nội dung; khoá tài khoản; quản lý voucher, địa điểm; xem thống kê, chỉ số AI; lập lại chỉ mục AI |
| Hệ thống | Hết hạn giữ chỗ; cập nhật chỉ mục AI khi nội dung đổi |

### 3.2 Đặc tả use case trọng tâm

**UC01 Đặt vé**
- Tiền điều kiện: đã đăng nhập; sự kiện/tour ở trạng thái `PUBLISHED` và chưa bắt đầu.
- Luồng chính: chọn hạng vé hoặc lịch và số lượng, nhập voucher (tuỳ chọn) → Order hỏi Catalog thông tin mục bán → yêu cầu Inventory giữ chỗ → tính giảm giá → tạo `Booking` trạng thái `PENDING`, hạn 10 phút.
- Ngoại lệ: chưa mở bán; đã diễn ra; hết chỗ; vượt giới hạn mỗi đơn; voucher không hợp lệ; tổng tiền vượt giới hạn. Lỗi sau khi đã giữ chỗ thì nhả chỗ (bù trừ).
- Hậu điều kiện: số chỗ còn lại giảm; có đơn chờ thanh toán.

**UC02 Thanh toán**
- Tiền điều kiện: đơn `PENDING`, chưa hết hạn, đúng chủ đơn.
- Luồng chính: Payment đọc đơn từ Order → xử lý giao dịch mô phỏng (MOCK hoặc VNPay Sandbox) → gọi Order xác nhận → Order tiêu thụ lượt voucher, yêu cầu Inventory phát vé → `CONFIRMED`.
- Thanh toán lặp trả về giao dịch cũ (idempotent).

**UC03 Huỷ đơn**
- Đơn `PENDING`: luôn huỷ được. Đơn `CONFIRMED`: chỉ khi sự kiện/tour còn tồn tại, chưa bắt đầu (trừ khi nội dung đã bị nhà tổ chức huỷ) và chưa có vé nào được soát.
- Hậu điều kiện: `CANCELLED`, nhả chỗ, thu hồi vé, trả lượt voucher. Không hoàn tiền.

**UC04 Soát vé:** nhà tổ chức quét QR hoặc nhập mã đơn và Ticket ID. Chỉ soát được vé của mình, đúng một lần.

**UC05 Đăng và duyệt nội dung:** tạo mới ở `PENDING` → admin duyệt `PUBLISHED` hoặc `REJECTED`. Sửa trường quan trọng (tên, mô tả, giá, ngày, địa điểm, hạng vé, lịch, số lượng, bao gồm/không bao gồm) của nội dung đã duyệt thì quay lại `PENDING`.

### 3.3 Yêu cầu phi chức năng đã hiện thực
Không bán quá số vé; idempotent cho thanh toán, xác nhận, huỷ; JWT và phân quyền theo vai trò; khoá tài khoản có hiệu lực ngay; từ chối khi không kiểm tra được điều kiện (fail-closed); mỗi service một cơ sở dữ liệu.

## 4. DDD chiến lược

### 4.1 Phân loại subdomain

| Subdomain | Loại | Lý do |
| --- | --- | --- |
| Đặt hàng (Order) | Core | Giá trị kinh doanh chính: vòng đời đơn, giá, voucher |
| Tồn kho và vé (Inventory) | Core | Chống bán quá, giữ chỗ, vé QR |
| Danh mục (Catalog) | Supporting | Quản lý và duyệt nội dung bán |
| Tư vấn AI | Supporting | Khác biệt hoá nhưng không quyết định giao dịch |
| Định danh (Identity) | Generic | Bài toán phổ biến |
| Thanh toán (Payment) | Generic | Thay được bằng cổng bên ngoài |

Mỗi subdomain tương ứng một bounded context và một service. API Gateway và Frontend là thành phần kỹ thuật, không phải bounded context.

### 4.2 Ngôn ngữ chung (Ubiquitous Language)

| Thuật ngữ | Trong mã | Nghĩa |
| --- | --- | --- |
| Đơn đặt | `Booking` | Cam kết mua của một khách, có hạn thanh toán |
| Dòng đơn | `BookingItem` | Một hạng vé hoặc lịch kèm số lượng và giá chốt lúc đặt |
| Giá đơn | `BookingPrice` | Tiền hàng, giảm giá, phải trả |
| Mã giảm giá | `Voucher` | Ưu đãi có thời hạn, đơn tối thiểu, giới hạn lượt |
| Hạng vé | `TicketTypeDef` | Loại vé của sự kiện (VIP, Standard) |
| Lịch khởi hành | `ScheduleDef` | Một đợt đi của tour |
| Tồn kho | `Stock` | Tổng số và số đã chiếm của một mục bán. Lưu ý: `sold` gồm cả chỗ đang giữ |
| Giữ chỗ | `Hold` | Chiếm chỗ tạm thời cho một đơn |
| Vé | `Ticket` | Quyền vào cổng, có mã QR; một vé cho một dòng đơn, kèm số lượng |
| Soát vé | check-in | Ghi nhận vé đã sử dụng |
| Duyệt nội dung | status | `PENDING`, `PUBLISHED`, `REJECTED`, `CANCELLED` |

Cùng một khái niệm mang nghĩa khác ở từng context, nên mỗi context có mô hình riêng: "sự kiện" ở Catalog là nội dung đầy đủ; ở Inventory chỉ là `refType`+`refId` với số lượng và giá; ở Order là tên và đơn giá đã chụp lại; ở AI là thẻ gợi ý và đoạn tri thức.

### 4.3 Context map

| Upstream → Downstream | Cách tích hợp | Mẫu quan hệ (phân tích) |
| --- | --- | --- |
| Catalog → Order | REST `/internal/items` | Customer/Supplier; Order có client riêng dịch sang DTO của mình |
| Inventory → Order | REST giữ, xác nhận, nhả chỗ | Customer/Supplier |
| Inventory ← Catalog | REST đồng bộ cấu hình tồn | Customer/Supplier |
| Order → Payment | REST đọc và xác nhận đơn | Customer/Supplier (Payment gọi Order) |
| Order → Catalog | REST kiểm tra "đã mua" trước khi đánh giá | Customer/Supplier |
| Identity → Gateway | JWT và REST kiểm tra tài khoản còn hoạt động | Open Host Service |
| Identity → Order | REST đếm người dùng cho thống kê | Customer/Supplier |
| Catalog → AI | RabbitMQ `catalog.content.changed` + REST lấy nội dung đã duyệt | Published Language (thông điệp) + Open Host Service |

Nhãn mẫu quan hệ là phân tích của người viết báo cáo, mã không khai báo. Các context chỉ tham chiếu nhau bằng ID, không có khoá ngoại xuyên service.

## 5. DDD chiến thuật

### 5.1 Order (mô hình giàu hành vi, phần áp dụng DDD rõ nhất)

**Aggregate `Booking` (aggregate root)**
- Entity con: `BookingItem` (chỉ tạo được qua `Booking`, constructor package-private).
- Value object: `BookingPrice` (record bất biến, `@Embeddable`), `BookingStatus` (enum).
- Thuộc tính: `id, code, userId, bookingType (EVENT|TOUR), status, price, items, voucherId, contactName, contactEmail, contactPhone, note, createdAt, confirmedAt, cancelledAt, expiresAt`.
- `BookingItem`: `itemType, refId, itemName, quantity, unitPrice, amount, organizerId`.
- Hành vi: `confirm(now)`, `cancel(now)`, `expire(now)`, trả `false` khi không có thay đổi (idempotent). Không có setter công khai; `getItems()` trả bản sao.

**Bất biến**

| Bất biến | Nơi bảo vệ |
| --- | --- |
| Đơn có ít nhất một dòng, loại `EVENT` hoặc `TOUR` | constructor `Booking` |
| Hạn giữ chỗ sau thời điểm tạo | constructor `Booking` |
| Số lượng ≥ 1, đơn giá ≥ 0 | constructor `BookingItem` |
| Phải trả = tiền hàng − giảm giá, không âm | `BookingPrice` |
| Chỉ xác nhận đơn `PENDING` chưa hết hạn | `Booking.confirm` |
| Voucher đúng thời hạn, đang bật, còn lượt, đủ đơn tối thiểu; giảm không vượt trần và tiền hàng | `Voucher.discountFor` |

**Aggregate `Voucher`:** aggregate riêng, `Booking` chỉ giữ `voucherId`. Lượt dùng tăng bằng câu lệnh nguyên tử `VoucherRepository.consume` khi xác nhận đơn.

**Application service `BookingService`:** điều phối Catalog, Inventory, transaction, bù trừ, phát thông điệp. Quy tắc huỷ phụ thuộc dữ liệu ngoài aggregate (ngày diễn ra) nằm ở đây.

**Repository:** `BookingRepository`, `VoucherRepository` (Spring Data JPA), có truy vấn khoá bi quan.

### 5.2 Inventory

| Aggregate | Thuộc tính chính | Quy tắc |
| --- | --- | --- |
| `Stock` (duy nhất theo `refType`+`refId`) | `total, sold, price, maxPerOrder, organizerId` | `0 ≤ sold ≤ total`, giữ bằng `reserve`/`release` nguyên tử |
| `Hold` | `bookingCode, quantity, unitPrice, expiresAt, status` | `PENDING → CONFIRMED` hoặc `RELEASED`; hết hạn thì tự nhả |
| `Ticket` | `bookingCode, itemName, quantity, qrPayload, organizerId, checkedInAt` | Soát một lần; đã soát thì không thu hồi được |

QR có dạng `TICKET|mã đơn|holdId|tên`. Quy tắc nghiệp vụ nằm trong `InventoryService` (domain service/application service); các lớp entity chủ yếu chứa dữ liệu. Redis giữ TTL bổ trợ cho giữ chỗ.

### 5.3 Catalog (MongoDB)

- Aggregate `Event`: nhúng danh sách `TicketTypeDef` (`name, price, quota, maxPerOrder`). Hành vi nhỏ: `minPrice()`, `quota()`.
- Aggregate `Tour`: nhúng `ScheduleDef` (`departureDate, returnDate, price, seatsTotal`).
- Aggregate `Review`: tham chiếu `targetType`+`targetId`; chỉ người đã mua được gửi, 1–5 sao, mỗi người một đánh giá mỗi mục.
- Aggregate `Venue`: sự kiện chép tên, địa chỉ địa điểm, không tham chiếu bằng ID.
- Document nhúng phù hợp ranh giới aggregate: đọc, ghi trọn khối. Quy tắc validate và duyệt lại nằm trong `CatalogService`.

### 5.4 Identity, Payment, AI

- Identity: aggregate `User` (`email, password (BCrypt), fullName, phone, role, enabled`), `Role` = `CUSTOMER, ORGANIZER, ADMIN`.
- Payment: aggregate `Payment` (`bookingCode` duy nhất, `amount, provider, txnRef, status`). Interface `PaymentGateway` với hai adapter `MockPaymentGateway`, `VnpaySandboxGateway` (ví dụ Strategy và port/adapter).
- AI: `ChatSession`–`ChatMessage`, `KnowledgeChunk` (vector 768 chiều), phản hồi, thẻ gợi ý, sở thích. Có `EmbeddingProvider` với hai hiện thực (Gemini, lexical).

### 5.5 Domain event và tích hợp

| Routing key (exchange `ticketgo.events`) | Phát khi | Bên nhận |
| --- | --- | --- |
| `order.created`, `order.confirmed`, `order.cancelled`, `order.expired` | Đổi trạng thái đơn | **Chưa có** |
| `catalog.content.changed` | Tạo, sửa, xoá, duyệt nội dung | AI cập nhật chỉ mục |

Thông điệp là chuỗi, chưa mô hình hoá thành lớp domain event, chưa có outbox.

### 5.6 Cấu trúc tầng (package thực tế)

`web` (controller) → `service` (application/domain logic) → `domain` (entity) và `repository`; `client` (gọi service khác); `config`, `common`. AI chia thêm `ingest, rag, recommendation, provider, cache, mq`. Đây là kiến trúc phân tầng, chưa phải hexagonal đầy đủ: domain còn mang annotation JPA/MongoDB.

### 5.7 Mức độ áp dụng DDD (trình bày trung thực)

| Nội dung | Mức độ | Hướng cải tiến (đề xuất) |
| --- | --- | --- |
| Bounded context, dữ liệu riêng | Đã áp dụng | |
| Aggregate, value object, bất biến ở Order | Đã áp dụng | Thêm value object `Money`, `BookingCode`; thay chuỗi `bookingType` bằng enum |
| Inventory, Catalog, Identity, Payment | Mô hình thiếu hành vi (anemic), field công khai | Đưa quy tắc vào `Stock`, `Hold`, `Ticket`, `Event` |
| Domain event | Chỉ là thông điệp chuỗi | Lớp event rõ ràng, outbox, consumer thông báo |
| Tách domain khỏi hạ tầng | Một phần | Port/adapter, mapper persistence |
| Saga | Điều phối đồng bộ bằng HTTP, bù trừ khi lỗi | Saga qua message, đối soát |

## 6. Thiết kế hệ thống

### 6.1 Thành phần

| Service | Cổng | Lưu trữ |
| --- | --- | --- |
| frontend (nginx) | 5173 | |
| gateway | 8080 | |
| identity | 8081 | PostgreSQL `identity_db` |
| ai-service | 8082 | PostgreSQL `ai_db`, MongoDB `ai`, Redis |
| catalog | 8083 | MongoDB `catalog` |
| inventory | 8084 | PostgreSQL `inventory_db`, Redis |
| order | 8085 | PostgreSQL `order_db` |
| payment | 8086 | PostgreSQL `payment_db` |

Hạ tầng: postgres, mongo, redis, rabbitmq. Chỉ frontend, gateway và hạ tầng mở cổng ra máy chủ.

### 6.2 Trình tự (để vẽ sequence diagram)

1. **Đặt vé:** Khách → Gateway (xác thực JWT, hỏi Identity) → Order → Catalog (thông tin mục bán) → Inventory (giữ chỗ) → Order lưu `PENDING` → phát `order.created`.
2. **Thanh toán:** Khách → Gateway → Payment → Order (đọc đơn) → Payment ghi giao dịch → Order (xác nhận: khoá đơn, tiêu thụ voucher) → Inventory (xác nhận giữ chỗ, phát vé) → `CONFIRMED`.
3. **Huỷ:** Khách → Order (khoá đơn) → Catalog (kiểm tra ngày) → Inventory (nhả chỗ; từ chối nếu vé đã soát) → `CANCELLED`.
4. **Soát vé:** Nhà tổ chức → Gateway → Inventory (kiểm tra chủ sở hữu, chưa soát) → ghi `checkedInAt`.
5. **Cập nhật AI:** Catalog → RabbitMQ → AI → Catalog (lấy nội dung đã duyệt) → chia đoạn, embedding, lưu pgvector.

### 6.3 Vòng đời (state diagram)

- `Booking`: `[*] → PENDING`; `PENDING → CONFIRMED | CANCELLED | EXPIRED`; `CONFIRMED → CANCELLED`.
- Nội dung: `[*] → PENDING → PUBLISHED | REJECTED`; `PUBLISHED → PENDING` (sửa trường quan trọng); `→ CANCELLED` (xoá nội dung đã có người mua hoặc giữ chỗ).
- `Hold`: `PENDING → CONFIRMED | RELEASED`; `CONFIRMED → RELEASED` (huỷ đơn).
- `Payment`: `PENDING → SUCCESS`.

### 6.4 Nhất quán và đồng thời

Transaction cục bộ trong từng service; điều phối bằng HTTP và bù trừ (nhả chỗ); `UPDATE` có điều kiện để chống bán quá; khoá bi quan cho đơn và vé (huỷ so với soát vé, xác nhận so với hết hạn); tác vụ định kỳ hết hạn ở Order (60 giây) và Inventory (30 giây).

### 6.5 Bảo mật

JWT HS256 (24 giờ); gateway xoá header `X-User-*` do client gửi rồi gắn lại; phân quyền theo đường dẫn; tài khoản bị khoá bị từ chối ngay; service kiểm tra quyền sở hữu đơn, vé, nội dung; hội thoại khách vãng lai cần đúng khoá khách.

### 6.6 API tiêu biểu

| Nhóm | Endpoint |
| --- | --- |
| Tài khoản | `POST /api/auth/register, /login`; `GET, PUT /api/auth/me` |
| Công khai | `GET /api/public/events, /events/{slug}, /tours, /tours/{slug}, /venues, /reviews` |
| Đơn | `POST, GET /api/bookings`; `GET /api/bookings/{code}, /{code}/tickets`; `POST /{code}/cancel` |
| Thanh toán | `POST /api/payments/{code}/pay` |
| Nhà tổ chức | `/api/organizer/events, /tours, /bookings, /stats/overview, /checkin, /ai/describe` |
| Quản trị | `/api/admin/pending, /content/{type}/{id}/status, /users, /vouchers, /venues, /stats/overview` |
| AI | `POST /api/ai/chat, /feedback`; `GET /api/ai/recommendations` |

## 7. AI/RAG (viết ngắn, sẽ làm lại sau)

Chia đoạn 1.400 ký tự → embedding → pgvector top 5 → trả lời kèm trích nguồn → từ chối câu ngoài phạm vi. Mặc định `mock`: embedding theo từ khoá và trích câu, không dùng mô hình sinh. Chế độ `gemini` có trong mã nhưng **chưa kiểm thử**. Không mô tả phần này như đã hoàn thiện.

## 8. Kiểm thử (kết quả thật)

- 95 unit test Java đạt: gateway 14, identity 3, catalog 26, inventory 6, order 21, payment 1, ai 24.
- Build và lint frontend đạt. Hai script smoke đầu cuối đạt.
- Kiểm thử qua gateway trên database mới đạt: đặt, thanh toán, QR, soát vé, huỷ, tranh vé cuối, giới hạn voucher, phân quyền, khoá tài khoản, duyệt lại, đánh giá.
- **Chưa thử:** thao tác giao diện trên trình duyệt (cần tự bấm thử trước khi ghi vào báo cáo), Gemini, cổng thanh toán thật, kiểm thử tải.

## 9. Hạn chế và hướng phát triển

- Chưa có thanh toán, hoàn tiền thật; chưa gửi email.
- Lời gọi giữa service chưa đặt thời gian chờ; gateway chưa chuyển lỗi khi service phía sau ngừng.
- Một số trường quá dài hoặc yêu cầu sai định dạng trả lỗi 500.
- Chỉ mục AI chưa thay thế nguyên tử; tài liệu chính sách của AI còn nhắc chức năng chưa có.
- DDD: xem mục 5.7.

## 10. Câu hỏi thầy có thể hỏi khi bảo vệ (nhờ Claude soạn câu trả lời)

1. Vì sao Order và Inventory là hai context riêng?
2. Vì sao `BookingPrice` là value object còn `BookingItem` là entity?
3. Vì sao `Voucher` không nằm trong aggregate `Booking`?
4. Vì sao đơn chụp lại tên và giá thay vì tham chiếu sang Catalog?
5. Hai người mua vé cuối cùng thì xử lý thế nào?
6. Thanh toán thành công nhưng phát vé lỗi thì sao?
7. Phần nào trong dự án chưa đúng DDD và sẽ sửa thế nào?

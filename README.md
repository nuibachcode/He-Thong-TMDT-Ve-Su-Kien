# TicketGo — Hệ thống TMDT vé sự kiện & tour du lịch tích hợp AI/RAG

> Kiến trúc microservices theo báo cáo Nhóm 11 · **Chạy toàn hệ thống bằng Docker Compose**
> Spring Boot 3.5 WebFlux · API Gateway · PostgreSQL + pgvector · MongoDB · Redis · RabbitMQ · React 19 + Vite

## 1. Chạy trong một lệnh

Yêu cầu: **Docker Desktop** đang chạy.

```powershell
# Tạo cấu hình demo nếu chưa có .env
if (-not (Test-Path .env)) { Copy-Item .env.example .env }

# build và chạy toàn bộ hệ thống
docker compose up -d --build
```

Mở:

| Thành phần | URL |
|---|---|
| Ứng dụng (frontend) | http://localhost:5173 |
| API Gateway | http://localhost:8080 |
| AI qua Gateway | http://localhost:8080/api/ai/health |
| Grafana (giám sát) | http://localhost:3000 (xem không cần đăng nhập; sửa: `admin` / `admin123`) |
| Prometheus | http://localhost:9090 (targets, cảnh báo) |
| RabbitMQ Management | http://localhost:15672 (`tmdt` / `tmdt123`) |
| PostgreSQL | `localhost:5432` (db `identity_db`, `inventory_db`, `order_db`, `payment_db`, `ai_db`) |
| MongoDB | `localhost:27017` (db `ai`) |
| Redis | `localhost:6379` |

Kiểm tra nhanh:

```powershell
Invoke-RestMethod http://localhost:8080/api/health        # gateway health
Invoke-RestMethod http://localhost:8080/api/ai/health     # AI service
powershell -ExecutionPolicy Bypass -File scripts/smoke.ps1
```

Dừng / xoá dữ liệu:

```powershell
docker compose down          # dừng, giữ dữ liệu
docker compose down -v       # dừng và xoá volume (reset DB)
```

**Tài khoản demo**

| Email | Mật khẩu | Vai trò |
|---|---|---|
| `customer@demo.vn` | `User@12345` | CUSTOMER |
| `organizer@demo.vn` | `Org@12345` | ORGANIZER |
| `admin@demo.vn` | `Admin@123` | ADMIN |
| `doitac@demo.vn` | `Partner@123` | CUSTOMER, có yêu cầu làm nhà tổ chức đang chờ duyệt |
| `saigonlive@demo.vn`, `vietxanh@demo.vn` | `Org@12345` | ORGANIZER |
| `minhanh.nguyen@demo.vn` và 10 khách khác | `User@12345` | CUSTOMER có lịch sử mua, đánh giá |

Voucher demo: `WELCOME10` (giảm 10%, tối đa 300k), `TOUR500` (giảm 500k cho tour),
`HETHONG` (mã hết hạn — dùng để demo lỗi).

## 2. Kiến trúc

```
React + Vite (nginx) ──/api──▶ API Gateway :8080
                                  │ JWT + CORS + định tuyến
   ┌──────────┬──────────┬────────┼──────────┬──────────┬──────────┐
   ▼          ▼          ▼        ▼          ▼          ▼          ▼
Identity   Catalog   Inventory  Order     Payment   AI Service  (frontend)
 :8081      :8083      :8084    :8085      :8086      :8082
Postgres   MongoDB    PG+Redis  Postgres   Postgres   pgvector+Mongo+Redis
```

Xem [thiết kế DDD, UML và đối chiếu quy tắc nghiệp vụ](docs/09-kien-truc-microservices.md).

| Thành phần | Vai trò | Công nghệ |
|---|---|---|
| `services/gateway` | Định tuyến, xác thực JWT, CORS, phân quyền thô | Spring Cloud Gateway (WebFlux) |
| `services/identity` | Tài khoản, đăng nhập, JWT, quản lý user | Spring Boot 3.5, JPA, PostgreSQL |
| `services/catalog` | Sự kiện, tour, tìm kiếm, duyệt nội dung | Spring Boot 3.5, MongoDB |
| `services/inventory` | Hạng vé, tồn kho, giữ chỗ Redis, vé QR, check-in | Spring Boot 3.5, JPA, Redis |
| `services/order` | Đơn hàng, voucher, vòng đời đơn, saga compensation | Spring Boot 3.5, JPA, RabbitMQ |
| `services/payment` | Cổng thanh toán sandbox, callback/idempotency | Spring Boot 3.5, JPA |
| `services/ai` | Chat RAG, embedding, gợi ý, feedback, metrics | Spring Boot 3.5 WebFlux, R2DBC, Mongo, Redis, AMQP |
| `frontend` | Giao diện người dùng + chat + gợi ý | React 19, Vite, TypeScript, Tailwind |
| `infra/postgres/init.sql` | Tạo database cho từng service + pgvector | PostgreSQL 16 |

## 3. AI/RAG

- Dữ liệu mẫu (`services/catalog/src/main/resources/demo/catalog.json`): 22 sự kiện, 14 tour, 130 đơn lịch sử và 48 đánh giá hợp lệ, seed vào database trống; AI service đi kèm 4 tài liệu chính sách (hủy đơn, thanh toán, vé QR, trẻ em/hành lý).
- Ngày diễn ra và khởi hành mẫu được tính tương đối từ lúc seed, chỉ áp dụng cho database mới. Volume cũ vẫn giữ ngày cố định cũ; `docker compose down -v` tạo lại dữ liệu mẫu nhưng **xoá toàn bộ dữ liệu**.
- Nguồn lập chỉ mục: sự kiện/tour đang công bố lấy từ Catalog (`GET /internal/content/published`) và chính sách từ file seed. AI lập lại chỉ mục khi khởi động, khi Catalog báo thay đổi hoặc khi admin gọi reindex.
- Pipeline: ingest → chunk 1.400 ký tự → embedding → pgvector top-k → prompt + guardrail → trả lời kèm citation.
- `AI_PROVIDER=mock` (mặc định): embedding lexical + trả lời trích xuất, **không cần Internet/quota**.
- `AI_PROVIDER=gemini` + `GEMINI_API_KEY=...`: dùng `gemini-embedding-001` (768 chiều) và `gemini-3.5-flash-lite` (dự phòng `gemini-flash-lite-latest`, `gemini-3.5-flash`).
- Citation có `url` để frontend mở thẳng trang sự kiện/tour.
- Redis cache embedding + câu trả lời; rate limit 20 tin/phút; guardrail từ chối câu ngoài phạm vi.
- Gợi ý theo sở thích đã lưu (`PUT /api/ai/interests`) hoặc độ phổ biến.

Endpoint chính:

| Method | Path | Ghi chú |
|---|---|---|
| POST | `/api/ai/chat` | `{sessionId?, message}`, cần đăng nhập |
| GET | `/api/ai/chat/sessions` | hội thoại của tôi: tiêu đề, thời gian |
| GET | `/api/ai/chat/{sessionId}/messages` | chỉ chủ hội thoại |
| DELETE | `/api/ai/chat/{sessionId}` | xoá hội thoại của tôi |
| GET | `/api/ai/recommendations?limit&interests` | trộn sự kiện + tour |
| GET/PUT | `/api/ai/interests` | cần đăng nhập |
| POST | `/api/ai/feedback` | `{messageId, rating, comment?}`, chỉ câu trả lời trong hội thoại của mình |
| POST | `/api/ai/reindex` | ADMIN |
| GET | `/api/ai/metrics` | ADMIN |
| GET | `/api/ai/metrics/disliked` | ADMIN, câu trả lời bị 👎, không kèm người hỏi |
| GET | `/api/ai/health` | trạng thái + provider + số chunk |
| POST | `/api/organizer/ai/describe` | `{destination, days, interests}`, ORGANIZER |

Ví dụ câu hỏi demo:

- “Huỷ tour trước 5 ngày có được hoàn tiền không?”
- “Tour Phú Quốc có bao gồm vé máy bay không?”
- “Tour Đà Lạt 3 ngày và 4 ngày khác nhau thế nào?”
- “Hôm nay thời tiết Hà Nội thế nào?” → phải từ chối.

Bật Gemini:

```powershell
# sửa .env
AI_PROVIDER=gemini
GEMINI_API_KEY=...
docker compose up -d --build ai-service
```

## 4. Luồng demo 12 phút

1. Trang chủ → chọn sở thích → khu gợi ý đổi theo sở thích.
2. Xem sự kiện/tour → chọn hạng vé/lịch → áp voucher → đặt đơn (giữ chỗ 10 phút).
3. Thanh toán mô phỏng → “Vé của tôi” → xem QR.
4. Chat AI: câu hỏi chéo dữ liệu + câu ngoài phạm vi → xem citation mở đúng sự kiện/tour.
5. Organizer: tạo sự kiện/tour, xem doanh thu, dùng AI viết mô tả.
6. Admin: duyệt nội dung, khoá user, xem metrics AI.
7. Kỹ thuật: chứng minh chống oversell, rate limit AI, reindex.

## 5. Lệnh hữu ích

| Việc | Lệnh |
|---|---|
| Xem log | `docker compose logs -f` |
| Log một service | `docker compose logs -f ai-service` |
| Rebuild service | `docker compose up -d --build ai-service` |
| Test miền đặt vé | `mvn -f services/order/pom.xml verify` |
| Test đầu cuối với dữ liệu demo riêng | `powershell -ExecutionPolicy Bypass -File scripts/smoke-booking.ps1` |
| Build gateway/AI | `cd services/gateway; mvn -DskipTests package` |
| Build frontend | `cd frontend; npm run build` |
| Kiểm tra compose | `docker compose config --quiet` |
| Cập nhật service đã đổi (CD) | `powershell -ExecutionPolicy Bypass -File scripts/deploy.ps1 -Smoke` (xem [docs/16](docs/16-kich-ban-cap-nhat.md)) |
| Cập nhật tay một service | `powershell -ExecutionPolicy Bypass -File scripts/deploy.ps1 -NoPull -Services order` |
| Xuất / khôi phục CSDL | `powershell -ExecutionPolicy Bypass -File scripts/export-db.ps1 -Out database` / `scripts/import-db.ps1 -From database` |
| Làm nốt bài nộp lần 2 | xem [docs/18](docs/18-ban-giao-nop-bai.md) |
| Chấm AI bằng 20 câu hỏi chuẩn | `powershell -ExecutionPolicy Bypass -File scripts/ai-eval/run-ai-eval.ps1` → [docs/17](docs/17-danh-gia-ai.md) |
| Reindex AI | đăng nhập admin → `POST /api/ai/reindex` hoặc gửi message RabbitMQ `catalog.changed` |

## 6. Biến môi trường

Xem [.env.example](.env.example). Quan trọng:

| Biến | Ý nghĩa |
|---|---|
| `JWT_SECRET` | Bắt buộc ≥ 32 ký tự, dùng chung identity + gateway + AI |
| `POSTGRES_*` | Tài khoản PostgreSQL |
| `AI_PROVIDER` | `mock` hoặc `gemini` |
| `GEMINI_API_KEY` | Key Gemini (không commit) |
| `VNPAY_TMN_CODE`, `VNPAY_HASH_SECRET` | Thông tin merchant VNPay sandbox (không commit). Bỏ trống thì ẩn tuỳ chọn VNPay, xem `docs/12` mục 1.8 |
| `CORS_ORIGINS` | Origin frontend được phép |
| `GATEWAY_PORT`, `FRONTEND_PORT`, `GRAFANA_PORT`, `PROMETHEUS_PORT` | Đổi cổng host nếu trùng |
| `GRAFANA_ADMIN_PASSWORD` | Mật khẩu admin Grafana (mặc định `admin123`) |
| `APP_VERSION` | Phiên bản gắn vào metrics và chân trang; `deploy.ps1` tự đặt bằng mã commit |

## 7. Chạy dev không Docker (tuỳ chọn)

Khi phát triển ngoài container, dùng JDK 21 và Maven. Bật hạ tầng trước. Chạy mỗi dòng dành cho service trong một terminal riêng mở từ thư mục gốc.

```powershell
docker compose up -d postgres mongo redis rabbitmq

cd services/identity;  $env:DB_HOST='localhost'; mvn spring-boot:run
cd services/catalog;   $env:MONGO_HOST='localhost'; $env:INVENTORY_URL='http://localhost:8084'; mvn spring-boot:run
cd services/inventory; $env:DB_HOST='localhost'; mvn spring-boot:run
cd services/order;     $env:DB_HOST='localhost'; mvn spring-boot:run
cd services/payment;   $env:DB_HOST='localhost'; mvn spring-boot:run
cd services/ai;        $env:RABBITMQ_USER='tmdt'; $env:RABBITMQ_PASSWORD='tmdt123'; mvn spring-boot:run
cd services/gateway;   mvn spring-boot:run
cd frontend;           npm install; npm run dev
```

## 8. Trạng thái

Đã có:

- Hạ tầng Docker Compose (PostgreSQL/pgvector, MongoDB, Redis, RabbitMQ) + healthcheck.
- API Gateway JWT/CORS/định tuyến, chống giả mạo header.
- Identity (PostgreSQL), Catalog (MongoDB), Inventory (PostgreSQL + Redis), Order (PostgreSQL),
  Payment (PostgreSQL), AI (pgvector/Mongo/Redis/RabbitMQ) — mỗi service database riêng.
- Luồng mua vé → giữ chỗ PostgreSQL → thanh toán mô phỏng → QR → soát vé. Redis giữ TTL bổ trợ.
- Aggregate `Booking` sở hữu dòng đơn, đóng gói `BookingPrice` và kiểm soát vòng đời. Khóa bản ghi điều phối cạnh tranh giữa xác nhận, hủy và hết hạn.
- AI RAG Gemini/lexical, citation có link, gợi ý theo sở thích/độ phổ biến, cache, rate limit, reindex, metrics.
- Frontend chat + gợi ý + huỷ đơn + admin khoá user + organizer soát vé.
- Saga compensation: order gọi inventory release khi huỷ/hết hạn; job hết hạn ở cả hai phía.
- Ràng buộc nghiệp vụ: không đặt sự kiện/lịch đã diễn ra; đơn đã thanh toán không huỷ được sau giờ diễn ra (trừ khi nội dung đã `CANCELLED`) hoặc khi vé đã soát; chỉ người đã mua và đã tham gia (sự kiện đã bắt đầu, tour đã khởi hành) mới đánh giá được; sửa trường quan trọng của nội dung đã công bố thì phải duyệt lại.
- Tài khoản bị khoá mất quyền ngay ở request kế tiếp (Gateway hỏi Identity, không cache).
- Giám sát: Prometheus + Grafana (dashboard dựng sẵn: service sống/chết, phiên bản, request, p95, lỗi 5xx, đơn, doanh thu, AI), cảnh báo `ServiceDown`/`HighErrorRate`/`SlowResponses`/`AiChatSlow`/`AiFallbackHigh`.
- CI/CD: GitHub Actions chạy test 7 service + build frontend mỗi lần push; CD qua self-hosted runner chỉ build lại service có thay đổi ([docs/16](docs/16-kich-ban-cap-nhat.md)).

Còn có thể nâng cấp:

- Đối soát và hoàn tiền qua API VNPay (tra cứu giao dịch, hoàn tiền). Luồng thanh toán VNPay sandbox đã có; Mock vẫn mô phỏng giao dịch trong hệ thống.
- Saga command/reply đầy đủ qua RabbitMQ thay cho HTTP + event.
- Bộ kiểm thử sự cố giữa các service.

## 9. Ghi chú kỹ thuật

- Toàn bộ service dùng Java 21, Spring Boot 3.5; gateway/AI dùng WebFlux, domain service dùng MVC/JPA.
- PostgreSQL dùng `pgvector/pgvector:pg16`; extension `vector` tạo trong `ai_db`.
- R2DBC không bind trực tiếp kiểu `vector`; repository dựng literal số từ embedding (an toàn, không chứa input người dùng).
- Header `X-User-*` chỉ do gateway gắn sau khi xác thực; client gửi lên sẽ bị xoá.
- Gọi nội bộ giữa service ngoài luồng đặt vé: Gateway → Identity (trạng thái tài khoản), Catalog → Order (kiểm tra đã mua trước khi đánh giá), AI → Catalog (nội dung công bố).
- Trên API cần đăng nhập, tài khoản bị khoá nhận 401; Identity không trả lời được thì nhận 503.
- Gateway lấy vai trò hiện tại từ Identity ở mỗi request: duyệt nhà tổ chức, đổi vai trò, khoá tài khoản có hiệu lực ngay. Bảng phân quyền: `docs/12` mục 1.0.
- Chat AI cần đăng nhập; mỗi hội thoại thuộc một tài khoản, rate limit theo tài khoản.
- `.env` chứa Gemini key và không được commit; chỉ commit `.env.example`.

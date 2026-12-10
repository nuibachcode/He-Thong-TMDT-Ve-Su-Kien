# 10 — Quy ước code và phối hợp

## 1. Cấu trúc monorepo

```
frontend/                # React + Vite + TypeScript
services/gateway/        # API Gateway (Spring Cloud Gateway)
services/identity/       # Tài khoản và JWT
services/catalog/        # Danh mục và duyệt nội dung
services/inventory/      # Tồn kho, giữ chỗ, vé QR
services/order/          # Đơn hàng và voucher
services/payment/        # Giao dịch thanh toán mô phỏng
services/ai/             # AI/RAG + recommendation
infra/postgres/init.sql  # tạo database + extension pgvector
docker-compose.yml       # chạy toàn hệ thống
docs/                    # thiết kế DDD, UML và kịch bản demo
```

Mỗi service là một Maven project độc lập, có `pom.xml`, `Dockerfile`, `src/main/java`.
Package gốc: `vn.edu.tmdt.<service>`.

## 2. Hexagonal / DDD (áp dụng cho service mới)

```
vn.edu.tmdt.ai
├── domain/          # record/entity, value object, không phụ thuộc framework
├── repository/      # port ra database (R2DBC, Mongo)
├── provider/        # adapter ra ngoài (Gemini, lexical)
├── ingest/          # use case ingest
├── rag/             # use case hỏi đáp
├── recommendation/  # use case gợi ý
├── cache/           # Redis adapter
├── web/             # controller, DTO
├── config/          # cấu hình Spring
└── mq/              # RabbitMQ adapter
```

Quy tắc:
- Domain không import `org.springframework.*` nếu có thể.
- Controller không gọi thẳng repository; đi qua use case/service.
- Mỗi bounded context sở hữu dữ liệu của mình; không join/xoá dữ liệu service khác.
- Giao tiếp qua ID và sự kiện, không dùng khoá ngoại liên service.

## 3. API và lỗi

- Response thành công: `{ "success": true, "message": "OK", "data": ... }`.
- Response lỗi: `{ "success": false, "code": "...", "message": "...", "status": 4xx, "path": "...", "timestamp": "..." }`.
- Mã lỗi dùng thống nhất: `UNAUTHORIZED`, `FORBIDDEN`, `NOT_FOUND`, `BAD_REQUEST`,
  `CONFLICT`, `RATE_LIMITED`, `INTERNAL_ERROR`.
- Thời gian ISO-8601; tiền VND dạng số thập phân.
- API công khai: `/api/public/**`, `/api/auth/login`, `/api/auth/register`,
  `/api/ai/chat`, `/api/ai/recommendations`.

## 4. JWT

- HS256, secret >= 32 ký tự, đặt trong `JWT_SECRET`.
- Claims: `sub` (email), `uid` (user id), `role` (`CUSTOMER`/`ORGANIZER`/`ADMIN`).
- Gateway xác thực và gắn `X-User-Id`, `X-User-Email`, `X-User-Role` cho service sau.
- Không tin header `X-User-*` do client gửi; gateway luôn xoá trước khi gắn lại.
- Gateway hỏi identity (`GET /internal/users/{id}/active`) với mỗi request có token. Trên API cần đăng nhập: tài khoản bị khoá hoặc không tồn tại trả 401, không xác minh được trả 503. Trên API công khai thì coi là khách vãng lai.
- Guest chat dùng `X-Guest-Key` (UUID sinh ở frontend) để giữ phiên. Đọc hoặc chat tiếp trong phiên của khách bắt buộc gửi đúng `X-Guest-Key`, thiếu hoặc sai trả 403. Phiên của người đã đăng nhập chỉ chủ phiên truy cập được.

## 5. Database

- PostgreSQL lưu tài khoản, tồn/giữ chỗ, đơn, thanh toán và dữ liệu AI trong các database riêng.
- MongoDB lưu danh mục sản phẩm trong `catalog` và dữ liệu gợi ý trong `ai`.
- Redis: cache embedding, cache câu trả lời, rate limit.
- RabbitMQ: exchange `ticketgo.events`, routing key `catalog.*`, queue `ai.catalog.changed`.
- Không hard-code mật khẩu; dùng biến môi trường trong `.env`.

## 6. Git

- Nhánh: `main` (ổn định), `develop`, `feature/<service>-<việc>`.
- Commit Conventional Commits: `feat(ai): ...`, `fix(gateway): ...`, `docs: ...`, `chore: ...`.
- PR ≤ 400 dòng, mô tả rõ API/thay đổi schema, ít nhất 1 người review.
- Trước khi merge: `mvn test`, `npm run build`, `docker compose config`.

## 7. Biến môi trường

Mọi biến nằm trong `.env.example`, không commit `.env`.
Các biến bắt buộc khi chạy Docker: `JWT_SECRET`, `POSTGRES_PASSWORD`.
Tùy chọn: `AI_PROVIDER=mock|gemini`, `GEMINI_API_KEY`, `CORS_ORIGINS`.

## 8. Kiểm thử tối thiểu

- Gateway: 401 khi thiếu token, 403 khi sai role, route đúng service.
- AI: chat có citation, từ chối câu ngoài phạm vi, recommendation theo sở thích,
  rate limit 429, reindex không làm mất dữ liệu.
- Luồng vé dùng `scripts/smoke-booking.ps1` trên dữ liệu demo riêng để kiểm tra đặt vé, thanh toán, QR, hủy và tranh vé cuối.
- Frontend: build TypeScript, lint, luồng chat và gợi ý.

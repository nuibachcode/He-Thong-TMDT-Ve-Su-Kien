# TicketGo: chức năng hiện có và hướng dẫn chạy

Tổng hợp từ mã nguồn ngày 10/12/2026. Backend đã được kiểm thử tự động và qua gateway ở chế độ mock; thao tác trên trình duyệt, Gemini và cổng thanh toán thật chưa được thử.

## Phần 1. Chức năng

### 1.1 Khách vãng lai (chưa đăng nhập)

| Chức năng | Trang | API |
| --- | --- | --- |
| Đăng ký (mật khẩu 8–72 ký tự), đăng nhập | `/register`, `/login` | `POST /api/auth/register`, `/login` |
| Danh sách sự kiện, tìm theo tên, lọc danh mục | `/events` | `GET /api/public/events` |
| Chi tiết sự kiện: hạng vé, giá, số vé còn | `/events/:slug` | `GET /api/public/events/{slug}` |
| Danh sách tour, tìm theo tên hoặc điểm đến | `/tours` | `GET /api/public/tours` |
| Chi tiết tour: lịch khởi hành, số chỗ còn, bao gồm/không bao gồm | `/tours/:slug` | `GET /api/public/tours/{slug}` |
| Xem đánh giá sự kiện/tour | trang chi tiết | `GET /api/public/reviews` |
| Gợi ý theo sở thích hoặc độ phổ biến | `/` | `GET /api/ai/recommendations` |
| Chat với trợ lý AI, xem lại hội thoại, chấm 👍/👎 | `/chat` | `/api/ai/chat`, `/api/ai/feedback` |

### 1.2 Khách hàng

| Chức năng | Chi tiết |
| --- | --- |
| Đặt vé sự kiện | Chọn nhiều hạng vé, giới hạn số lượng mỗi đơn, nhập voucher. Không đặt được sự kiện đã bắt đầu |
| Đặt tour | Chọn một lịch khởi hành và số khách (tối đa 10). Lịch đóng từ ngày khởi hành |
| Giữ chỗ | 10 phút. Quá hạn thì đơn chuyển `EXPIRED` và trả chỗ |
| Thanh toán (`/pay/:code`) | Ví nội bộ (MOCK) hoặc VNPay Sandbox, cả hai đều là mô phỏng |
| Vé của tôi (`/tickets`) | Danh sách đơn, xem vé QR kèm ticket ID và trạng thái soát, huỷ đơn |
| Điều kiện huỷ | Đơn `PENDING` huỷ được. Đơn `CONFIRMED` không huỷ được khi đã diễn ra (trừ khi sự kiện/tour đã `CANCELLED`) hoặc có vé đã soát. Không hoàn tiền thật |
| Đánh giá | Chỉ người có đơn `CONFIRMED` của sự kiện/tour đó. Chấm 1–5 sao và bình luận, gửi lại thì ghi đè |
| Hồ sơ (`/profile`) | Sửa họ tên và số điện thoại, đổi mật khẩu |
| Trở thành nhà tổ chức | Tự kích hoạt, không cần duyệt |
| Lưu sở thích | Chọn ở trang chủ, dùng cho gợi ý |

Sau khi thanh toán, thông báo xác nhận chỉ được **ghi ra log** của service `order`, không gửi email thật.

### 1.3 Nhà tổ chức (`/organizer`)

- Thống kê doanh thu, số đơn xác nhận, số vé đã bán, tỷ lệ lấp đầy.
- Tạo sự kiện (một hạng vé trên giao diện, API nhận nhiều hạng) và tour. Nội dung mới ở trạng thái `PENDING`.
- Đổi tên sự kiện/tour trên giao diện. API cho sửa nhiều trường hơn.
- Sửa trường quan trọng của nội dung đang công bố thì quay về `PENDING` chờ duyệt lại: tên, mô tả, thời gian, địa điểm, hạng vé (sự kiện); tên, mô tả, điểm đến, nơi khởi hành, thời lượng, giá, bao gồm/không bao gồm, lịch khởi hành (tour). Danh mục, ảnh bìa và điểm nhấn không tính.
- Dữ liệu nhập được kiểm tra: tiêu đề 1–200 ký tự; giá từ 0 đến 9.999.999.999; số vé, số chỗ, số vé tối đa mỗi đơn từ 1; thời gian mới phải ở tương lai và kết thúc sau bắt đầu; không giảm số lượng xuống dưới số đã bán.
- Nút **AI viết mô tả** cho tour: dùng Gemini nếu đã cấu hình, nếu không thì dùng mẫu có sẵn. Chung giới hạn 20 lượt/phút với chat.
- Xoá sự kiện/tour. Nếu đã bán vé thì chuyển `CANCELLED` thay vì xoá.
- Xem đơn hàng có vé thuộc mình.
- Soát vé bằng mã đơn và ticket ID, hoặc quét ảnh QR (API nhận `qrPayload`; cần trình duyệt hỗ trợ `BarcodeDetector`). Mỗi vé chỉ soát một lần, chỉ soát được vé của mình.

### 1.4 Quản trị viên (`/admin`)

- Thống kê người dùng, sự kiện, tour, đơn hàng, doanh thu.
- Duyệt hoặc từ chối nội dung chờ.
- Khoá và mở khoá tài khoản. Tài khoản bị khoá mất quyền ngay ở request kế tiếp; giao diện tự đăng xuất khi `GET /api/auth/me` trả 401. Giao diện gọi API này khi tải trang, khi chuyển trang và sau khi một API cần đăng nhập trả 401. API công khai coi tài khoản bị khoá là khách.
- Voucher: tạo (phần trăm hoặc số tiền cố định), bật/tắt, xoá.
- Địa điểm: thêm, xoá.
- Chỉ số AI (số câu hỏi, thời gian phản hồi, tỷ lệ dự phòng, điểm đánh giá) và nút reindex.
- Kiến thức chatbot: thêm, sửa, xoá tài liệu chính sách/FAQ (`/api/ai/documents`, chỉ ADMIN). Mỗi thay đổi tự động lập lại chỉ mục ở nền.

### 1.5 AI / RAG

- Trả lời kèm trích nguồn, từ chối câu ngoài phạm vi, giới hạn 20 câu/phút, cache bằng Redis.
- Chỉ mục gồm sự kiện/tour đang công bố (lấy từ catalog qua `GET /internal/content/published`) và tài liệu chính sách/FAQ lưu trong bảng `knowledge_documents` của `ai_db`. Khi bảng còn rỗng, AI nạp một lần 4 chính sách mẫu từ `policies.json`; sau đó DB là nguồn duy nhất và admin quản lý qua trang Admin. Nếu xoá hết tài liệu, lần khởi động sau sẽ nạp lại bộ mẫu, nên hãy tắt (`active = false`) thay vì xoá hết. Lập lại khi AI khởi động, khi catalog báo thay đổi hoặc khi admin bấm reindex.
- Gợi ý bỏ qua sự kiện đã bắt đầu và tour có mọi lịch khởi hành đã đến ngày.
- Xem lại hội thoại của khách vãng lai cần đúng `X-Guest-Key` của phiên đó.
- `AI_PROVIDER=mock` (mặc định): trả lời trích xuất, không cần Internet hay API key.
- `AI_PROVIDER=gemini`: cần `GEMINI_API_KEY`. Lỗi hoặc số liệu không khớp nguồn thì quay về trích xuất.

### 1.6 Kiến trúc

| Service | Cổng | Lưu trữ | Nhiệm vụ |
| --- | --- | --- | --- |
| frontend | 5173 | | React 19, Vite, Tailwind |
| gateway | 8080 | | Định tuyến, JWT, phân quyền, CORS |
| identity | 8081 | PostgreSQL | Tài khoản, JWT |
| ai-service | 8082 | pgvector, MongoDB, Redis | Chat, gợi ý |
| catalog | 8083 | MongoDB | Sự kiện, tour, địa điểm, đánh giá |
| inventory | 8084 | PostgreSQL, Redis | Tồn kho, giữ chỗ, vé QR, soát vé |
| order | 8085 | PostgreSQL | Đơn hàng, voucher |
| payment | 8086 | PostgreSQL | Thanh toán mô phỏng |

RabbitMQ chuyển sự kiện thay đổi danh mục sang AI. Cổng 8081–8086 chỉ mở trong mạng Docker.

Lời gọi nội bộ cần lưu ý:

| Từ → đến | Mục đích | Khi service đích không trả lời |
| --- | --- | --- |
| gateway → identity | Kiểm tra tài khoản còn hoạt động ở mỗi request có token | API cần đăng nhập trả 503, API công khai coi là khách |
| catalog → order | Kiểm tra đã mua trước khi nhận đánh giá | Đánh giá bị từ chối (409) |
| ai-service → catalog | Lấy nội dung công bố để lập chỉ mục | Giữ chỉ mục cũ |

### 1.7 Hạn chế đã biết

| # | Vấn đề | Ảnh hưởng |
| --- | --- | --- |
| 1 | Reindex AI xoá chỉ mục rồi chèn lại từng đoạn, không nằm trong một transaction. Reindex do catalog báo thay đổi chỉ thử lại 3 lần | Trong lúc lập chỉ mục hoặc khi lỗi giữa chừng, chat có thể thiếu dữ liệu. Hết lượt thử thì phải chờ thay đổi tiếp theo, khởi động lại AI hoặc admin bấm reindex |
| 2 | Bộ chính sách mẫu (`policies.json`, dùng để nạp lần đầu vào DB) đã lỗi thời: nhắc MoMo và quy trình hoàn tiền, trong khi hệ thống chỉ có MOCK, VNPay Sandbox và không hoàn tiền | Chat có thể trả lời sai về thanh toán, hoàn tiền cho đến khi admin sửa tài liệu trong mục Kiến thức chatbot. Huỷ đơn không trả lại tiền |
| 3 | Bị đăng xuất cưỡng bức khi đang chat thì trang chat vẫn giữ phiên chat cũ | Câu hỏi tiếp theo bị từ chối cho đến khi bấm **+ Hội thoại mới** hoặc rời trang chat |
| 4 | Giảm số vé/số chỗ đúng lúc đang có người đặt: kiểm tra số đã bán và lưu số mới không cùng một bước | Số lượng hiển thị ở catalog có thể thấp hơn số đã bán. Không bán quá số vé |
| 5 | Tải lại trang khi identity không hoạt động thì giao diện giữ token nhưng chưa có thông tin người dùng | Tạm hiển thị như chưa đăng nhập, tự thử lại mỗi 5 giây và khôi phục phiên khi identity hoạt động lại |
| 6 | Ngày mẫu chỉ tính tương đối khi seed vào database trống. Volume cũ vẫn giữ ngày cố định cũ | Sự kiện/lịch mẫu đã qua ngày không đặt được. `docker compose down -v` tạo lại dữ liệu mẫu nhưng **xoá toàn bộ dữ liệu** |
| 7 | Trường quá dài (ví dụ họ tên, số điện thoại, tên hạng vé), sai `Content-Type` hoặc sai phương thức chưa được kiểm tra | API trả lỗi 500. Tên sự kiện và tên hạng vé quá dài (tổng trên 300 ký tự) làm tồn kho không đồng bộ: không bán và không xoá được |
| 8 | Lời gọi giữa các service chưa đặt thời gian chờ | Khi một service ngừng, yêu cầu có thể treo từ vài chục giây đến hơn 2 phút |
| 9 | Gateway chưa chuyển lỗi khi service phía sau ngừng | Trả lỗi 500 mặc định, không có thông báo tiếng Việt |

## Phần 2. Hướng dẫn chạy (macOS)

### 2.1 Chạy bằng Docker (khuyên dùng)

Chỉ cần Docker Desktop. Không cần cài Java hay Maven.

```bash
# 1. Mở Docker Desktop, chờ đến khi báo đang chạy
open -a Docker
docker info

# 2. Vào thư mục dự án
cd <thư-mục-dự-án>

# 3. Build và chạy (lần đầu lâu vì phải tải image và thư viện)
docker compose up -d --build

# 4. Kiểm tra: đủ 12 container
docker compose ps
curl http://localhost:8080/api/health
curl http://localhost:8080/api/ai/health
```

Mở http://localhost:5173. Các service Java có thể cần thêm một lúc sau khi container khởi động.

`docker-compose.yml` có sẵn giá trị mặc định nên không bắt buộc tạo `.env`. Muốn đổi cấu hình thì tạo `.env` từ `.env.example`.

| Tài khoản | Mật khẩu | Vai trò |
| --- | --- | --- |
| `customer@demo.vn` | `User@12345` | Khách hàng |
| `organizer@demo.vn` | `Org@12345` | Nhà tổ chức |
| `admin@demo.vn` | `Admin@123` | Quản trị |

Voucher mẫu: `WELCOME10` (10%, đơn từ 500.000đ, giảm tối đa 300.000đ), `TOUR500` (giảm 500.000đ, đơn từ 3.000.000đ), `HETHONG` (đã hết hạn).

RabbitMQ Management: http://localhost:15672 (`tmdt` / `tmdt123`).

### 2.2 Thử nhanh

1. Đăng nhập khách hàng, đặt vé "Đêm nhạc Trịnh Công Sơn", nhập `WELCOME10`.
2. Thanh toán, vào **Vé của tôi**, mở QR.
3. Vào **Trợ lý AI**, hỏi "Huỷ tour trước 5 ngày có được hoàn tiền không?".
4. Đăng nhập nhà tổ chức, tạo sự kiện. Đăng nhập admin, duyệt sự kiện đó.

### 2.3 Lệnh thường dùng

```bash
docker compose logs -f                    # log toàn bộ
docker compose logs -f order              # log một service
docker compose up -d --build catalog      # build lại một service
docker compose down                       # dừng, giữ dữ liệu
docker compose down -v                    # dừng và XOÁ toàn bộ dữ liệu
```

Các script trong `scripts/` là PowerShell, trên macOS cần cài `pwsh` mới chạy được.

### 2.4 Chạy dev ngoài Docker (khi cần sửa code)

Cần **JDK 21** và **Maven**. Cần Node.js cho frontend.

```bash
docker compose up -d postgres mongo redis rabbitmq
```

Mỗi service chạy trong một terminal riêng, từ thư mục gốc, theo thứ tự:

```bash
mvn -f services/identity/pom.xml spring-boot:run
mvn -f services/inventory/pom.xml spring-boot:run
mvn -f services/catalog/pom.xml spring-boot:run
mvn -f services/order/pom.xml spring-boot:run
mvn -f services/payment/pom.xml spring-boot:run
RABBITMQ_USER=tmdt RABBITMQ_PASSWORD=tmdt123 mvn -f services/ai/pom.xml spring-boot:run
mvn -f services/gateway/pom.xml spring-boot:run
cd frontend && npm install && npm run dev
```

Giá trị mặc định đã trỏ về `localhost`. Riêng AI service mặc định tài khoản RabbitMQ `guest` nên phải truyền biến như trên.

Nếu chỉ sửa giao diện: chạy toàn bộ bằng Docker, sau đó `docker compose stop frontend` và `cd frontend && npm install && npm run dev`.

### 2.5 Lỗi thường gặp

| Hiện tượng | Cách xử lý |
| --- | --- |
| `failed to connect to the docker API` | Docker Desktop chưa chạy |
| `port is already allocated` | Đổi `FRONTEND_PORT`, `GATEWAY_PORT`, `POSTGRES_PORT`… trong `.env` |
| API trả 502/500 ngay sau khi khởi động | Chờ service Java lên, xem `docker compose logs -f <service>` |
| Thiếu database sau khi đổi `init.sql` | Script chỉ chạy lần đầu, cần `docker compose down -v` (mất dữ liệu) |

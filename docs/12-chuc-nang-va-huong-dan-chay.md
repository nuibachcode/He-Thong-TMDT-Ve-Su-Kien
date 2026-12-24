# TicketGo: chức năng hiện có và hướng dẫn chạy

Tổng hợp từ mã nguồn ngày 10/12/2026. Backend đã được kiểm thử tự động và qua gateway ở chế độ mock; thao tác trên trình duyệt, Gemini và cổng thanh toán thật chưa được thử.

## Phần 1. Chức năng

### 1.0 Phân quyền theo vai trò

Gateway kiểm tra quyền ở mỗi request và hỏi identity vai trò **hiện tại** của tài khoản (không tin vai trò ghi trong token), nên admin duyệt nhà tổ chức, đổi vai trò hay khoá tài khoản thì có hiệu lực ngay ở request kế tiếp, không cần đăng nhập lại. Mỗi service vẫn tự kiểm tra quyền sở hữu (đơn của ai, nội dung của ai).

| Chức năng | Khách vãng lai | Khách hàng | Nhà tổ chức | Quản trị |
| --- | --- | --- | --- | --- |
| Xem, tìm sự kiện/tour, đánh giá, gợi ý | ✓ | ✓ | ✓ | ✓ |
| Chat với trợ lý AI, lịch sử theo tài khoản | ✗ (mời đăng nhập) | ✓ | ✓ | ✓ |
| Đặt vé, thanh toán, huỷ đơn, xem vé QR | ✗ | ✓ | ✗ | ✗ |
| Đánh giá sau khi mua **và** đã tham gia (sự kiện đã diễn ra / tour đã khởi hành) | ✗ | ✓ | ✗ | ✗ |
| Gửi yêu cầu trở thành nhà tổ chức | ✗ | ✓ | – | – |
| Tạo, sửa, huỷ sự kiện/tour của mình | ✗ | ✗ | ✓ | ✗ |
| Xem đơn đặt nội dung của mình (tên, SĐT, email người đặt, vé, trạng thái soát) | ✗ | ✗ | ✓ | ✗ |
| Soát vé (chỉ vé nội dung của mình) | ✗ | ✗ | ✓ | ✗ |
| Duyệt yêu cầu nhà tổ chức, khoá/mở, đổi vai trò người dùng | ✗ | ✗ | ✗ | ✓ |
| Duyệt, từ chối (kèm lý do), gỡ nội dung | ✗ | ✗ | ✗ | ✓ |
| Xem mọi đơn hàng, voucher, địa điểm, thống kê, chất lượng AI | ✗ | ✗ | ✗ | ✓ |

Đánh giá chỉ nhận từ khách có đơn **đã thanh toán** cho sự kiện **đã bắt đầu** hoặc lịch tour **đã đến ngày khởi hành**. Người có vé cho buổi sắp tới được báo "đánh giá sau ngày ...", người chưa mua được báo cần mua và tham gia. Trang chi tiết gọi `GET /api/reviews/eligibility` để biết nên hiện form hay lý do; "Vé của tôi" hiện nút **Viết đánh giá** cho đơn đã trải nghiệm.

Mọi thao tác không hoàn tác được (đăng xuất, xoá, huỷ đơn, khoá tài khoản, từ chối/gỡ nội dung) đều hỏi xác nhận bằng hộp thoại trong trang. Chuyển sang menu khác luôn mở trang mới từ đầu trang.

Nhà tổ chức và quản trị viên không mua vé: muốn mua thì dùng một tài khoản khách hàng. Quản trị viên không đọc được hội thoại của người dùng, chỉ xem số liệu tổng và các câu trả lời bị chấm 👎 (không kèm người hỏi).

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
| Trang trợ lý AI hiển thị lời mời đăng nhập | `/chat` | (API chat trả 401 khi chưa đăng nhập) |

### 1.2 Khách hàng

| Chức năng | Chi tiết |
| --- | --- |
| Đặt vé sự kiện | Chọn nhiều hạng vé, giới hạn số lượng mỗi đơn, nhập voucher. Không đặt được sự kiện đã bắt đầu |
| Đặt tour | Chọn một lịch khởi hành và số khách (tối đa 10). Lịch đóng từ ngày khởi hành |
| Giữ chỗ | 10 phút. Quá hạn thì đơn chuyển `EXPIRED` và trả chỗ |
| Thanh toán (`/pay/:code`) | Ví TicketGo (`MOCK`, mô phỏng, xác nhận ngay) hoặc VNPay (`VNPAY`, cổng sandbox thật, chuyển sang trang VNPay rồi quay về `/pay/vnpay-return`). Tuỳ chọn VNPay chỉ hiện khi đã cấu hình `VNPAY_TMN_CODE` và `VNPAY_HASH_SECRET` (xem mục 1.8). Sandbox không trừ tiền thật |
| Vé của tôi (`/tickets`) | Danh sách đơn, xem vé QR kèm ticket ID và trạng thái soát, huỷ đơn |
| Điều kiện huỷ | Đơn `PENDING` huỷ được. Đơn `CONFIRMED` không huỷ được khi đã diễn ra (trừ khi sự kiện/tour đã `CANCELLED`) hoặc có vé đã soát. Không hoàn tiền thật |
| Đánh giá | Chỉ người có đơn `CONFIRMED` của sự kiện/tour đó. Chấm 1–5 sao và bình luận, gửi lại thì ghi đè |
| Trợ lý AI (`/chat`) | Hỏi đáp có trích nguồn; mỗi cuộc trò chuyện được lưu theo tài khoản, đặt tiêu đề theo câu hỏi đầu, mở lại hoặc xoá được; chấm 👍/👎 kèm góp ý (`/api/ai/chat`, `/api/ai/chat/sessions`, `DELETE /api/ai/chat/{id}`, `/api/ai/feedback`) |
| Hồ sơ (`/profile`) | Sửa họ tên và số điện thoại, đổi mật khẩu |
| Đăng bán cùng TicketGo | Gửi yêu cầu (tên đơn vị, SĐT, giới thiệu) ở trang hồ sơ, theo dõi trạng thái; bị từ chối thì thấy lý do và gửi lại. Admin duyệt xong thì menu "Kênh nhà tổ chức" hiện ra ngay (`/api/auth/organizer-request`) |
| Lưu sở thích | Chọn ở trang chủ, dùng cho gợi ý |

Sau khi thanh toán, thông báo xác nhận chỉ được **ghi ra log** của service `order`, không gửi email thật.

### 1.3 Nhà tổ chức (`/organizer`)

Trang chia tab: Tổng quan, Đơn đặt vé, Sự kiện, Tour, Soát vé QR.

- Tổng quan: doanh thu (phần của mình sau giảm giá), số đơn đã thanh toán, số vé đã bán, tỷ lệ lấp đầy; mục "Cần bạn xử lý" liệt kê nội dung bị từ chối/gỡ kèm lý do; đơn mới nhất.
- Đơn đặt vé: lọc theo trạng thái, tìm theo mã đơn, tên, SĐT, email. Mở một đơn để xem liên hệ người đặt (bấm gọi/gửi mail), ghi chú, các vé thuộc mình và trạng thái vào cổng; xác nhận vào cổng ngay trong đơn (`GET /api/organizer/bookings`, `/api/organizer/bookings/{code}`). Chỉ thấy dòng vé của mình, không thấy mã QR và tài khoản của khách.
- Tạo sự kiện với nhiều hạng vé, chọn nhanh địa điểm có sẵn; tạo tour với nhiều lịch khởi hành. Nội dung mới ở trạng thái `PENDING`.
- Sửa đầy đủ mọi trường trong một form (tải từ `GET /api/organizer/events/{id}`, `/tours/{id}`); thêm hạng vé/lịch mới, không giảm số lượng dưới số đã bán. Nội dung bị từ chối hoặc bị gỡ: sửa và lưu là gửi duyệt lại, lý do cũ được xoá.
- Sửa trường quan trọng của nội dung đang công bố thì quay về `PENDING` chờ duyệt lại: tên, mô tả, thời gian, địa điểm, hạng vé (sự kiện); tên, mô tả, điểm đến, nơi khởi hành, thời lượng, giá, bao gồm/không bao gồm, lịch khởi hành (tour). Danh mục, ảnh bìa và điểm nhấn không tính.
- Dữ liệu nhập được kiểm tra: tiêu đề 1–200 ký tự; giá từ 0 đến 9.999.999.999; số vé, số chỗ, số vé tối đa mỗi đơn từ 1; thời gian mới phải ở tương lai và kết thúc sau bắt đầu; không giảm số lượng xuống dưới số đã bán.
- Nút **AI viết mô tả** cho tour: dùng Gemini nếu đã cấu hình, nếu không thì dùng mẫu có sẵn. Chung giới hạn 20 lượt/phút với chat.
- Xoá sự kiện/tour. Nếu đã bán vé thì chuyển `CANCELLED` thay vì xoá.
- Xem đơn hàng có vé thuộc mình.
- Soát vé bằng mã đơn và ticket ID, hoặc quét ảnh QR (API nhận `qrPayload`; cần trình duyệt hỗ trợ `BarcodeDetector`). Mỗi vé chỉ soát một lần, chỉ soát được vé của mình.

### 1.4 Quản trị viên (`/admin`)

Trang chia tab: Tổng quan, Duyệt nhà tổ chức, Kiểm duyệt nội dung, Người dùng, Đơn hàng, Voucher & địa điểm, Trợ lý AI.

- Thống kê người dùng, sự kiện, tour, đơn hàng, doanh thu; số yêu cầu và nội dung đang chờ.
- Duyệt nhà tổ chức: xem yêu cầu (đơn vị, người gửi, SĐT, giới thiệu), duyệt hoặc từ chối kèm lý do (`/api/admin/organizer-requests`).
- Kiểm duyệt nội dung: xem mọi sự kiện/tour theo trạng thái và loại, duyệt, từ chối (bắt buộc lý do), gỡ nội dung đang bán (trạng thái `HIDDEN`, bắt buộc lý do), mở bán lại (`GET /api/admin/content`, `PATCH /api/admin/content/{type}/{id}/status`).
- Người dùng: tìm, lọc theo vai trò, cấp hoặc thu quyền nhà tổ chức (`PATCH /api/admin/users/{id}/role`), khoá và mở khoá. Không khoá hay đổi vai trò được tài khoản quản trị, không cấp quyền quản trị qua API.
- Đơn hàng: mọi đơn trên hệ thống, lọc, tìm, xem chi tiết và vé đã phát hành (`/api/admin/bookings`).
- Khoá và mở khoá tài khoản. Tài khoản bị khoá mất quyền ngay ở request kế tiếp; giao diện tự đăng xuất khi `GET /api/auth/me` trả 401. Giao diện gọi API này khi tải trang, khi chuyển trang và sau khi một API cần đăng nhập trả 401. API công khai coi tài khoản bị khoá là khách.
- Voucher: tạo (phần trăm hoặc số tiền cố định), bật/tắt, xoá.
- Địa điểm: thêm, xoá.
- Trợ lý AI: số câu hỏi, thời gian phản hồi, tỷ lệ dự phòng, số 👍/👎, danh sách câu trả lời bị 👎 kèm góp ý nhưng ẩn người hỏi (`GET /api/ai/metrics/disliked`), nút cập nhật lại dữ liệu.

### 1.5 AI / RAG

- Trả lời kèm trích nguồn, từ chối câu ngoài phạm vi, giới hạn 20 câu/phút, cache bằng Redis.
- Chỉ mục gồm sự kiện/tour đang công bố (lấy từ catalog qua `GET /internal/content/published`) và chính sách trong file seed. Lập lại khi AI khởi động, khi catalog báo thay đổi hoặc khi admin bấm reindex.
- Gợi ý bỏ qua sự kiện đã bắt đầu và tour có mọi lịch khởi hành đã đến ngày.
- Chat bắt buộc đăng nhập; mỗi hội thoại thuộc một tài khoản, chỉ chủ hội thoại đọc, chấm điểm hoặc xoá được.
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
| 2 | Bị đăng xuất cưỡng bức khi đang chat thì trang chat vẫn giữ phiên chat cũ | Câu hỏi tiếp theo bị từ chối cho đến khi bấm **+ Hội thoại mới** hoặc rời trang chat |
| 3 | Giảm số vé/số chỗ đúng lúc đang có người đặt: kiểm tra số đã bán và lưu số mới không cùng một bước | Số lượng hiển thị ở catalog có thể thấp hơn số đã bán. Không bán quá số vé |
| 4 | Tải lại trang khi identity không hoạt động thì giao diện giữ token nhưng chưa có thông tin người dùng | Tạm hiển thị như chưa đăng nhập, tự thử lại mỗi 5 giây và khôi phục phiên khi identity hoạt động lại |
| 5 | Ngày mẫu chỉ tính tương đối khi seed vào database trống. Volume cũ vẫn giữ ngày cố định cũ | Sự kiện/lịch mẫu đã qua ngày không đặt được. `docker compose down -v` tạo lại dữ liệu mẫu nhưng **xoá toàn bộ dữ liệu** |

### 1.8 Thanh toán VNPay (sandbox)

Luồng: `POST /api/payments/{code}/pay?method=VNPAY` trả `redirectUrl` (đã ký HMAC-SHA512) → trình duyệt sang trang VNPay → VNPay đưa người dùng về `VNPAY_RETURN_URL` (`/pay/vnpay-return`) và gọi IPN (`GET /api/payments/vnpay/ipn`). Cả hai đường đều kiểm chữ ký, mã merchant và số tiền, và chỉ xác nhận đơn một lần.

Cấu hình (biến môi trường của service `payment`, đặt trong `.env`, không commit):

| Biến | Ý nghĩa |
| --- | --- |
| `VNPAY_TMN_CODE` | Mã website do VNPay cấp (đăng ký sandbox tại sandbox.vnpayment.vn) |
| `VNPAY_HASH_SECRET` | Chuỗi bí mật tạo chữ ký, không chia sẻ, không đưa vào git |
| `VNPAY_PAY_URL` | Mặc định `https://sandbox.vnpayment.vn/paymentv2/vpcpay.html` |
| `VNPAY_RETURN_URL` | Mặc định `http://localhost:5173/pay/vnpay-return`; đổi khi triển khai |

Chạy thử: điền hai biến đầu rồi `docker compose up -d --build payment gateway frontend`. Trên trang VNPay dùng thẻ test của sandbox (ngân hàng NCB, số thẻ `9704198526191432198`, tên `NGUYEN VAN A`, ngày phát hành `07/15`, OTP `123456`).

Tắt thanh toán thử nghiệm: đặt `PAYMENT_MOCK_ENABLED=false` (mặc định `true`) ở nơi chỉ cho phép thanh toán qua VNPay. Khi tắt, `GET /api/payments/methods` không liệt kê `MOCK` và thanh toán với `MOCK` (hoặc không chỉ định phương thức) bị từ chối với HTTP 400.

IPN: VNPay chỉ gọi được địa chỉ công khai, nên trên máy cá nhân hãy mở tunnel (ngrok, cloudflared) tới gateway và khai báo `https://<tunnel>/api/payments/vnpay/ipn` trong trang quản trị merchant của VNPay. Không có IPN thì đơn vẫn được xác nhận khi người dùng quay về trang kết quả.

Lưu ý: khách đã trả tiền nhưng đơn đã quá hạn giữ chỗ thì giao dịch ở trạng thái `PAID_UNCONFIRMED` (log mức ERROR kèm mã đơn); hệ thống chưa tự hoàn tiền. Tra cứu và hoàn tiền qua API VNPay chưa làm.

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

# 4. Kiểm tra: đủ 14 container (12 của hệ thống + Prometheus, Grafana)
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
| `doitac@demo.vn` | `Partner@123` | Khách hàng có yêu cầu làm nhà tổ chức đang chờ admin duyệt |
| `saigonlive@demo.vn`, `vietxanh@demo.vn` | `Org@12345` | Hai nhà tổ chức khác (liveshow, giải chạy; công ty lữ hành) |
| `minhanh.nguyen@demo.vn` … `phuongthao.ly@demo.vn` (11 tài khoản) | `User@12345` | Khách hàng đã có lịch sử mua và đánh giá |
| `spam.account@demo.vn` | `User@12345` | Tài khoản đã bị khoá (đăng nhập bị từ chối) |

**Dữ liệu mẫu** (file `services/catalog/src/main/resources/demo/catalog.json`, ngày tính tương đối từ lúc seed): 3 nhà tổ chức, 13 khách hàng, 22 sự kiện (14 đang bán, 5 đã diễn ra, 2 chờ duyệt, 1 bị từ chối), 14 tour (1 chờ duyệt) có cả lịch đã khởi hành, 130 đơn lịch sử và 48 đánh giá. Đơn lịch sử đi qua đúng luồng thật (giữ chỗ ở inventory → xác nhận → phát hành vé QR → đánh dấu đã soát), nên số vé đã bán, doanh thu và thống kê AI khớp nhau. Mọi người viết đánh giá đều có đơn hợp lệ cho thứ đã diễn ra (có test `DemoDataTest` kiểm tra).

Với `customer@demo.vn`: workshop màu nước và tour Đà Lạt đã đi nhưng **chưa đánh giá** (để demo viết đánh giá), đêm nhạc acoustic đã đánh giá (demo sửa), đêm nhạc Trịnh Công Sơn chưa diễn ra (demo bị chặn kèm ngày).

Voucher mẫu: `WELCOME10` (10%, đơn từ 500.000đ, giảm tối đa 300.000đ), `TOUR500` (giảm 500.000đ, đơn từ 3.000.000đ), `HETHONG` (đã hết hạn).

RabbitMQ Management: http://localhost:15672 (`tmdt` / `tmdt123`).

**Giám sát:** Grafana http://localhost:3000 mở thẳng dashboard "TicketGo - Giám sát hệ thống" (xem không cần đăng nhập; sửa: `admin` / `admin123`). Prometheus http://localhost:9090/targets phải thấy 7 service UP. Cập nhật tự động và kịch bản thi: [docs/16](16-kich-ban-cap-nhat.md).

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
powershell -ExecutionPolicy Bypass -File scripts/deploy.ps1 -NoPull -Services catalog   # như trên, gắn phiên bản + chờ healthy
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

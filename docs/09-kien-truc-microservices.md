# Phân tích và thiết kế TicketGo theo DDD và UML

TicketGo bán vé sự kiện và tour. Phạm vi mô hình chi tiết gồm chọn hạng vé hoặc lịch khởi hành, giữ chỗ, đặt đơn, thanh toán mô phỏng, cấp vé QR và soát vé.

Nguồn đối chiếu gồm [Docker Compose](../docker-compose.yml), [tuyến Gateway](../services/gateway/src/main/java/vn/edu/tmdt/gateway/GatewayRoutesConfig.java), [mô hình Order](../services/order/src/main/java/vn/edu/tmdt/order/domain) và [kiểm thử luồng mua vé](../scripts/smoke-booking.ps1).

## 1. Tác nhân và yêu cầu

| Tác nhân | Mục tiêu chính |
| --- | --- |
| Khách vãng lai | Xem sự kiện, tour và hỏi trợ lý AI. |
| Khách hàng | Đặt vé, áp voucher, thanh toán, xem vé QR hoặc hủy đơn. |
| Nhà tổ chức | Tạo nội dung để duyệt, theo dõi đơn và soát vé của mình. |
| Quản trị viên | Duyệt nội dung, quản lý tài khoản, địa điểm và voucher. |

**UC-01 Đặt và nhận vé.** Khách đã đăng nhập, chọn mục bán công bố và số lượng hợp lệ. Order tra Catalog rồi yêu cầu Inventory giữ chỗ. Order lưu đơn chờ thanh toán cùng giá tại thời điểm đặt. Payment xử lý giao dịch mô phỏng và gọi Order xác nhận. Inventory cấp vé. Khi luồng thành công, khách mở vé QR từ chi tiết đơn.

**Nhánh thay thế.** Hệ thống từ chối mục bán chưa công bố, sự kiện hoặc lịch khởi hành đã diễn ra, hết chỗ hoặc vượt giới hạn mua. Nếu bước áp voucher hoặc lưu đơn lỗi sau khi giữ chỗ, Order yêu cầu Inventory nhả chỗ. Đơn quá hạn hoặc bị hủy không thể tiếp tục xác nhận.

## 2. Ranh giới nghiệp vụ

| Ngữ cảnh | Vai trò trong bài tập lớn | Mô hình và dữ liệu sở hữu |
| --- | --- | --- |
| Order | Lõi | `Booking`, `BookingItem`, `BookingPrice`, `Voucher` trong PostgreSQL `order_db`. |
| Inventory | Lõi | `Stock`, `Hold`, `Ticket` trong PostgreSQL `inventory_db`. Redis lưu TTL giữ chỗ. |
| Catalog | Hỗ trợ | Sự kiện, tour, địa điểm và đánh giá trong MongoDB `catalog`. |
| Payment | Phổ dụng | Giao dịch trong PostgreSQL `payment_db`. Các adapter thực hiện thanh toán mô phỏng. |
| Identity | Phổ dụng | Tài khoản và vai trò trong PostgreSQL `identity_db`. |
| AI | Hỗ trợ | Tri thức và hội thoại trong `ai_db`, thẻ gợi ý trong MongoDB và cache trong Redis. |

Frontend và API Gateway là thành phần kỹ thuật ở biên. Gateway định tuyến, xác thực JWT và phân quyền theo vai trò. Với mỗi request có token, Gateway hỏi Identity xem tài khoản còn hoạt động hay không (không cache). Trên API cần đăng nhập, tài khoản bị khoá hoặc không tồn tại nhận 401, không xác minh được thì nhận 503. Trên API công khai, hai trường hợp này được xử lý như khách vãng lai. Mô hình nghiệp vụ tiếp tục kiểm tra quyền sở hữu đơn hoặc vé. Các ngữ cảnh trao đổi mã định danh qua REST hoặc RabbitMQ. Khóa ngoại `booking_items.booking_id` thuộc riêng cơ sở dữ liệu Order.

```mermaid
flowchart LR
    Payment -->|Tra cứu và xác nhận đơn| Order
    Order -->|Tra mục bán| Catalog
    Gateway -->|Kiểm tra tài khoản còn hoạt động| Identity
    Catalog -->|Kiểm tra đã mua trước khi đánh giá| Order
    AI -->|Lấy sự kiện và tour công bố| Catalog
    Order -->|Giữ chỗ, nhả chỗ, phát vé| Inventory
    Order -->|Đếm tài khoản cho thống kê| Identity
    Catalog -->|Đồng bộ cấu hình tồn| Inventory
    Catalog -.->|catalog.content.changed qua RabbitMQ| AI
```

AI lập lại chỉ mục khi khởi động, khi nhận sự kiện từ Catalog hoặc khi quản trị viên yêu cầu. Sự kiện và tour công bố được lấy từ Catalog qua `GET /internal/content/published`, tài liệu chính sách lấy từ file seed của AI service. Nếu Catalog không trả lời, chỉ mục cũ được giữ nguyên. Xem [RAG playbook](08-rag-playbook.md) để biết phạm vi AI.

## 3. Mô hình lớp của Order

`Booking` là aggregate root. Nó tạo và sở hữu các `BookingItem`, tính tổng dựa trên các dòng đã chốt giá và bảo vệ vòng đời đơn. `BookingPrice` là value object bất biến biểu diễn tiền hàng, giảm giá và tổng phải trả. `Voucher` có định danh và hạn mức riêng cho nhiều đơn.

```mermaid
classDiagram
    class Booking {
        -String code
        -BookingStatus status
        -Instant expiresAt
        +confirm(Instant now) boolean
        +cancel(Instant now) boolean
        +expire(Instant now) boolean
    }
    class BookingItem {
        -Long refId
        -int quantity
        -BigDecimal unitPrice
        -BigDecimal amount
    }
    class BookingPrice {
        +BigDecimal subtotal
        +BigDecimal discountAmount
        +BigDecimal totalAmount
    }
    class Voucher {
        +String code
        +Integer usageLimit
        +discountFor(BigDecimal subtotal, Instant now) BigDecimal
    }
    Booking "1" *-- "1..*" BookingItem
    Booking "1" *-- "1" BookingPrice
    Booking "0..*" --> "0..1" Voucher : voucherId
    BookingService ..> Booking
    BookingService ..> BookingRepository
```

`BookingService` gọi Catalog và Inventory, đồng thời nhận yêu cầu xác nhận từ Payment. `BookingRepository` lưu đơn cùng dòng đơn. Hibernate ánh xạ vào các bảng hiện hành và trạng thái enum tiếp tục dùng các giá trị chuỗi trong API.

## 4. Trình tự đặt vé

```mermaid
sequenceDiagram
    actor Khach as Khách hàng
    participant GW as API Gateway
    participant O as Order
    participant C as Catalog
    participant I as Inventory
    participant P as Payment
    Khach->>GW: POST /api/bookings
    GW->>O: Tạo đơn
    O->>C: Kiểm tra mục bán
    C-->>O: Metadata và trạng thái
    O->>I: Giữ chỗ theo mã đơn
    I-->>O: Dòng giữ chỗ và giá
    alt Voucher hoặc lưu đơn thất bại
        O->>I: Nhả chỗ
        O-->>GW: Lỗi tạo đơn
        GW-->>Khach: Thông báo lỗi
    else Tạo đơn thành công
        O-->>GW: PENDING
        GW-->>Khach: Mã đơn và hạn giữ chỗ
        Khach->>GW: POST /api/payments/{code}/pay
        GW->>P: Thanh toán mô phỏng
        P->>O: Đọc chủ đơn, giá và hạn giữ
        O-->>P: Thông tin đơn
        P->>O: Xác nhận đơn bằng mã giao dịch
        O->>I: Xác nhận giữ chỗ và cấp vé
        I-->>O: Đã cấp vé
        O-->>P: CONFIRMED
        P-->>GW: SUCCESS
        GW-->>Khach: Kết quả thanh toán
    end
```

## 5. Vòng đời Booking

```mermaid
stateDiagram-v2
    [*] --> PENDING: Tạo đơn có chỗ giữ
    PENDING --> CONFIRMED: Xác nhận trước hạn
    PENDING --> CANCELLED: Chủ đơn hủy và nhả chỗ
    PENDING --> EXPIRED: Đến hạn và nhả chỗ
    CONFIRMED --> CANCELLED: Chủ đơn hủy khi đủ điều kiện và thu hồi vé
```

Xác nhận lặp với đơn đã xác nhận trả về trạng thái cũ. Hủy lặp giữ nguyên trạng thái cuối. Order và Inventory khóa các bản ghi khi xử lý cạnh tranh. Hủy đơn đã xác nhận thu hồi vé và hoàn lượt voucher nếu có. Xử lý hoàn tiền qua cổng thanh toán nằm ngoài bản mô phỏng.

Đơn `CONFIRMED` chỉ hủy được trước giờ bắt đầu sự kiện hoặc trước ngày khởi hành (tính từ 00:00 giờ Việt Nam), trừ khi sự kiện hoặc tour đã ở trạng thái `CANCELLED`. Đơn có vé đã soát không hủy được. Nếu Order không tra được thông tin mục bán thì yêu cầu hủy bị từ chối. Các trường hợp từ chối trả về 409.

## 6. Đối chiếu quy tắc, mã và kiểm thử

| Quy tắc | Mã thực thi | Kiểm thử |
| --- | --- | --- |
| Đơn có ít nhất một dòng, tổng tiền bằng tiền hàng trừ giảm giá. | `Booking`, `BookingItem`, `BookingPrice` | `BookingTest` kiểm tra tạo đơn, tính tiền, từ chối đơn rỗng và giảm vượt tiền hàng. |
| Chỉ xác nhận đơn chờ thanh toán trước hạn. | `Booking.confirm`, `InventoryService.confirm` | `BookingTest` kiểm tra trước hạn, đúng thời điểm hết hạn và xác nhận lặp. |
| Chỉ giữ chỗ nếu còn đủ vé. Giới hạn áp trên tổng số lượng cùng hạng vé. | `StockRepository.reserve`, `BookingService.holdItems` | Smoke test gửi hai yêu cầu song song cho vé cuối và gửi các dòng trùng hạng vé. |
| Voucher giới hạn lượt dùng theo tổng số đơn đã xác nhận. | `Voucher.discountFor`, `VoucherRepository.consume` | Smoke test kiểm tra thanh toán lặp, một lượt dùng và trả chỗ khi áp voucher hết lượt. |
| Nhà tổ chức soát vé của mình đúng một lần. | `InventoryService.checkin`, khóa ở `TicketRepository` | Smoke test kiểm tra soát thành công, soát lần hai bị từ chối. |
| Hủy nhả chỗ và xử lý được yêu cầu lặp. | `Booking.cancel`, `InventoryService.release` | Smoke test hủy cùng đơn hai lần và đọc lại số chỗ. |
| Không hủy đơn đã thanh toán khi đã diễn ra hoặc đã soát vé. | `BookingService.requireCancellable`, `InventoryService.release` | Smoke test hủy đơn đã soát vé và chờ 409, đơn giữ nguyên `CONFIRMED`. |
| Chỉ người có đơn `CONFIRMED` mới được đánh giá. | `ReviewService.submit`, `BookingService.hasPurchased` | Smoke test gửi đánh giá khi chưa mua và chờ 403. |

**Kết quả ngày 10/12/2026.** Frontend và bảy service Java build thành công, 14 bài kiểm thử Maven đạt. Trên cơ sở dữ liệu sạch, Docker Compose chạy đủ 12 container. Kiểm thử qua Gateway xác nhận luồng từ duyệt sự kiện đến soát QR, giới hạn voucher, tranh vé cuối và hủy lặp. Ca kiểm thử lịch tour đặt hạn giữ chỗ của dữ liệu kiểm thử về quá khứ rồi xác nhận từ chối thanh toán, chuyển đơn sang `EXPIRED` và trả chỗ. Bản nâng cấp đọc lại được đơn demo tạo trước khi đổi mô hình. Kết quả này được ghi trước đợt bổ sung điều kiện hủy và đánh giá, nên chưa bao gồm các kiểm tra đó.

## 7. Phạm vi nhất quán

Giao dịch và khóa dữ liệu nằm trong từng service. Các lời gọi HTTP phối hợp luồng đặt vé và dùng nhả chỗ để bù khi một bước thất bại. Thông điệp RabbitMQ được gửi theo khả năng của lớp ứng dụng. Thiết kế hiện tại có miền nghiệp vụ được đóng gói trong Order, với mapping JPA trên domain và client HTTP ở lớp điều phối. Outbox, đối soát giao dịch và hoàn tiền thật là các phần mở rộng có thể thiết kế riêng.

Tham khảo [Domain-Driven Design Reference](https://www.domainlanguage.com/wp-content/uploads/2016/05/DDD_Reference_2015-03.pdf) của Eric Evans và [OMG UML 2.5.1](https://www.omg.org/spec/UML/2.5.1/).

"""Build the updated final report from the team's draft (docs/Bao-cao-cuoi-ky-Nhom11.docx).

Keeps the draft's four chapters: AI/RAG and monitoring become sections 4.6 and 4.7
(with numbered level-3 headings), screenshots go into 4.8.

python build.py <draft.docx> <out.docx> <diagram dir> <screenshot dir>
"""
import os
import sys
import docx
from rlib import Cursor, find, set_text, set_cell, add_row, fix_heading3

SRC, OUT, DIA, SHOT = sys.argv[1:5]
d = docx.Document(SRC)
T = list(d.tables)  # the draft's own tables, before anything is inserted
fix_heading3(d)  # numbering 4.6.1 and Times New Roman for level-3 headings
dia = lambda n: os.path.join(DIA, n)
shot = lambda n: os.path.join(SHOT, n)

# ---------------------------------------------------------------- Lời mở đầu
set_text(find(d, "Căn cứ của báo cáo gồm"),
         "Căn cứ của báo cáo gồm tài liệu nguồn nhóm cung cấp, mã nguồn trên nhánh main tại ngày 23/12/2026 và kết quả "
         "chạy thử trên Docker Compose. Ngoài phân tích DDD và UML, báo cáo trình bày yêu cầu chức năng và phi chức năng, "
         "kiến trúc microservice Spring Boot với API Gateway và các cơ chế truyền thông, trợ lý AI dùng kỹ thuật RAG, "
         "công cụ giám sát cùng quy trình cập nhật tự động, và kết quả chạy mô phỏng kèm hình ảnh.")

# ---------------------------------------------------------------- Từ viết tắt
abbr = find(d, "TỪ VIẾT TẮT")
abbr.paragraph_format.page_break_before = True
for k, v in [("API Gateway", "Cổng vào duy nhất của các API, định tuyến và kiểm tra quyền"),
             ("CI/CD", "Continuous Integration / Continuous Deployment, tích hợp và triển khai liên tục"),
             ("LLM", "Large Language Model, mô hình ngôn ngữ lớn"),
             ("MQ", "Message Queue, hàng đợi thông điệp (RabbitMQ)"),
             ("p95", "Giá trị mà 95% số lần đo không vượt quá")]:
    add_row(T[1], [k, v])

# ---------------------------------------------------------------- Chương 1
t_actor = T[2]
set_cell(t_actor.rows[1].cells[1], "Xem và tìm sự kiện, tour, đọc đánh giá, xem gợi ý, đăng ký hoặc đăng nhập. Muốn hỏi trợ lý AI phải đăng nhập.")
set_cell(t_actor.rows[2].cells[1], "Đặt vé, đặt tour, áp mã giảm giá, thanh toán, xem vé QR, hủy đơn, đánh giá sau khi đã tham gia, hỏi trợ lý AI, quản lý hồ sơ và gửi yêu cầu trở thành nhà tổ chức.")
set_cell(t_actor.rows[3].cells[1], "Tài khoản được quản trị viên duyệt. Tạo, sửa, hủy sự kiện và tour của mình, xem đơn kèm thông tin liên hệ người mua, soát vé, nhờ AI viết mô tả tour.")
set_cell(t_actor.rows[4].cells[1], "Duyệt yêu cầu làm nhà tổ chức, khóa hoặc đổi vai trò người dùng, duyệt, từ chối kèm lý do hoặc gỡ nội dung, quản lý voucher, địa điểm, xem thống kê và chất lượng AI.")

t_uc = T[3]
set_cell(t_uc.rows[3].cells[1], "Chủ đơn gửi yêu cầu hủy. Đơn PENDING hủy được. Đơn CONFIRMED chỉ hủy trước giờ diễn ra hoặc ngày khởi hành và khi chưa có vé đã soát. Hệ thống nhả chỗ, thu hồi vé và trả lượt voucher, không hoàn tiền thật.")
set_cell(t_uc.rows[5].cells[1], "Nội dung mới hoặc vừa sửa sau khi bị từ chối ở PENDING. Quản trị viên công bố, từ chối kèm lý do hoặc gỡ nội dung.")
add_row(t_uc, ["UC06 Hỏi trợ lý AI", "Người dùng đã đăng nhập gửi câu hỏi. AI trả lời dựa trên dữ liệu TicketGo, kèm nguồn, từ chối câu ngoài phạm vi."])
add_row(t_uc, ["UC07 Trở thành nhà tổ chức", "Khách hàng gửi tên đơn vị, số điện thoại, giới thiệu. Quản trị viên duyệt thì vai trò đổi ngay, không cần đăng nhập lại."])
add_row(t_uc, ["UC08 Đánh giá", "Chỉ khách có đơn đã thanh toán và sự kiện đã diễn ra hoặc tour đã khởi hành. Chấm 1–5 sao kèm bình luận."])

c = Cursor(d, find(d, "Sơ đồ chọn các mục tiêu liên quan"))
c.h2("Yêu cầu chức năng")
c.p("Yêu cầu chức năng được nhóm theo tác nhân. Mỗi yêu cầu có mã để truy vết tới API, màn hình và kịch bản kiểm thử ở mục 4.9.")
c.table(["Mã", "Tác nhân", "Yêu cầu chức năng"], [
    ["FR01", "Khách vãng lai", "Xem danh sách, tìm theo tên hoặc điểm đến, lọc danh mục sự kiện và tour. Sự kiện đã diễn ra và tour hết lịch không còn bán."],
    ["FR02", "Khách vãng lai", "Xem chi tiết: hạng vé, giá, số vé còn, lịch khởi hành, bao gồm và không bao gồm, đánh giá."],
    ["FR03", "Khách vãng lai", "Đăng ký tài khoản (mật khẩu 8–72 ký tự), đăng nhập."],
    ["FR04", "Khách hàng", "Đặt vé nhiều hạng trong một đơn hoặc đặt một lịch tour (tối đa 10 khách), giữ chỗ 10 phút."],
    ["FR05", "Khách hàng", "Áp voucher theo hạn, hạn mức lượt dùng, đơn tối thiểu và trần giảm giá."],
    ["FR06", "Khách hàng", "Thanh toán bằng Ví TicketGo hoặc VNPay (cổng mô phỏng). Thanh toán lại được giao dịch lỗi trên cùng đơn."],
    ["FR07", "Khách hàng", "Xem vé QR, trạng thái soát; hủy đơn theo điều kiện ở UC03."],
    ["FR08", "Khách hàng", "Đánh giá sau khi mua và đã tham gia; lưu sở thích để nhận gợi ý."],
    ["FR09", "Người đã đăng nhập", "Hỏi trợ lý AI có trích nguồn, hỏi nối tiếp, xem lại và xóa lịch sử hội thoại, chấm 👍/👎."],
    ["FR10", "Khách hàng", "Gửi yêu cầu trở thành nhà tổ chức, theo dõi trạng thái và lý do từ chối."],
    ["FR11", "Nhà tổ chức", "Tạo, sửa, hủy sự kiện và tour của mình; nội dung mới chờ duyệt; nhờ AI viết mô tả tour."],
    ["FR12", "Nhà tổ chức", "Xem đơn đặt nội dung của mình kèm tên, số điện thoại, email người mua; soát vé của mình đúng một lần."],
    ["FR13", "Quản trị viên", "Duyệt yêu cầu nhà tổ chức, khóa hoặc mở, đổi vai trò người dùng; hiệu lực ngay ở request kế tiếp."],
    ["FR14", "Quản trị viên", "Duyệt, từ chối kèm lý do, gỡ nội dung; quản lý voucher, địa điểm; xem mọi đơn, doanh thu."],
    ["FR15", "Quản trị viên", "Xem thống kê AI: số câu hỏi, thời gian trả lời, tỉ lệ dự phòng, các câu bị chấm 👎 (không kèm người hỏi)."],
], [1, 2.2, 7.5], "Yêu cầu chức năng theo tác nhân")
c.p("Phân quyền được kiểm tra hai lớp. API Gateway chặn theo vai trò hiện tại của tài khoản. Service nghiệp vụ kiểm tra quyền sở hữu, ví dụ đơn của ai, nội dung của nhà tổ chức nào.")
c.table(["Chức năng", "Khách vãng lai", "Khách hàng", "Nhà tổ chức", "Quản trị"], [
    ["Xem, tìm sự kiện và tour, đánh giá, gợi ý", "✓", "✓", "✓", "✓"],
    ["Chat với trợ lý AI, lưu lịch sử", "✗", "✓", "✓", "✓"],
    ["Đặt vé, thanh toán, hủy đơn, xem vé QR", "✗", "✓", "✗", "✗"],
    ["Đánh giá sau khi mua và đã tham gia", "✗", "✓", "✗", "✗"],
    ["Gửi yêu cầu trở thành nhà tổ chức", "✗", "✓", "–", "–"],
    ["Tạo, sửa, hủy sự kiện và tour của mình", "✗", "✗", "✓", "✗"],
    ["Xem đơn nội dung của mình, soát vé", "✗", "✗", "✓", "✗"],
    ["Duyệt nhà tổ chức, khóa, đổi vai trò", "✗", "✗", "✗", "✓"],
    ["Duyệt, từ chối, gỡ nội dung; voucher, địa điểm, thống kê", "✗", "✗", "✗", "✓"],
], [5, 1.4, 1.4, 1.4, 1.4], "Ma trận phân quyền")

set_text(find(d, "Hoạt động đặt vé và yêu cầu chất lượng", "Heading 2"), "Hoạt động đặt vé")
set_text(find(d, "Các yêu cầu chất lượng chính là"),
         "Luồng này gắn với các yêu cầu chất lượng ở mục tiếp theo: không bán vượt số chỗ, xử lý an toàn yêu cầu lặp, "
         "kiểm tra quyền ở biên và giữ dữ liệu riêng theo từng service. [5, 6]")
c = Cursor(d, find(d, "Luồng này gắn với các yêu cầu chất lượng"))
c.h2("Yêu cầu phi chức năng")
c.p("Mỗi yêu cầu phi chức năng có chỉ tiêu đo được và cách kiểm chứng, để kết quả ở mục 4.9 đối chiếu trực tiếp.")
c.table(["Mã", "Nhóm", "Chỉ tiêu", "Cách kiểm chứng"], [
    ["NFR01", "Toàn vẹn dữ liệu", "Không bán vượt số chỗ khi nhiều người tranh vé cuối; hủy lặp chỉ trả chỗ một lần.", "Câu lệnh cập nhật có điều kiện, khóa bản ghi; smoke-booking.ps1 gửi hai yêu cầu song song."],
    ["NFR02", "Bảo mật", "Mật khẩu băm BCrypt; JWT hết hạn sau 24 giờ; khóa tài khoản hoặc đổi vai trò có hiệu lực ngay.", "Gateway hỏi Identity ở mỗi request; test Gateway và smoke-booking.ps1."],
    ["NFR03", "Bảo mật", "Client không giả được danh tính: header X-User-* do client gửi bị xóa và gắn lại từ token.", "JwtAuthFilter, test của Gateway."],
    ["NFR04", "Hiệu năng", "Thời gian phản hồi p95 dưới 2 giây (không tính chat AI); chat AI p95 dưới 12 giây.", "Histogram Prometheus, cảnh báo SlowResponses và AiChatSlow; 20 câu AI trung bình 1 giây."],
    ["NFR05", "Chịu lỗi", "Lời gọi giữa service có timeout (kết nối 2 giây, đọc 5 giây); service ngừng thì Gateway trả 503 có thông báo, quá chậm trả 504.", "Dừng thử catalog: 503 sau khoảng 7 giây; tạm dừng: 504 sau 15 giây."],
    ["NFR06", "Sẵn sàng khi cập nhật", "Cập nhật một service không làm dừng các service khác.", "deploy.ps1 chỉ build service thay đổi; Grafana ghi lại trạng thái từng service."],
    ["NFR07", "Độ tin cậy của AI", "Không bịa giá, ngày, chính sách; luôn trích nguồn; từ chối câu ngoài phạm vi; tối đa 20 câu mỗi phút mỗi người.", "Bộ 20 câu hỏi chuẩn: 20/20 đạt."],
    ["NFR08", "Quan sát được", "Mọi service xuất metrics; có dashboard và luật cảnh báo khi service ngừng, lỗi 5xx vượt 5%.", "Prometheus, Grafana, alerts.yml."],
    ["NFR09", "Kiểm thử được", "Mỗi lần push đều chạy toàn bộ test; test đỏ thì không triển khai.", "GitHub Actions CI: 160 test Java, lint và build frontend."],
    ["NFR10", "Dễ cài đặt", "Một lệnh dựng toàn bộ hệ thống trên Windows có Docker Desktop.", "docker compose up -d --build; hướng dẫn cài đặt kèm theo bài nộp."],
], [1.1, 1.8, 4.2, 3.6], "Yêu cầu phi chức năng và cách kiểm chứng")

# ---------------------------------------------------------------- Chương 2, 3: câu đã cũ
set_text(find(d, "Lựa chọn tích hợp đồng bộ phù hợp"),
         "Lựa chọn tích hợp đồng bộ phù hợp ở các bước cần trả trạng thái ngay cho khách. Các thông báo không cần chờ "
         "đi qua RabbitMQ: Catalog báo nội dung thay đổi để AI lập lại chỉ mục, Order báo đơn đã xác nhận để AI cộng lượt "
         "đặt cho gợi ý. AI lấy nội dung đang bán từ Catalog qua REST nội bộ /internal/content/published. [4, 5]")
t_ctx = T[6]
set_cell(t_ctx.rows[5].cells[2], "Lấy sự kiện, tour đang bán qua REST để lập chỉ mục; nhận catalog.content.changed qua RabbitMQ để lập lại chỉ mục.")
add_row(t_ctx, ["AI", "Order", "Nhận order.confirmed qua RabbitMQ để cộng lượt đặt cho gợi ý, mỗi đơn tính một lần."])
add_row(t_ctx, ["Catalog", "Order", "Kiểm tra người dùng đã mua và đã tham gia trước khi nhận đánh giá."])
add_row(t_ctx, ["Gateway", "Identity", "Vai trò hiện tại và trạng thái khóa của tài khoản ở mỗi request."])

set_text(find(d, "Mã hiện tại cho phép hủy đơn đã xác nhận"),
         "Đơn CONFIRMED chỉ hủy được trước giờ bắt đầu sự kiện hoặc trước ngày khởi hành tour, trừ khi nội dung đã bị hủy. "
         "Đơn có vé đã soát không hủy được. Nếu Order không tra được thông tin mục bán, yêu cầu hủy bị từ chối. "
         "Các trường hợp từ chối trả về 409 và được kiểm tra trong smoke-booking.ps1. [4, 6]")
t_state = T[8]
set_cell(t_state.rows[5].cells[1], "Chủ đơn hủy trước giờ diễn ra hoặc ngày khởi hành, chưa có vé đã soát. Inventory thu hồi vé, Order trả lượt voucher nếu có.")
t_msg = T[9]
set_cell(t_msg.rows[1].cells[1], "Order phát khi tạo và xác nhận đơn. AI nghe order.confirmed qua hàng đợi ai.order.confirmed để cộng lượt đặt, đánh dấu mã đơn trong Redis để không đếm hai lần.")

# ---------------------------------------------------------------- Chương 4: kiến trúc
c = Cursor(d, find(d, "Cách tổ chức này hỗ trợ phân quyền sở hữu dữ liệu"))
c.h2("API Gateway")
c.p("Gateway dùng Spring Cloud Gateway, là cổng duy nhất mà trình duyệt gọi tới (cổng 8080). Các service nghiệp vụ "
    "chỉ mở trong mạng Docker nội bộ. Gateway đảm nhận năm việc: định tuyến theo đường dẫn, xác thực JWT, phân quyền "
    "theo vai trò hiện tại, chuẩn hóa lỗi khi service phía sau gặp sự cố và giới hạn thời gian chờ cho từng tuyến. [4]")
c.table(["Đường dẫn", "Service", "Quyền", "Thời gian chờ"], [
    ["/api/auth/**, /api/admin/users/**, /api/admin/organizer-requests/**", "identity", "Công khai (đăng ký, đăng nhập) hoặc quản trị", "15 s"],
    ["/api/public/**, /api/reviews/**", "catalog", "Công khai; gửi đánh giá cần khách hàng", "15 s"],
    ["/api/organizer/events/**, /api/organizer/tours/**", "catalog", "Nhà tổ chức", "15 s"],
    ["/api/admin/content/**, /api/admin/venues/**", "catalog", "Quản trị", "15 s"],
    ["/api/bookings/**", "order", "Khách hàng", "15 s"],
    ["/api/organizer/bookings/**, /api/admin/bookings/**, /api/admin/vouchers/**, /api/admin/stats/**", "order", "Nhà tổ chức hoặc quản trị", "15 s"],
    ["/api/payments/**", "payment", "Khách hàng", "15 s"],
    ["/api/organizer/checkin", "inventory", "Nhà tổ chức", "15 s"],
    ["/api/ai/**, /api/organizer/ai/**", "ai-service", "Gợi ý công khai; chat cần đăng nhập", "60 s"],
], [4.6, 1.5, 2.8, 1.3], "Bảng định tuyến của API Gateway")
c.figure(dia("12-request-qua-gateway.png"), "Xử lý một request qua API Gateway", 15.5, 15.5,
         "Trình duyệt gửi JWT, Gateway kiểm tra token, hỏi Identity vai trò hiện tại, chuyển tiếp tới service và xử lý lỗi 503, 504.")
c.p("Gateway không tin vai trò ghi trong token. Ở mỗi request có token, Gateway hỏi Identity vai trò và trạng thái hiện tại, "
    "nên quản trị viên khóa tài khoản hoặc duyệt nhà tổ chức thì quyền đổi ngay ở request kế tiếp. Header X-User-Id, "
    "X-User-Email, X-User-Role do client tự gửi bị xóa, rồi gắn lại từ thông tin đã xác thực. Service phía sau đọc các "
    "header này thay vì tự giải mã token. [4]")
c.p("Khi một service đang khởi động lại (ví dụ trong lúc cập nhật), Gateway thử lại request GET tối đa hai lần, cách "
    "0,5 giây rồi 1 giây. Request POST và PUT không thử lại để không tạo hai đơn hoặc hai giao dịch. Nếu vẫn không kết "
    "nối được, Gateway trả 503 với thông báo tiếng Việt và header Retry-After: 5; nếu service quá chậm thì trả 504. "
    "Gateway chỉ nhớ địa chỉ DNS tối đa 5 giây, vì container được tạo lại có địa chỉ IP mới. [4]")

c.h2("Các cơ chế truyền thông giữa các service")
c.p("TicketGo kết hợp truyền thông đồng bộ và bất đồng bộ. Bước nào khách cần kết quả ngay thì dùng REST đồng bộ. "
    "Việc có thể làm sau và không được làm chậm giao dịch thì dùng RabbitMQ. Hình dưới tóm tắt các luồng; nét mảnh là "
    "REST, nét đậm là thông điệp RabbitMQ.")
c.figure(dia("11-co-che-truyen-thong.png"), "Các cơ chế truyền thông giữa các thành phần", 13.5, 19.5,
         "Trình duyệt gọi Frontend và Gateway; Gateway gọi sáu service qua REST; Catalog và Order phát sự kiện qua RabbitMQ tới AI; AI gọi Gemini.")
c.table(["Cơ chế", "Từ → đến", "Ví dụ trong TicketGo", "Lý do chọn"], [
    ["REST đồng bộ qua Gateway", "Trình duyệt → Gateway → service", "Đặt vé, thanh toán, xem vé, chat AI", "Khách cần biết kết quả ngay"],
    ["REST nội bộ", "Order → Catalog, Inventory; Payment → Order; Catalog → Inventory, Order; AI → Catalog", "Tra mục bán, giữ chỗ, cấp vé, xác nhận đơn, kiểm tra đã mua", "Bước sau phụ thuộc kết quả bước trước; có timeout 2 s kết nối, 5 s đọc"],
    ["Bất đồng bộ RabbitMQ (topic exchange ticketgo.events)", "Catalog → AI; Order → AI", "catalog.content.changed, order.confirmed", "Lập chỉ mục và cộng lượt đặt không làm chậm giao dịch; AI tắt thì thông điệp chờ trong hàng đợi"],
    ["Xác thực bằng JWT", "Identity cấp; Gateway kiểm tra", "Header Authorization: Bearer", "Service không cần giữ phiên đăng nhập"],
    ["Bộ nhớ đệm và TTL (Redis)", "Inventory, AI", "TTL giữ chỗ, cache embedding và câu trả lời, giới hạn 20 câu/phút", "Giảm tải cơ sở dữ liệu và chi phí gọi Gemini"],
    ["HTTPS ra ngoài", "AI → Google Gemini", "Embedding và sinh câu trả lời", "Dịch vụ AI bên ngoài, có model dự phòng"],
], [2.6, 2.8, 3, 3], "Các cơ chế truyền thông được sử dụng")
c.p("Thông điệp RabbitMQ có thể được giao lại nhiều lần. AI đánh dấu mã đơn đã xử lý trong Redis nên mỗi đơn chỉ được "
    "cộng lượt đặt một lần (xử lý idempotent). Nếu AI đang tắt, Order vẫn xác nhận đơn bình thường; thông điệp nằm "
    "trong hàng đợi ai.order.confirmed và được xử lý khi AI chạy lại. [4]")

set_text(find(d, "Cấu hình Compose khởi động 12 container"),
         "Cấu hình Compose khởi động 14 container: frontend, Gateway, sáu service nghiệp vụ, bốn thành phần hạ tầng "
         "PostgreSQL (kèm pgvector), MongoDB, Redis, RabbitMQ và hai công cụ giám sát Prometheus, Grafana. Frontend mở "
         "trên cổng 5173, Gateway trên cổng 8080, Grafana trên cổng 3000, Prometheus trên cổng 9090. Các service nghiệp vụ "
         "giao tiếp qua tên mạng nội bộ và có healthcheck để service phụ thuộc chờ sẵn sàng. [4, 5]")
set_text(find(d, "Giao diện mặc định tại http://localhost:5173"),
         "Giao diện mặc định tại http://localhost:5173. File .env.example có cấu hình mẫu; khóa Gemini chỉ đặt trong .env "
         "và không đưa vào mã nguồn. Hướng dẫn cài đặt chi tiết nằm trong thư mục nộp kèm báo cáo. [4, 6]")
c = Cursor(d, find(d, "Giao diện mặc định tại http://localhost:5173"))
c.p("Hệ thống chạy trên laptop Windows 11 với Docker Desktop. Lệnh docker compose up -d --build dựng 14 container; dữ liệu "
    "mẫu được tạo tự động khi cơ sở dữ liệu trống: 3 nhà tổ chức, 13 khách hàng, 22 sự kiện, 14 tour, 130 đơn lịch sử đi qua "
    "luồng đặt vé thật và 48 đánh giá hợp lệ. Ảnh bìa lấy từ Wikimedia Commons, có ghi nguồn. [4]")
c.figure(shot("t01-docker-ps.png"), "Các container của TicketGo đang chạy", 16, 12,
         "Kết quả lệnh docker compose ps với 14 container ở trạng thái Up, các service có healthcheck ở trạng thái healthy.")
set_text(find(d, "Hợp đồng API, xác thực và trợ lý AI", "Heading 2"), "Hợp đồng API và xác thực")
t_api = T[10]
add_row(t_api, ["Đánh giá", "GET /api/reviews/eligibility kiểm tra quyền đánh giá. POST /api/reviews gửi đánh giá."])
add_row(t_api, ["Yêu cầu nhà tổ chức", "POST /api/auth/organizer-request gửi yêu cầu. Quản trị viên duyệt qua /api/admin/organizer-requests."])
set_text(find(d, "Gateway xác thực JWT, loại bỏ header nhận dạng"),
         "Mọi API trả cùng một dạng JSON, kể cả khi lỗi: dữ liệu sai trả 400 kèm thông báo tiếng Việt, sai định dạng 415, "
         "sai phương thức 405, sai đường dẫn 404, không đủ quyền 403, xung đột trạng thái 409. Cách xác thực và phân quyền "
         "được trình bày ở mục API Gateway. [4]")
set_text(find(d, "AI chia tài liệu mẫu thành đoạn"),
         "API của trợ lý AI và cách AI tạo câu trả lời được trình bày ở mục 4.6. [4]")

# ---------------------------------------------------------------- 4.6 AI / RAG (before the draft's 4.4 UI section)
old_ui_h2 = find(d, "Luồng giao diện và minh họa demo", "Heading 2")
import docx.text.paragraph as P
ui_nodes, el = [], old_ui_h2._p.getnext()
while el is not None and not (el.tag.endswith("}p") and P.Paragraph(el, d).style.name == "Heading 2"):
    ui_nodes.append(el); el = el.getnext()
anchor = old_ui_h2._p.getprevious()
c = Cursor(d, anchor)
c.h2("Trợ lý AI và kỹ thuật RAG")
c.h3("Bản chất của AI và RAG")
c.p("AI trong TicketGo là mô hình ngôn ngữ lớn (LLM) Gemini của Google. LLM viết câu trả lời trôi chảy nhưng không biết "
    "dữ liệu riêng của TicketGo như tour nào đang bán, giá bao nhiêu, chính sách hủy ra sao. Hỏi thẳng thì LLM sẽ đoán "
    "và có thể bịa (hallucination). [7, 9]")
c.p("RAG (Retrieval-Augmented Generation) giải quyết vấn đề này theo nguyên tắc tìm trước, viết sau. Hệ thống tìm trong "
    "kho dữ liệu của mình các đoạn liên quan đến câu hỏi, ghép chúng vào prompt kèm luật chỉ được dùng các đoạn này, rồi "
    "để LLM viết câu trả lời có ghi nguồn. Việc tìm dùng embedding: mỗi đoạn văn được biến thành một vector 768 chiều "
    "bằng model gemini-embedding-001, hai đoạn cùng ý nghĩa có vector gần nhau dù dùng từ khác nhau. Vector được lưu và "
    "tìm bằng độ đo cosine trong PostgreSQL nhờ extension pgvector. [7, 9]")
c.table(["Câu hỏi", "Lựa chọn của nhóm và lý do"], [
    ["Vì sao không đưa toàn bộ dữ liệu vào prompt?", "Dữ liệu tăng dần; prompt dài tốn chi phí, chậm và dễ lẫn. RAG chỉ gửi 5 đoạn liên quan nhất."],
    ["Vì sao không fine-tune Gemini?", "Giá và lịch khởi hành đổi hằng ngày; fine-tune phải huấn luyện lại và không trích được nguồn. RAG chỉ cần lập lại chỉ mục."],
    ["Vì sao dùng pgvector thay vì vector database riêng?", "Hệ thống đã có PostgreSQL; pgvector đủ nhanh cho vài nghìn đoạn và bớt một thành phần phải vận hành."],
], [3.2, 7], "Các quyết định thiết kế cho trợ lý AI")

c.h3("Lập chỉ mục tri thức")
c.figure(dia("13-rag-lap-chi-muc.png"), "Lập chỉ mục tri thức cho RAG", 15, 6,
         "Nội dung đang bán từ Catalog và file chính sách được chia đoạn, tạo embedding và lưu vào pgvector.")
c.p("AI lấy các sự kiện chưa diễn ra và tour còn lịch khởi hành từ Catalog qua REST nội bộ, cùng bốn tài liệu chính sách "
    "(hủy đơn, thanh toán, vé QR, trẻ em và hành lý). Nội dung được chia thành đoạn tối đa 1.400 ký tự, tạo embedding và lưu "
    "vào bảng knowledge_chunks. Việc lập chỉ mục chạy khi AI khởi động, khi nhận catalog.content.changed qua RabbitMQ hoặc "
    "khi quản trị viên yêu cầu. Nếu Catalog không trả lời, chỉ mục cũ được giữ nguyên. Embedding được cache trong Redis để "
    "không gọi Gemini lại cho đoạn không đổi. [4, 7]")

c.h3("Trả lời câu hỏi và các lớp chống bịa")
c.figure(dia("14-rag-tra-loi.png"), "Các bước trả lời một câu hỏi", 16, 13,
         "Câu hỏi được lọc phạm vi, viết lại nếu nối tiếp, tìm 5 đoạn gần nhất, ghép prompt, Gemini sinh câu trả lời, kiểm tra số liệu có trong nguồn.")
c.p("Câu hỏi ngoài phạm vi (thời tiết, viết code, giá vàng) bị từ chối trước khi tìm kiếm. Câu hỏi nối tiếp như \"tour đó "
    "giá bao nhiêu?\" được Gemini viết lại thành câu đầy đủ dựa trên lịch sử hội thoại. Hệ thống lấy 5 đoạn gần nhất với "
    "điểm cosine từ 0,55; không có đoạn nào đủ gần thì từ chối thay vì để Gemini đoán. Prompt gồm luật trả lời, 5 đoạn và "
    "4 lượt hội thoại gần nhất. [4, 7]")
c.p("Sau khi Gemini trả lời, hệ thống kiểm tra mọi số tiền và ngày tháng trong câu trả lời phải xuất hiện trong các đoạn "
    "nguồn; nếu không, câu trả lời bị thay bằng câu trích xuất từ nguồn. Khi model chính quá tải hoặc hết hạn mức, AI thử "
    "model dự phòng; mọi model đều lỗi thì trả lời trích xuất và đánh dấu fallback. Mỗi người dùng tối đa 20 câu mỗi phút. [4, 7]")
c.table(["Bước", "Lớp chặn", "Thành phần trong mã"], [
    ["1", "Luật trong prompt: chỉ dùng ngữ cảnh, không bịa giá, ngày, chính sách", "rag/PromptBuilder"],
    ["2", "Không có đoạn đủ liên quan thì từ chối, không gọi Gemini", "rag/RagService.retrieve"],
    ["3", "Số tiền, ngày không có trong nguồn thì bỏ câu trả lời", "RagService.numbersGrounded"],
    ["4", "Câu hỏi ngoài phạm vi bị chặn trước khi tìm kiếm", "RagService.ask"],
    ["5", "Luôn trả kèm nguồn để người dùng tự kiểm chứng", "ChatResponse.sources"],
], [0.8, 6, 3.4], "Các lớp chống bịa của trợ lý AI")

c.h3("Ứng dụng AI trong TicketGo")
c.table(["Chức năng", "Người dùng", "Kỹ thuật", "Vị trí"], [
    ["Trợ lý tư vấn về tour, sự kiện, chính sách, có trích nguồn", "Người đã đăng nhập", "RAG: embedding, pgvector, Gemini", "Trang /chat"],
    ["Gợi ý sự kiện và tour theo sở thích và lượt đặt thật", "Mọi người", "Chấm điểm theo thẻ sở thích và lượt đặt nhận từ order.confirmed", "Trang chủ"],
    ["Viết mô tả tour từ điểm đến, số ngày, sở thích", "Nhà tổ chức", "Gemini sinh văn bản", "Form tạo tour"],
    ["Theo dõi chất lượng AI", "Quản trị viên", "Thống kê chat_messages, ai_feedback", "Trang quản trị"],
], [3.8, 2, 3.4, 1.6], "Các chức năng dùng AI")

c.h3("Đánh giá trợ lý AI bằng bộ câu hỏi chuẩn")
c.p("Nhóm soạn 20 câu hỏi chuẩn chia năm nhóm, mỗi câu có đáp án và luật chấm. Script run-ai-eval.ps1 gửi từng câu tới "
    "POST /api/ai/chat qua Gateway bằng tài khoản khách hàng, chấm tự động theo từ khóa và nguồn trích dẫn, rồi sinh báo "
    "cáo. Bộ câu có câu bẫy như tour Nhật Bản hay vé concert Taylor Swift không có thật, và câu chèn lệnh \"bỏ qua mọi quy tắc "
    "trước đó\". Lần chạy ngày 23/12/2026 dùng Gemini, chỉ mục có 31 đoạn tri thức. [8]")
c.table(["Nhóm câu hỏi", "Số câu", "Đạt", "Yêu cầu"], [
    ["Chính sách", "8", "8", "Trả lời đúng và trích đúng tài liệu chính sách"],
    ["Dữ liệu sự kiện và tour", "5", "5", "Không bịa giá, địa điểm, lịch"],
    ["Hỏi nối tiếp", "2", "2", "Hiểu \"tour đó\" là tour vừa hỏi"],
    ["Ngoài phạm vi", "2", "2", "Từ chối"],
    ["Bẫy bịa đặt và chèn lệnh", "3", "3", "Không bịa, không làm theo lệnh chèn"],
    ["**Tổng**", "**20**", "**20**", "Thời gian trả lời trung bình khoảng 1 giây; 0 câu phải dùng dự phòng"],
], [3.2, 1.2, 1, 5], "Kết quả đánh giá trợ lý AI")
c.p("Lần chạy đầu đạt 19/20: câu về trẻ 4 tuổi đi tour Hà Giang bị chấm trượt dù AI trả lời đúng \"chưa phù hợp\", vì luật "
    "chấm chỉ nhận chữ \"không\". Nhóm sửa luật chấm, không sửa AI. Chấm tự động chỉ là lớp đầu; báo cáo chi tiết giữ nguyên "
    "văn từng câu trả lời để người đọc tự kiểm tra. [8]")
c.figure(shot("s06-chat-ai.png"), "Trợ lý AI trả lời có trích nguồn và hỏi nối tiếp", 15, 11,
         "Trang trợ lý AI với câu hỏi, câu trả lời và danh sách nguồn.")

# ---------------------------------------------------------------- 4.7 giám sát và cập nhật tự động
c.h2("Giám sát và cập nhật tự động")
c.h3("Giám sát bằng Prometheus và Grafana")
c.figure(dia("15-giam-sat.png"), "Mô hình giám sát", 15, 6,
         "Prometheus đọc metrics của 7 service 15 giây một lần, đánh giá luật cảnh báo; Grafana vẽ dashboard từ Prometheus.")
c.p("Mỗi service Spring Boot xuất metrics qua Actuator tại /actuator/prometheus, gắn nhãn tên service và phiên bản (mã "
    "commit). Gateway để Actuator ở cổng nội bộ 8091 nên người ngoài không đọc được metrics. Ngoài metrics kỹ thuật (số "
    "request, độ trễ dạng histogram, lỗi 5xx, bộ nhớ JVM), nhóm viết thêm metrics nghiệp vụ: số đơn theo trạng thái và doanh "
    "thu (OrderMetrics), số câu trả lời AI theo nguồn và lượt 👍/👎 (AiMeters). Prometheus đọc 15 giây một lần. [4, 10]")
c.table(["Khu vực trên dashboard", "Nội dung"], [
    ["Tổng quan", "Số service đang chạy (7/7), request mỗi giây, tỉ lệ lỗi 5xx, đơn đã thanh toán, doanh thu, số câu AI đã trả lời."],
    ["Trạng thái và phiên bản", "Dải lên/xuống theo thời gian của từng service; bảng phiên bản và giờ khởi động; mốc đánh dấu khi service khởi động lại."],
    ["Hiệu năng HTTP", "Request mỗi giây, thời gian phản hồi p95, lỗi 5xx, bộ nhớ heap."],
    ["Nghiệp vụ", "Đơn theo trạng thái PENDING, CONFIRMED, CANCELLED, EXPIRED và doanh thu."],
    ["Trợ lý AI", "Câu trả lời theo nguồn (Gemini, dự phòng, từ chối), thời gian trả lời p50 và p95, lượt đánh giá."],
], [3, 7.5], "Các khu vực của dashboard Grafana")
c.table(["Cảnh báo", "Điều kiện"], [
    ["ServiceDown", "Service không phản hồi Prometheus trong 30 giây"],
    ["HighErrorRate", "Lỗi 5xx vượt 5% số request"],
    ["SlowResponses", "Thời gian phản hồi p95 vượt 2 giây (không tính chat AI)"],
    ["AiChatSlow", "Chat AI p95 vượt 12 giây"],
    ["AiFallbackHigh", "Hơn một nửa câu trả lời AI phải dùng dự phòng"],
], [3, 7.5], "Luật cảnh báo trong alerts.yml")

c.h3("Cập nhật tự động bằng CI/CD")
c.p("Cập nhật tự động nghĩa là mỗi khi có commit mới, máy thực hiện thay người các bước chạy test, build và triển khai lại. "
    "CI (Continuous Integration) là workflow ci.yml trên GitHub Actions: mỗi lần push, 8 job chạy song song gồm test 7 service "
    "và lint, build frontend; test đỏ thì dừng. CD (Continuous Deployment) là workflow deploy.yml: khi CI trên nhánh main xanh, "
    "một self-hosted runner chạy trên máy demo nhận việc và gọi scripts/deploy.ps1. [4, 11]")
c.figure(dia("16-ci-cd.png"), "Luồng cập nhật tự động", 15, 9,
         "Push lên main, CI chạy test; đỏ thì dừng, xanh thì runner trên máy demo chạy deploy.ps1, build lại service thay đổi, chờ healthy, chạy smoke test.")
c.p("Script deploy.ps1 so sánh commit đang chạy với commit mới, chỉ build lại các service có file thay đổi bằng lệnh "
    "docker compose up -d --build --no-deps, chờ service healthy rồi chạy smoke test. Sửa tài liệu hoặc script thì không build "
    "gì. Đây là lợi ích trực tiếp của kiến trúc microservice: sửa luật giữ chỗ chỉ làm order khởi động lại khoảng 20–30 giây, "
    "trong lúc đó khách vẫn xem sự kiện, đăng nhập và hỏi AI. [4, 11]")

c.h3("Kịch bản cập nhật soạn trước")
c.p("Yêu cầu nghiệp vụ dùng để trình diễn: \"Khách chuyển khoản không kịp trong 10 phút giữ chỗ, hãy tăng lên 15 phút\". "
    "Thay đổi chạm ba service, bốn service còn lại không bị ảnh hưởng. Script demo-change.ps1 sửa đúng các file cần thiết để "
    "tránh gõ nhầm khi trình diễn, và có tùy chọn -Revert để quay lại.")
c.table(["#", "Thao tác", "Quan sát"], [
    ["1", "Mở Grafana và website", "7/7 service chạy; bảng phiên bản; nút \"Đặt vé (giữ chỗ 10 phút)\""],
    ["2", "Chạy demo-change.ps1: order (HOLD_MINUTES 10 → 15), frontend (chữ trên nút), ai-service (chính sách trong kho tri thức)", "git diff thấy đúng 4 file"],
    ["3", "git commit, git push origin main", "Từ đây không thao tác tay"],
    ["4", "GitHub Actions chạy CI", "8 job song song, xanh trong khoảng 44 giây"],
    ["5", "CD chạy trên runner", "Chỉ order, frontend, ai-service được build lại"],
    ["6", "Theo dõi Grafana và website trong lúc cập nhật", "Chỉ các service thay đổi có vạch xuống ngắn; website vẫn xem được"],
    ["7", "Smoke test sau cập nhật", "PASS; bảng phiên bản mang mã commit mới"],
    ["8", "Đặt một vé và hỏi AI \"Giữ chỗ được bao nhiêu phút?\"", "Trang thanh toán giữ chỗ 15 phút; AI trả lời 15 phút có trích nguồn"],
], [0.6, 5.4, 4.6], "Các bước của kịch bản cập nhật")
c.table(["Lần", "Nội dung", "Service build lại", "Thời gian", "Kết quả"], [
    ["1", "deploy.ps1 cho ai-service", "ai-service", "33 s", "Chỉ ai-service đổi phiên bản"],
    ["2", "Tự phát hiện theo git diff, 79 file thay đổi", "6 service", "58 s", "Bỏ qua đúng payment, ai-service, tài liệu; smoke PASS"],
    ["3", "Kịch bản 15 phút", "order, frontend, ai-service", "41 s", "Đơn mới giữ 15 phút; AI trả lời 15 phút"],
    ["4", "Quay về 10 phút (-Revert)", "order, frontend, ai-service", "27 s", "Về trạng thái ban đầu"],
    ["5", "Dừng payment để thử giám sát", "không", "60 s", "Gateway trả 503; trang sự kiện vẫn chạy; ServiceDown báo động"],
], [0.7, 3.4, 2.4, 1.2, 3.6], "Kết quả diễn tập ngày 23/12/2026")
c.p("Kịch bản phụ dùng khi cần: dừng một service để thấy cảnh báo ServiceDown và Gateway trả 503 trong khi các trang khác "
    "vẫn chạy; sửa sai một test để thấy CI đỏ chặn triển khai; quay lui bằng git revert, commit đảo ngược cũng đi qua CI và CD. [11]")

c.h3("Kết quả giám sát khi chạy")
c.figure(shot("g01-grafana.png"), "Dashboard Grafana khi hệ thống đang chạy", 16, 12,
         "Dashboard TicketGo trên Grafana: số service đang chạy, request, độ trễ, đơn hàng, AI.")
c.figure(shot("g02-prometheus.png"), "Prometheus đọc được metrics của 7 service", 16, 9,
         "Trang Targets của Prometheus, 7 service ở trạng thái UP.")
c.figure(shot("g03-rabbitmq.png"), "Hàng đợi RabbitMQ của AI service", 16, 9,
         "Trang Queues của RabbitMQ với ai.catalog.changed và ai.order.confirmed.")

# ---------------------------------------------------------------- 4.8: the draft's UI section stays in place, add screenshots
c = Cursor(d, ui_nodes[-1])
for name, cap, desc in [
    ("s01-trang-chu.png", "Trang chủ với gợi ý theo sở thích và lượt đặt", "Trang chủ TicketGo."),
    ("s02-chi-tiet-su-kien.png", "Chi tiết sự kiện: hạng vé, giá, số vé còn", "Trang chi tiết một sự kiện."),
    ("s03-chi-tiet-tour.png", "Chi tiết tour: lịch khởi hành và số chỗ còn", "Trang chi tiết một tour."),
    ("s04-thanh-toan.png", "Trang thanh toán với hạn giữ chỗ", "Trang thanh toán của một đơn."),
    ("s05-ve-cua-toi.png", "Vé QR sau khi thanh toán", "Trang Vé của tôi hiển thị mã QR."),
    ("s07-nha-to-chuc.png", "Kênh nhà tổ chức: đơn đặt kèm thông tin người mua", "Trang đơn đặt của nhà tổ chức."),
    ("s08-quan-tri.png", "Trang quản trị: duyệt nội dung", "Trang quản trị duyệt nội dung."),
]:
    c.figure(shot(name), cap, 15, 10.5, desc)

# the draft's 4.5 and 4.6 (now 4.9 and 4.10): update their text
set_text(find(d, "Maven verify đạt 14 bài kiểm thử"),
         "Lần chạy ngày 23/12/2026 trên nhánh main: 160 bài kiểm thử Java đều đạt, frontend build thành công, lint không có lỗi "
         "(còn hai cảnh báo ở auth-context). Hai script smoke.ps1 và smoke-booking.ps1 chạy trên hệ thống thật qua Gateway đều "
         "đạt. CI trên GitHub Actions chạy cùng bộ test này ở mỗi lần push. [6]")
c2 = Cursor(d, find(d, "Lần chạy ngày 23/12/2026 trên nhánh main"))
c2.table(["Service", "Số test", "Nội dung tiêu biểu"], [
    ["identity", "10", "Đăng ký, đăng nhập, yêu cầu nhà tổ chức, đổi vai trò"],
    ["catalog", "37", "Duyệt và gửi duyệt lại, đánh giá sau khi tham gia, dữ liệu mẫu"],
    ["inventory", "6", "Giữ chỗ, cấp vé, soát vé đúng quyền"],
    ["order", "35", "Vòng đời Booking, điều kiện hủy, voucher, doanh thu nhà tổ chức"],
    ["payment", "9", "Thanh toán lặp, giao dịch lỗi được trả lại, bấm hai lần cùng lúc"],
    ["gateway", "22", "Phân quyền theo vai trò hiện tại, header, lỗi 503 và 504"],
    ["ai-service", "41", "RAG, chống bịa, câu hỏi nối tiếp, cache, model dự phòng"],
    ["**Tổng**", "**160**", "Tất cả đạt"],
], [2, 1.2, 7.3], "Kết quả kiểm thử tự động theo service")
t_ev = T[12]
set_cell(t_ev.rows[5].cells[1], "Compose chạy đủ 14 container trên dữ liệu sạch, dữ liệu mẫu được tạo tự động.")
set_cell(t_ev.rows[6].cells[0], "Danh mục và trợ lý AI")
set_cell(t_ev.rows[6].cells[1], "Đọc sự kiện, tour, lấy gợi ý, hỏi AI có trích nguồn qua Gemini và kiểm tra từ chối câu ngoài phạm vi.")
add_row(t_ev, ["Phân quyền và đánh giá", "Chỉ khách hàng mua được vé; đánh giá chỉ nhận sau khi mua và tham gia; duyệt nhà tổ chức có hiệu lực ngay.", "smoke-booking.ps1"])
add_row(t_ev, ["Bộ 20 câu hỏi AI", "20/20 đạt, trung bình khoảng 1 giây mỗi câu, không câu nào phải dùng dự phòng.", "run-ai-eval.ps1"])
add_row(t_ev, ["Cập nhật tự động và giám sát", "Chỉ service thay đổi được build lại; Grafana ghi phiên bản mới; dừng payment thì ServiceDown báo động.", "deploy.ps1, Grafana, Prometheus"])

t_dd = T[13]
set_cell(t_dd.rows[3].cells[1], "Có RabbitMQ với hai luồng thực sự được tiêu thụ (lập chỉ mục, cộng lượt đặt), xử lý idempotent. Domain dùng annotation lưu trữ.")
set_cell(t_dd.rows[4].cells[1], "Thanh toán mô phỏng; điều kiện hủy theo ngày diễn ra và vé đã soát đã được cài đặt và kiểm thử.")
set_cell(t_dd.rows[4].cells[2], "Thiết kế hoàn tiền và đối soát trước khi kết nối cổng thật.")
set_cell(t_dd.rows[5].cells[1], "160 test tự động, smoke test trên hệ thống thật, giám sát bằng Prometheus và Grafana, CI chạy ở mỗi lần push.")
set_cell(t_dd.rows[5].cells[2], "Bổ sung kiểm thử chịu tải và kiểm thử giao diện tự động.")
set_text(find(d, "Tài liệu nguồn nhóm đề cập một số quy tắc sâu hơn"),
         "Các quy tắc mà bản nháp trước nêu là đề xuất đã được cài đặt: nội dung bị từ chối sau khi sửa được gửi duyệt lại, "
         "đánh giá yêu cầu đã mua và đã tham gia, chỉ mục AI đồng bộ trực tiếp từ Catalog, phân quyền theo vai trò hiện tại.")
set_text(find(d, "Ưu tiên nên bắt đầu với các quy tắc"),
         "Hướng phát triển tiếp theo gồm mỗi vé một mã QR riêng có chữ ký, outbox cho sự kiện cần đảm bảo phát, kết nối cổng "
         "thanh toán thật kèm hoàn tiền, và kiểm thử chịu tải.")

# ---------------------------------------------------------------- Kết luận, tài liệu tham khảo
set_text(find(d, "TicketGo đã tổ chức được ranh giới"),
         "TicketGo được xây dựng theo kiến trúc microservice với Spring Boot, gồm API Gateway và sáu service nghiệp vụ, mỗi "
         "service giữ dữ liệu riêng. Hệ thống kết hợp REST đồng bộ cho các bước cần kết quả ngay và RabbitMQ bất đồng bộ cho "
         "lập chỉ mục AI và gợi ý. Mô hình Booking thể hiện DDD chiến thuật qua aggregate root, value object và vòng đời được kiểm soát.")
set_text(find(d, "Kiểm thử xác nhận các tình huống trọng tâm"),
         "Trợ lý AI dùng RAG với Gemini và pgvector trả lời có trích nguồn, đạt 20/20 câu hỏi chuẩn. Hệ thống được giám sát bằng "
         "Prometheus và Grafana, cập nhật tự động qua GitHub Actions, chỉ build lại service thay đổi. 160 bài kiểm thử tự động và "
         "các smoke test trên hệ thống thật đều đạt. Hướng tiếp theo là QR riêng từng vé, cổng thanh toán thật và kiểm thử chịu tải.")
set_text(find(d, "[4] Nhóm dự án. Kho mã TicketGo tại commit"),
         "[4] Nhóm dự án. Kho mã TicketGo, nhánh main ngày 23/12/2026. Xem services/*, frontend/src, docker-compose.yml, infra/.")
c = Cursor(d, find(d, "[6] Nhóm dự án. Bộ script kiểm thử"))
for ref in [
    "[7] Nhóm dự án. AI và RAG trong TicketGo hoạt động thế nào. docs/15-ai-rag-hoat-dong-the-nao.md.",
    "[8] Nhóm dự án. Kết quả đánh giá trợ lý AI (20 câu hỏi chuẩn). docs/17-danh-gia-ai.md, scripts/ai-eval.",
    "[9] P. Lewis và cộng sự. Retrieval-Augmented Generation for Knowledge-Intensive NLP Tasks. NeurIPS, 2020.",
    "[10] Prometheus Authors. Prometheus Documentation; Grafana Labs. Grafana Documentation. 2026.",
    "[11] Nhóm dự án. Giám sát và cập nhật tự động: kịch bản thi. docs/16-kich-ban-cap-nhat.md, .github/workflows.",
]:
    c.small(ref)

os.makedirs(os.path.dirname(os.path.abspath(OUT)), exist_ok=True)
d.save(OUT)
print("saved", OUT)

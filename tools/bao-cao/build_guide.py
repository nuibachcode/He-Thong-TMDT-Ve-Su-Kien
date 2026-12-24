"""Installation guide for the TicketGo submission (Word)."""
import sys
import docx
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Pt, RGBColor

OUT = sys.argv[1]
d = docx.Document()
sec = d.sections[0]
sec.page_width, sec.page_height = Cm(21), Cm(29.7)
sec.left_margin, sec.right_margin, sec.top_margin, sec.bottom_margin = Cm(3), Cm(2), Cm(2), Cm(2)

st = d.styles["Normal"]
st.font.name = "Times New Roman"; st.font.size = Pt(13)
st.element.rPr.rFonts.set(qn("w:eastAsia"), "Times New Roman")
st.paragraph_format.space_after = Pt(6); st.paragraph_format.line_spacing = 1.2
for name, size in (("Heading 1", 15), ("Heading 2", 13.5)):
    h = d.styles[name]; h.font.name = "Times New Roman"; h.font.size = Pt(size); h.font.bold = True
    h.font.color.rgb = RGBColor(0x1F, 0x3A, 0x5F)
    rf = h.element.rPr.rFonts
    for a in ("w:asciiTheme", "w:hAnsiTheme", "w:eastAsiaTheme", "w:cstheme"):
        rf.attrib.pop(qn(a), None)
    rf.set(qn("w:eastAsia"), "Times New Roman")
    h.paragraph_format.space_before = Pt(12); h.paragraph_format.space_after = Pt(6); h.paragraph_format.keep_with_next = True


def p(text, bold=False, italic=False, align=None, size=None):
    par = d.add_paragraph()
    parts = text.split("**")
    for i, t in enumerate(parts):
        if t:
            r = par.add_run(t); r.bold = bold or i % 2 == 1; r.italic = italic
            if size: r.font.size = Pt(size)
    if align: par.alignment = align
    return par


def code(*lines):
    par = d.add_paragraph()
    par.paragraph_format.left_indent = Cm(0.5)
    pPr = par._p.get_or_add_pPr()
    shd = OxmlElement("w:shd"); shd.set(qn("w:val"), "clear"); shd.set(qn("w:fill"), "F2F4F7"); pPr.append(shd)
    for i, line in enumerate(lines):
        r = par.add_run(line); r.font.name = "Consolas"; r.font.size = Pt(10.5)
        r._r.rPr.rFonts.set(qn("w:eastAsia"), "Consolas")
        if i < len(lines) - 1: r.add_break()


def table(headers, rows, widths):
    t = d.add_table(rows=1, cols=len(headers)); t.style = "Table Grid"; t.alignment = WD_TABLE_ALIGNMENT.CENTER
    for i, h in enumerate(headers):
        c = t.rows[0].cells[i]; c.text = ""; r = c.paragraphs[0].add_run(h); r.bold = True
        c.paragraphs[0].paragraph_format.keep_with_next = True
        tcPr = c._tc.get_or_add_tcPr(); shd = OxmlElement("w:shd"); shd.set(qn("w:val"), "clear"); shd.set(qn("w:fill"), "E5EAF0"); tcPr.append(shd)
    for row in rows:
        cells = t.add_row().cells
        for i, v in enumerate(row):
            cells[i].text = ""
            parts = str(v).split("**")
            for k, s in enumerate(parts):
                if s: rr = cells[i].paragraphs[0].add_run(s); rr.bold = k % 2 == 1
    for row in t.rows:
        for i, w in enumerate(widths):
            row.cells[i].width = Cm(w)
            for par in row.cells[i].paragraphs:
                par.paragraph_format.space_after = Pt(2)
                for r in par.runs: r.font.size = Pt(11.5)
    d.add_paragraph().paragraph_format.space_after = Pt(0)


p("TRƯỜNG CÔNG NGHỆ THÔNG TIN VÀ TRUYỀN THÔNG – ĐẠI HỌC CÔNG NGHIỆP HÀ NỘI", True, align=WD_ALIGN_PARAGRAPH.CENTER, size=12)
p("HƯỚNG DẪN CÀI ĐẶT VÀ CHẠY CHƯƠNG TRÌNH", True, align=WD_ALIGN_PARAGRAPH.CENTER, size=16)
p("TicketGo – Hệ thống thương mại điện tử bán vé sự kiện, tour du lịch theo kiến trúc Microservices tích hợp trợ lý AI/RAG",
  italic=True, align=WD_ALIGN_PARAGRAPH.CENTER)
p("Học phần Lập trình Web bằng Java – Nhóm 11 – GVHD: Hà Mạnh Đào", align=WD_ALIGN_PARAGRAPH.CENTER, size=12)

d.add_heading("1. Yêu cầu máy", 1)
table(["Thành phần", "Yêu cầu"], [
    ["Hệ điều hành", "Windows 10 hoặc 11, 64 bit"],
    ["Docker Desktop", "Bản 4.x trở lên, dùng WSL 2, đang chạy (biểu tượng cá voi ở khay hệ thống)"],
    ["Bộ nhớ", "RAM tối thiểu 8 GB (khuyến nghị 16 GB); ổ đĩa trống khoảng 10 GB"],
    ["Internet", "Cần ở lần chạy đầu để tải image và thư viện; cần khi dùng Gemini. Chế độ AI mock chạy không cần Internet sau khi đã build"],
    ["Cổng còn trống", "5173 (web), 8080 (API Gateway), 3000 (Grafana), 9090 (Prometheus), 15672 (RabbitMQ), 5432, 27017, 6379, 5672"],
], [3.5, 12.5])
p("Không cần cài Java, Maven hay Node.js: mọi service được build bên trong Docker.")

d.add_heading("2. Nội dung thư mục nộp", 1)
table(["Thư mục", "Nội dung"], [
    ["1-ma-nguon", "Mã nguồn: 7 service Spring Boot (services/), frontend React (frontend/), cấu hình Docker Compose, giám sát (infra/), script (scripts/), tài liệu (docs/)"],
    ["2-co-so-du-lieu", "Bản xuất CSDL: TicketGo_postgres_full.sql (5 database PostgreSQL, mỗi service một database) và TicketGo_mongo.archive.gz (2 database MongoDB)"],
    ["3-bao-cao", "Báo cáo cuối kỳ (.docx và .pdf)"],
    ["4-phan-tich-thiet-ke", "Sơ đồ UML, kiến trúc (ảnh và file nguồn Mermaid), báo cáo phân tích thiết kế DDD-UML, tài liệu kiến trúc"],
    ["5-huong-dan-cai-dat", "Tài liệu này"],
], [4.6, 11.4])

d.add_heading("3. Cài đặt và chạy", 1)
d.add_heading("Bước 1. Chép mã nguồn", 2)
p("Chép thư mục 1-ma-nguon ra một đường dẫn ngắn, không dấu, ví dụ D:\\ticketgo. Mở PowerShell tại thư mục đó.")
d.add_heading("Bước 2. Tạo file cấu hình .env", 2)
code("Copy-Item .env.example .env")
p("File .env.example đã có sẵn giá trị chạy được. Bài nộp **không** kèm khóa Gemini của nhóm vì lý do bảo mật.")
d.add_heading("Bước 3. Chọn chế độ AI", 2)
table(["Chế độ", "Cấu hình trong .env", "Kết quả"], [
    ["mock (mặc định)", "AI_PROVIDER=mock", "Chạy không cần khóa; AI tìm theo từ khóa và trả lời bằng câu trích từ tài liệu, vẫn có trích nguồn"],
    ["gemini (đầy đủ)", "AI_PROVIDER=gemini\nGEMINI_API_KEY=<khóa lấy tại aistudio.google.com>\nAI_REINDEX_ON_START=true", "AI dùng Gemini để tạo embedding và sinh câu trả lời như khi nhóm trình bày"],
], [3, 6.5, 6.5])
d.add_heading("Bước 4. Build và chạy toàn bộ hệ thống", 2)
code("docker compose up -d --build")
p("Lần đầu mất khoảng 10–20 phút (tải image, build 7 service Java và frontend). Các lần sau chỉ vài chục giây.")
d.add_heading("Bước 5. Kiểm tra các container", 2)
code("docker compose ps")
p("Đủ 14 container ở trạng thái Up; các service có healthcheck chuyển sang (healthy) sau khoảng 1–2 phút. Khi cơ sở dữ liệu "
  "còn trống, hệ thống tự tạo dữ liệu mẫu: 22 sự kiện, 14 tour, 130 đơn lịch sử, 48 đánh giá.")
d.add_heading("Bước 6. Mở ứng dụng", 2)
table(["Thành phần", "Địa chỉ", "Đăng nhập"], [
    ["Website TicketGo", "http://localhost:5173", "Tài khoản ở mục 4"],
    ["API Gateway", "http://localhost:8080/api/health", "–"],
    ["Grafana (giám sát)", "http://localhost:3000", "Xem không cần đăng nhập; sửa: admin / admin123"],
    ["Prometheus", "http://localhost:9090/targets", "–"],
    ["RabbitMQ", "http://localhost:15672", "tmdt / tmdt123"],
], [4, 6, 6])

d.add_heading("4. Tài khoản dùng thử", 1)
table(["Email", "Mật khẩu", "Vai trò"], [
    ["customer@demo.vn", "User@12345", "Khách hàng"],
    ["organizer@demo.vn", "Org@12345", "Nhà tổ chức"],
    ["admin@demo.vn", "Admin@123", "Quản trị viên"],
    ["doitac@demo.vn", "Partner@123", "Khách hàng có yêu cầu làm nhà tổ chức đang chờ duyệt"],
    ["saigonlive@demo.vn, vietxanh@demo.vn", "Org@12345", "Nhà tổ chức khác"],
    ["minhanh.nguyen@demo.vn và 10 khách khác", "User@12345", "Khách hàng có lịch sử mua và đánh giá"],
], [6.5, 3, 6.5])
p("Voucher: WELCOME10 (giảm 10%, tối đa 300.000đ), TOUR500 (giảm 500.000đ cho tour), HETHONG (mã đã hết hạn, dùng để thử lỗi). "
  "Thanh toán là cổng mô phỏng, không trừ tiền thật.")

d.add_heading("5. Khôi phục cơ sở dữ liệu đã nộp (tùy chọn)", 1)
p("Không bắt buộc: nếu bỏ qua bước này, hệ thống tự tạo dữ liệu mẫu giống bản đã nộp. Muốn dùng đúng bản xuất trong thư mục "
  "2-co-so-du-lieu, chạy trên một hệ thống chưa có dữ liệu:")
code("docker compose up -d postgres mongo",
     "cd <đường dẫn tới 2-co-so-du-lieu>",
     "docker cp TicketGo_postgres_full.sql ticketgo-postgres:/tmp/full.sql",
     "docker exec ticketgo-postgres psql -U tmdt -d postgres -f /tmp/full.sql",
     "docker cp TicketGo_mongo.archive.gz ticketgo-mongo:/tmp/mongo.gz",
     "docker exec ticketgo-mongo mongorestore --drop --gzip --archive=/tmp/mongo.gz",
     "cd <đường dẫn tới 1-ma-nguon>",
     "docker compose up -d --build")
p("Xuất lại CSDL khi hệ thống đang chạy: powershell -ExecutionPolicy Bypass -File scripts\\export-db.ps1 -Out database")

d.add_heading("6. Kiểm tra nhanh", 1)
table(["Lệnh (chạy tại thư mục mã nguồn)", "Kiểm tra"], [
    ["powershell -ExecutionPolicy Bypass -File scripts\\smoke.ps1", "Gateway, danh mục, gợi ý, trợ lý AI và từ chối câu ngoài phạm vi"],
    ["powershell -ExecutionPolicy Bypass -File scripts\\smoke-booking.ps1", "Luồng đặt vé, thanh toán, QR, soát vé, phân quyền, tranh vé cuối (tạo thêm dữ liệu thử)"],
    ["powershell -ExecutionPolicy Bypass -File scripts\\ai-eval\\run-ai-eval.ps1", "Chấm trợ lý AI bằng 20 câu hỏi chuẩn (cần chế độ gemini)"],
    ["cd services\\order; mvn test", "Test tự động của một service (cần JDK 21 và Maven nếu chạy ngoài Docker)"],
], [8.5, 7.5])

d.add_heading("7. Giám sát và cập nhật tự động", 1)
p("Grafana có dashboard \"TicketGo - Giám sát hệ thống\": số service đang chạy, request, độ trễ, lỗi, đơn hàng, doanh thu và "
  "trợ lý AI. Cập nhật một service sau khi sửa mã:")
code("powershell -ExecutionPolicy Bypass -File scripts\\deploy.ps1 -NoPull -Services order -Smoke")
p("Quy trình CI/CD trên GitHub Actions và kịch bản cập nhật dùng khi thi được mô tả trong docs\\16-kich-ban-cap-nhat.md.")

d.add_heading("8. Dừng hệ thống", 1)
code("docker compose down        # dừng, giữ dữ liệu",
     "docker compose down -v     # dừng và XÓA toàn bộ dữ liệu; lần chạy sau tạo lại dữ liệu mẫu")

d.add_heading("9. Lỗi thường gặp", 1)
table(["Hiện tượng", "Cách xử lý"], [
    ["\"port is already allocated\"", "Cổng đang bị chương trình khác dùng. Đổi cổng trong .env (FRONTEND_PORT, GATEWAY_PORT, GRAFANA_PORT...) rồi chạy lại docker compose up -d"],
    ["\"Cannot connect to the Docker daemon\"", "Mở Docker Desktop và chờ đến khi báo Engine running"],
    ["Build lỗi do tải thư viện", "Kiểm tra Internet rồi chạy lại docker compose up -d --build; Docker dùng lại các bước đã build"],
    ["Web báo \"Dịch vụ đang khởi động hoặc cập nhật\"", "Service vừa khởi động; chờ 30–60 giây rồi tải lại trang"],
    ["AI trả lời ngắn, chỉ trích câu", "Đang ở chế độ mock hoặc khóa Gemini sai, hết hạn mức. Kiểm tra http://localhost:8080/api/ai/health"],
    ["PowerShell chặn chạy script", "Dùng đúng cú pháp powershell -ExecutionPolicy Bypass -File <script>"],
    ["Máy chậm, container tự tắt", "Tăng bộ nhớ cho Docker Desktop (Settings → Resources) hoặc đóng bớt ứng dụng"],
], [5.5, 10.5])

import os
os.makedirs(os.path.dirname(os.path.abspath(OUT)), exist_ok=True)
d.save(OUT)
print("saved", OUT)

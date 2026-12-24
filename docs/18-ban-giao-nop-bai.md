# 18. Bàn giao: hoàn thành bài nộp lần 2

Cập nhật ngày 24/12/2026. Tài liệu này dành cho thành viên nhận làm nốt phần nộp bài.

**Hạn:** trước **17h ngày 24/12/2026**, nộp theo link cũ, file nén `Nhom11-lan2.rar`. Thầy viết "Nhõm-lan2.rar"; nhóm hiểu là `Nhom11-lan2.rar`, nếu ai biết rõ hơn thì đổi theo. **Bản cứng** mang nộp hôm thi 26/12, trước giờ thi.

Thầy yêu cầu nộp đủ: code, CSDL, báo cáo dạng .docx và .pdf, các file phân tích thiết kế hệ thống, hướng dẫn cài đặt và chạy chương trình.

## 1. Đã xong

| Phần | Trạng thái | Ở đâu |
|---|---|---|
| Code | Toàn bộ trên `main`. 160 test Java đạt, frontend build đạt, lint 0 lỗi, `smoke.ps1` và `smoke-booking.ps1` đạt (23/12) | repo |
| AI/RAG | Chạy bằng Gemini thật; 20/20 câu hỏi chuẩn | [docs/17](17-danh-gia-ai.md) |
| Giám sát, cập nhật tự động | Prometheus, Grafana, CI/CD, kịch bản thi | [docs/16](16-kich-ban-cap-nhat.md) |
| Xuất, khôi phục CSDL | Script mới, đã thử khôi phục vào container riêng, số liệu khớp | `scripts/export-db.ps1`, `scripts/import-db.ps1` |
| Báo cáo | **Bản nháp** 7 chương, khoảng 43 trang, **còn thiếu 12 ảnh chụp** (chỗ trống ghi `[Chèn hình: ...]`) | dựng bằng `tools/bao-cao/build.py` |
| Sơ đồ mới cho báo cáo | 6 sơ đồ: truyền thông, Gateway, RAG (2), giám sát, CI/CD; có file nguồn Mermaid | `docs/so-do/` |
| Hướng dẫn cài đặt | 4 trang, docx + pdf | dựng bằng `tools/bao-cao/build_guide.py` |

Nội dung báo cáo mới: chương 1–3 giữ bài nhóm viết (đã sửa câu cũ) và thêm bảng yêu cầu chức năng, phi chức năng, ma trận phân quyền; chương 4 kiến trúc microservice, API Gateway, các cơ chế truyền thông; chương 5 AI và RAG; chương 6 giám sát và cập nhật tự động; chương 7 chạy mô phỏng và kết quả.

**File không có trên git, Nui gửi trực tiếp** (Zalo hoặc Drive):

- `docs/Bao-cao-cuoi-ky-Nhom11.docx`: bản gốc nhóm viết, là đầu vào của `build.py`. Đặt vào đúng `docs/` của repo.
- Thư mục `Nhom11-lan2-lam-viec` trên máy Nui: CSDL đã xuất sạch, bản nháp báo cáo, thư mục phân tích thiết kế, hướng dẫn cài đặt đã dựng sẵn.

## 2. Việc còn lại (theo thứ tự)

Cần: Windows, Docker Desktop, Microsoft Word, Python 3 với `pip install python-docx pillow pywin32`.

### Bước 1. Chạy hệ thống với dữ liệu sạch

```powershell
Copy-Item .env.example .env        # nếu chưa có; muốn AI dùng Gemini thì điền GEMINI_API_KEY, AI_PROVIDER=gemini
docker compose down -v             # xoá dữ liệu cũ, để hệ thống tự tạo lại dữ liệu mẫu sạch
docker compose up -d --build
docker compose ps                  # chờ 14 container Up, các service (healthy)
```

**Không chạy `smoke-booking.ps1` trước khi chụp ảnh và xuất CSDL**: script này tạo sự kiện, voucher, đơn thử làm bẩn dữ liệu.

### Bước 2. Xuất CSDL

Nếu Nui đã gửi thư mục `2-co-so-du-lieu` thì dùng luôn. Nếu không:

```powershell
powershell -ExecutionPolicy Bypass -File scripts/export-db.ps1 -Out database
```

### Bước 3. Chụp 12 ảnh

Lưu PNG vào thư mục `anh-chup/` ở gốc repo (đã nằm trong `.gitignore`), **đúng tên file** dưới đây. Trình duyệt rộng khoảng 1366 px, chụp phần nội dung trang (không cần thanh địa chỉ).

| Tên file | Chụp gì | Tài khoản |
|---|---|---|
| `s01-trang-chu.png` | Trang chủ có mục gợi ý | khách hàng |
| `s02-chi-tiet-su-kien.png` | Chi tiết một sự kiện: hạng vé, giá, số vé còn | khách hàng |
| `s03-chi-tiet-tour.png` | Chi tiết một tour: lịch khởi hành, số chỗ còn | khách hàng |
| `s04-thanh-toan.png` | Trang thanh toán của một đơn vừa đặt (thấy hạn giữ chỗ) | khách hàng |
| `s05-ve-cua-toi.png` | "Vé của tôi" đang mở mã QR của đơn đã thanh toán | khách hàng |
| `s06-chat-ai.png` | Trợ lý AI: hỏi "Tour Sa Pa giá bao nhiêu?" rồi "Tour đó khởi hành ngày nào?", thấy câu trả lời và nguồn | khách hàng |
| `s07-nha-to-chuc.png` | Kênh nhà tổ chức, danh sách đơn đặt kèm thông tin người mua | organizer@demo.vn |
| `s08-quan-tri.png` | Trang quản trị, tab duyệt nội dung | admin@demo.vn |
| `g01-grafana.png` | http://localhost:3000, dashboard TicketGo (7/7 service) | – |
| `g02-prometheus.png` | http://localhost:9090/targets, 7 service UP | – |
| `g03-rabbitmq.png` | http://localhost:15672 → tab Queues, thấy `ai.catalog.changed`, `ai.order.confirmed` | tmdt / tmdt123 |
| `t01-docker-ps.png` | Cửa sổ PowerShell sau lệnh `docker compose ps` (14 container) | – |

Tài khoản khách hàng: `customer@demo.vn` / `User@12345`. Đặt một vé và thanh toán bằng Ví TicketGo để có ảnh s04, s05 (đơn này được tính vào dữ liệu, chụp sau bước 2 là được).

### Bước 4. Dựng báo cáo hoàn chỉnh

Tại gốc repo (Word phải đóng file báo cáo):

```powershell
python tools/bao-cao/build.py docs/Bao-cao-cuoi-ky-Nhom11.docx bao-cao-out/Bao-cao-cuoi-ky-Nhom11.docx docs/so-do anh-chup
python tools/bao-cao/finalize.py bao-cao-out/Bao-cao-cuoi-ky-Nhom11.docx bao-cao-out/Bao-cao-cuoi-ky-Nhom11.pdf
```

`build.py` đọc bản gốc của nhóm, sửa và chèn nội dung bằng chính style của bản gốc. `finalize.py` mở một Word riêng (không đụng cửa sổ Word đang mở), cập nhật mục lục, danh mục hình, số bảng, số hình rồi xuất PDF. Ảnh nào thiếu sẽ hiện `[Chèn hình: tên-file]` trong báo cáo: tìm chữ này trong PDF để chắc không sót.

Muốn sửa câu chữ: sửa trong `build.py` rồi chạy lại hai lệnh, hoặc sửa thẳng file .docx đầu ra bằng Word (khi đó không chạy lại `build.py` nữa, kẻo mất phần sửa tay).

### Bước 5. Hướng dẫn cài đặt

```powershell
python tools/bao-cao/build_guide.py bao-cao-out/Huong-dan-cai-dat-TicketGo.docx
python tools/bao-cao/finalize.py bao-cao-out/Huong-dan-cai-dat-TicketGo.docx bao-cao-out/Huong-dan-cai-dat-TicketGo.pdf
```

### Bước 6. Gom thư mục nộp `Nhom11-lan2/`

| Thư mục | Nội dung |
|---|---|
| `1-ma-nguon/` | Bản sao repo, **bỏ**: `.env` (chứa key Gemini), `.git`, `node_modules`, `target`, `frontend/dist`, `.claude`, `Nhóm 6/`, `docs/*.docx`, `bao-cao-out/`, `anh-chup/`, `database/` |
| `2-co-so-du-lieu/` | Kết quả bước 2 (`postgres/*.sql`, `mongo/*.archive.gz`, `mongo-json/`) |
| `3-bao-cao/` | Báo cáo .docx và .pdf (bước 4) |
| `4-phan-tich-thiet-ke/` | `docs/so-do/` (ảnh + .mmd), ảnh UML trích từ báo cáo, `docs/Bao-cao-DDD-UML-TicketGo.docx` + PDF, `docs/09`, `15`, `16`, `17` |
| `5-huong-dan-cai-dat/` | Kết quả bước 5 |

Chép mã nguồn nhanh, tự bỏ các thư mục không cần:

```powershell
robocopy . ..\Nhom11-lan2\1-ma-nguon /E /XD .git node_modules target dist .claude "Nhóm 6" bao-cao-out anh-chup database /XF .env "Bao-cao-*.docx"
```

Sau đó **kiểm tra lại không có file `.env`** trong `1-ma-nguon` (chỉ được có `.env.example`).

### Bước 7. Nén, thử, nộp

1. Nén `Nhom11-lan2/` thành `Nhom11-lan2.rar`.
2. Giải nén thử ra thư mục khác, làm theo hướng dẫn cài đặt (dừng hệ thống đang chạy trước bằng `docker compose down`, không dùng `-v`), mở được http://localhost:5173 là đạt.
3. Nộp theo link cũ trước 17h.

## 3. Để sau ngày nộp (trước thi 26/12)

- Cài self-hosted runner trên laptop mang đi thi và diễn tập trọn luồng push → CI → CD ít nhất 2 lần ([docs/16](16-kich-ban-cap-nhat.md) mục 4–5).
- In bản cứng báo cáo từ file PDF.
- Sáng hôm thi: `docker compose down -v` rồi `docker compose up -d` để có dữ liệu sạch.

## 4. Vẽ lại sơ đồ (chỉ khi cần sửa)

Sửa file `.mmd` trong `docs/so-do/`, rồi trong thư mục đó:

```powershell
npm install mermaid@11
node render.mjs . out      # ảnh PNG ra docs/so-do/out, chép đè vào docs/so-do/
```

Script dùng Microsoft Edge chạy ẩn để vẽ. Giữ sơ đồ hẹp (dưới khoảng 1.000 px) để in ra chữ còn đọc được.

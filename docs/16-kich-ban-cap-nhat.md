# 16. Giám sát và cập nhật tự động: giải thích, cài đặt, kịch bản thi

Tài liệu này phục vụ phần "hệ thống chạy, cập nhật tự động, công cụ giám sát, kịch bản cập nhật soạn trước" mà thầy yêu cầu khi thi.

## 1. Hiểu nhanh trong 2 phút

**Vấn đề.** Không có cập nhật tự động thì mỗi lần sửa code, người vận hành phải tự làm: chạy test, build lại, tắt hệ thống rồi bật lại. Trong lúc đó website ngừng phục vụ. Làm tay thì dễ quên bước, ví dụ quên chạy test.

**Cập nhật tự động (CI/CD)** là để máy làm thay các bước đó mỗi khi có commit mới:

| Khái niệm | Trong TicketGo | Ví dụ đời thường |
|---|---|---|
| **CI** (Continuous Integration) | `.github/workflows/ci.yml`: mỗi lần push, máy của GitHub chạy test 7 service (160 test) và build frontend. Test đỏ thì dừng. | Bộ phận kiểm tra chất lượng: hàng lỗi không được xuất kho. |
| **CD** (Continuous Deployment) | `.github/workflows/deploy.yml`: CI trên nhánh `main` xanh thì tự cập nhật máy demo. | Xe giao hàng tự chở hàng đạt chuẩn ra cửa hàng. |
| **Self-hosted runner** | Chương trình nhỏ của GitHub chạy trên laptop demo, chờ lệnh "deploy" rồi chạy `scripts/deploy.ps1`. | Nhân viên trực ở cửa hàng nhận hàng. |
| **Cập nhật từng service** | Script so sánh commit cũ và mới, chỉ build lại service có file thay đổi (`docker compose up -d --build --no-deps <service>`). | Thay một bóng đèn hỏng, không cắt điện cả toà nhà. |
| **Giám sát** | Prometheus 15 giây/lần đọc `/actuator/prometheus` của từng service; Grafana vẽ dashboard; luật cảnh báo trong `infra/monitoring/alerts.yml`. | Camera và đồng hồ đo điện của toà nhà. |
| **Phiên bản** | Mã commit ngắn (vd `a1b2c3d`) được gắn vào mọi metrics (`version`) và hiện ở chân trang website. | Số lô hàng in trên bao bì. |

**Vì sao microservice có lợi khi cập nhật:** sửa luật giữ chỗ thì chỉ `order` khởi động lại (khoảng 20–30 giây). Trong lúc đó khách vẫn xem sự kiện (catalog), đăng nhập (identity) và hỏi AI bình thường. Grafana cho thấy rõ: chỉ một dòng đỏ ngắn, các dòng khác xanh liên tục.

## 2. Luồng cập nhật

```mermaid
flowchart LR
    Dev[Nui sửa code<br/>git push main] --> GH[GitHub]
    GH --> CI[CI: test 7 service<br/>+ build frontend]
    CI -- đỏ --> Stop[Dừng, máy demo<br/>giữ bản cũ]
    CI -- xanh --> CD[CD: deploy.yml]
    CD --> Runner[Runner trên laptop demo]
    Runner --> Script[scripts/deploy.ps1<br/>git pull, so sánh commit]
    Script --> Build[Chỉ build lại<br/>service thay đổi]
    Build --> Health[Chờ healthy<br/>+ smoke test]
    Health --> Graf[Grafana: phiên bản mới,<br/>mốc khởi động lại]
```

Bảng ánh xạ thư mục sang service mà `deploy.ps1` dùng:

| File thay đổi | Service được build lại |
|---|---|
| `services/identity/**`, `catalog`, `inventory`, `order`, `payment`, `gateway` | service cùng tên |
| `services/ai/**` | `ai-service` |
| `frontend/**` | `frontend` |
| `infra/monitoring/**` | khởi động lại Prometheus, Grafana (không build) |
| `docker-compose.yml`, `infra/postgres/**` | toàn bộ hệ thống |
| `docs/**`, `scripts/**`, `README.md` | không build gì |

## 3. Địa chỉ giám sát

| Công cụ | Địa chỉ | Đăng nhập |
|---|---|---|
| Grafana, dashboard "TicketGo - Giám sát hệ thống" | http://localhost:3000 | Xem không cần đăng nhập; sửa: `admin` / `admin123` (đổi bằng `GRAFANA_ADMIN_PASSWORD` trong `.env`) |
| Prometheus (targets, cảnh báo) | http://localhost:9090/targets, http://localhost:9090/alerts | không cần |

Các panel trên dashboard:

- **Tổng quan:** số service đang chạy (7/7), request/giây, tỉ lệ lỗi 5xx, đơn đã thanh toán, doanh thu, số câu AI đã trả lời.
- **Trạng thái và phiên bản:** dải UP/DOWN theo thời gian của từng service, và bảng phiên bản kèm giờ khởi động. Dashboard có lớp đánh dấu (annotation) màu cam "Service khởi động lại (deploy)".
- **Hiệu năng HTTP:** request/giây, thời gian phản hồi p95 (không tính chat AI), lỗi 5xx, bộ nhớ heap JVM.
- **Nghiệp vụ:** booking theo trạng thái (PENDING, CONFIRMED, CANCELLED, EXPIRED) và doanh thu. Hai chỉ số này đọc từ `order_db` qua metrics tự viết (`OrderMetrics`).
- **Trợ lý AI:** câu trả lời theo nguồn (gemini, dự phòng, từ chối ngoài phạm vi), thời gian trả lời p50/p95, lượt 👍/👎 (`AiMeters`).

Dashboard được sinh từ `infra/monitoring/grafana/gen_dashboard.py`. Muốn sửa panel thì sửa script rồi chạy lại; Grafana tự nạp sau khoảng 10 giây.

Cảnh báo có sẵn: `ServiceDown` (service không phản hồi 30 giây), `HighErrorRate` (lỗi 5xx > 5%), `SlowResponses` (p95 > 2 giây, không tính chat AI), `AiChatSlow` (chat AI p95 > 12 giây, vì gọi Gemini vốn mất vài giây), `AiFallbackHigh` (hơn nửa câu trả lời AI phải dùng dự phòng).

Metrics của các service chỉ đọc được trong mạng Docker nội bộ. Gateway để actuator ở cổng riêng 8091, nên `http://localhost:8080/actuator/prometheus` trả 404 (người ngoài không đọc được).

## 4. Chuẩn bị một lần (trước ngày thi)

Làm trên chính laptop sẽ mang đi thi.

1. **Gộp code vào `main`.** Workflow CD chỉ chạy khi file workflow đã nằm trên nhánh mặc định.
2. **Tạo thư mục demo** riêng, tách khỏi thư mục đang code. Như vậy runner kéo code về đúng nơi chạy hệ thống:
   ```powershell
   git clone https://github.com/nuibachcode/He-Thong-TMDT-Ve-Su-Kien.git D:\ticketgo-demo
   Copy-Item <thư mục đang code>\.env D:\ticketgo-demo\.env
   cd <thư mục đang code>; docker compose down          # KHÔNG dùng -v để giữ dữ liệu
   cd D:\ticketgo-demo; powershell -ExecutionPolicy Bypass -File scripts\deploy.ps1
   ```
   Lần chạy đầu build toàn bộ và ghi commit hiện tại vào `.deploy\last-deployed`. Project Docker vẫn tên `ticketgo`, nên dữ liệu cũ (volume) được dùng tiếp.
   Nếu để thư mục demo ở chỗ khác, vào GitHub → Settings → Secrets and variables → Actions → Variables, tạo biến `TICKETGO_DEPLOY_DIR` trỏ tới thư mục đó.
3. **Cài runner:**
   - Vào GitHub repo → Settings → Actions → Runners → New self-hosted runner → Windows x64. Làm theo lệnh trên trang đó trong thư mục `C:\actions-runner`, không đặt trong repo.
   - Khi chạy `config.cmd`, thêm `--labels ticketgo`. Câu hỏi "run as service?" chọn **N**, vì service Windows chạy bằng tài khoản hệ thống, không gọi được Docker Desktop.
   - Mở runner bằng `C:\actions-runner\run.cmd` và để cửa sổ này mở suốt buổi thi. Trên GitHub, runner phải hiện "Idle" màu xanh.
4. **An toàn khi repo công khai:**
   - Vào Settings → Actions → General → "Fork pull request workflows", chọn "Require approval for all external contributors". Như vậy người lạ không chạy được code trên laptop qua pull request.
   - Thi xong thì tắt `run.cmd`.
5. **Kiểm tra trước giờ thi:**
   - Vào GitHub → Actions → CD → Run workflow (để trống service). Job phải xanh và in "Khong co commit moi".
   - Mở Grafana thấy 7/7 service.

## 5. Kịch bản thi (soạn sẵn)

**Yêu cầu nghiệp vụ dùng để demo:** "Khách chuyển khoản không kịp trong 10 phút giữ chỗ, hãy tăng lên 15 phút."

Thay đổi này chạm 3 service, mỗi service một vai trò. 4 service còn lại không bị đụng tới:

| Service | Thay đổi | Người xem thấy ở đâu |
|---|---|---|
| `order` | `BookingService.HOLD_MINUTES` 10 → 15 | Trang thanh toán: "giữ chỗ đến HH:mm", cách lúc đặt 15 phút |
| `frontend` | chữ "giữ chỗ 10 phút" trên trang sự kiện và trang chủ | Nút "Đặt vé (giữ chỗ 15 phút)" |
| `ai-service` | chính sách trong kho tri thức RAG (`seed/policies.json`) | Hỏi trợ lý "Giữ chỗ được bao nhiêu phút?", AI trả lời 15 phút và trích nguồn |

Script `scripts/demo-change.ps1` sửa đúng 4 file này, để tránh gõ nhầm khi đang thi. Chạy với `-Revert` để quay lại 10 phút.

### Các bước

Thời gian lấy từ lần diễn tập ngày 23/12/2026. CI đo trên GitHub thật; bước có dấu * cần đo lại khi đã có runner.

| # | Làm gì | Nói gì | Thời gian |
|---|---|---|---|
| 0 | Mở sẵn 4 cửa sổ: website http://localhost:5173, Grafana http://localhost:3000, GitHub tab Actions, cửa sổ `run.cmd` của runner | "Hệ thống đang chạy 7 microservice; Grafana đang giám sát" | trước giờ |
| 1 | Grafana: chỉ ô "Service đang chạy = 7", bảng "Phiên bản đang chạy", panel nghiệp vụ. Website: chân trang "Phiên bản …", nút "Đặt vé (giữ chỗ 10 phút)" | "Mỗi service đang chạy phiên bản X" | 1 phút |
| 2 | Thư mục code: `powershell -ExecutionPolicy Bypass -File scripts\demo-change.ps1` | "Nhận yêu cầu tăng thời gian giữ chỗ; sửa luật ở order, giao diện, và kiến thức của AI" | 10 giây |
| 3 | `git commit -am "feat: giu cho 15 phut"` rồi `git push origin main` | "Từ đây em không làm tay gì nữa" | 10 giây |
| 4 | Tab GitHub Actions: CI chạy 8 job song song (7 service + frontend) | "CI chạy toàn bộ test; nếu đỏ thì máy demo giữ bản cũ" | khoảng 1 phút (đo: 44 giây) |
| 5 | CI xanh, CD tự chạy; cửa sổ runner nhận job | "Runner trên máy này kéo commit mới, so sánh, thấy order, frontend, ai-service đổi" | vài giây* |
| 6 | Grafana "Service lên / xuống": chỉ order, ai-service có vạch đỏ ngắn. Trong lúc đó bấm xem sự kiện trên website: vẫn xem được | "Chỉ 3 service thay đổi được build lại; khách vẫn duyệt web bình thường" | 30–45 giây (đo: 41 giây) |
| 7 | Log CD in smoke test PASS. Bảng phiên bản: order, ai-service mang mã commit mới; có mốc cam trên biểu đồ | "Tự kiểm tra sau cập nhật đã qua" | 30 giây |
| 8 | Website (F5): chân trang đổi phiên bản, nút "giữ chỗ 15 phút". Đặt 1 vé: trang thanh toán ghi giữ chỗ đến +15 phút. Hỏi AI "Giữ chỗ được bao nhiêu phút?" | "Luật mới có hiệu lực ở cả backend, giao diện và AI" | 2 phút |

Tổng thời gian khoảng 5–6 phút, kể cả phần thuyết minh.

### Kịch bản phụ (nếu thầy hỏi thêm)

1. **Giám sát phát hiện sự cố:**
   - Chạy `docker stop ticketgo-payment`. Sau khoảng 15–30 giây, Grafana báo "Service đang chạy = 6" (màu đỏ) và dải payment chuyển DOWN. Sau 30 giây nữa, http://localhost:9090/alerts có `ServiceDown` FIRING.
   - Chạy `docker start ticketgo-payment` để hồi phục.
   - Trong lúc payment tắt, khách vẫn xem sự kiện và đặt chỗ được; chỉ bước thanh toán báo lỗi.
2. **Test đỏ chặn cập nhật:**
   - Sửa sai một test, ví dụ đổi kỳ vọng trong `BookingServiceTest`, rồi push. CI đỏ, CD không chạy (job bị bỏ qua), máy demo vẫn giữ bản cũ.
   - Sửa lại test và push để quay về trạng thái xanh.
3. **Quay lui (rollback):** `git revert HEAD` rồi `git push origin main`. Commit đảo ngược cũng đi qua CI → CD, nên quay lui cũng được kiểm tra như cập nhật thường. Thi xong muốn trả về 10 phút thì dùng cách này, hoặc chạy `scripts\demo-change.ps1 -Revert` rồi commit.
4. **Cập nhật tay một service** (khi không có mạng hoặc GitHub chậm), trong thư mục demo:
   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts\deploy.ps1 -NoPull -Services order -Smoke
   ```

## 6. Kết quả diễn tập ngày 23/12/2026 (trên laptop dev, chưa qua GitHub)

| Lần | Nội dung | Service build lại | Thời gian | Kết quả |
|---|---|---|---|---|
| 1 | `deploy.ps1 -Services ai-service` | ai-service | 33 giây | Grafana: ai-service đổi phiên bản, chỉ ai-service có vạch DOWN |
| 2 | Tự phát hiện theo git diff (36a0ad8 → 0465a1d, 79 file) + smoke test | frontend, catalog, gateway, identity, inventory, order | 58 giây | Bỏ qua đúng payment, ai-service, docs, scripts; smoke PASS |
| 3 | Kịch bản 15 phút (`demo-change.ps1`) | order, frontend, ai-service | 41 giây | Đơn mới giữ 15,0 phút; AI (Gemini) trả lời "giữ chỗ trong 15 phút" có trích nguồn |
| 4 | Quay về 10 phút (`-Revert`) | order, frontend, ai-service | 27 giây | Về trạng thái ban đầu |
| 5 | Kịch bản phụ 1: `docker stop ticketgo-payment` | (không) | 60 giây | Gateway trả 503 "Dịch vụ đang khởi động hoặc cập nhật…"; trang sự kiện vẫn 200; `ServiceDown payment` FIRING; `docker start` hồi phục |

CI trên GitHub (commit `fcada2c`): 8 job song song, xanh trong 44 giây; job lâu nhất là test order (24 giây).

Còn phải làm trên máy thi: cài runner, chạy trọn luồng push → CI → CD ít nhất 2 lần, ghi lại thời gian bước 4–5.

## 7. Câu hỏi thầy có thể hỏi

- **Tại sao không tắt cả hệ thống khi cập nhật?** Mỗi service là một container độc lập. `--no-deps` chỉ thay container của service đổi, các service khác vẫn phục vụ.
- **Service đang khởi động lại thì request tới nó thế nào?** Gateway trả lỗi 503 có thông báo rõ ràng trong vài giây đó. Muốn không gián đoạn thì cần chạy 2 bản và cập nhật lần lượt (rolling update, Kubernetes). Nhóm ghi điều này vào hướng phát triển.
- **Làm sao biết bản mới chạy đúng?**
  1. Healthcheck của Docker (`/actuator/health`, kiểm tra cả kết nối DB, Redis, RabbitMQ).
  2. Smoke test gọi API thật: danh mục, AI, chat có trích nguồn, từ chối câu ngoài phạm vi.
  3. Grafana theo dõi lỗi 5xx và độ trễ sau khi cập nhật.
- **Lỡ bản mới lỗi thì sao?**
  - Healthcheck không qua: script báo đỏ, in log và ghi `FAILED` vào `.deploy/history.log`.
  - Quay lui bằng `git revert` để bản cũ đi lại qua CI/CD.
  - Dữ liệu nằm ở volume Docker, không mất khi thay container.
- **Prometheus lấy dữ liệu thế nào?** Prometheus chủ động gọi (pull) `/actuator/prometheus` của từng service mỗi 15 giây. Metrics do Spring Boot Actuator + Micrometer sinh ra, mỗi service tự gắn nhãn `application` và `version`.
- **Metrics nghiệp vụ lấy từ đâu?**
  - `ticketgo_bookings{status}` và `ticketgo_revenue_vnd` là Gauge, đọc `COUNT`/`SUM` trong `order_db` mỗi lần Prometheus hỏi.
  - `ticketgo_ai_answers_total` và `ticketgo_ai_feedback_total` là Counter, tăng mỗi khi AI trả lời hoặc người dùng bấm 👍/👎.
  - Không ghi thông tin cá nhân nào vào metrics.

## 8. Xử lý nhanh khi demo trục trặc

| Triệu chứng | Cách xử lý |
|---|---|
| CD đứng ở "Waiting for a runner" | Cửa sổ `run.cmd` đã bị tắt: mở lại. Kiểm tra runner có label `ticketgo`. |
| CD lỗi "Khong tim thay thu muc demo" | Đặt biến `TICKETGO_DEPLOY_DIR` hoặc dùng đúng `D:\ticketgo-demo`. |
| CD lỗi "dang o nhanh ..." | Trong thư mục demo chạy `git checkout main`. |
| `docker` không chạy trong job | Bật Docker Desktop; runner phải chạy bằng `run.cmd` dưới tài khoản Windows của mình. |
| Grafana trống | Kiểm tra http://localhost:9090/targets; chờ 15–30 giây sau khi service khởi động. |
| CI đỏ mà test chạy trên máy vẫn qua | Mở job đỏ xem dòng lỗi (annotation). Nếu là lỗi mạng khi tải thư viện, bấm "Re-run failed jobs". Lần chạy CI đầu tiên ngày 23/12 có một lần order đỏ, chạy lại thì xanh và không tái hiện được trên máy (Linux, Java 21, múi giờ UTC). |
| Mạng yếu, CI lâu | Dùng kịch bản phụ 4 (cập nhật tay bằng `deploy.ps1`), vẫn thấy được trên Grafana. |

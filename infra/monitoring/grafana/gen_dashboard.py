"""Sinh dashboards/ticketgo.json cho Grafana.

Sua panel o day roi chay:  python infra/monitoring/grafana/gen_dashboard.py
Grafana tu nap lai file JSON sau khoang 10 giay (khong can khoi dong lai).
"""
import json, os, sys
DS = {"type": "prometheus", "uid": "prometheus"}
panels = []
pid = [0]
def nid():
    pid[0] += 1; return pid[0]
def t(expr, legend="", instant=False, fmt="time_series", ref="A"):
    d = {"datasource": DS, "expr": expr, "legendFormat": legend, "refId": ref}
    if instant: d.update({"instant": True, "range": False})
    if fmt != "time_series": d["format"] = fmt
    return d
def row(title, y):
    panels.append({"type": "row", "title": title, "id": nid(), "collapsed": False,
                   "gridPos": {"h": 1, "w": 24, "x": 0, "y": y}, "panels": []})
def stat(title, expr, x, y, w=4, h=4, unit="short", desc="", thresholds=None, decimals=None, color_mode="value"):
    p = {"type": "stat", "title": title, "id": nid(), "datasource": DS, "description": desc,
         "gridPos": {"h": h, "w": w, "x": x, "y": y}, "targets": [t(expr, instant=True)],
         "options": {"reduceOptions": {"calcs": ["lastNotNull"], "fields": "", "values": False},
                     "colorMode": color_mode, "graphMode": "none", "textMode": "value", "justifyMode": "center"},
         "fieldConfig": {"defaults": {"unit": unit, "color": {"mode": "thresholds"},
                                      "thresholds": thresholds or {"mode": "absolute", "steps": [{"color": "blue", "value": None}]}},
                         "overrides": []}}
    if decimals is not None: p["fieldConfig"]["defaults"]["decimals"] = decimals
    panels.append(p)
def ts(title, targets, x, y, w=12, h=8, unit="short", desc="", stack=False, bars=False, soft_max=None):
    custom = {"lineWidth": 2, "fillOpacity": 10, "showPoints": "never", "spanNulls": True, "axisSoftMin": 0}
    if soft_max is not None: custom["axisSoftMax"] = soft_max
    if stack: custom["stacking"] = {"mode": "normal", "group": "A"}
    if bars: custom.update({"drawStyle": "bars", "fillOpacity": 70})
    panels.append({"type": "timeseries", "title": title, "id": nid(), "datasource": DS, "description": desc,
                   "gridPos": {"h": h, "w": w, "x": x, "y": y}, "targets": targets,
                   "options": {"legend": {"displayMode": "table", "placement": "right", "calcs": ["lastNotNull", "max"]},
                               "tooltip": {"mode": "multi", "sort": "desc"}},
                   "fieldConfig": {"defaults": {"unit": unit, "custom": custom}, "overrides": []}})

GREEN_RED = {"mode": "absolute", "steps": [{"color": "red", "value": None}, {"color": "green", "value": 7}]}
y = 0
row("Tổng quan", y); y += 1
stat("Service đang chạy", 'sum(up{job="ticketgo"})', 0, y, desc="Số service trả lời Prometheus (tối đa 7)", thresholds=GREEN_RED, color_mode="background")
stat("Request / giây", 'sum(rate(http_server_requests_seconds_count{job="ticketgo", uri!~"/actuator.*"}[2m]))', 4, y, unit="reqps", decimals=2)
stat("Tỉ lệ lỗi 5xx", '(sum(rate(http_server_requests_seconds_count{job="ticketgo", status=~"5..", uri!~"/actuator.*"}[5m])) or vector(0)) / clamp_min(sum(rate(http_server_requests_seconds_count{job="ticketgo", uri!~"/actuator.*"}[5m])), 0.001)', 8, y,
     unit="percentunit", decimals=2, thresholds={"mode": "absolute", "steps": [{"color": "green", "value": None}, {"color": "orange", "value": 0.01}, {"color": "red", "value": 0.05}]})
stat("Đơn đã thanh toán", 'max(ticketgo_bookings{status="CONFIRMED"})', 12, y, desc="Số booking ở trạng thái CONFIRMED (đọc từ order_db)")
stat("Doanh thu", 'max(ticketgo_revenue_vnd)', 16, y, unit="currencyVND", desc="Tổng tiền các đơn CONFIRMED")
stat("Câu hỏi AI đã trả lời", 'sum(ticketgo_ai_answers_total) or vector(0)', 20, y, decimals=0, desc="Cộng dồn từ lần khởi động gần nhất của ai-service")
y += 4

row("Trạng thái và phiên bản (theo dõi cập nhật tự động)", y); y += 1
panels.append({"type": "state-timeline", "title": "Service lên / xuống", "id": nid(), "datasource": DS,
               "description": "Mỗi lần deploy, service được build lại sẽ tắt vài giây rồi bật lại; các service khác vẫn xanh.",
               "gridPos": {"h": 10, "w": 14, "x": 0, "y": y},
               "targets": [t('up{job="ticketgo"}', "{{service}}")],
               "options": {"showValue": "never", "mergeValues": True, "alignValue": "center", "rowHeight": 0.8, "legend": {"showLegend": False}},
               "fieldConfig": {"defaults": {"color": {"mode": "thresholds"},
                                            "mappings": [{"type": "value", "options": {"0": {"text": "DOWN", "color": "red"}, "1": {"text": "UP", "color": "green"}}}],
                                            "thresholds": {"mode": "absolute", "steps": [{"color": "red", "value": None}, {"color": "green", "value": 1}]}},
                               "overrides": []}})
panels.append({"type": "table", "title": "Phiên bản đang chạy", "id": nid(), "datasource": DS,
               "description": "version = mã commit (APP_VERSION) mà script deploy gắn khi build; 'Khởi động lúc' đổi khi service vừa được cập nhật.",
               "gridPos": {"h": 10, "w": 10, "x": 14, "y": y},
               "targets": [t('max by (service, version) (process_start_time_seconds{job="ticketgo"}) * 1000', instant=True, fmt="table")],
               "transformations": [{"id": "organize", "options": {"excludeByName": {"Time": True},
                                                                  "indexByName": {"service": 0, "version": 1, "Value": 2},
                                                                  "renameByName": {"service": "Service", "version": "Phiên bản", "Value": "Khởi động lúc"}}},
                                   {"id": "sortBy", "options": {"sort": [{"field": "Service"}]}}],
               "options": {"showHeader": True, "cellHeight": "sm"},
               "fieldConfig": {"defaults": {"custom": {"align": "left"}},
                               "overrides": [{"matcher": {"id": "byName", "options": "Khởi động lúc"},
                                              "properties": [{"id": "unit", "value": "dateTimeAsLocal"}]}]}})
y += 10

row("Hiệu năng HTTP", y); y += 1
ts("Request / giây theo service", [t('sum by (service) (rate(http_server_requests_seconds_count{job="ticketgo", uri!~"/actuator.*"}[1m]))', "{{service}}")], 0, y, unit="reqps")
ts("Thời gian phản hồi p95 (không tính chat AI)", [t('histogram_quantile(0.95, sum by (service, le) (rate(http_server_requests_seconds_bucket{job="ticketgo", uri!~"/actuator.*|/api/ai/chat"}[5m])))', "{{service}}")], 12, y, unit="s")
y += 8
ts("Lỗi 5xx / giây", [t('sum by (service) (rate(http_server_requests_seconds_count{job="ticketgo", status=~"5..", uri!~"/actuator.*"}[2m])) or 0 * sum by (service) (rate(http_server_requests_seconds_count{job="ticketgo"}[2m]))', "{{service}}")], 0, y, unit="reqps", soft_max=1)
ts("Bộ nhớ heap JVM", [t('sum by (service) (jvm_memory_used_bytes{job="ticketgo", area="heap"})', "{{service}}")], 12, y, unit="bytes")
y += 8

row("Nghiệp vụ", y); y += 1
ts("Booking theo trạng thái", [t('max by (status) (ticketgo_bookings)', "{{status}}")], 0, y, desc="PENDING: đang giữ chỗ chờ thanh toán; CONFIRMED: đã thanh toán; EXPIRED: hết hạn giữ chỗ")
ts("Doanh thu (đơn CONFIRMED)", [t('max(ticketgo_revenue_vnd)', "Doanh thu")], 12, y, unit="currencyVND")
y += 8

row("Trợ lý AI (RAG + Gemini)", y); y += 1
ts("Câu trả lời AI theo loại (cộng dồn)", [
    t('sum by (provider) (ticketgo_ai_answers_total{fallback="false", refused="false"})', "trả lời bằng {{provider}}", ref="A"),
    t('sum(ticketgo_ai_answers_total{fallback="true"}) or vector(0)', "dự phòng (fallback)", ref="B"),
    t('sum(ticketgo_ai_answers_total{refused="true"}) or vector(0)', "từ chối ngoài phạm vi", ref="C")],
   0, y, w=8, desc="fallback = Gemini lỗi/hết quota nên trả lời bằng dữ liệu tìm được; từ chối = câu hỏi không liên quan TicketGo")
ts("Thời gian trả lời chat AI", [t('histogram_quantile(0.5, sum by (le) (rate(http_server_requests_seconds_bucket{job="ticketgo", service="ai-service", uri="/api/ai/chat"}[10m])))', "p50", ref="A"),
                                   t('histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{job="ticketgo", service="ai-service", uri="/api/ai/chat"}[10m])))', "p95", ref="B")],
   8, y, w=8, unit="s", desc="Gồm tìm kiếm vector (pgvector) và thời gian chờ Gemini sinh câu trả lời")
ts("Đánh giá câu trả lời AI", [t('sum by (rating) (ticketgo_ai_feedback_total)', "{{rating}}")], 16, y, w=8, desc="Tổng 👍 (up) / 👎 (down) từ lúc ai-service khởi động")
y += 8

dash = {"uid": "ticketgo-overview", "title": "TicketGo - Giám sát hệ thống", "tags": ["ticketgo"],
        "timezone": "browser", "schemaVersion": 39, "version": 1, "editable": False,
        "refresh": "10s", "time": {"from": "now-30m", "to": "now"}, "graphTooltip": 1,
        "annotations": {"list": [
            {"builtIn": 1, "datasource": {"type": "grafana", "uid": "-- Grafana --"}, "enable": True, "hide": True,
             "iconColor": "rgba(0, 211, 255, 1)", "name": "Annotations & Alerts", "type": "dashboard"},
            {"datasource": DS, "enable": True, "iconColor": "orange", "name": "Service khởi động lại (deploy)",
             "expr": 'changes(process_start_time_seconds{job="ticketgo"}[1m]) > 0', "step": "15s",
             "titleFormat": "Khởi động lại", "textFormat": "{{service}} → {{version}}", "useValueForTime": False}]},
        "panels": panels}
out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(os.path.abspath(__file__)), "dashboards", "ticketgo.json")
with open(out, "w", encoding="utf-8", newline="\n") as f:
    json.dump(dash, f, ensure_ascii=False, indent=2)
print(len(panels), "panels")

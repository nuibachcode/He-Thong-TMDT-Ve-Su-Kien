// Chụp 12 ảnh cho chương 7 của báo cáo bằng Microsoft Edge chạy ẩn.
//   node tools/bao-cao/chup-anh.mjs anh-chup
// Cần hệ thống đang chạy (docker compose up -d). Script tạo 1 đơn vé và 1 cuộc chat
// bằng tài khoản customer@demo.vn, nên chạy SAU khi đã xuất CSDL.
import { spawn, spawnSync } from 'node:child_process'
import { writeFileSync, mkdirSync, rmSync } from 'node:fs'
import { resolve, join } from 'node:path'
import { pathToFileURL } from 'node:url'

const OUT = resolve(process.argv[2] || 'anh-chup')
mkdirSync(OUT, { recursive: true })
const EDGE = 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe'
const APP = 'http://localhost:5173'
const API = 'http://localhost:8080/api'
const PORT = 9351
const PROFILE = join(OUT, '..', '.edge-chup-anh')
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

async function call(method, path, body, token) {
  const res = await fetch(API + path, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  const json = await res.json()
  if (!json.success) throw new Error(`${method} ${path}: ${json.message}`)
  return json.data
}
const login = async (email, password) => (await call('POST', '/auth/login', { email, password })).accessToken

const edge = spawn(EDGE, ['--headless=new', `--remote-debugging-port=${PORT}`, '--window-size=1366,860',
  '--hide-scrollbars', `--user-data-dir=${PROFILE}`, 'about:blank'], { stdio: 'ignore' })
let ws, id = 0
const pending = new Map()
const send = (method, params = {}) => {
  const m = ++id
  ws.send(JSON.stringify({ id: m, method, params }))
  return new Promise((r) => pending.set(m, r))
}
const evaluate = async (expression) =>
  (await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true }))?.result?.value

async function connect() {
  for (let i = 0; i < 40; i++) {
    try {
      const page = (await (await fetch(`http://127.0.0.1:${PORT}/json`)).json()).find((t) => t.type === 'page')
      if (page) {
        ws = new WebSocket(page.webSocketDebuggerUrl)
        await new Promise((r) => ws.addEventListener('open', r))
        ws.addEventListener('message', (e) => {
          const msg = JSON.parse(e.data)
          if (msg.id && pending.has(msg.id)) { pending.get(msg.id)(msg.result); pending.delete(msg.id) }
        })
        return
      }
    } catch { /* Edge chưa sẵn sàng */ }
    await sleep(500)
  }
  throw new Error('Không kết nối được Edge DevTools')
}

async function open(url, token, wait = 3500) {
  if (url.startsWith(APP)) {
    await send('Page.navigate', { url: APP + '/login' })
    await sleep(1200)
    await evaluate(token ? `localStorage.setItem('tmdt_token', ${JSON.stringify(token)})` : 'localStorage.clear()')
  }
  await send('Page.navigate', { url })
  await sleep(wait)
}
const click = async (text, wait = 2500) => {
  const ok = await evaluate(`(() => { const b = [...document.querySelectorAll('button')].find(x => x.textContent.includes(${JSON.stringify(text)})); if (b) b.click(); return !!b })()`)
  if (!ok) console.log('  (không thấy nút', text + ')')
  await sleep(wait)
}
async function save(name) {
  const { data } = await send('Page.captureScreenshot', { format: 'png' })
  writeFileSync(join(OUT, name + '.png'), Buffer.from(data, 'base64'))
  console.log('đã chụp', name)
}

try {
  const customer = await login('customer@demo.vn', 'User@12345')
  const organizer = await login('organizer@demo.vn', 'Org@12345')
  const admin = await login('admin@demo.vn', 'Admin@123')

  // Dữ liệu cho ảnh: 1 đơn 2 vé Standard, 1 cuộc chat 2 câu nối tiếp
  const event = await call('GET', '/public/events/dem-nhac-trinh-cong-son')
  const standard = event.tickets.find((t) => t.name === 'Standard') ?? event.tickets[0]
  const booking = await call('POST', '/bookings', { bookingType: 'EVENT', items: [{ refId: standard.id, quantity: 2 }] }, customer)
  let sessionId = null
  for (const message of ['Tour Sa Pa giá bao nhiêu?', 'Tour đó khởi hành ngày nào?']) {
    sessionId = (await call('POST', '/ai/chat', { sessionId, message }, customer)).sessionId
  }

  await connect()
  await send('Page.enable')
  await send('Emulation.setDeviceMetricsOverride', { width: 1366, height: 860, deviceScaleFactor: 1.5, mobile: false })

  await open(APP + '/', customer, 4500); await save('s01-trang-chu')
  await open(APP + '/events/dem-nhac-trinh-cong-son', customer); await save('s02-chi-tiet-su-kien')
  await open(APP + '/tours/tour-sa-pa-3n2d', customer); await save('s03-chi-tiet-tour')
  await open(APP + '/pay/' + booking.code, customer); await save('s04-thanh-toan')

  await call('POST', `/payments/${booking.code}/pay?method=MOCK`, undefined, customer)
  await open(APP + '/tickets', customer)
  await click('Xem vé QR', 3500); await save('s05-ve-cua-toi')

  await open(APP + '/chat', customer)
  await click('Tour Sa Pa', 3500); await save('s06-chat-ai')

  await open(APP + '/organizer', organizer)
  await click('Đơn đặt vé', 3500); await save('s07-nha-to-chuc')
  await open(APP + '/admin', admin)
  await click('Kiểm duyệt nội dung', 3000); await save('s08-quan-tri')

  await open('http://localhost:3000/?orgId=1&kiosk&from=now-1h&to=now', null, 10000); await save('g01-grafana')
  await open('http://localhost:9090/targets', null, 3000); await save('g02-prometheus')
  await open('http://localhost:15672/', null, 2500)
  await evaluate(`(() => { document.querySelector('input[name=username]').value = 'tmdt';
    document.querySelector('input[name=password]').value = 'tmdt123';
    document.querySelector('input[type=submit], button[type=submit]').click() })()`)
  await sleep(3000)
  await evaluate(`location.hash = '#/queues'`)
  await sleep(3500); await save('g03-rabbitmq')

  // Ảnh cửa sổ PowerShell với kết quả docker compose ps
  const cmd = 'docker compose ps --format "table {{.Name}}\\t{{.Status}}\\t{{.Ports}}"'
  const ps = spawnSync('docker', ['compose', 'ps', '--format', 'table {{.Name}}\t{{.Status}}\t{{.Ports}}'], { encoding: 'utf8' }).stdout
    .split('\n').map((l) => l.replace(/, \[::\]:\d+->\d+\/tcp/g, '')).join('\n')
  const esc = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;')
  const html = `<!doctype html><meta charset="utf-8"><body style="margin:0;background:#012456">
<pre style="display:inline-block;margin:0;padding:16px 20px;color:#eee;font:15px/1.45 Consolas,monospace">PS D:\\ticketgo&gt; ${esc(cmd)}
${esc(ps.trimEnd())}
PS D:\\ticketgo&gt;</pre>`
  const file = join(OUT, '_docker-ps.html'); writeFileSync(file, html)
  await send('Page.navigate', { url: pathToFileURL(file).href }); await sleep(1200)
  const box = await evaluate(`(() => { const r = document.querySelector('pre').getBoundingClientRect(); return { x: 0, y: 0, width: Math.ceil(r.width), height: Math.ceil(r.height) } })()`)
  const { data } = await send('Page.captureScreenshot', { format: 'png', clip: { ...box, scale: 1 } })
  writeFileSync(join(OUT, 't01-docker-ps.png'), Buffer.from(data, 'base64'))
  rmSync(file)
  console.log('đã chụp t01-docker-ps')
} finally {
  ws?.close()
  edge.kill()
}

// Render every .mmd in SRC to PNG (scale 2) and SVG using mermaid in headless Edge.
import { spawn } from 'node:child_process'
import { readFileSync, writeFileSync, readdirSync, mkdirSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { pathToFileURL } from 'node:url'
const [SRC, OUT] = process.argv.slice(2).map((p) => resolve(p))
mkdirSync(OUT, { recursive: true })
const EDGE = 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe'
const PORT = 9341
const edge = spawn(EDGE, ['--headless=new', `--remote-debugging-port=${PORT}`, '--window-size=1600,1200',
  `--user-data-dir=${OUT}/../edge-profile`, 'about:blank'], { stdio: 'ignore' })
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
let ws, id = 0; const pending = new Map()
const send = (method, params = {}) => { const m = ++id; ws.send(JSON.stringify({ id: m, method, params })); return new Promise((r) => pending.set(m, r)) }
async function connect() {
  for (let i = 0; i < 40; i++) {
    try {
      const page = (await (await fetch(`http://127.0.0.1:${PORT}/json`)).json()).find((t) => t.type === 'page')
      if (page) {
        ws = new WebSocket(page.webSocketDebuggerUrl); await new Promise((r) => ws.addEventListener('open', r))
        ws.addEventListener('message', (e) => { const m = JSON.parse(e.data); if (m.id && pending.has(m.id)) { pending.get(m.id)(m.result); pending.delete(m.id) } })
        return
      }
    } catch {}
    await sleep(500)
  }
  throw new Error('no devtools')
}
const lib = pathToFileURL(resolve('node_modules/mermaid/dist/mermaid.min.js')).href
try {
  await connect(); await send('Page.enable')
  await send('Emulation.setDeviceMetricsOverride', { width: 1600, height: 1200, deviceScaleFactor: 2, mobile: false })
  for (const f of readdirSync(SRC).filter((x) => x.endsWith('.mmd'))) {
    const code = readFileSync(join(SRC, f), 'utf8')
    const html = `<!doctype html><meta charset="utf-8"><body style="margin:0;background:#fff">
<div id="d" style="display:inline-block;padding:12px"></div><script src="${lib}"></script><script>
mermaid.initialize({startOnLoad:false,theme:'neutral',fontFamily:'Arial',themeVariables:{fontSize:'16px'},flowchart:{htmlLabels:true,curve:'basis',useMaxWidth:false},sequence:{useMaxWidth:false},securityLevel:'loose'});
mermaid.render('g', ${JSON.stringify(code)}).then(r=>{d.innerHTML=r.svg;const s=d.querySelector('svg');s.style.maxWidth='none';window.done=1}).catch(e=>{window.err=String(e)})
</script>`
    const tmp = join(OUT, '_tmp.html'); writeFileSync(tmp, html)
    await send('Page.navigate', { url: pathToFileURL(tmp).href }); await sleep(1500)
    const ev = async (e) => (await send('Runtime.evaluate', { expression: e, returnByValue: true }))?.result?.value
    for (let i = 0; i < 20 && !(await ev('window.done||window.err')); i++) await sleep(300)
    const err = await ev('window.err'); if (err) { console.log('ERR', f, err); continue }
    const box = await ev('(()=>{const r=d.getBoundingClientRect();return {x:r.x,y:r.y,width:r.width,height:r.height}})()')
    const { data } = await send('Page.captureScreenshot', { format: 'png', clip: { ...box, scale: 1 }, captureBeyondViewport: true })
    const base = f.replace('.mmd', '')
    writeFileSync(join(OUT, base + '.png'), Buffer.from(data, 'base64'))
    writeFileSync(join(OUT, base + '.svg'), await ev('d.innerHTML'))
    console.log('ok', base, Math.round(box.width), 'x', Math.round(box.height))
  }
} finally { ws?.close(); edge.kill() }

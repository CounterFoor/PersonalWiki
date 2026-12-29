// Real-browser smoke test for the Plume web PWA (optional, not part of `node --test`).
//
// It starts the real cloud service on a free port, launches Chrome/Edge headless with a
// throwaway profile, drives the real UI through the Chrome DevTools Protocol (registration,
// creating a note, waiting for auto-sync, reloading), and verifies the note reached the server.
//
// Run:   node web/e2e/browser-smoke.mjs
// Needs: Node >= 22.5 (built-in WebSocket + fetch) and Chrome or Edge installed.
// Override the browser with CHROME_PATH=/path/to/chrome. Exits 0 when the browser is missing.
import { spawn } from 'node:child_process'
import { existsSync, mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const repo = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..')
const work = mkdtempSync(path.join(tmpdir(), 'plume-browser-smoke-'))
const debugPort = 9300 + Math.floor(Math.random() * 500)

function findBrowser() {
  const candidates = [
    process.env.CHROME_PATH,
    'C:/Program Files/Google/Chrome/Application/chrome.exe',
    'C:/Program Files (x86)/Google/Chrome/Application/chrome.exe',
    'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',
    'C:/Program Files/Microsoft/Edge/Application/msedge.exe',
    '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
    '/usr/bin/google-chrome',
    '/usr/bin/chromium',
    '/usr/bin/chromium-browser',
  ].filter(Boolean)
  return candidates.find((p) => existsSync(p)) || null
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
const browserPath = findBrowser()
if (!browserPath) {
  console.log('[browser-smoke] no Chrome/Edge found; skipping')
  process.exit(0)
}

let failed = false
const check = (label, ok, detail = '') => {
  console.log(`${ok ? 'PASS' : 'FAIL'} ${label}${detail ? ' — ' + detail : ''}`)
  if (!ok) failed = true
}

const server = spawn('node', ['server/src/main.mjs'], {
  cwd: repo,
  env: {
    ...process.env,
    PLUME_CLOUD_HOST: '127.0.0.1',
    PLUME_CLOUD_PORT: '0',
    PLUME_CLOUD_DB: path.join(work, 'smoke.db'),
  },
  stdio: ['ignore', 'pipe', 'pipe'],
})
let serverLog = ''
server.stdout.on('data', (d) => { serverLog += d })
server.stderr.on('data', (d) => { serverLog += d })

const browser = spawn(browserPath, [
  '--headless=new', `--remote-debugging-port=${debugPort}`, `--user-data-dir=${path.join(work, 'profile')}`,
  '--no-first-run', '--no-default-browser-check', '--disable-gpu', '--window-size=1280,860', 'about:blank',
], { stdio: 'ignore' })

let ws
let msgId = 0
const pending = new Map()
const send = (method, params = {}) => new Promise((resolve, reject) => {
  const id = ++msgId
  pending.set(id, { resolve, reject })
  ws.send(JSON.stringify({ id, method, params }))
})
const evaluate = async (expression) => {
  const res = await send('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true })
  if (res.exceptionDetails) throw new Error('evaluate exception: ' + (res.exceptionDetails.exception?.description || res.exceptionDetails.text))
  return res.result?.value
}
const waitFor = async (expression, timeoutMs = 12000) => {
  const end = Date.now() + timeoutMs
  while (Date.now() < end) {
    try { if (await evaluate(`Boolean(${expression})`)) return true } catch { /* page may be navigating */ }
    await sleep(200)
  }
  return false
}

try {
  for (let i = 0; i < 100 && !/listening on/.test(serverLog); i++) await sleep(200)
  const portMatch = serverLog.match(/listening on (http:\/\/[^\s]+)/)
  if (!portMatch) throw new Error('server did not start: ' + serverLog)
  const baseUrl = portMatch[1].replace(/\/$/, '')

  let target = null
  for (let i = 0; i < 80 && !target; i++) {
    try {
      const list = await (await fetch(`http://127.0.0.1:${debugPort}/json/list`)).json()
      target = list.find((t) => t.type === 'page')
    } catch { /* retry */ }
    if (!target) await sleep(250)
  }
  if (!target) throw new Error('browser debug endpoint not reachable')
  ws = new WebSocket(target.webSocketDebuggerUrl)
  await new Promise((resolve, reject) => { ws.onopen = resolve; ws.onerror = reject })
  ws.onmessage = (ev) => {
    const msg = JSON.parse(ev.data)
    if (msg.id && pending.has(msg.id)) {
      const p = pending.get(msg.id); pending.delete(msg.id)
      if (msg.error) p.reject(new Error(JSON.stringify(msg.error))); else p.resolve(msg.result)
    }
  }
  await send('Page.enable')
  await send('Runtime.enable')
  await send('Emulation.setDeviceMetricsOverride', { width: 1280, height: 860, deviceScaleFactor: 1, mobile: false })
  await send('Page.navigate', { url: `${baseUrl}/` })
  const authVisible = await waitFor(`document.readyState === 'complete' && document.getElementById('auth-screen') && !document.getElementById('auth-screen').hidden`)
  check('auth screen renders', authVisible)

  // Register through the real form.
  await evaluate(`(() => {
    document.getElementById('tab-register').click();
    const set = (id, v) => { const el = document.getElementById(id); el.value = v; el.dispatchEvent(new Event('input', { bubbles: true })); el.dispatchEvent(new Event('change', { bubbles: true })); };
    set('auth-username', 'browser-smoke-user'); set('auth-password', 'browser-smoke-pass');
    document.getElementById('auth-submit').click();
  })()`)
  const appVisible = await waitFor(`!document.getElementById('app').hidden`)
  check('register signs the user in', appVisible)
  if (appVisible) {
    const login = await evaluate(`fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username:'browser-smoke-user',password:'browser-smoke-pass'})}).then(r => r.status)`)
    check('account exists on the server', login === 200, 'login status ' + login)

    // Create a note through the real UI, then wait for the debounced auto-sync.
    await evaluate(`document.getElementById('new-btn').click()`)
    await waitFor(`document.getElementById('f-title') !== null`, 4000)
    await evaluate(`(() => {
      const set = (id, v) => { const el = document.getElementById(id); el.value = v; el.dispatchEvent(new Event('input', { bubbles: true })); el.dispatchEvent(new Event('change', { bubbles: true })); };
      set('f-title', 'browser smoke note'); set('f-content', 'written from a real browser');
    })()`)
    await sleep(4000)
    const pushed = await evaluate(`(async () => {
      const login = await fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({username:'browser-smoke-user',password:'browser-smoke-pass'})});
      const { token } = await login.json();
      const pull = await fetch('/api/v1/sync/pull?since=0&limit=100',{headers:{'Authorization':'Bearer ' + token}});
      const data = await pull.json();
      return (data.notes || []).some(n => n.title === 'browser smoke note' && n.content === 'written from a real browser');
    })()`)
    check('note created in the UI reaches the server', Boolean(pushed))

    // Reload: session and local data survive.
    await send('Page.navigate', { url: `${baseUrl}/` })
    await sleep(2500)
    const restored = await waitFor(`document.getElementById('app') && !document.getElementById('app').hidden && (document.getElementById('list-scroll')?.innerText || '').includes('browser smoke note')`, 8000)
    check('note survives a reload', restored)
  }
} catch (e) {
  console.error('browser-smoke error:', e.message)
  failed = true
} finally {
  try { ws?.close() } catch { /* ignore */ }
  try { browser.kill() } catch { /* ignore */ }
  try { server.kill() } catch { /* ignore */ }
  await sleep(500)
  try { rmSync(work, { recursive: true, force: true }) } catch { /* ignore */ }
}

if (failed) process.exit(1)
console.log('[browser-smoke] all checks passed')

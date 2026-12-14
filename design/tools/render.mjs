// Renders mock-ups to design/screens/<screen>/. Usage: node render.mjs [round] [screen...]
// Rounds: directions (a, b, c) or any other file stem, e.g. final. States come from <meta name="states" content="default,loading">.
import { chromium } from 'playwright'
import { createServer } from 'node:http'
import { readFile, readdir, mkdir } from 'node:fs/promises'
import { dirname, extname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
const design = join(dirname(fileURLToPath(import.meta.url)), '..')
const [round = 'directions', ...only] = process.argv.slice(2)
const types = { '.html': 'text/html', '.css': 'text/css', '.js': 'text/javascript', '.ttf': 'font/ttf', '.json': 'application/json' }
const srv = createServer(async (q, s) => { try { const p = new URL(q.url, 'http://x').pathname; s.setHeader('content-type', types[extname(p)] ?? 'text/plain'); s.end(await readFile(join(design, p))) } catch { s.statusCode = 404; s.end() } }).listen(0)
const base = `http://localhost:${srv.address().port}/mockups`
const browser = await chromium.launch()
for (const screen of await readdir(join(design, 'mockups'), { withFileTypes: true })) {
  if (!screen.isDirectory() || (only.length && !only.includes(screen.name))) continue
  const files = (await readdir(join(design, 'mockups', screen.name))).filter((f) => f.endsWith('.html') && (round === 'directions' ? /^[abc]\.html$/.test(f) : f === `${round}.html`))
  await mkdir(join(design, 'screens', screen.name), { recursive: true })
  for (const f of files) for (const theme of ['light', 'dark']) {
    const page = await browser.newPage({ viewport: { width: 412, height: 915 }, deviceScaleFactor: 2 })
    page.on('pageerror', (e) => console.error(screen.name, f, e.message))
    await page.goto(`${base}/${screen.name}/${f}?theme=${theme}`)
    const states = (await page.locator('meta[name=states]').getAttribute('content', { timeout: 200 }).catch(() => null))?.split(',') ?? ['default']
    for (const st of states) {
      await page.goto(`${base}/${screen.name}/${f}?theme=${theme}&state=${st}`, { waitUntil: 'networkidle' })
      await page.evaluate(() => document.fonts.ready)
      await page.screenshot({ path: join(design, 'screens', screen.name, `${f.replace('.html', '')}${st === 'default' ? '' : '-' + st}-${theme}.png`) })
    }
    await page.close()
  }
}
await browser.close(); srv.close()

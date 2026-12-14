// Draws the logo options next to the sister app's mark. Same geometry as that mark: stroke 54, ring 104/50, dots 25, on a 432 grid.
// Usage: node design/logo/sheet.mjs
import { writeFileSync } from 'node:fs'
import { createRequire } from 'node:module'
const { chromium } = createRequire(new URL('../tools/package.json', import.meta.url))('playwright')
const INK = '#1B1E23', YELLOW = '#FFCB2E', GREEN = '#3DBE6C', BLUE = '#5AA9F0', RED = '#FF6B4A', PURPLE = '#B88AE6', PAPER = '#F2F4F7'
const dot = (x, y, c) => `<circle cx="${x}" cy="${y}" r="25" fill="${c ?? 'currentColor'}"/>`
const arc = (cx, cy, a0, a1) => { const p = (a) => [cx + 77 * Math.cos(a * Math.PI / 180), cy + 77 * Math.sin(a * Math.PI / 180)]; const [x0, y0] = p(a0), [x1, y1] = p(a1); return `<path d="M${x0} ${y0}A77 77 0 ${Math.abs(a1 - a0) > 180 ? 1 : 0} ${a1 > a0 ? 1 : 0} ${x1} ${y1}" fill="none" stroke="currentColor" stroke-width="54"/>` }
const bar = (x, y, w, h) => `<rect x="${x}" y="${y}" width="${w}" height="${h}" fill="currentColor"/>`
const t = (x, right = 112) => bar(x, 75, 54, 179) + bar(x - 64, 148, 64 + 54 + right, 54) + arc(x + 77 + 27, 253, 180, 45)
const D = arc(216, 252.5, 0, 359.9) + bar(266, 75, 54, 282) + dot(149, 100) + dot(218, 100)
export const options = [
  ['dctnry', YELLOW, INK, D],
  ['A  t, dots as eyes beside the stem', GREEN, INK, t(160) + dot(121, 106) + dot(253, 106)],
  ['B  t, umlaut to the right', GREEN, INK, t(140, 124) + dot(237, 106) + dot(306, 106)],
  ['C  t, umlaut below: wheels', GREEN, INK, `<g transform="translate(0 -22)">${bar(160, 75, 54, 154) + bar(96, 130, 230, 54) + arc(264, 228, 180, 45)}</g>` + dot(178, 368) + dot(268, 368)],
  ['D  t from the timeline: now, next, later', GREEN, INK, bar(112, 75, 54, 282) + bar(112, 189, 208, 54) + dot(222, 150) + dot(291, 150)],
  ['E  a for Abfahrt', GREEN, INK, arc(216, 252.5, 0, 359.9) + bar(266, 148, 54, 209) + dot(182, 100) + dot(251, 100)],
  ['F  like A, dark ground', INK, PAPER, t(160) + dot(121, 106, GREEN) + dot(253, 106, GREEN)],
  ['A in blue', BLUE, INK, t(160) + dot(121, 106) + dot(253, 106)],
  ['A in red', RED, INK, t(160) + dot(121, 106) + dot(253, 106)],
  ['A in purple', PURPLE, INK, t(160) + dot(121, 106) + dot(253, 106)],
]
const icon = (o, size, r) => `<svg viewBox="0 0 432 432" width="${size}" height="${size}" style="border-radius:${r};background:${o[1]};color:${o[2]}">${o[3]}</svg>`
const cell = (o) => `<div class="c"><p>${o[0]}</p>${icon(o, 150, '50%')}${icon(o, 48, '13px')}${icon(o, 24, '50%')}</div>`
const html = `<meta charset="utf-8"><style>body{margin:0;background:#8E99A6;width:1440px;font:15px Helvetica;padding:24px;box-sizing:border-box}main{display:grid;grid-template-columns:repeat(4,1fr);gap:36px 20px}p{margin:0 0 10px}.c svg{margin-right:8px}h3{margin:34px 0 12px;font-weight:400}.row{display:flex;gap:26px}</style><main>${options.map(cell).join('')}</main><h3>Side by side</h3><div class="row">${[1, 2, 3, 4, 5].map((i) => `<span>${icon(options[0], 96, '50%')} ${icon(options[i], 96, '50%')}</span>`).join('')}</div>`
const b = await chromium.launch(); const p = await b.newPage({ viewport: { width: 1440, height: 860 }, deviceScaleFactor: 1.5 }); await p.setContent(html)
await p.screenshot({ path: new URL('sheet.png', import.meta.url).pathname }); await b.close()

// design/tokens.json -> design/tokens.css and the app's Theme.kt. `--check` fails when either is out of date.
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const design = join(dirname(fileURLToPath(import.meta.url)), '..')
const t = JSON.parse(readFileSync(join(design, 'tokens.json'), 'utf8'))
const kebab = (s) => s.replace(/[A-Z]/g, (c) => '-' + c.toLowerCase())
const cap = (s) => s[0].toUpperCase() + s.slice(1)
const styles = Object.entries(t.type).filter(([, v]) => typeof v === 'object')
const argb = (h) => '0x' + (h.length === 9 ? h.slice(1) : 'FF' + h.slice(1)).toUpperCase()
const cssColor = (h) => (h.length === 9 ? '#' + h.slice(3) + h.slice(1, 3) : h)

const colors = (m) => Object.entries(t.color[m]).map(([k, v]) => `  --${kebab(k)}: ${cssColor(v)};`).join('\n')
const css = `/* Generated from tokens.json by design/tools/tokens.mjs. Do not edit. */
:root {
${colors('light')}
${styles.map(([k, v]) => `  --type-${k}: ${v.weight} ${v.size}px/${v.line}px var(--family);`).join('\n')}
  --family: '${t.type.family}', sans-serif;
${Object.entries(t.space).map(([k, v]) => `  --space-${k}: ${v}px;`).join('\n')}
${Object.entries(t.radius).map(([k, v]) => `  --radius-${k}: ${v}px;`).join('\n')}
${Object.entries(t.icon).map(([k, v]) => `  --icon-${k}: ${v}px;`).join('\n')}
${Object.entries(t.size).map(([k, v]) => `  --size-${kebab(k)}: ${v}px;`).join('\n')}
${Object.entries(t.motion).map(([k, v]) => (Array.isArray(v) ? `  --motion-${kebab(k)}: cubic-bezier(${v.join(', ')});` : `  --motion-${kebab(k.replace('Ms', ''))}: ${v}ms;`)).join('\n')}
${Object.entries(t.opacity).map(([k, v]) => `  --opacity-${kebab(k)}: ${v};`).join('\n')}
}
[data-theme='dark'] {
${colors('dark')}
}
`

const names = Object.keys(t.color.light)
const f = (n) => (Number.isInteger(n) ? `${n}f` : `${n}f`)
const kt = `// Generated from design/tokens.json by design/tools/tokens.mjs. Do not edit.
package app.abfahrt.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
class Palette(
${names.map((n) => `    val ${n}: Color,`).join('\n')}
)

val LightPalette = Palette(
${names.map((n) => `    ${n} = Color(${argb(t.color.light[n])}),`).join('\n')}
)

val DarkPalette = Palette(
${names.map((n) => `    ${n} = Color(${argb(t.color.dark[n])}),`).join('\n')}
)

object Type {
${styles.map(([k, v]) => `    val ${k} = TextStyle(fontFamily = AppFont, fontSize = ${v.size}.sp, lineHeight = ${v.line}.sp, fontWeight = FontWeight(${v.weight}), fontFeatureSettings = "tnum")`).join('\n')}
}

object Space {
${Object.entries(t.space).map(([k, v]) => `    val ${k} = ${v}.dp`).join('\n')}
}

object Radius {
${Object.entries(t.radius).map(([k, v]) => `    val ${k} = ${v}.dp`).join('\n')}
}

object IconSize {
${Object.entries(t.icon).map(([k, v]) => `    val ${k} = ${v}.dp`).join('\n')}
}

object Sizes {
${Object.entries(t.size).map(([k, v]) => `    val ${k} = ${v}.dp`).join('\n')}
}

object Motion {
${Object.entries(t.motion).map(([k, v]) => (Array.isArray(v) ? `    val ${k} = CubicBezierEasing(${v.map(f).join(', ')})` : `    const val ${k} = ${v}`)).join('\n')}
}

object Opacity {
${Object.entries(t.opacity).map(([k, v]) => `    const val ${k} = ${v}f`).join('\n')}
}
`

const outputs = [[join(design, 'tokens.css'), css], [join(design, '../app/src/main/kotlin/app/abfahrt/ui/theme/Theme.kt'), kt]]
for (const [path, text] of outputs) {
  if (process.argv.includes('--check')) {
    let old = ''
    try { old = readFileSync(path, 'utf8') } catch {}
    if (old !== text) { console.error(`${path} is out of date. Run npm run tokens.`); process.exitCode = 1 }
  } else { mkdirSync(dirname(path), { recursive: true }); writeFileSync(path, text) }
}

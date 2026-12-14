// Shared fixtures and component templates for the mock-ups. Data: real stations, lines and colours.
export const q = new URLSearchParams(location.search)
document.documentElement.dataset.theme = q.get('theme') ?? 'light'
export const state = q.get('state') ?? 'default'

const L = (bg, fg = 'FFFFFF', kind = 'r', icon) => ({ bg, fg, kind, icon })
export const lines = {
  U2: L('DA421E'), U5: L('7E5330'), U8: L('224F86'), U6: L('8C6DAB'), U9: L('F3791D', '000000'),
  S41: L('AD5937', 'FFFFFF', 's'), S42: L('CB6418', 'FFFFFF', 's'), S8: L('66AA22', '000000', 's'), S3: L('0066AD', 'FFFFFF', 's'),
  S5: L('EB7405', '000000', 's'), S7: L('816DA6', 'FFFFFF', 's'), S9: L('992746', 'FFFFFF', 's'), S1: L('DA6BA2', 'FFFFFF', 's'),
  M1: L('63B9E9', '000000'), M2: L('7AB929', '000000'), M4: L('CA1214'), M5: L('C8893B', '000000'), M6: L('005695'), M10: L('007B3D'), 12: L('8870AB'),
  M29: L('95276E'), M41: L('95276E'), 100: L('95276E'), 200: L('95276E'), 300: L('95276E'), 247: L('95276E'), N2: L('95276E'), N5: L('95276E'), N8: L('95276E'),
  'U2!': { ...L('DA421E'), icon: 'directions_bus', label: 'U2' }, 'M1!': { ...L('63B9E9', '000000'), icon: 'directions_bus', label: 'M1' },
}
export const ic = (n, c = '') => `<i class="ic ${c}">${n}</i>`
export const badge = (id) => { const l = lines[id]; return `<span class="badge ${l.kind}" style="--bg:#${l.bg};--fg:#${l.fg}">${l.icon ? ic(l.icon) : ''}${l.label ?? id}</span>` }
export const delta = (d) => (d ? `<span class="delta">${d > 0 ? '+' : '−'}${Math.abs(d)}</span>` : '')
// d: [minutes | 'HH:mm', flags]; flags: l live, s scheduled, x cancelled, g gone; d = delay
export const dep = (m, f = 'l', d = 0, to) => ({ m, live: f.includes('l'), x: f.includes('x'), gone: f.includes('g'), d, to })
export const time = (d) => {
  const c = ['t', d.live || d.x || d.gone ? '' : 'sched', d.x ? 'cancel' : '', d.gone ? 'gone' : '', d.m === 0 && !d.gone && !d.x ? 'now' : '', typeof d.m === 'string' ? 'clock' : ''].join(' ')
  const cue = d.x ? ic('cancel', 'cue') : d.gone ? ic('arrow_outward', 'cue') : d.live ? ic('rss_feed', 'cue') : ''
  return `<span class="${c}"><b>${d.m}</b><span class="cues">${cue}${d.gone || d.x ? '' : delta(d.d)}</span></span>`
}
export const next = (d) => `<span class="n ${d.x ? 'cancel' : d.live ? '' : 'sched'}">${d.m}${d.x ? ic('cancel', 'cue') : delta(d.d)}</span>`
export const chrome = (html) => { document.body.innerHTML = `<div class="status"><span>21:29</span><span>${ic('signal_cellular_alt')}${ic('battery_5_bar')}</span></div>${html}<div class="gesture"></div>` }
export const modeIcon = { S: 'train', U: 'subway', T: 'tram', B: 'directions_bus' }
export const modes = (m) => [...m].map((x) => ic(modeIcon[x])).join('')

const r = (line, dir, ...deps) => ({ line, dir, deps })
export const favourites = [
  { name: 'Eberswalder Str.', dist: 140, brg: 35, modes: 'UT', state: 'fresh', rows: [
    r('U2', 'Pankow', dep(0, 'g'), dep(4), dep(9)), r('U2', 'Ruhleben', dep(0), dep(6, 'l', 1), dep(11)),
    r('M10', 'Warschauer Str.', dep(3, 'l', 2), dep(12), dep(22, 's')), r('M10', 'Turmstr.', dep(5, 'x'), dep(15), dep(25, 's'))] },
  { name: 'Schönhauser Allee', dist: 820, brg: 10, modes: 'SUT', state: 'loading', rows: [r('S41', 'Ringbahn', dep(7, 's'), dep(17, 's'), dep(27, 's'))] },
]
export const nearby = [
  { name: 'Milastr.', dist: 210, brg: 340, modes: 'T', state: 'fresh', rows: [r('M1!', 'Schillerstr.', dep(2, 'l', -1), dep(12), dep(22, 's')), r('M1!', 'Hackescher Markt', dep(8), dep(18), dep(28, 's'))] },
  { name: 'Friedrich-Ludwig-Jahn-Sportpark', dist: 330, brg: 265, modes: 'T', state: 'stale', rows: [r('M10', 'Warschauer Str.', dep(1, 's'), dep(11, 's'), dep(21, 's'))] },
  { name: 'Danziger Str./Schliemannstr.', dist: 450, brg: 95, modes: 'B', state: 'error', rows: [r('N2', 'Hadlichstr.', dep('00:42', 's'), dep('01:12', 's'))] },
]
export const alex = [
  { line: 'S3', rows: [r('S3', 'Erkner', dep(3), dep(13), dep(23), dep(33, 's')), r('S3', 'Spandau', dep(4), dep(14), dep(24), dep(34, 's'))] },
  { line: 'S5', rows: [r('S5', 'Strausberg Nord', dep(8), dep(18, 'l', 0, 'Mahlsdorf'), dep(28), dep(38, 's')), r('S5', 'Westkreuz', dep(9, 'x'), dep(19), dep(29), dep(39, 's'))] },
  { line: 'S7', alert: 'Ahrensfelde–Marzahn: nur alle 20 Minuten, Weichenreparatur.', rows: [r('S7', 'Ahrensfelde', dep(16), dep(26), dep(36, 's'), dep(46, 's')), r('S7', 'Potsdam Hauptbahnhof', dep(1), dep(11), dep(21), dep(31, 's'))] },
  { line: 'U2', rows: [r('U2', 'Pankow', dep(0, 'g'), dep(2, 'l', 1), dep(12), dep(22)), r('U2', 'Ruhleben', dep(6), dep(16, 'l', 0, 'Theodor-Heuss-Platz'), dep(26), dep(36, 's'))] },
  { line: 'U5', rows: [r('U5', 'Hönow', dep(7), dep(17), dep(27), dep(37, 's')), r('U5', 'Hauptbahnhof', dep(10, 'l', 2), dep(18), dep(28), dep(38, 's'))] },
  { line: 'U8', rows: [r('U8', 'Wittenau', dep(0), dep(9), dep(19), dep(29)), r('U8', 'Hermannstr.', dep(1), dep(11), dep(21), dep(31, 's'))] },
  { line: 'M4', rows: [r('M4', 'Zingster Str.', dep(3), dep(10, 'l', 0, 'Falkenberg'), dep(16), dep(23)), r('M4', 'Hackescher Markt', dep(5, 'l', -2), dep(13, 'l', 2), dep(17), dep(25, 's'))] },
  { line: 'M5', rows: [r('M5', 'Zingster Str.', dep(5, 'l', -2), dep(25), dep(45, 's')), r('M5', 'Lüneburger Str.', dep(1, 'l', -2), dep(22, 'l', 2), dep(42, 's'))] },
  { line: '100', rows: [r('100', 'Zoologischer Garten', dep(8, 's'), dep(18), dep(28, 's')), r('100', 'Memhardstr.', dep(7), dep(19, 'l', 2), dep(37, 's'))] },
  { line: '200', rows: [r('200', 'Michelangelostr.', dep(4, 'l', -1), dep(17), dep(27, 's')), r('200', 'Zoologischer Garten', dep(2, 'l', 3), dep(11), dep(21, 's'))] },
]
export const results = [
  { name: 'Alexanderplatz', hit: 4, modes: 'SUTB', lines: ['S3', 'S5', 'S7', 'S9', 'U2', 'U5', 'U8', 'M2', 'M4', 'M5', 'M6'], more: 16 },
  { name: 'Alexandrinenstr.', hit: 4, modes: 'B', lines: ['247'], more: 0 },
  { name: 'Alex-Wedding-Str.', hit: 4, modes: 'TB', lines: ['M4', 'M5', 'M6', '200'], more: 0 },
  { name: 'Alexander-Meißner-Str.', hit: 4, modes: 'B', lines: ['M41'], more: 2 },
]
export const arrow = (b) => `<i class="ic" style="transform:rotate(${b}deg)">navigation</i>`
export const cue = (s) => s === 'loading' ? `<i class="ic pulse" title="refreshing">sync</i>` : s === 'stale' ? ic('history') : s === 'error' ? `<i class="ic" style="color:var(--error)">cloud_off</i>` : ''

// ---- Final system: the timeline ----
// Position is time. Each lane starts at "now"; the lead pip is the next service that still runs and has not left.
export const lead = (deps) => deps.find((d) => !d.gone && !d.x)
const x = (m, span) => `${(m / span) * 100}%`
export const pip = (r, d, span, isLead) => {
  const l = lines[r.line]
  if (typeof d.m === 'string' || d.m > span) return ''
  const c = ['pip', isLead ? 'lead' : '', d.x ? 'x' : d.gone ? 'g' : d.live ? 'l' : 's', d.m === 0 && isLead ? 'now' : ''].join(' ')
  const tag = d.x ? ic('cancel', 'cue tag') : d.gone ? ic('arrow_outward', 'cue tag') : d.d ? `<span class="tag ${d.d > 0 ? '' : 'early'}">${d.d > 0 ? '+' : '−'}${Math.abs(d.d)}</span>` : ''
  return `<span class="${c}" style="left:${d.gone ? '0' : x(d.m, span)};--bg:#${l.bg};--fg:#${l.fg}">${d.gone ? '' : d.m}${tag}${d.to ? `<em>${d.to}</em>` : ''}</span>`
}
export const axis = (r, span, opts = {}) => {
  const first = lead(r.deps)
  const beyond = first && typeof first.m === 'string' ? `<span class="beyond">${first.m}</span>` : ''
  return `<div class="ax ${opts.cls ?? ''}">${opts.loading ? '<i class="sk" style="left:12%"></i><i class="sk" style="left:45%"></i><i class="sk" style="left:78%"></i>' : [...r.deps].reverse().map((d) => pip(r, d, span, d === first)).join('') + beyond}</div>`
}
export const scale = (marks, span) => `<div class="scale">${marks.map((m) => `<span style="left:${x(m, span)}">${m}</span>`).join('')}</div>`

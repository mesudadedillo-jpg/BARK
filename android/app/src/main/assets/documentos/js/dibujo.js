/* Formas, rellenos y líneas de DrawingML (Word, Excel y PowerPoint) dibujados en SVG. Medidas en puntos. */
import { at, num, hijo, hijos, css, ruta } from './xml.js';
const SVG = 'http://www.w3.org/2000/svg';
let ids = 0;
export const svg = (n, a = {}, ...h) => { const e = document.createElementNS(SVG, n); for (const k in a) if (a[k] != null) e.setAttribute(k, a[k]); e.append(...h); return e; };
export const EMU = 12700;
const r2 = v => Math.round(v * 100) / 100;
const poli = (...p) => 'M' + p.map(([x, y]) => r2(x) + ' ' + r2(y)).join('L') + 'Z';
const regular = (n, w, h, g = -90) => poli(...Array.from({ length: n }, (_, i) => { const a = (g + i * 360 / n) * Math.PI / 180; return [w / 2 + Math.cos(a) * w / 2, h / 2 + Math.sin(a) * h / 2]; }));
const elipse = (w, h, x = 0, y = 0) => `M${x} ${y + h / 2}a${w / 2} ${h / 2} 0 1 1 ${w} 0a${w / 2} ${h / 2} 0 1 1 ${-w} 0Z`;
const redondo = (w, h, a, b = a, c = a, d = a) => `M${a} 0H${w - b}${b ? `A${b} ${b} 0 0 1 ${w} ${b}` : ''}V${h - c}${c ? `A${c} ${c} 0 0 1 ${w - c} ${h}` : ''}H${d}${d ? `A${d} ${d} 0 0 1 0 ${h - d}` : ''}V${a}${a ? `A${a} ${a} 0 0 1 ${a} 0` : ''}Z`;
const punto = (w, h, g) => [w / 2 + Math.cos(g * Math.PI / 180) * w / 2, h / 2 + Math.sin(g * Math.PI / 180) * h / 2];
const flecha = (w, h, a1, a2) => { const c = Math.min(w, a2 * Math.min(w, h)), g = h * (1 - a1) / 2; return [[0, g], [w - c, g], [w - c, 0], [w, h / 2], [w - c, h], [w - c, h - g], [0, h - g]]; };

/** Trazo de una forma prediseñada. A = ajustes (0..1), con sus valores por defecto. */
export function trazo(n, w, h, A = {}) {
  const m = Math.min(w, h), a = (k, d) => A[k] ?? d;
  switch (n) {
    case 'rect': case 'flowChartProcess': case 'actionButtonBlank': case 'textBox': return poli([0, 0], [w, 0], [w, h], [0, h]);
    case 'roundRect': case 'flowChartAlternateProcess': return redondo(w, h, m * Math.min(.5, a('adj', .16667)));
    case 'round1Rect': return redondo(w, h, 0, m * a('adj', .16667), 0, 0);
    case 'round2SameRect': { const x = m * a('adj1', .16667), y = m * a('adj2', 0); return redondo(w, h, x, x, y, y); }
    case 'round2DiagRect': { const x = m * a('adj1', .16667), y = m * a('adj2', 0); return redondo(w, h, x, y, x, y); }
    case 'snip1Rect': { const x = m * a('adj', .16667); return poli([0, 0], [w - x, 0], [w, x], [w, h], [0, h]); }
    case 'snip2SameRect': { const x = m * a('adj1', .16667); return poli([x, 0], [w - x, 0], [w, x], [w, h], [0, h], [0, x]); }
    case 'snip2DiagRect': { const x = m * a('adj2', .16667); return poli([0, 0], [w - x, 0], [w, x], [w, h], [x, h], [0, h - x]); }
    case 'snipRoundRect': { const x = m * .16667; return poli([x, 0], [w - x, 0], [w, x], [w, h], [0, h], [0, x]); }
    case 'flowChartTerminator': return redondo(w, h, m / 2);
    case 'ellipse': case 'flowChartConnector': case 'flowChartOnlineStorage': return elipse(w, h);
    case 'triangle': case 'flowChartExtract': return poli([w * a('adj', .5), 0], [w, h], [0, h]);
    case 'flowChartMerge': return poli([0, 0], [w, 0], [w / 2, h]);
    case 'rtTriangle': return poli([0, 0], [w, h], [0, h]);
    case 'diamond': case 'flowChartDecision': return poli([w / 2, 0], [w, h / 2], [w / 2, h], [0, h / 2]);
    case 'parallelogram': case 'flowChartInputOutput': { const x = Math.min(w, m * a('adj', .25)); return poli([x, 0], [w, 0], [w - x, h], [0, h]); }
    case 'trapezoid': { const x = Math.min(w / 2, m * a('adj', .25)); return poli([x, 0], [w - x, 0], [w, h], [0, h]); }
    case 'homePlate': case 'flowChartOffpageConnector': { const x = Math.min(w, m * a('adj', .5)); return poli([0, 0], [w - x, 0], [w, h / 2], [w - x, h], [0, h]); }
    case 'chevron': { const x = Math.min(w, m * a('adj', .5)); return poli([0, 0], [w - x, 0], [w, h / 2], [w - x, h], [0, h], [x, h / 2]); }
    case 'pentagon': return regular(5, w, h); case 'hexagon': case 'flowChartPreparation': { const x = Math.min(w / 2, m * a('adj', .25)); return poli([x, 0], [w - x, 0], [w, h / 2], [w - x, h], [x, h], [0, h / 2]); }
    case 'heptagon': return regular(7, w, h); case 'octagon': { const x = m * a('adj', .29289); return poli([x, 0], [w - x, 0], [w, x], [w, h - x], [w - x, h], [x, h], [0, h - x], [0, x]); }
    case 'decagon': return regular(10, w, h); case 'dodecagon': return regular(12, w, h);
    case 'plus': case 'mathPlus': { const x = m * a(n === 'plus' ? 'adj' : 'adj1', .25); return poli([x, 0], [w - x, 0], [w - x, x], [w, x], [w, h - x], [w - x, h - x], [w - x, h], [x, h], [x, h - x], [0, h - x], [0, x], [x, x]); }
    case 'mathMinus': return poli([w * .13, h * .38], [w * .87, h * .38], [w * .87, h * .62], [w * .13, h * .62]);
    case 'star4': case 'star5': case 'star6': case 'star7': case 'star8': case 'star10': case 'star12': case 'star16': case 'star24': case 'star32': { const k = +n.slice(4), q = a('adj', { 4: .125, 5: .19098, 6: .28868, 7: .34601 }[k] || .375) * 2; return poli(...Array.from({ length: k * 2 }, (_, i) => { const g = (-90 + i * 180 / k) * Math.PI / 180, s = i % 2 ? q : 1; return [w / 2 + Math.cos(g) * w / 2 * s, h / 2 + Math.sin(g) * h / 2 * s]; })); }
    case 'rightArrow': return poli(...flecha(w, h, a('adj1', .5), a('adj2', .5)));
    case 'leftArrow': return poli(...flecha(w, h, a('adj1', .5), a('adj2', .5)).map(([x, y]) => [w - x, y]));
    case 'downArrow': return poli(...flecha(h, w, a('adj1', .5), a('adj2', .5)).map(([x, y]) => [y, x]));
    case 'upArrow': return poli(...flecha(h, w, a('adj1', .5), a('adj2', .5)).map(([x, y]) => [y, h - x]));
    case 'leftRightArrow': { const c = Math.min(w / 2, a('adj2', .5) * m), g = h * (1 - a('adj1', .5)) / 2; return poli([0, h / 2], [c, 0], [c, g], [w - c, g], [w - c, 0], [w, h / 2], [w - c, h], [w - c, h - g], [c, h - g], [c, h]); }
    case 'notchedRightArrow': case 'stripedRightArrow': { const f = flecha(w, h, a('adj1', .5), a('adj2', .5)); return poli(...f, [m * .25, h / 2]); }
    case 'line': case 'straightConnector1': return `M0 0L${w} ${h}`;
    case 'bentConnector2': return `M0 0H${w}V${h}`; case 'bentConnector3': case 'bentConnector4': case 'bentConnector5': { const x = w * a('adj1', .5); return `M0 0H${x}V${h}H${w}`; }
    case 'curvedConnector2': return `M0 0C${w / 2} 0 ${w} ${h / 2} ${w} ${h}`; case 'curvedConnector3': case 'curvedConnector4': case 'curvedConnector5': { const x = w * a('adj1', .5); return `M0 0C${x} 0 ${x} ${h} ${w} ${h}`; }
    case 'wedgeRectCallout': case 'borderCallout1': { const x = w * (.5 + a('adj1', -.20833)), y = h * (.5 + a('adj2', .625)); return poli([0, 0], [w, 0], [w, h], ...(y > h ? [[w * .42, h], [x, y], [w * .17, h]] : []), [0, h], ...(y < 0 ? [[0, 0], [w * .17, 0], [x, y], [w * .42, 0]] : [])); }
    case 'wedgeRoundRectCallout': { const x = w * (.5 + a('adj1', -.20833)), y = h * (.5 + a('adj2', .625)); return redondo(w, h, m * .16667) + (y > h ? poli([w * .17, h - 1], [x, y], [w * .42, h - 1]) : y < 0 ? poli([w * .17, 1], [x, y], [w * .42, 1]) : ''); }
    case 'wedgeEllipseCallout': { const x = w * (.5 + a('adj1', -.20833)), y = h * (.5 + a('adj2', .625)); return elipse(w, h) + poli([w * .3, h * .9], [x, y], [w * .5, h * .95]); }
    case 'cloud': case 'cloudCallout': { let s = ''; for (const [x, y, q] of [[.05, .3, .42], [.2, .05, .4], [.45, .02, .38], [.6, .2, .4], [.5, .5, .4], [.2, .5, .45]]) s += elipse(w * q, h * q * 1.2, w * x, h * y); return s; }
    case 'donut': { const x = m * a('adj', .25); return elipse(w, h) + elipse(w - 2 * x, h - 2 * x, x, x); }
    case 'frame': { const x = m * a('adj1', .125); return poli([0, 0], [w, 0], [w, h], [0, h]) + poli([x, x], [x, h - x], [w - x, h - x], [w - x, x]); }
    case 'arc': case 'pie': case 'chord': { const g1 = (A.adj1 != null ? A.adj1 * 100000 / 60000 : n === 'arc' ? 270 : n === 'chord' ? 45 : 0), g2 = (A.adj2 != null ? A.adj2 * 100000 / 60000 : n === 'arc' ? 0 : 270), [x1, y1] = punto(w, h, g1), [x2, y2] = punto(w, h, g2), d = (g2 - g1 + 360) % 360; return `M${r2(x1)} ${r2(y1)}A${w / 2} ${h / 2} 0 ${d > 180 ? 1 : 0} 1 ${r2(x2)} ${r2(y2)}` + (n === 'pie' ? `L${w / 2} ${h / 2}Z` : n === 'chord' ? 'Z' : ''); }
    case 'blockArc': { const g1 = A.adj1 != null ? A.adj1 * 100000 / 60000 : 180, g2 = A.adj2 != null ? A.adj2 * 100000 / 60000 : 0, x = m * a('adj3', .25), d = (g2 - g1 + 360) % 360 || 360, p = punto(w, h, g1), q = punto(w, h, g2), I = g => { const [u, v] = punto(w - 2 * x, h - 2 * x, g); return [u + x, v + x]; }, s = I(g2), t = I(g1), L = d > 180 ? 1 : 0; return `M${p.map(r2).join(' ')}A${w / 2} ${h / 2} 0 ${L} 1 ${q.map(r2).join(' ')}L${s.map(r2).join(' ')}A${w / 2 - x} ${h / 2 - x} 0 ${L} 0 ${t.map(r2).join(' ')}Z`; }
    case 'heart': return `M${w / 2} ${h * .25}C${w * .7} ${-h * .15} ${w * 1.2} ${h * .3} ${w / 2} ${h}C${-w * .2} ${h * .3} ${w * .3} ${-h * .15} ${w / 2} ${h * .25}Z`;
    case 'teardrop': return `M0 ${h / 2}A${w / 2} ${h / 2} 0 0 1 ${w / 2} 0H${w}V${h / 2}A${w / 2} ${h / 2} 0 0 1 0 ${h / 2}Z`;
    case 'can': case 'flowChartMagneticDisk': { const y = m * a('adj', .25) / 2; return `M0 ${y}A${w / 2} ${y} 0 0 1 ${w} ${y}V${h - y}A${w / 2} ${y} 0 0 1 0 ${h - y}ZM0 ${y}A${w / 2} ${y} 0 0 0 ${w} ${y}`; }
    case 'cube': { const y = m * a('adj', .25); return poli([0, y], [w - y, y], [w - y, h], [0, h]) + poli([0, y], [y, 0], [w, 0], [w - y, y]) + poli([w - y, y], [w, 0], [w, h - y], [w - y, h]); }
    case 'flowChartDocument': return `M0 0H${w}V${h * .85}C${w * .6} ${h * .75} ${w * .5} ${h * 1.1} 0 ${h * .93}Z`;
    case 'flowChartManualInput': return poli([0, h * .2], [w, 0], [w, h], [0, h]); case 'flowChartManualOperation': return poli([0, 0], [w, 0], [w * .8, h], [w * .2, h]); case 'flowChartDelay': return `M0 0H${w / 2}A${w / 2} ${h / 2} 0 0 1 ${w / 2} ${h}H0Z`;
    case 'leftBracket': case 'leftBrace': return n === 'leftBracket' ? `M${w} 0Q0 0 0 ${h * .1}V${h * .9}Q0 ${h} ${w} ${h}` : `M${w} 0Q${w / 2} 0 ${w / 2} ${h * .08}V${h * .42}Q${w / 2} ${h / 2} 0 ${h / 2}Q${w / 2} ${h / 2} ${w / 2} ${h * .58}V${h * .92}Q${w / 2} ${h} ${w} ${h}`;
    case 'rightBracket': case 'rightBrace': return n === 'rightBracket' ? `M0 0Q${w} 0 ${w} ${h * .1}V${h * .9}Q${w} ${h} 0 ${h}` : `M0 0Q${w / 2} 0 ${w / 2} ${h * .08}V${h * .42}Q${w / 2} ${h / 2} ${w} ${h / 2}Q${w / 2} ${h / 2} ${w / 2} ${h * .58}V${h * .92}Q${w / 2} ${h} 0 ${h}`;
    case 'halfFrame': { const x = m * .33; return poli([0, 0], [w, 0], [w - x, x], [x, x], [x, h - x], [0, h]); } case 'corner': { const x = m * a('adj1', .5), y = m * a('adj2', .5); return poli([0, 0], [y, 0], [y, h - x], [w, h - x], [w, h], [0, h]); } case 'diagStripe': return poli([0, h / 2], [w / 2, 0], [w, 0], [0, h]);
    case 'lightningBolt': return poli([w * .39, 0], [w * .59, h * .28], [w * .51, h * .31], [w * .77, h * .55], [w * .68, h * .59], [w, h], [w * .46, h * .69], [w * .57, h * .64], [w * .24, h * .46], [w * .36, h * .39], [0, h * .18]);
    default: return poli([0, 0], [w, 0], [w, h], [0, h]);
  }
}
const ABIERTAS = /onnector|^line$|^arc$|Brace$|Bracket$/;

function propio(g, w, h) { // forma libre: guías + trazos
  const V = { w, h, l: 0, t: 0, r: w, b: h, hc: w / 2, vc: h / 2, wd2: w / 2, hd2: h / 2, ss: Math.min(w, h), ls: Math.max(w, h), cd2: 10800000, cd4: 5400000, '3cd4': 16200000 }, e = EMU; for (const k of ['w', 'h', 'r', 'b', 'hc', 'vc', 'wd2', 'hd2', 'ss', 'ls']) V[k] *= e;
  const v = s => s == null ? 0 : s in V ? V[s] : parseFloat(s) || 0;
  for (const q of [...hijos(hijo(g, 'avLst')), ...hijos(hijo(g, 'gdLst'))]) {
    const [o, a, b, c] = (at(q, 'fmla') || '').split(/\s+/), x = v(a), y = v(b), z = v(c), R = 60000 * 180 / Math.PI;
    V[at(q, 'name')] = { '*/': () => z ? x * y / z : 0, '+-': () => x + y - z, '+/': () => z ? (x + y) / z : 0, '?:': () => x > 0 ? y : z, abs: () => Math.abs(x), max: () => Math.max(x, y), min: () => Math.min(x, y), pin: () => Math.max(x, Math.min(y, z)), sqrt: () => Math.sqrt(x), mod: () => Math.hypot(x, y, z), val: () => x, sin: () => x * Math.sin(y / R), cos: () => x * Math.cos(y / R), tan: () => x * Math.tan(y / R), at2: () => Math.atan2(y, x) * R, cat2: () => x * Math.cos(Math.atan2(z, y)), sat2: () => x * Math.sin(Math.atan2(z, y)) }[o]?.() ?? 0;
  }
  return hijos(hijo(g, 'pathLst'), 'path').map(p => {
    const pw = num(p, 'w'), ph = num(p, 'h'), sx = pw ? w / pw : 1 / e, sy = ph ? h / ph : 1 / e; let d = '', cx = 0, cy = 0;
    const pt = q => { cx = v(at(q, 'x')) * sx; cy = v(at(q, 'y')) * sy; return r2(cx) + ' ' + r2(cy); };
    for (const c of hijos(p)) {
      if (c.localName === 'moveTo') d += 'M' + pt(c.firstElementChild); else if (c.localName === 'lnTo') d += 'L' + pt(c.firstElementChild); else if (c.localName === 'cubicBezTo') d += 'C' + hijos(c).map(pt).join(' '); else if (c.localName === 'quadBezTo') d += 'Q' + hijos(c).map(pt).join(' '); else if (c.localName === 'close') d += 'Z';
      else if (c.localName === 'arcTo') { const rx = v(at(c, 'wR')) * sx, ry = v(at(c, 'hR')) * sy, s = v(at(c, 'stAng')) / 60000 * Math.PI / 180, q = v(at(c, 'swAng')) / 60000 * Math.PI / 180, ox = cx - rx * Math.cos(s), oy = cy - ry * Math.sin(s); const parte = Math.abs(q) > 6.2 ? 2 : 1; for (let i = 1; i <= parte; i++) { const f = s + q * i / parte; cx = ox + rx * Math.cos(f); cy = oy + ry * Math.sin(f); d += `A${r2(rx)} ${r2(ry)} 0 ${Math.abs(q / parte) > Math.PI ? 1 : 0} ${q > 0 ? 1 : 0} ${r2(cx)} ${r2(cy)}`; } }
    }
    return { d, relleno: at(p, 'fill') !== 'none', linea: at(p, 'stroke') !== '0' };
  });
}

/** Lee un relleno. cx: {tema, mapa, imagen(rId), grupo} */
export function relleno(e, cx, ph) {
  if (!e) return null;
  switch (e.localName) {
    case 'noFill': return { nada: true };
    case 'solidFill': { const c = cx.tema.color(e, cx.mapa, ph); return c ? { color: c } : null; }
    case 'gradFill': { const g = hijos(hijo(e, 'gsLst'), 'gs').map(x => ({ p: num(x, 'pos') / 1000, c: cx.tema.color(x, cx.mapa, ph) })).filter(x => x.c).sort((a, b) => a.p - b.p); return g.length ? { grad: g, ang: num(hijo(e, 'lin'), 'ang') / 60000, radial: !!hijo(e, 'path') } : null; }
    case 'blipFill': { const b = hijo(e, 'blip'); return { img: cx.imagen(at(b, 'embed')), alfa: num(hijo(b, 'alphaModFix'), 'amt', 100000) / 100000, mosaico: !!hijo(e, 'tile'), rec: hijo(e, 'srcRect') }; }
    case 'pattFill': return { color: cx.tema.color(hijo(e, 'fgClr'), cx.mapa, ph) && { ...cx.tema.color(hijo(e, 'fgClr'), cx.mapa, ph), a: .5 } };
    case 'grpFill': return cx.grupo || null;
  } return null;
}
export const cssRelleno = f => !f || f.nada ? '' : f.color ? css(f.color) : f.grad ? (f.radial ? `radial-gradient(circle,${f.grad.map(g => css(g.c) + ' ' + g.p + '%').join(',')})` : `linear-gradient(${f.ang + 90}deg,${f.grad.map(g => css(g.c) + ' ' + g.p + '%').join(',')})`) : f.img ? `url("${f.img}") center/${f.mosaico ? 'auto' : '100% 100%'} ${f.mosaico ? 'repeat' : 'no-repeat'}` : '';
export const hijoRelleno = e => hijos(e).find(x => /Fill$/.test(x.localName));

/** Dibuja una forma; devuelve el <svg> (o null si no tiene nada que dibujar). */
export function forma(spPr, estilo, w, h, cx) {
  const geo = hijo(spPr, 'prstGeom'), libre = hijo(spPr, 'custGeom'), n = at(geo, 'prst') || 'rect';
  const A = {}; for (const g of hijos(hijo(geo, 'avLst'))) { const m = /val (-?[\d.]+)/.exec(at(g, 'fmla') || ''); if (m) A[at(g, 'name')] = +m[1] / 100000; }
  const fr = hijo(estilo, 'fillRef'), lr = hijo(estilo, 'lnRef');
  let f = relleno(hijoRelleno(spPr), cx); if (!f && fr && num(fr, 'idx') > 0) f = relleno(cx.tema.rellenos[num(fr, 'idx') - 1], cx, cx.tema.color(fr, cx.mapa)) || { color: cx.tema.color(fr, cx.mapa) };
  const base = lr && num(lr, 'idx') > 0 ? cx.tema.lineas[num(lr, 'idx') - 1] : null, ln = hijo(spPr, 'ln');
  let lf = relleno(hijoRelleno(ln), cx) || (base && (relleno(hijoRelleno(base), cx, cx.tema.color(lr, cx.mapa)))); const lw = num(ln, 'w', num(base, 'w', 9525)) / EMU;
  if (lf?.nada || !lf) lf = null; if ((!f || f.nada) && !lf) return null;
  const s = svg('svg', { width: w, height: h, viewBox: `0 0 ${Math.max(w, .01)} ${Math.max(h, .01)}`, style: `position:absolute;left:0;top:0;width:${w}pt;height:${h}pt;overflow:visible;pointer-events:none`, preserveAspectRatio: 'none' }), defs = svg('defs'); s.append(defs);
  const tinta = (x) => {
    if (!x || x.nada) return ['none', 1]; if (x.color) return ['#' + x.color.h, x.color.a]; const id = 'g' + (++ids);
    if (x.grad) { const p = x.grad.map(g => svg('stop', { offset: g.p + '%', 'stop-color': '#' + g.c.h, 'stop-opacity': g.c.a })); const a = x.ang * Math.PI / 180, c = Math.cos(a) / 2, q = Math.sin(a) / 2; defs.append(x.radial ? svg('radialGradient', { id }, ...p) : svg('linearGradient', { id, x1: .5 - c, y1: .5 - q, x2: .5 + c, y2: .5 + q }, ...p)); return [`url(#${id})`, 1]; }
    if (x.img) { const i = svg('image', { width: w, height: h, preserveAspectRatio: 'none', opacity: x.alfa }); i.setAttribute('href', x.img); defs.append(svg('pattern', { id, patternUnits: 'userSpaceOnUse', width: w, height: h }, i)); return [`url(#${id})`, 1]; } return ['none', 1];
  };
  const [fc, fa] = tinta(f), [lc, la] = tinta(lf), d = at(hijo(ln, 'prstDash'), 'val'), U = Math.max(lw, .5);
  const guion = { dash: [4, 3], sysDash: [3, 1], dot: [1, 3], sysDot: [1, 1], lgDash: [8, 3], dashDot: [4, 3, 1, 3], lgDashDot: [8, 3, 1, 3], sysDashDot: [3, 1, 1, 1] }[d]?.map(q => q * U).join(' ');
  const punta = (e, ini) => { const t = at(e, 'type'); if (!t || t === 'none' || !lf) return null; const id = 'm' + (++ids); defs.append(svg('marker', { id, viewBox: '0 0 10 10', refX: t === 'oval' ? 5 : 9, refY: 5, markerWidth: 4, markerHeight: 4, orient: ini ? 'auto-start-reverse' : 'auto' }, svg('path', { d: t === 'oval' ? 'M0 5a5 5 0 1 1 10 0a5 5 0 1 1-10 0' : t === 'diamond' ? 'M0 5L5 0L10 5L5 10Z' : 'M0 0L10 5L0 10Z', fill: lc }))); return `url(#${id})`; };
  for (const t of libre ? propio(libre, w, h) : [{ d: trazo(n, w, h, A), relleno: !ABIERTAS.test(n), linea: true }])
    s.append(svg('path', { d: t.d, fill: t.relleno ? fc : 'none', 'fill-opacity': fa, 'fill-rule': 'evenodd', stroke: t.linea ? lc : 'none', 'stroke-opacity': la, 'stroke-width': lw, 'stroke-dasharray': guion, 'stroke-linejoin': 'round', 'marker-start': punta(hijo(ln, 'headEnd'), true), 'marker-end': punta(hijo(ln, 'tailEnd')) }));
  return s;
}

/** Imagen con recorte, giro de bordes y forma. */
export function imagen(url, w, h, rec, radio) {
  const c = document.createElement('div'); c.style.cssText = `position:relative;overflow:hidden;width:${w}pt;height:${h}pt;${radio ? `border-radius:${radio};` : ''}`;
  if (!url) { c.className = 'sin-imagen'; c.textContent = 'Imagen que aquí no se ve, pero se conserva'; return c; }
  const i = document.createElement('img'); if (url.startsWith('_z/')) { i.loading = 'lazy'; i.decoding = 'async'; } i.src = url; i.draggable = false; const l = num(rec, 'l') / 1000, t = num(rec, 't') / 1000, r = num(rec, 'r') / 1000, b = num(rec, 'b') / 1000, fw = 100 / Math.max(1, 100 - l - r) * 100, fh = 100 / Math.max(1, 100 - t - b) * 100;
  i.style.cssText = `position:absolute;width:${fw}%;height:${fh}%;left:${-l * fw / 100}%;top:${-t * fh / 100}%;max-width:none`; c.append(i); return c;
}

export { ruta };

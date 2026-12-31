/* Detalles para que las diapositivas se vean como en PowerPoint: dónde va el texto dentro de cada forma, y las sombras del tema. */
import { at, num, hijo, hijos, ruta, css } from './xml.js';
import { Pptx } from './pptx.js';
const EMU = 12700, figura = Pptx.prototype.figura, cuerpo = Pptx.prototype.cuerpo;

/** El hueco de cada forma donde Office acomoda el texto: [izquierda, arriba, derecha, abajo]. */
export function hueco(n, w, h, A = {}) {
  const m = Math.min(w, h), a = (k, d) => A[k] ?? d, i = v => [v, v, w - v, h - v];
  switch (n) {
    case 'ellipse': case 'flowChartConnector': case 'wedgeEllipseCallout': return [w * .14645, h * .14645, w * .85355, h * .85355];
    case 'donut': return [w * .14645, h * .14645, w * .85355, h * .85355];
    case 'roundRect': case 'flowChartAlternateProcess': return i(m * Math.min(.5, a('adj', .16667)) * .29289); case 'wedgeRoundRectCallout': return i(m * a('adj3', .16667) * .29289);
    case 'triangle': { const x = w * a('adj', .5) / 2; return [x, h / 2, x + w / 2, h]; } case 'flowChartExtract': return [w / 4, h / 2, w * .75, h]; case 'flowChartMerge': return [w / 4, 0, w * .75, h / 2];
    case 'rtTriangle': return [w / 12, h * 7 / 12, w * 7 / 12, h * 11 / 12]; case 'diamond': case 'flowChartDecision': return [w / 4, h / 4, w * .75, h * .75];
    case 'homePlate': { const x = w - Math.min(w, m * a('adj', .5)); return [0, 0, (x + w) / 2, h]; } case 'chevron': { const x = Math.min(w, m * a('adj', .5)), y = w - x; return y > x ? [x, 0, y, h] : [0, 0, w, h]; }
    case 'octagon': return i(m * a('adj', .29289) / 2); case 'plus': { const x = m * a('adj', .25); return w >= h ? [0, x, w, h - x] : [x, 0, w - x, h]; }
    case 'star5': return [w * .309, h * .382, w * .691, h * .764]; case 'star4': return [w * .41, h * .41, w * .59, h * .59]; case 'star6': return [w * .25, h * .25, w * .75, h * .75]; case 'star8': case 'star10': case 'star12': case 'star16': case 'star24': case 'star32': return [w * .2, h * .2, w * .8, h * .8];
    case 'rightArrow': case 'leftArrow': case 'notchedRightArrow': { const y = h * (1 - a('adj1', .5)) / 2, c = Math.min(w, m * a('adj2', .5)), x = w - c + y * c / (h / 2); return n === 'leftArrow' ? [w - x, y, w, h - y] : [0, y, x, h - y]; }
    case 'downArrow': case 'upArrow': { const x = w * (1 - a('adj1', .5)) / 2, c = Math.min(h, m * a('adj2', .5)), y = h - c + x * c / (w / 2); return n === 'upArrow' ? [x, h - y, w - x, h] : [x, 0, w - x, y]; }
    case 'leftRightArrow': { const y = h * (1 - a('adj1', .5)) / 2; return [0, y, w, h - y]; }
    case 'cloud': case 'cloudCallout': return [w * .1378, h * .151, w * .7911, h * .8026]; case 'heart': return [w / 6, h / 4, w * 5 / 6, h * 2 / 3];
    case 'can': case 'flowChartMagneticDisk': return [0, m * a('adj', .25), w, h - m * a('adj', .25) / 2]; case 'cube': { const y = m * a('adj', .25); return [0, y, w - y, h]; }
    case 'parallelogram': case 'flowChartInputOutput': { const x = Math.min(w, m * a('adj', .25)); return [x / 2, 0, w - x / 2, h]; } case 'trapezoid': { const x = Math.min(w / 2, m * a('adj', .25)); return [x * .67, h * .22, w - x * .67, h]; }
    case 'hexagon': case 'flowChartPreparation': { const x = Math.min(w / 2, m * a('adj', .25)) * .55; return [x, Math.min(h * .1, x), w - x, h - Math.min(h * .1, x)]; } case 'pentagon': return [w * .191, h * .23, w * .809, h]; case 'flowChartTerminator': return [w * .047, h * .1464, w * .953, h * .8536];
    case 'flowChartDocument': return [0, 0, w, h * .802]; case 'flowChartManualInput': return [0, h * .2, w, h]; case 'flowChartManualOperation': return [w * .2, 0, w * .8, h]; case 'teardrop': return [w * .14645, h * .14645, w * .85355, h * .85355]; case 'frame': return i(m * a('adj1', .125));
    default: return null;
  }
}
const geometria = (e, her) => { for (const s of [e, ...her]) { const g = hijo(hijo(s, 'spPr'), 'prstGeom'); if (g) return g; if (hijo(hijo(s, 'spPr'), 'custGeom')) return null; } return null; };
Pptx.prototype.cuerpo = function (n, e, tx, her, ...r) {
  cuerpo.call(this, n, e, tx, her, ...r); const g = geometria(e, her), k = n.lastElementChild; if (!g || !k?.classList.contains('marco')) return; const w = parseFloat(n.style.width), h = parseFloat(n.style.height), A = {};
  for (const x of hijos(hijo(g, 'avLst'))) { const m = /val (-?[\d.]+)/.exec(at(x, 'fmla') || ''); if (m) A[at(x, 'name')] = m[1] / 100000; } const q = w > 0 && h > 0 && hueco(at(g, 'prst'), w, h, A); if (q) { const p = (v, t) => (v / t * 100).toFixed(3) + '%'; k.style.inset = `${p(q[1], h)} ${p(w - q[2], w)} ${p(h - q[3], h)} ${p(q[0], w)}`; }
};
/** El tema guarda tres sombras; la forma dice cuál usa. */
function sombra(e, tema, mapa, doc) {
  const i = num(ruta(e, 'style', 'effectRef'), 'idx'); if (!i || hijo(hijo(e, 'spPr'), 'effectLst')) return ''; const s = ruta(hijos(ruta(doc?.documentElement, 'themeElements', 'fmtScheme', 'effectStyleLst'))[i - 1], 'effectLst', 'outerShdw'); if (!s) return '';
  const a = num(s, 'dir') / 60000 * Math.PI / 180, d = num(s, 'dist') / EMU; return `drop-shadow(${(Math.cos(a) * d).toFixed(2)}pt ${(Math.sin(a) * d).toFixed(2)}pt ${(num(s, 'blurRad') / EMU / 2).toFixed(2)}pt ${css(tema.color(s, mapa, tema.color(ruta(e, 'style', 'effectRef'), mapa)))})`;
}
Pptx.prototype.figura = function (e, c, ...r) {
  const n = figura.call(this, e, c, ...r); if (n && (e.localName === 'sp' || e.localName === 'cxnSp') && n.firstElementChild?.localName === 'svg' && !n.firstElementChild.style.filter) { try { if (c.temaDoc === undefined) { const t = this.pq.porTipo(c.mas, 'theme')[0]; c.temaDoc = t ? this.pq.xml(t) : null; } const f = sombra(e, c.tema, c.mapa, c.temaDoc); if (f) n.firstElementChild.style.filter = f; } catch { /* sin sombra se entiende igual */ } } return n;
};

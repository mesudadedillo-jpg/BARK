/* Gráficas de Office: se dibujan con los valores guardados en el archivo. Se ven, no se editan; el original se conserva. */
import { at, num, hijo, hijos, todos, ruta, css } from './xml.js';
import { svg } from './dibujo.js';
const val = (e) => { const c = hijo(e, 'numCache') || hijo(hijo(e, 'numRef'), 'numCache') || hijo(e, 'numLit') || hijo(hijo(e, 'strRef'), 'strCache') || hijo(hijo(e, 'multiLvlStrRef'), 'multiLvlStrCache')?.firstElementChild; const r = []; for (const p of hijos(c, 'pt')) r[num(p, 'idx')] = hijo(p, 'v')?.textContent; const n = num(hijo(c, 'ptCount'), 'val', r.length); for (let i = 0; i < n; i++) r[i] ??= ''; return r; };
const texto = e => todos(e, 't').map(t => t.textContent).join('') || todos(e, 'v').map(t => t.textContent).join('');
export function grafica(doc, W, H, tema, mapa) {
  const raiz = svg('svg', { width: W, height: H, viewBox: `0 0 ${W} ${H}`, style: `width:${W}pt;height:${H}pt;display:block;background:#fff` }), T = (x, y, t, a = 'middle', tam = 9, extra = {}) => svg('text', { x, y, 'text-anchor': a, 'font-size': tam, fill: '#595959', 'font-family': 'Carlito,sans-serif', ...extra }, String(t));
  const ch = todos(doc.documentElement, 'chart')[0], area = hijo(ch, 'plotArea'); if (!area) return raiz;
  const col = (i, s) => { const c = tema.color(hijo(hijo(s, 'spPr'), 'solidFill') || hijo(ruta(s, 'spPr', 'ln'), 'solidFill'), mapa); return c ? css(c) : '#' + tema.c['accent' + (i % 6 + 1)]; };
  let y0 = 8; const tit = hijo(ch, 'title') && texto(hijo(ch, 'title')); if (tit) { raiz.append(T(W / 2, 18, tit, 'middle', 13)); y0 = 28; }
  const grupos = hijos(area).filter(e => /Chart$/.test(e.localName)), series = grupos.flatMap(g => hijos(g, 'ser').map(s => ({ s, g, tipo: g.localName })));
  if (!series.length) return raiz; series.forEach((x, i) => { x.color = col(i, x.s); x.n = texto(hijo(x.s, 'tx')) || 'Serie ' + (i + 1); x.v = val(hijo(x.s, 'val') || hijo(x.s, 'yVal')).map(v => v === '' ? null : +v); x.c = val(hijo(x.s, 'cat') || hijo(x.s, 'xVal')); });
  const pastel = /pie|doughnut/i.test(series[0].tipo), ley = pastel ? series[0].c.map((c, i) => [c, '#' + tema.c['accent' + (i % 6 + 1)]]) : series.map(x => [x.n, x.color]);
  if (pastel) { const pts = new Map(hijos(series[0].s, 'dPt').map(d => [num(hijo(d, 'idx'), 'val'), tema.color(hijo(hijo(d, 'spPr'), 'solidFill'), mapa)])); ley.forEach((l, i) => { if (pts.get(i)) l[1] = css(pts.get(i)); }); }
  let abajo = H - 6; if (hijo(ch, 'legend')) { let x = 0; const g = svg('g'); for (const [n, c] of ley) { g.append(svg('rect', { x, y: H - 14, width: 7, height: 7, fill: c }), T(x + 10, H - 7.5, n, 'start')); x += 22 + String(n).length * 4.6; } g.setAttribute('transform', `translate(${Math.max(4, (W - x) / 2)} 0)`); raiz.append(g); abajo = H - 22; }
  if (pastel) {
    const v = series[0].v.map(x => Math.max(0, x || 0)), t = v.reduce((a, b) => a + b, 0) || 1, R = Math.min(W - 20, abajo - y0) / 2, cx = W / 2, cy = (y0 + abajo) / 2, r = /doughnut/i.test(series[0].tipo) ? R * num(hijo(series[0].g, 'holeSize'), 'val', 50) / 100 : 0; let a = -Math.PI / 2;
    v.forEach((x, i) => { const b = a + x / t * Math.PI * 2 * .99999, L = b - a > Math.PI ? 1 : 0, P = (q, g) => (cx + Math.cos(g) * q) + ' ' + (cy + Math.sin(g) * q); raiz.append(svg('path', { d: r ? `M${P(R, a)}A${R} ${R} 0 ${L} 1 ${P(R, b)}L${P(r, b)}A${r} ${r} 0 ${L} 0 ${P(r, a)}Z` : `M${cx} ${cy}L${P(R, a)}A${R} ${R} 0 ${L} 1 ${P(R, b)}Z`, fill: ley[i]?.[1], stroke: '#fff' })); if (x / t > .04) { const g = (a + b) / 2, q = r ? (R + r) / 2 : R * .68; raiz.append(T(cx + Math.cos(g) * q, cy + Math.sin(g) * q + 3, Math.round(x / t * 100) + ' %', 'middle', 9, { fill: '#fff' })); } a = b; }); return raiz;
  }
  const hor = grupos.some(g => at(hijo(g, 'barDir'), 'val') === 'bar'), apil = /stacked/i.test(at(hijo(grupos[0], 'grouping'), 'val') || ''), cien = at(hijo(grupos[0], 'grouping'), 'val') === 'percentStacked', N = Math.max(...series.map(x => x.v.length), 1), cats = series[0].c.length ? series[0].c : Array.from({ length: N }, (_, i) => i + 1);
  if (cien) for (let i = 0; i < N; i++) { const t = series.reduce((a, x) => a + (x.v[i] || 0), 0) || 1; series.forEach(x => x.v[i] = (x.v[i] || 0) / t * 100); }
  let M = 0, m = 0; for (let i = 0; i < N; i++) if (apil) M = Math.max(M, series.reduce((a, x) => a + Math.max(0, x.v[i] || 0), 0)); else for (const x of series) { M = Math.max(M, x.v[i] || 0); m = Math.min(m, x.v[i] || 0); }
  const bruto = (M - m || 1) / 5, e10 = 10 ** Math.floor(Math.log10(bruto)), paso = [1, 2, 2.5, 5, 10].map(k => k * e10).find(k => k >= bruto); M = Math.ceil(M / paso) * paso || 1; m = Math.floor(m / paso) * paso;
  const x0 = hor ? 70 : 38, x1 = W - 10, y1 = abajo - 14, P = v => hor ? x0 + (v - m) / (M - m) * (x1 - x0) : y1 - (v - m) / (M - m) * (y1 - y0);
  for (let v = m; v <= M + paso / 2; v += paso) { const t = Math.abs(v) >= 1000 ? Math.round(v).toLocaleString('es-MX') : +v.toFixed(2); hor ? raiz.append(svg('path', { d: `M${P(v)} ${y0}V${y1}`, stroke: '#D9D9D9', 'stroke-width': .6 }), T(P(v), y1 + 10, t)) : raiz.append(svg('path', { d: `M${x0} ${P(v)}H${x1}`, stroke: '#D9D9D9', 'stroke-width': .6 }), T(x0 - 4, P(v) + 3, t, 'end')); }
  const an = (hor ? y1 - y0 : x1 - x0) / N, bar = series.filter(x => /bar/i.test(x.tipo)), cen = i => hor ? y1 - an * (i + .5) : x0 + an * (i + .5), salto = Math.ceil(N * 30 / (x1 - x0)) || 1;
  for (let i = 0; i < N; i++) {
    if (hor) raiz.append(T(x0 - 4, cen(i) + 3, String(cats[i] ?? '').slice(0, 14), 'end')); else if (i % salto === 0) raiz.append(T(cen(i), y1 + 10, String(cats[i] ?? '').slice(0, Math.max(5, an * salto / 4.6 | 0))));
    let ac = 0; const g = an * .7 / (apil ? 1 : bar.length || 1);
    bar.forEach((x, k) => { const v = x.v[i] || 0, a = P(apil ? ac : 0), b = P(apil ? ac + v : v), q = cen(i) - an * .35 + (apil ? 0 : k * g); ac += v; raiz.append(hor ? svg('rect', { x: Math.min(a, b), y: q, width: Math.abs(b - a), height: g * .92, fill: x.color }) : svg('rect', { x: q, y: Math.min(a, b), width: g * .92, height: Math.abs(b - a), fill: x.color })); });
  }
  for (const x of series.filter(x => !/bar/i.test(x.tipo))) { const pts = x.v.map((v, i) => v == null ? null : [cen(i), P(v)]).filter(Boolean); if (!pts.length) continue; const d = pts.map((p, i) => (i ? 'L' : 'M') + p[0].toFixed(1) + ' ' + p[1].toFixed(1)).join(''); if (/area/i.test(x.tipo)) raiz.append(svg('path', { d: d + `L${pts.at(-1)[0]} ${P(0)}L${pts[0][0]} ${P(0)}Z`, fill: x.color, 'fill-opacity': .7 })); else { if (!/scatter|bubble/i.test(x.tipo)) raiz.append(svg('path', { d, fill: 'none', stroke: x.color, 'stroke-width': 2 })); pts.forEach(p => raiz.append(svg('circle', { cx: p[0], cy: p[1], r: 2.4, fill: x.color }))); } }
  return raiz;
}

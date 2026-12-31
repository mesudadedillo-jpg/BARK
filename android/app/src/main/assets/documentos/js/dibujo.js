/* Formas, rellenos y líneas de DrawingML (Word, Excel y PowerPoint) dibujados en SVG. Medidas en puntos. */
import { FORMAS } from './formas.js';
import { at, num, hijo, hijos, css, ruta } from './xml.js';
const SVG = 'http://www.w3.org/2000/svg';
let ids = 0;
export const svg = (n, a = {}, ...h) => { const e = document.createElementNS(SVG, n); for (const k in a) if (a[k] != null) e.setAttribute(k, a[k]); e.append(...h); return e; };
export const EMU = 12700;
const r2 = v => Math.round(v * 100) / 100, R = 60000 * 180 / Math.PI;
/** Guías y trazos con las fórmulas de Office. g: [ajustes, guías, trazos, recuadro]; A: ajustes del archivo. Regresa {t: [{d, relleno, linea, luz}], r: [l, t, r, b]} en puntos. */
function calcula(g, w, h, A) {
  const V = { l: 0, t: 0 }, e = EMU, m = { w, h, r: w, b: h, hc: w / 2, vc: h / 2, ss: Math.min(w, h), ls: Math.max(w, h) }; for (const k in m) V[k] = m[k] * e; for (const n of [2, 3, 4, 5, 6, 8, 10, 12, 16, 32]) { V['wd' + n] = V.w / n; V['hd' + n] = V.h / n; V['ssd' + n] = V.ss / n; } Object.assign(V, { cd2: 10800000, cd4: 5400000, cd8: 2700000, '3cd4': 16200000, '3cd8': 8100000, '5cd8': 13500000, '7cd8': 18900000 });
  const v = s => s == null || s === '' ? 0 : s in V ? V[s] : parseFloat(s) || 0, pon = l => { for (const q of l) { const [n, o, a, b, c] = q, x = v(a), y = v(b), z = v(c); V[n] = { '*/': () => z ? x * y / z : 0, '+-': () => x + y - z, '+/': () => z ? (x + y) / z : 0, '?:': () => x > 0 ? y : z, abs: () => Math.abs(x), max: () => Math.max(x, y), min: () => Math.min(x, y), pin: () => Math.max(x, Math.min(y, z)), sqrt: () => Math.sqrt(x), mod: () => Math.hypot(x, y, z), val: () => x, sin: () => x * Math.sin(y / R), cos: () => x * Math.cos(y / R), tan: () => x * Math.tan(y / R), at2: () => Math.atan2(y, x) * R, cat2: () => x * Math.cos(Math.atan2(z, y)), sat2: () => x * Math.sin(Math.atan2(z, y)) }[o]?.() ?? 0; } };
  pon(g[0]); if (A) pon(A); pon(g[1]);
  const t = g[2].map(({ w: pw, h: ph, f, l }) => {
    const sx = pw ? w / pw : 1 / e, sy = ph ? h / ph : 1 / e; let d = '', cx = 0, cy = 0; const P = l2 => { const r = []; for (let i = 0; i < l2.length; i += 2) { cx = v(l2[i]) * sx; cy = v(l2[i + 1]) * sy; r.push(r2(cx) + ' ' + r2(cy)); } return r.join(' '); };
    for (const [o, ...q] of l) {
      if (o === 'Z') d += 'Z'; else if (o !== 'A') d += o + P(q);
      else { // el ángulo es el que se ve; en una elipse no es el mismo que el del trazo
        const rx = v(q[0]) * sx, ry = v(q[1]) * sy, a0 = v(q[2]) / R, sw = v(q[3]) / R, de = a => { const k = Math.round(a / Math.PI) * Math.PI, u = Math.atan2(v(q[0]) * Math.sin(a), v(q[1]) * Math.cos(a)); return u + Math.round((k - u) / (2 * Math.PI)) * 2 * Math.PI + 0 * k; }; let s0 = de(a0), s1 = de(a0 + sw); while (sw > 0 && s1 <= s0 + 1e-6) s1 += 2 * Math.PI; while (sw < 0 && s1 >= s0 - 1e-6) s1 -= 2 * Math.PI; if (Math.abs(sw) > 6.28) s1 = s0 + Math.sign(sw) * 2 * Math.PI; if (!rx || !ry || !sw) continue;
        const ox = cx - rx * Math.cos(s0), oy = cy - ry * Math.sin(s0), dt = s1 - s0, n = Math.max(1, Math.ceil(Math.abs(dt) / 3)); for (let i = 1; i <= n; i++) { const f2 = s0 + dt * i / n; cx = ox + rx * Math.cos(f2); cy = oy + ry * Math.sin(f2); d += `A${r2(Math.abs(rx))} ${r2(Math.abs(ry))} 0 0 ${dt > 0 ? 1 : 0} ${r2(cx)} ${r2(cy)}`; }
      }
    } return { d, relleno: !f.includes('n'), linea: !f.includes('s'), luz: f.includes('c') ? ['#fff', .4] : f.includes('C') ? ['#fff', .2] : f.includes('o') ? ['#000', .4] : f.includes('O') ? ['#000', .2] : null };
  }); return { t, r: g[3] && g[3].map(k => v(k) / e) };
}
const HECHAS = new Map(), parte = s => s ? s.split(';').map(q => q.split(' ')) : [];
/** Una forma de Office por su nombre. */
function hecha(n) { if (!HECHAS.has(n)) { const f = FORMAS[n] || FORMAS.rect; HECHAS.set(n, [parte(f[0]), parte(f[1]), f[2].map(p => { const [c, ...l] = p.split('|'), [w, h, m] = c.split(','); return { w: +w, h: +h, f: m, l: l.map(q => q.split(' ')) }; }), f[3] && f[3].split(' ')]); } return HECHAS.get(n); }
/** Una forma libre, con sus trazos en el archivo. */
function libreDe(g) { const G = k => hijos(hijo(g, k), 'gd').map(q => [at(q, 'name'), ...(at(q, 'fmla') || '').trim().split(/\s+/)]), r = hijo(g, 'rect'), X = c => hijos(c, 'pt').flatMap(p => [at(p, 'x'), at(p, 'y')]); return [G('avLst'), G('gdLst'), hijos(hijo(g, 'pathLst'), 'path').map(p => ({ w: num(p, 'w'), h: num(p, 'h'), f: ({ none: 'n', lighten: 'c', lightenLess: 'C', darken: 'o', darkenLess: 'O' }[at(p, 'fill')] || '') + (/^(0|false)$/.test(at(p, 'stroke')) ? 's' : ''), l: [...p.children].map(c => c.localName === 'close' ? ['Z'] : c.localName === 'arcTo' ? ['A', at(c, 'wR'), at(c, 'hR'), at(c, 'stAng'), at(c, 'swAng')] : [{ moveTo: 'M', lnTo: 'L', cubicBezTo: 'C', quadBezTo: 'Q' }[c.localName], ...X(c)]).filter(c => c[0]) })), r && ['l', 't', 'r', 'b'].map(k => at(r, k))]; }
/** Trazos y recuadro del texto de lo que diga spPr. */
export function geometria(spPr, w, h) { const g = hijo(spPr, 'custGeom'), p = hijo(spPr, 'prstGeom'); try { return g ? calcula(libreDe(g), w, h) : calcula(hecha(at(p, 'prst') || 'rect'), w, h, hijos(hijo(p, 'avLst'), 'gd').map(q => [at(q, 'name'), ...(at(q, 'fmla') || '').trim().split(/\s+/)])); } catch { return calcula(hecha('rect'), w, h); } }

/** Lee un relleno. cx: {tema, mapa, imagen(rId), grupo} */
export function relleno(e, cx, ph) {
  if (!e) return null;
  switch (e.localName) {
    case 'noFill': return { nada: true };
    case 'solidFill': { const c = cx.tema.color(e, cx.mapa, ph); return c ? { color: c } : null; }
    case 'gradFill': { const g = hijos(hijo(e, 'gsLst'), 'gs').map(x => ({ p: num(x, 'pos') / 1000, c: cx.tema.color(x, cx.mapa, ph) })).filter(x => x.c).sort((a, b) => a.p - b.p); return g.length ? { grad: g, ang: num(hijo(e, 'lin'), 'ang') / 60000, radial: !!hijo(e, 'path'), en: (r => r ? [(num(r, 'l') + 100000 - num(r, 'r')) / 2000, (num(r, 't') + 100000 - num(r, 'b')) / 2000] : [50, 50])(ruta(e, 'path', 'fillToRect')) } : null; }
    case 'blipFill': { const b = hijo(e, 'blip'); return { img: cx.imagen(at(b, 'embed')), alfa: num(hijo(b, 'alphaModFix'), 'amt', 100000) / 100000, mosaico: !!hijo(e, 'tile'), rec: hijo(e, 'srcRect') }; }
    case 'pattFill': { const a = cx.tema.color(hijo(e, 'fgClr'), cx.mapa, ph) || { h: '000000', a: 1 }, b = cx.tema.color(hijo(e, 'bgClr'), cx.mapa, ph) || { h: 'FFFFFF', a: 1 }; return { trama: at(e, 'prst') || 'pct50', a, b }; }
    case 'grpFill': return cx.grupo || null;
  } return null;
}
export const cssRelleno = f => !f || f.nada ? '' : f.trama ? `url("data:image/svg+xml,${encodeURIComponent(`<svg xmlns='http://www.w3.org/2000/svg' width='${trama(f)[0]}' height='${trama(f)[0]}'>${trama(f)[1]}</svg>`)}")` : f.color ? css(f.color) : f.grad ? (f.radial ? `radial-gradient(farthest-corner at ${f.en.join('% ')}%,${f.grad.map(g => css(g.c) + ' ' + g.p + '%').join(',')})` : `linear-gradient(${f.ang + 90}deg,${f.grad.map(g => css(g.c) + ' ' + g.p + '%').join(',')})`) : f.img ? `url("${f.img}") center/${f.mosaico ? 'auto' : '100% 100%'} ${f.mosaico ? 'repeat' : 'no-repeat'}` : '';
/** Las tramas de Office, dibujadas en un cuadrito que se repite: [lado, SVG]. */
function trama(f) {
  const n = f.trama, F = `#${f.a.h}`, fondo = k => `<rect width='${k}' height='${k}' fill='#${f.b.h}'/>`, raya = (k, g, ds) => [k, fondo(k) + `<path d='${ds}' stroke='${F}' stroke-width='${g}' fill='none'/>`], pc = /^pct(\d+)$/.exec(n); if (pc) { const p = +pc[1] / 100, k = p < .15 ? 8 : 4, r = Math.sqrt(p * k * k / 2); return [k, fondo(k) + `<path d='M0 0h${r}v${r}h-${r}zM${k / 2} ${k / 2}h${r}v${r}h-${r}z' fill='${F}'/>`]; }
  const g = /^wd|^dk/.test(n) ? 3 : 1.2, k = /^wd|^lg/.test(n) ? 8 : 6; if (/UpDiag$/.test(n)) return raya(k, g, `M-1 1L1 -1M0 ${k}L${k} 0M${k - 1} ${k + 1}L${k + 1} ${k - 1}`); if (/DnDiag$/.test(n)) return raya(k, g, `M-1 ${k - 1}L1 ${k + 1}M0 0L${k} ${k}M${k - 1} -1L${k + 1} 1`); if (/horz$/i.test(n)) return raya(k, g, `M0 ${k / 2}H${k}`); if (/vert$/i.test(n)) return raya(k, g, `M${k / 2} 0V${k}`); if (/grid$|^cross$/i.test(n)) return raya(8, 1, 'M0 4H8M4 0V8'); if (/check$/i.test(n)) { const q = n[0] === 'l' ? 8 : 4; return [q * 2, fondo(q * 2) + `<path d='M0 0h${q}v${q}h-${q}zM${q} ${q}h${q}v${q}h-${q}z' fill='${F}'/>`]; } if (/cross|trellis|diamond|weave|plaid/i.test(n)) return raya(8, 1.2, 'M0 0L8 8M8 0L0 8'); return raya(6, 1.2, 'M0 3H6');
}
export const hijoRelleno = e => hijos(e).find(x => /Fill$/.test(x.localName));

/** Dibuja una forma; devuelve el <svg> (o null si no tiene nada que dibujar). */
export function forma(spPr, estilo, w, h, cx, soloLinea) {
  if (soloLinea) spPr = soloLinea;
  const fr = hijo(estilo, 'fillRef'), lr = hijo(estilo, 'lnRef');
  let f = soloLinea ? { nada: true } : relleno(hijoRelleno(spPr), cx); if (!f && fr && num(fr, 'idx') > 0) f = relleno(cx.tema.rellenos[num(fr, 'idx') - 1], cx, cx.tema.color(fr, cx.mapa)) || { color: cx.tema.color(fr, cx.mapa) };
  const base = lr && num(lr, 'idx') > 0 ? cx.tema.lineas[num(lr, 'idx') - 1] : null, ln = hijo(spPr, 'ln');
  let lf = relleno(hijoRelleno(ln), cx) || (base && (relleno(hijoRelleno(base), cx, cx.tema.color(lr, cx.mapa)))); const lw = num(ln, 'w', num(base, 'w', 9525)) / EMU;
  if (lf?.nada || !lf) lf = null; if ((!f || f.nada) && !lf) return null;
  const W1 = Math.max(w, 1), H1 = Math.max(h, 1), s = svg('svg', { width: W1, height: H1, viewBox: `0 0 ${W1} ${H1}`, style: `position:absolute;left:0;top:0;width:${W1}pt;height:${H1}pt;overflow:visible;pointer-events:none`, preserveAspectRatio: 'none' }), defs = svg('defs'); s.append(defs);
  const tinta = (x) => {
    if (!x || x.nada) return ['none', 1]; if (x.color) return ['#' + x.color.h, x.color.a]; const id = 'g' + (++ids);
    if (x.grad) { const p = x.grad.map(g => svg('stop', { offset: g.p + '%', 'stop-color': '#' + g.c.h, 'stop-opacity': g.c.a })); const a = x.ang * Math.PI / 180, c = Math.cos(a) / 2, q = Math.sin(a) / 2; defs.append(x.radial ? svg('radialGradient', { id, cx: x.en[0] / 100, cy: x.en[1] / 100, r: .5 + Math.max(Math.abs(x.en[0] - 50), Math.abs(x.en[1] - 50)) / 100 + .2 }, ...p) : svg('linearGradient', { id, x1: .5 - c, y1: .5 - q, x2: .5 + c, y2: .5 + q }, ...p)); return [`url(#${id})`, 1]; }
    if (x.trama) { const [k, d2] = trama(x), g = svg('pattern', { id, patternUnits: 'userSpaceOnUse', width: k, height: k, patternTransform: 'scale(.75)' }); g.innerHTML = d2; defs.append(g); return [`url(#${id})`, 1]; }
    if (x.img) { const i = svg('image', { width: w, height: h, preserveAspectRatio: 'none', opacity: x.alfa }); i.setAttribute('href', x.img); defs.append(svg('pattern', { id, patternUnits: 'userSpaceOnUse', width: w, height: h }, i)); return [`url(#${id})`, 1]; } return ['none', 1];
  };
  const [fc, fa] = tinta(f), [lc, la] = tinta(lf), d = at(hijo(ln, 'prstDash'), 'val'), U = Math.max(lw, .5);
  const guion = { dash: [4, 3], sysDash: [3, 1], dot: [1, 3], sysDot: [1, 1], lgDash: [8, 3], dashDot: [4, 3, 1, 3], lgDashDot: [8, 3, 1, 3], sysDashDot: [3, 1, 1, 1] }[d]?.map(q => q * U).join(' ');
  const punta = (e, ini) => { const t = at(e, 'type'); if (!t || t === 'none' || !lf) return null; const id = 'm' + (++ids); defs.append(svg('marker', { id, viewBox: '0 0 10 10', refX: t === 'oval' ? 5 : 9, refY: 5, markerWidth: 4, markerHeight: 4, orient: ini ? 'auto-start-reverse' : 'auto' }, svg('path', { d: t === 'oval' ? 'M0 5a5 5 0 1 1 10 0a5 5 0 1 1-10 0' : t === 'diamond' ? 'M0 5L5 0L10 5L5 10Z' : 'M0 0L10 5L0 10Z', fill: lc }))); return `url(#${id})`; };
  for (const t of [...geometria(spPr, w, h).t].sort((a, b) => a.relleno === b.relleno ? 0 : a.relleno ? -1 : 1)) {
    s.append(svg('path', { d: t.d, fill: t.relleno ? fc : 'none', 'fill-opacity': fa, 'fill-rule': 'evenodd', stroke: t.linea ? lc : 'none', 'stroke-opacity': la, 'stroke-width': lw, 'stroke-dasharray': guion, 'stroke-linejoin': 'round', 'marker-start': punta(hijo(ln, 'headEnd'), true), 'marker-end': punta(hijo(ln, 'tailEnd')) })); if (t.luz && t.relleno && fc !== 'none') s.lastChild.before(svg('path', { d: t.d, fill: fc, 'fill-opacity': fa, 'fill-rule': 'evenodd' })), s.lastChild.setAttribute('fill', t.luz[0]), s.lastChild.setAttribute('fill-opacity', t.luz[1] * fa);
  } return s;
}

/** Sombra, brillo, orilla suave y reflejo de spPr (o del tema). */
export function efectos(spPr, estilo, cx) {
  const r = hijo(estilo, 'effectRef'), l = hijo(spPr, 'effectLst') || (r && num(r, 'idx') > 0 ? hijo(cx.tema.efectos?.[num(r, 'idx') - 1], 'effectLst') : null), f = [], o = {}, col = (e, d = '#0008') => { const c = cx.tema.color(e, cx.mapa, r && cx.tema.color(r, cx.mapa)); return c ? css(c) : d; };
  const s = hijo(l, 'outerShdw'); if (s) { const a = num(s, 'dir') / 60000 * Math.PI / 180, d = num(s, 'dist') / EMU; f.push(`drop-shadow(${r2(Math.cos(a) * d)}pt ${r2(Math.sin(a) * d)}pt ${r2(num(s, 'blurRad') / EMU / 2)}pt ${col(s)})`); }
  const g = hijo(l, 'glow'); if (g) o.brillo = [num(g, 'rad') / EMU, cx.tema.color(g, cx.mapa, r && cx.tema.color(r, cx.mapa)) || { h: 'FFFFFF', a: .4 }]; const b = hijo(l, 'blur'); if (b) f.push(`blur(${r2(num(b, 'rad') / EMU / 2)}pt)`); if (f.length) o.filter = f.join(' ');
  const e = hijo(l, 'softEdge'); if (e) o.suave = num(e, 'rad') / EMU; const x = hijo(l, 'reflection'); if (x) { const a = num(x, 'stA', 50000) / 100000, z = num(x, 'endPos', 50000) / 1000; o.refleja = `below ${r2(num(x, 'dist') / EMU)}pt linear-gradient(to top,rgba(0,0,0,${a}),transparent ${z}%)`; } return o;
}
/** El resplandor de una forma: orillas cada vez más anchas y tenues. Con el filtro de sombra, algunos teléfonos repiten pedazos de la diapositiva. */
export function brilla(s, [radio, c]) {
  const n = 7, a = 1 - (1 - c.a) ** (1.6 / n), g = svg('g'); for (const p of s.querySelectorAll(':scope > path')) for (let k = n; k; k--) g.append(svg('path', { d: p.getAttribute('d'), fill: 'none', stroke: '#' + c.h, 'stroke-width': r2(2 * radio * k / n), 'stroke-opacity': r2(a * 100) / 100, 'stroke-linejoin': 'round' })); s.querySelector('path')?.before(g);
}
/** Le pone a una foto su forma, su orilla y sus efectos. im: la foto ya recortada; n: su lugar. */
export function vestir(n, im, e, spPr, blip, w, h, cx, volteo) {
  const f = [], P = 4 / 3, g = at(hijo(spPr, 'prstGeom'), 'prst') || (hijo(spPr, 'custGeom') ? 'x' : 'rect'), foto = im.querySelector('img'), fondo = hijoRelleno(spPr) && cssRelleno(relleno(hijoRelleno(spPr), cx)); if (fondo) im.style.background = fondo; if (g !== 'rect') im.style.clipPath = `path(evenodd,"${geometria(spPr, w * P, h * P).t.filter(t => t.relleno).map(t => t.d).join('')}")`;
  if (hijo(blip, 'grayscl')) f.push('grayscale(1)'); const u = hijo(blip, 'lum'); if (u) { const b = num(u, 'bright') / 100000, k = num(u, 'contrast') / 100000; if (b) f.push(`brightness(${r2(1 + b)})`); if (k) f.push(`contrast(${r2(k < 0 ? 1 + k : 1 / Math.max(.05, 1 - k))})`); } if (hijo(blip, 'biLevel')) f.push('grayscale(1)', 'contrast(20)');
  const d = hijo(blip, 'duotone'); if (d) { const [a, b] = hijos(d).map(c => cx.tema.color({ localName: 'solidFill', firstElementChild: c, children: [c] }, cx.mapa)?.h || '000000'), v = k => [a, b || 'FFFFFF'].map(q => r2(parseInt(q.slice(k, k + 2), 16) / 255)).join(' '), id = 'd' + (++ids); const s = svg('svg', { width: 0, height: 0, style: 'position:absolute' }); s.innerHTML = `<filter id="${id}" color-interpolation-filters="sRGB"><feColorMatrix type="matrix" values=".3 .59 .11 0 0 .3 .59 .11 0 0 .3 .59 .11 0 0 0 0 0 1 0"/><feComponentTransfer><feFuncR type="table" tableValues="${v(0)}"/><feFuncG type="table" tableValues="${v(2)}"/><feFuncB type="table" tableValues="${v(4)}"/></feComponentTransfer></filter>`; n.append(s); f.push(`url(#${id})`); }
  if (foto && f.length) foto.style.filter = f.join(' '); const al = hijo(blip, 'alphaModFix'); if (al && foto) foto.style.opacity = num(al, 'amt', 100000) / 100000;
  const x = efectos(spPr, hijo(e, 'style'), cx); if (x.suave) { const q = r2(Math.min(x.suave, w / 2, h / 2)), m = t => `linear-gradient(to ${t},transparent,#000 ${q}pt calc(100% - ${q}pt),transparent)`; im.style.maskImage = m('right') + ',' + m('bottom'); im.style.maskComposite = 'intersect'; }
  const caja = document.createElement('div'); caja.style.cssText = `position:absolute;inset:0;${x.filter ? `filter:${x.filter};` : ''}${x.brillo ? `box-shadow:0 0 ${r2(x.brillo[0])}pt ${r2(x.brillo[0] / 4)}pt ${css(x.brillo[1])};` : ''}${volteo ? `transform:${volteo};` : ''}`; if (x.refleja) caja.style.webkitBoxReflect = x.refleja; caja.append(im); const ln = hijo(spPr, 'ln'); if (ln && hijoRelleno(ln)) { const s = forma(spPr, null, w, h, cx, spPr); if (s) caja.append(s); } n.append(caja);
}

/** Imagen con recorte, giro de bordes y forma. */
export function imagen(url, w, h, rec, radio) {
  const c = document.createElement('div'); c.style.cssText = `position:relative;overflow:hidden;width:${w}pt;height:${h}pt;${radio ? `border-radius:${radio};` : ''}`;
  if (!url) { c.className = 'sin-imagen'; c.textContent = 'Imagen que aquí no se ve, pero se conserva'; return c; }
  const i = document.createElement('img'); if (url.startsWith('_z/')) { i.loading = 'lazy'; i.decoding = 'async'; } i.src = url; i.draggable = false; const l = num(rec, 'l') / 1000, t = num(rec, 't') / 1000, r = num(rec, 'r') / 1000, b = num(rec, 'b') / 1000, fw = 100 / Math.max(1, 100 - l - r) * 100, fh = 100 / Math.max(1, 100 - t - b) * 100;
  i.style.cssText = `position:absolute;width:${fw}%;height:${fh}%;left:${-l * fw / 100}%;top:${-t * fh / 100}%;max-width:none`; c.append(i); return c;
}

export { ruta };

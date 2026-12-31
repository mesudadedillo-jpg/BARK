/* De los renglones que lee el lector de letras a párrafos que se pueden editar, y cómo quitar esas letras de la imagen sin dejar un parche.
   Funciones puras sobre números y arreglos: corren en la página y en las pruebas. */
const lim = (v, a, b) => v < a ? a : v > b ? b : v, med = l => { const s = [...l].sort((a, b) => a - b); return s[s.length >> 1] ?? 0; };
/** Cuánto mide la letra de un renglón, según qué letras trae: las altas y las que bajan ocupan más. */
export const alto = l => { const t = l.t, a = /[A-ZÁÉÍÓÚÑÜ0-9bdfhklt¿?¡!|\/()]/.test(t), b = /[gjpqy,;()|\/]/.test(t), n = /^[-–—_.·•\s]+$/.test(t); return n ? 0 : l.h / ((a ? .73 : .54) + (b ? .2 : .01)); };
const MARCA = /^\s*(?:[•▪◦‣●○■□–—*·»>-]|\(?\d{1,3}[.)]|\(?[a-zA-Z][.)])\s+\S/;
const letras = t => (t.match(/[\p{L}\p{N}]/gu) || []).length;
/** ¿Es texto de verdad, o manchas de una foto que parecen letras? */
export function creible(l) { const n = letras(l.t), s = l.t.replace(/\s/g, '').length; if (!n || l.conf < 40) return false; if (l.conf < 62 && (n < 5 || n / s < .7)) return false; if (n < 2 && l.conf < 80 || n / s < .45) return false; if (l.w < l.h * .25 * Math.min(4, s) * .6) return false; return true; }
/** Un renglón que cruza dos columnas o celdas se parte en el hueco grande. */
function partir(l) {
  const p = (l.pal || []).filter(w => w.t.trim()); if (p.length < 2) return [l]; const H = med(p.map(w => w.h)) || l.h, g = []; let a = [p[0]]; for (let i = 1; i < p.length; i++) { const hueco = p[i].x - (p[i - 1].x + p[i - 1].w); if (hueco > H * 2.4 && !(a.length === 1 && a[0].t.length < 4 && MARCA.test(a[0].t + ' x'))) { g.push(a); a = []; } a.push(p[i]); } g.push(a); if (g.length === 1) return [l];
  return g.map(a => { const x = a[0].x, u = a[a.length - 1], y = Math.min(...a.map(w => w.y)), b = Math.max(...a.map(w => w.y + w.h)); return { ...l, t: a.map(w => w.t).join(' '), x, w: u.x + u.w - x, y, h: b - y, pal: a, conf: a.reduce((s, w) => s + w.c, 0) / a.length }; });
}
/** Renglones → párrafos: {l: renglones, t, x, y, w, h, sz, salto, alinea, sangria}. */
export function parrafos(lineas) {
  const L = lineas.flatMap(partir).filter(creible).map(l => ({ ...l, sz: alto(l) || l.h })).sort((a, b) => a.base - b.base || a.x - b.x), C = [];
  for (const l of L) {
    let q = null, m = 1e9; for (const c of C) { const u = c[c.length - 1], dy = l.base - u.base, A = Math.max(u.sz, l.sz); if (dy < A * .75 || dy > A * 2.1 || Math.abs(u.sz - l.sz) > A * .2) continue; if (c.salto && Math.abs(dy - c.salto) > A * .28) continue; const x0 = Math.min(...c.map(v => v.x)), x1 = Math.max(...c.map(v => v.x + v.w)); if (l.x > x1 || l.x + l.w < x0) continue; const iz = Math.abs(l.x - x0) < A * 2.6 || Math.abs(l.x - u.x) < A * .6, ce = Math.abs(l.x + l.w / 2 - u.x - u.w / 2) < A * .6, de = Math.abs(l.x + l.w - u.x - u.w) < A * .5; if (!iz && !ce && !de) continue; if (dy < m) { m = dy; q = c; } }
    if (q) { q.salto ??= m; q.push(l); } else C.push([l]);
  }
  const R = []; for (const c of C) { const der = Math.max(...c.map(v => v.x + v.w)); let b = [c[0]]; for (let i = 1; i < c.length; i++) { const u = c[i - 1], l = c[i], A = Math.max(u.sz, l.sz), ce = Math.abs(l.x + l.w / 2 - u.x - u.w / 2) < A * .6 && Math.abs(l.x - u.x) > A * .5, pal = /^\s*(\S+)/.exec(l.t)?.[1] || '', cw = l.w / Math.max(1, l.t.length), corta = !ce && der - u.x - u.w > (pal.length + 1) * cw * 1.2 + A * .4 || MARCA.test(l.t) || !ce && l.x - u.x > A * .9 && b.length > 1 && !MARCA.test(b[0].t); if (corta) { R.push(b); b = []; } b.push(l); } R.push(b); }
  return R.map(l => {
    const x = Math.min(...l.map(v => v.x)), y = Math.min(...l.map(v => v.y)), X = Math.max(...l.map(v => v.x + v.w)), Y = Math.max(...l.map(v => v.y + v.h)), sz = med(l.map(v => v.sz)); const rec = (f, m) => l.every(v => Math.abs(f(v) - m) < sz * .5); let alinea = 'i'; const r2 = l.length > 2 ? l.slice(0, -1) : l;
    if (l.length > 1) { const iz = l.slice(1).every(v => Math.abs(v.x - x) < sz * .5), de = r2.every(v => Math.abs(v.x + v.w - X) < sz * .4); if (iz) alinea = de && l.length > 2 ? 'j' : 'i'; else if (rec(v => v.x + v.w / 2, (x + X) / 2)) alinea = 'c'; else if (rec(v => v.x + v.w, X)) alinea = 'd'; }
    let t = ''; for (const v of l) { const s = v.t.trim(); t = !t ? s : /[a-záéíóúñü]-$/.test(t) && /^[a-záéíóúñü]/.test(s) ? t.slice(0, -1) + s : t + ' ' + s; }
    return { l, t, x, y, w: X - x, h: Y - y, sz, salto: l.length > 1 ? (l[l.length - 1].base - l[0].base) / (l.length - 1) : sz * 1.2, alinea, sangria: l.length > 1 && /[ij]/.test(alinea) && l[0].x - x > sz * .6 ? l[0].x - x : 0 };
  }).sort((a, b) => a.y - b.y || a.x - b.x);
}
/** La alineación de los que van solos en su renglón se deduce del lugar que ocupan entre los márgenes [a, b]. */
export function alinear(P, a, b) { const m = (a + b) / 2; for (const p of P) { if (p.l.length > 1) continue; const iz = p.x - a, de = b - p.x - p.w; if (iz < p.sz * 1.5) p.alinea = 'i'; else if (Math.abs(p.x + p.w / 2 - m) < p.sz * .8) p.alinea = 'c'; else if (de < p.sz * 1.5 && iz > (b - a) * .3) p.alinea = 'd'; } return P; }
/** El color que más se repite en toda la imagen: el de la hoja. */
export function fondoDe(d, W, H) { const n = new Map(), p = Math.max(1, Math.sqrt(W * H / 20000) | 0); let m = null; for (let y = 0; y < H; y += p) for (let x = 0; x < W; x += p) { const i = (y * W + x) * 4, k = (d[i] >> 4) << 8 | (d[i + 1] >> 4) << 4 | d[i + 2] >> 4, v = n.get(k) || [0, 0, 0, 0]; v[0]++; v[1] += d[i]; v[2] += d[i + 1]; v[3] += d[i + 2]; n.set(k, v); if (!m || v[0] > m[0]) m = v; } return m ? [1, 2, 3].map(k => m[k] / m[0]) : [255, 255, 255]; }
/** Color del papel y de la tinta en una caja de una imagen RGBA. */
export function tintas(d, W, H, x, y, w, h) {
  x = lim(Math.round(x), 0, W - 1); y = lim(Math.round(y), 0, H - 1); w = lim(Math.round(w), 1, W - x); h = lim(Math.round(h), 1, H - y); const M = Math.max(2, Math.round(h * .14)), B = [[], [], []], mete = (X, Y) => { if (X < 0 || Y < 0 || X >= W || Y >= H) return; const i = (Y * W + X) * 4; B[0].push(d[i]); B[1].push(d[i + 1]); B[2].push(d[i + 2]); }, pa = Math.max(1, w / 120 | 0);
  for (let X = x - M; X < x + w + M; X += pa) { mete(X, y - M); mete(X, y + h + M - 1); } for (let Y = y - M; Y < y + h + M; Y++) { mete(x - M, Y); mete(x + w + M - 1, Y); } const P = B[0].length > 5 ? B.map(med) : fondoDe(d, W, H);
  const l = [], p2 = Math.max(1, Math.sqrt(w * h / 6000) | 0); for (let Y = y; Y < y + h; Y += p2) for (let X = x; X < x + w; X += p2) { const i = (Y * W + X) * 4; l.push([Math.abs(d[i] - P[0]) + Math.abs(d[i + 1] - P[1]) + Math.abs(d[i + 2] - P[2]), i]); } l.sort((a, b) => b[0] - a[0]); const n = Math.max(3, l.length * .05 | 0), T = [0, 1, 2].map(k => med(l.slice(0, n).map(q => d[q[1] + k]))), bl = B[0].map((v, i) => Math.abs(v - P[0]) + Math.abs(B[1][i] - P[1]) + Math.abs(B[2][i] - P[2])).sort((a, b) => a - b); return { papel: P, tinta: T, varia: B[0].length > 5 ? bl[bl.length * .8 | 0] || 0 : 99 };
}
export const hexa = c => '#' + c.map(v => lim(Math.round(v), 0, 255).toString(16).padStart(2, '0')).join('');
/** Qué tanto es tinta cada punto (0..1): cuánto se parece al color de la letra y no al del papel. */
export function cubre(d, W, H, x, y, w, h, papel, tinta) { const v = tinta.map((t, k) => t - papel[k]), n = v.reduce((s, q) => s + q * q, 0) || 1, r = new Float32Array(w * h); for (let Y = 0; Y < h; Y++) for (let X = 0; X < w; X++) { const a = x + X, b = y + Y; if (a < 0 || b < 0 || a >= W || b >= H) continue; const i = (b * W + a) * 4; r[Y * w + X] = lim(((d[i] - papel[0]) * v[0] + (d[i + 1] - papel[1]) * v[1] + (d[i + 2] - papel[2]) * v[2]) / n, 0, 1); } return r; }
/** Borra las letras de una caja: cada punto de tinta toma el color de lo que tiene alrededor. En papel parejo se pinta la caja completa del color del papel. Cambia d y devuelve la caja tocada y qué puntos cambió. */
export function borrar(d, W, H, x, y, w, h, papel, tinta, liso = false) {
  const m = Math.max(2, Math.round(h * .12)); x = lim(Math.floor(x - m), 0, W - 1); y = lim(Math.floor(y - m), 0, H - 1); w = lim(Math.ceil(w + 2 * m), 1, W - x); h = lim(Math.ceil(h + 2 * m), 1, H - y); const c = cubre(d, W, H, x, y, w, h, papel, tinta), dist = Math.hypot(...tinta.map((t, k) => t - papel[k])) || 1, r = lim(Math.round(h * .06), 1, 5), tapa = new Uint8Array(w * h);
  if (liso) { tapa.fill(1); for (let Y = 0; Y < h; Y++) for (let X = 0; X < w; X++) { const i = ((y + Y) * W + x + X) * 4; d[i] = papel[0]; d[i + 1] = papel[1]; d[i + 2] = papel[2]; } return { x, y, w, h, tapa }; }
  for (let Y = 0; Y < h; Y++) for (let X = 0; X < w; X++) { const i = ((y + Y) * W + x + X) * 4, lejos = Math.hypot(d[i] - papel[0], d[i + 1] - papel[1], d[i + 2] - papel[2]) / dist; if (c[Y * w + X] < .13 && lejos < .3) continue; for (let b = Math.max(0, Y - r); b <= Math.min(h - 1, Y + r); b++) tapa.fill(1, b * w + Math.max(0, X - r), b * w + Math.min(w, X + r + 1)); }
  const O = new Float32Array(w * h * 4), corre = (n, m2, ini, paso) => { for (let a = 0; a < n; a++) { let b = 0; while (b < m2) { const j = ini(a) + b * paso; if (!tapa[j]) { b++; continue; } let e = b; while (e < m2 && tapa[ini(a) + e * paso]) e++; const j0 = b ? ini(a) + (b - 1) * paso : -1, j1 = e < m2 ? ini(a) + e * paso : -1; for (let k = b; k < e; k++) { const q = (ini(a) + k * paso) * 4; for (const [z, f] of [[j0, k - b + 1], [j1, e - k]]) { if (z < 0) continue; const i = ((y + (z / w | 0)) * W + x + z % w) * 4, p = 1 / (f * f); O[q] += d[i] * p; O[q + 1] += d[i + 1] * p; O[q + 2] += d[i + 2] * p; O[q + 3] += p; } } b = e; } } };
  corre(h, w, a => a * w, 1); corre(w, h, a => a, w); for (let j = 0; j < w * h; j++) { if (!tapa[j]) continue; const i = ((y + (j / w | 0)) * W + x + j % w) * 4, s = O[j * 4 + 3]; for (let k = 0; k < 3; k++) d[i + k] = s ? O[j * 4 + k] / s : papel[k]; } return { x, y, w, h, tapa };
}
/** Cuánta imagen queda fuera del texto (0..1): si no queda casi nada, la imagen era solo letras. */
export function sobra(d, W, H, P, papel) { let n = 0, s = 0; const p = Math.max(1, Math.sqrt(W * H / 90000) | 0); for (let Y = p; Y < H - p; Y += p) for (let X = p; X < W - p; X += p) { s++; const i = (Y * W + X) * 4; if (Math.abs(d[i] - papel[0]) + Math.abs(d[i + 1] - papel[1]) + Math.abs(d[i + 2] - papel[2]) < 90) continue; if (!P.some(q => X > q.x - q.sz * .5 && X < q.x + q.w + q.sz * .5 && Y > q.y - q.sz * .4 && Y < q.y + q.h + q.sz * .4)) n++; } return n / Math.max(1, s); }
/** Parecido entre dos manchas de tinta del mismo tamaño (-1..1). */
export function parecido(a, b) { const n = a.length; let ma = 0, mb = 0; for (let i = 0; i < n; i++) { ma += a[i]; mb += b[i]; } ma /= n; mb /= n; let s = 0, x = 0, y = 0; for (let i = 0; i < n; i++) { const u = a[i] - ma, v = b[i] - mb; s += u * v; x += u * u; y += v * v; } return s / (Math.sqrt(x * y) || 1); }

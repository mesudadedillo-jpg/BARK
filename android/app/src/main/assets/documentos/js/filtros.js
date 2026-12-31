/* Mejora la foto de una hoja: quita sombras, blanquea el papel y resalta lo escrito. Son cuentas sobre puntos, sin red.
   DocumentosTest y herramientas/hojas corren este mismo archivo. */
import { reducir, cerrar, suavizar } from './recorte.js';
/** Los que se pueden escoger, en el orden en que se enseñan. */
export const FILTROS = [['original', 'Original'], ['foto', 'Foto viva'], ['color', 'Documento'], ['libreta', 'Libreta blanca'], ['limpia', 'Sin cuadrícula'], ['gris', 'Gris'], ['bn', 'Blanco y negro']];
/** De qué color y qué tan iluminado está el papel en cada zona, sin lo escrito. */
function papel(I) {
  const m = reducir(I, 460), r = Math.max(4, Math.round(Math.max(m.w, m.h) * .02)), M = m.c.map(a => { const f = suavizar(cerrar(suavizar(a, m.w, m.h, 1, 1), m.w, m.h, r), m.w, m.h, 3, 2), s = Float32Array.from(f).sort(), t = Math.max(30, s[Math.floor(s.length * .9)] * .28); for (let i = 0; i < f.length; i++) if (f[i] < t) f[i] = t; return f; }); return { ...m, c: M };
}
/** Deja la imagen lista, sobre los mismos puntos. a: {brillo, contraste, nitidez} de -1 a 1. */
export function filtrar(I, modo = 'color', a = {}) {
  const d = I.data, w = I.width, h = I.height, n = w * h; if (modo === 'foto') viva(d, n); else if (modo !== 'original') hoja(I, modo);
  const b = a.brillo || 0, c = a.contraste || 0, z = a.nitidez || 0; if (z > 0) nitida(d, w, h, z * 1.6); if (b || c) { const t = new Uint8ClampedArray(256), k = c > 0 ? 1 + c * 1.6 : 1 + c * .7; for (let i = 0; i < 256; i++) t[i] = (i - 128) * k + 128 + b * 80; for (let i = 0; i < n * 4; i++) if ((i & 3) !== 3) d[i] = t[d[i]]; } return I;
}
function hoja({ data: d, width: w, height: h }, modo) {
  const F = papel({ data: d, width: w, height: h }), { w: nx, h: ny } = F, kx = nx / w, ky = ny / h, n = w * h, V = new Uint8Array(n), color = modo === 'color' || modo === 'libreta' || modo === 'limpia', X = new Int32Array(w), T = new Float32Array(w); for (let x = 0; x < w; x++) { const f = Math.max(0, Math.min(nx - 1.001, (x + .5) * kx - .5)); X[x] = f; T[x] = f - X[x]; }
  // Primero cada punto se compara con su papel: 1 es papel limpio y 0 es tinta negra.
  for (let y = 0, q = 0, i = 0; y < h; y++) { const fy = Math.max(0, Math.min(ny - 1.001, (y + .5) * ky - .5)), y0 = fy | 0, vy = fy - y0, uy = 1 - vy, o = y0 * nx; for (let x = 0; x < w; x++, q++, i += 4) { const p = o + X[x], vx = T[x], ux = 1 - vx, p1 = ux * uy, p2 = vx * uy, p3 = ux * vy, p4 = vx * vy; let l = 0; for (let k = 0; k < 3; k++) { const m = F.c[k], v = d[i + k] * 235 / (m[p] * p1 + m[p + 1] * p2 + m[p + nx] * p3 + m[p + nx + 1] * p4); d[i + k] = v; l += (v > 255 ? 255 : v) * (k === 1 ? .59 : k ? .11 : .3); } V[q] = l; } }
  let lo = .33, hi = .96, ex = 1.25, tono = 1.25, deja = 1, G = null; if (modo === 'gris') { lo = .3; hi = .93; } else if (modo === 'libreta') { lo = .36; hi = .93; ex = 1.5; tono = 1.5; deja = .42; } else if (modo === 'limpia') { lo = .34; hi = .92; ex = 1.5; tono = 1.6; deja = 0; } else if (modo === 'bn') { lo = .66; hi = .86; ex = 1.1; deja = 0; }
  if (deja < 1) { G = rayas(V, w, h); if (modo === 'bn' && !G.cuadricula) G = null; }
  const C = new Float32Array(256); for (let i = 0; i < 256; i++) C[i] = Math.min(1, Math.max(0, (i / 235 - lo) / (hi - lo))) ** ex;
  for (let q = 0, i = 0; q < n; q++, i += 4) { const v = V[q]; let s = C[v]; const g = G && G.m[q]; if (g && (v > G.corte[g] || v > G.osc + 18 && sola(V, G.m, q, w, n))) s = 1 - (1 - s) * deja * Math.min(1, .55 + (235 - v) / 160); if (!color || s >= .995) { d[i] = d[i + 1] = d[i + 2] = s * 255; continue; } const t = tono * (1 - s * s); d[i] = s * 255 + (d[i] - v) * t; d[i + 1] = s * 255 + (d[i + 1] - v) * t; d[i + 2] = s * 255 + (d[i + 2] - v) * t; }
}
/** Un punto oscuro de la cuadrícula sin nada escrito junto. */
const sola = (V, m, q, w, n) => { for (const k of [-2 * w - 2, -2 * w + 2, 2 * w - 2, 2 * w + 2, -2 * w, 2 * w, -2, 2]) { const p = q + k; if (p >= 0 && p < n && !m[p] && V[p] < 185) return false; } return true; };
/** La cuadrícula y los renglones impresos: hilos derechos, largos y parejos, más claros que la tinta (un renglón de letra chica sube y baja mucho). m: 1 o 2 si pasa uno, 3 en los cruces. Más oscuro que su corte es algo escrito encima. */
function rayas(V, w, h) {
  const n = V.length, m = new Uint8Array(n), L = Math.round(Math.max(w, h) * .055), T = 224, corre = (N, M, dn, dm, bit) => { for (let j = 0; j < M; j++) { const b = j * dm; let ini = -1, fin = -1, va = 0; for (let i = 0; i <= N; i++) { const on = i < N && V[b + i * dn] < T; if (on) { if (ini < 0) { ini = i; va = 0; } else if (Math.abs(V[b + i * dn] - V[b + (i - 1) * dn]) < 11 && V[b + i * dn] > 105) va++; fin = i; } else if (ini >= 0 && (i === N || i - fin > 3)) { if (fin - ini >= L && va > (fin - ini) * .5) for (let k = ini; k <= fin; k++) m[b + k * dn] |= bit; ini = -1; } } } }; corre(w, h, 1, w, 1); corre(h, w, w, 1, 2);
  const A = new Uint32Array(256), B = new Uint32Array(256), X = new Uint32Array(256); let hay = 0; for (let q = 0; q < n; q++) { const v = V[q]; if (m[q] === 3) X[v]++; else if (m[q]) A[v]++; else if (v < 165) B[v]++; if (m[q]) hay++; }
  const pct = (H, a, b, p) => { let s = 0; for (let i = a; i < b; i++) s += H[i]; let c = 0; for (let i = a; i < b; i++) if ((c += H[i]) >= s * p && s) return i; return -1; }; let osc = pct(B, 0, 165, .35); if (osc < 0 || osc > 130) osc = Math.min(130, osc < 0 ? 90 : osc); const g = pct(A, Math.min(200, osc + 35), 232, .4), gg = g < 0 ? 200 : g, x = pct(X, Math.min(190, osc + 20), 232, .3), c1 = osc + (gg - osc) * .56, c3 = Math.min(c1, osc + ((x < 0 ? gg - 30 : x) - osc) * .56);
  return { m, osc, corte: [0, c1, c1, c3], cuadricula: hay > n * .045 };
}
/** Para fotos que no son hojas: usa toda la claridad, corrige un poco el tono y aviva el color. */
function viva(d, n) {
  const H = new Uint32Array(256), P = [0, 0, 0]; let m = 0; for (let i = 0; i < n * 4; i += 12) { const l = d[i] * .3 + d[i + 1] * .59 + d[i + 2] * .11 | 0; H[l]++; P[0] += d[i]; P[1] += d[i + 1]; P[2] += d[i + 2]; m++; } let a = 0, b = 255, s = 0; while (a < 90 && (s += H[a]) < m * .005) a++; s = 0; while (b > 150 && (s += H[b]) < m * .005) b--; const g = (P[0] + P[1] + P[2]) / 3, G = P.map(p => 1 + (Math.min(1.25, Math.max(.8, g / (p || 1))) - 1) * .45), med = (g / m - a) / (b - a), ex = Math.min(1.25, Math.max(.7, Math.log(.5) / Math.log(Math.min(.9, Math.max(.1, med))))) * .6 + .4, C = new Float32Array(256); for (let i = 0; i < 256; i++) C[i] = 255 * Math.min(1, Math.max(0, (i - a) / (b - a))) ** ex;
  for (let i = 0; i < n * 4; i += 4) { const l = d[i] * .3 + d[i + 1] * .59 + d[i + 2] * .11, k = l > 1 ? C[l | 0] / l : 1, L = l * k; for (let c = 0; c < 3; c++) d[i + c] = L + (d[i + c] * G[c] * k - L) * 1.14; }
}
function nitida(d, w, h, k) { const n = w * h, L = new Float32Array(n); for (let q = 0; q < n; q++) L[q] = d[q * 4] * .3 + d[q * 4 + 1] * .59 + d[q * 4 + 2] * .11; for (let y = 1; y < h - 1; y++) for (let x = 1; x < w - 1; x++) { const q = y * w + x, e = (L[q] - (L[q - 1] + L[q + 1] + L[q - w] + L[q + w] + (L[q - w - 1] + L[q - w + 1] + L[q + w - 1] + L[q + w + 1]) * .5) / 6) * k; if (e > 1 || e < -1) { d[q * 4] += e; d[q * 4 + 1] += e; d[q * 4 + 2] += e; } } }

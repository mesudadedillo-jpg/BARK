/* Las letras que vienen como imagen se reconocen solas al editar y se escriben ahí mismo, con su letra, tamaño y color.
   PDF escaneados o con el texto hecho foto, y las imágenes con texto de Word y PowerPoint. Todo pasa en esta PC. */
import { $, el, tostada, mensaje, barra, bot, panel, colores } from './ui.js';
import { leerTexto } from './ocr.js';
import { lienzo, aBlob, abrirImagen } from './imagenes.js';
import { app } from './app.js';
import { parrafos, alinear, fondoDe, tintas, hexa, cubre, borrar, sobra, parecido } from './leido.js';
const FAM = [['Arial', 'Liberation Sans'], ['Calibri', 'Carlito'], ['Times New Roman', 'Liberation Serif'], ['Cambria', 'Caladea'], ['Courier New', 'Liberation Mono']];
export const mirando = () => document.body.classList.contains('viendo');
let listas = null; const cargaLetras = () => listas ??= Promise.all(FAM.flatMap(([, f]) => [400, 700].map(b => document.fonts.load(`${b} 40px "${f}"`, 'aá')))).catch(() => {});
const pinta = lienzo(8, 8), G = pinta.getContext('2d', { willReadFrequently: true });
/** La mancha que dejaría ese renglón escrito con una letra, ajustada al hueco del original. */
function molde(t, est, w, h, z = 0) {
  G.setTransform(1, 0, 0, 1, 0, 0); G.font = est; const m = G.measureText(t), W = m.actualBoundingBoxLeft + m.actualBoundingBoxRight, H = m.actualBoundingBoxAscent + m.actualBoundingBoxDescent; if (!(W > 1 && H > 1)) return null; G.clearRect(0, 0, w, h); G.setTransform(w / W, 0, 0, h / H, 0, 0); G.fillStyle = '#000'; G.filter = z ? `blur(${z}px)` : 'none'; G.fillText(t, m.actualBoundingBoxLeft, m.actualBoundingBoxAscent); G.filter = 'none'; G.setTransform(1, 0, 0, 1, 0, 0); const d = G.getImageData(0, 0, w, h).data, r = new Float32Array(w * h); for (let i = 0; i < r.length; i++) r[i] = d[i * 4 + 3] / 255; return { r, W, H };
}
/** Qué letra se parece más: se escribe el renglón con cada una y se compara con la foto. */
function letraDe(c, p) {
  const largo = [...p.l].sort((a, b) => Math.min(60, b.t.length) - Math.min(60, a.t.length) || b.conf - a.conf)[0]; let l = largo;
  // De un renglón largo se compara solo un pedazo, a buen tamaño: completo quedaría tan chico que no se distingue el grueso.
  if (l.w > l.h * 11 && l.pal?.length > 2) { const q = []; for (const w of l.pal) { if (q.length && w.x + w.w - q[0].x > l.h * 11) break; q.push(w); } const y = Math.min(...q.map(w => w.y)), z = q[q.length - 1]; if (q.map(w => w.t).join('').length > 5) l = { t: q.map(w => w.t).join(' '), x: q[0].x, w: z.x + z.w - q[0].x, y, h: Math.max(...q.map(w => w.y + w.h)) - y }; }
  const k = Math.min(1, 640 / l.w, 56 / l.h), w = Math.max(6, Math.round(l.w * k)), h = Math.max(6, Math.round(l.h * k)); if (pinta.width < w) pinta.width = w; if (pinta.height < h) pinta.height = h;
  G.setTransform(1, 0, 0, 1, 0, 0); G.clearRect(0, 0, w, h); G.imageSmoothingQuality = 'high'; G.drawImage(c, l.x, l.y, l.w, l.h, 0, 0, w, h); const a = cubre(G.getImageData(0, 0, w, h).data, w, h, 0, 0, w, h, p.papel, p.tinta), N = {};
  const nota = (f, b, i, z = 0) => { const m = molde(l.t, `${i ? 'italic ' : ''}${b ? 700 : 400} 100px "${f}"`, w, h, z); return m ? { v: parecido(a, m.r) - Math.abs(Math.log((l.w / m.W) / (l.h / m.H))) * .9, sz: l.t.length > 3 ? 100 * l.w / m.W : 100 * l.h / m.H, z, b, i } : { v: -9, sz: p.sz, z, b, i }; };
  // Una foto siempre está algo borrosa, y borrosa toda letra parece negrita: el molde se desenfoca igual antes de decidir el grueso.
  const mejor = (f, b, i) => [0, 1.2, 2.4, 3.8].map(z => nota(f, b, i, z * h / 56)).reduce((x, y) => y.v > x.v ? y : x), previo = FAM.map(([n, f]) => ({ n, f, v: Math.max(nota(f, false).v, nota(f, true).v) })).sort((x, y) => y.v - x.v);
  previo.forEach(({ n, f, v }, k) => { if (k > 2) { N[n] = { v: v - .02, sz: nota(f, false).sz, b: false }; return; } const r = mejor(f, false), b = mejor(f, true); N[n] = b.v > r.v + (n === 'Courier New' ? .06 : .008) ? b : r; }); return { N, cursiva: (n, b) => { const f = FAM.find(x => x[0] === n)[1]; return /Mono/.test(f) ? null : mejor(f, b, true); }, peso: Math.sqrt(largo.t.length), mide: (n, b, i) => { G.font = `${i ? 'italic ' : ''}${b ? 700 : 400} 100px "${FAM.find(x => x[0] === n)[1]}"`; const m = G.measureText(largo.t.trim()); return 100 * largo.w / (m.actualBoundingBoxLeft + m.actualBoundingBoxRight); }, ancho: largo.t.length > 3 };
}
/** Lee un lienzo y devuelve sus párrafos con todo lo necesario para escribirlos igual. fuera(l) descarta renglones que ya son texto. */
export async function leerFoto(c, fuera) {
  await cargaLetras(); const r = await leerTexto(c); let L = r.lineas; if (fuera) L = L.filter(l => !fuera(l)); const P = parrafos(L); if (!P.length || P.length > 400 && L.reduce((s, l) => s + l.conf, 0) / L.length < 70) return []; const ctx = c.getContext('2d', { willReadFrequently: true }), W = c.width, H = c.height, d = ctx.getImageData(0, 0, W, H).data, x0 = Math.min(...P.map(p => p.x)), x1 = Math.max(...P.map(p => p.x + p.w)); alinear(P, x0, Math.max(x1, W - x0));
  const votos = {}, C = []; for (const p of P) { const T = p.l.map(l => tintas(d, W, H, l.x, l.y, l.w, l.h)); p.l.forEach((l, i) => Object.assign(l, T[i])); const g = [...p.l].sort((a, b) => b.w - a.w)[0]; p.papel = g.papel; p.tinta = g.tinta; const o = letraDe(c, p); C.push(o); for (const n in o.N) votos[n] = (votos[n] || 0) + Math.max(0, o.N[n].v) * o.peso; }
  const gana = Object.entries(votos).sort((a, b) => b[1] - a[1])[0]?.[0]; P.forEach((p, i) => { const { N, cursiva, mide, ancho } = C[i], n = Object.entries(N).sort((a, b) => b[1].v + (b[0] === gana ? .05 : 0) - a[1].v - (a[0] === gana ? .05 : 0))[0][0], q = N[n], it = cursiva(n, q.b); p.fuente = n; p.b = q.b; p.i = !!it && it.v > q.v + .03; const sz = ancho ? mide(n, p.b, p.i) : p.i ? it.sz : q.sz; p.sz = sz > p.sz * .7 && sz < p.sz * 1.4 ? sz : p.sz; const m = Math.max(...p.tinta), s = m - Math.min(...p.tinta); p.color = m < 72 && s < 26 ? '#000000' : m - s > 228 ? '#FFFFFF' : hexa(p.tinta); p.fondo = hexa(p.papel); p.serif = /Times|Cambria/.test(n); p.mono = n === 'Courier New'; });
  // Un renglón corto y suelto no alcanza para saber su tamaño exacto: toma el de sus vecinos si casi coincide.
  for (const p of P) if (p.t.length < 14) { const q = P.filter(o => o !== p && o.t.length > 20 && o.b === p.b && Math.abs(o.sz / p.sz - 1) < .09).sort((a, b) => Math.abs(a.y - p.y) - Math.abs(b.y - p.y))[0]; if (q) p.sz = q.sz; } return P;
}
/** Quita del lienzo las letras de esos párrafos (sus cajas, en puntos del lienzo). */
export function limpiar(c, L) { const g = c.getContext('2d', { willReadFrequently: true }), W = c.width, H = c.height, I = g.getImageData(0, 0, W, H); for (const l of L) { const t = tintas(I.data, W, H, l.x, l.y, l.w, l.h); borrar(I.data, W, H, l.x, l.y, l.w, l.h, t.papel, t.tinta, t.varia < 13); } g.putImageData(I, 0, 0); return c; }
// ------------------------------------------------------------ de a una por una, sin congelar nada
let cola = Promise.resolve(), n = 0; const aviso = el('div', { id: 'leyendo', role: 'status', hidden: true }, el('i'), el('span')); document.body.append(aviso);
export function formado(texto, f) { n++; const v = app.vista; return cola = cola.then(async () => { if (app.vista !== v) return; aviso.lastChild.textContent = texto; aviso.hidden = false; await f(); }).catch(e => { console.warn('No pude reconocer', mensaje(e)); }).finally(() => { if (!--n) aviso.hidden = true; }); }
let dicho = null; export function avisaListo(t) { if (dicho === app.vista) return; dicho = app.vista; tostada(t, 5000); }
/** Una imagen suelta (de Word o PowerPoint) → {P, W, H, sola}: sus párrafos y si aparte de las letras no trae casi nada. */
export async function leerImagen(bytes, rec = [0, 0, 0, 0]) { const c = await lienzoDe(bytes, rec); const P = await leerFoto(c); let sola = 0; if (P.length) { const d = c.getContext('2d').getImageData(0, 0, c.width, c.height).data; sola = sobra(d, c.width, c.height, P, fondoDe(d, c.width, c.height)); } const r = { P, W: c.width, H: c.height, sobra: sola }; c.width = 0; return r; }
/** La imagen recortada como se ve, con buen tamaño para leerla. */
export async function lienzoDe(bytes, rec = [0, 0, 0, 0]) { const i = await abrirImagen(bytes), [l, t, r, b] = rec.map(v => v / 100), sw = Math.max(1, i.width * (1 - l - r)), sh = Math.max(1, i.height * (1 - t - b)), k = Math.max(sw, sh) > 2800 ? 2800 / Math.max(sw, sh) : Math.max(sw, sh) < 1100 ? 2 : 1, c = lienzo(sw * k, sh * k), g = c.getContext('2d', { willReadFrequently: true }); g.fillStyle = '#fff'; g.fillRect(0, 0, c.width, c.height); g.imageSmoothingQuality = 'high'; g.drawImage(i, i.width * l, i.height * t, sw, sh, 0, 0, c.width, c.height); i.close(); return c; }
export async function sinLetras(bytes, rec, res) { const c = limpiar(await lienzoDe(bytes, rec), res.P.flatMap(p => p.l)), png = bytes[0] === 0x89, b = await aBlob(c, png ? 'image/png' : 'image/jpeg', .92); const r = { bytes: b, ext: png ? 'png' : 'jpg', w: c.width, h: c.height }; c.width = 0; return r; }
export const enTexto = r => r.P.reduce((s, p) => s + (p.t.match(/[\p{L}\p{N}]/gu) || []).length, 0) > 5;
/** El párrafo que está bajo un punto de la imagen, y en qué letra de él se hizo clic. */
export function bajo(r, X, Y) { let m = 1e9, q = null; for (const p of r.P) { const a = p.sz * .5, dx = Math.max(p.x - a - X, 0, X - p.x - p.w - a), dy = Math.max(p.y - a - Y, 0, Y - p.y - p.h - a), v = dx + dy; if (!v && p.w * p.h < m) { m = p.w * p.h; q = p; } } if (!q) return null; let k = 0; for (const l of q.l) { if (l === q.l[q.l.length - 1] || Y < l.y + l.h + (q.salto - l.h) / 2) { k += Math.round(Math.max(0, Math.min(1, (X - l.x) / l.w)) * l.t.length); break; } k += l.t.length + 1; } return { p: q, k: Math.min(k, q.t.length) }; }
export { el, $, tostada, mensaje, barra, bot, panel, colores, FAM };

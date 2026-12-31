/* Trabaja las fotos aparte, para que la ventana no se trabe: busca la hoja, la aplana y le pone el filtro. */
import { buscarHoja, afinar, aplanar, filtrar, FILTROS } from './vision.js';
const TOPE = 3400, abiertas = new Map();
const lz = (w, h) => new OffscreenCanvas(Math.max(1, Math.round(w)), Math.max(1, Math.round(h)));
/** La foto abierta y derecha. Se guardan las tres últimas; abrirlas todas llenaría la memoria. */
async function foto(k, blob) {
  let f = abiertas.get(k); if (f) { abiertas.delete(k); abiertas.set(k, f); return f; }
  let i; try { i = await createImageBitmap(blob); } catch { throw new Error('Esa imagen está dañada o es de un tipo que no puedo abrir.'); }
  const e = Math.min(1, TOPE / Math.max(i.width, i.height)), c = lz(i.width * e, i.height * e), g = c.getContext('2d', { willReadFrequently: true }); g.fillStyle = '#fff'; g.fillRect(0, 0, c.width, c.height); g.imageSmoothingQuality = 'high'; g.drawImage(i, 0, 0, c.width, c.height); i.close();
  f = { c, w: c.width, h: c.height, get d() { return this._d ||= g.getImageData(0, 0, c.width, c.height).data; } }; abiertas.set(k, f); if (abiertas.size > 3) abiertas.delete(abiertas.keys().next().value); return f;
}
const chica = (f, lado) => { const e = Math.min(1, lado / Math.max(f.w, f.h)), c = lz(f.w * e, f.h * e), g = c.getContext('2d', { willReadFrequently: true }); g.imageSmoothingQuality = 'high'; g.drawImage(f.c, 0, 0, c.width, c.height); return { c, w: c.width, h: c.height, d: g.getImageData(0, 0, c.width, c.height).data }; };
function gira(c, g) { if (!g) return c; const n = g % 180 ? lz(c.height, c.width) : lz(c.width, c.height), x = n.getContext('2d'); x.translate(n.width / 2, n.height / 2); x.rotate(g * Math.PI / 180); x.drawImage(c, -c.width / 2, -c.height / 2); return n; }
const pinta = a => { const c = lz(a.w, a.h); c.getContext('2d').putImageData(new ImageData(a.d, a.w, a.h), 0, 0); return c; };
const HACE = {
  async buscar({ k, blob }) { const f = await foto(k, blob), m = chica(f, 360), r = buscarHoja(m.d, m.w, m.h), v = chica(f, 1600); let p = r.p, c = [[0, 0], [0, 0], [0, 0], [0, 0]]; if (r.seguro) { const z = afinar(m.d, m.w, m.h, p); c = z.c; const m = [0, 1].map(i => z.p.reduce((t, x) => t + x[i], 0) / 4); p = z.p.map(x => [0, 1].map(i => m[i] + (x[i] - m[i]) * .992)); /* un pelito adentro, para que no quede la raya de la mesa */ } return { w: f.w, h: f.h, p, c, seguro: r.seguro, vista: await v.c.convertToBlob({ type: 'image/jpeg', quality: .86 }) }; },
  async hacer({ k, blob, q, c, filtro, o, giro, max }) { const f = await foto(k, blob), a = aplanar(f.d, f.w, f.h, q, c, max); filtrar(a.d, a.w, a.h, filtro, o); const s = gira(pinta(a), giro); let b = await s.convertToBlob({ type: 'image/jpeg', quality: filtro === 'bn' ? .7 : .87 }); if (filtro === 'bn') { const n = await s.convertToBlob({ type: 'image/png' }); if (n.size < b.size) b = n; } return { blob: b, w: s.width, h: s.height }; },
  /** La misma hoja, en chiquito, con cada filtro. */
  async muestras({ k, blob, q, c, o, giro }) { const f = chica(await foto(k, blob), 700), a = aplanar(f.d, f.w, f.h, q, c, 220), r = {}; for (const [n] of FILTROS) { const d = a.d.slice(); filtrar(d, a.w, a.h, n, o); r[n] = await gira(pinta({ d, w: a.w, h: a.h }), giro).convertToBlob({ type: 'image/jpeg', quality: .8 }); } return r; },
  async suelta({ k }) { abiertas.delete(k); return {}; }
};
let cola = Promise.resolve();
onmessage = ({ data: { n, que, d } }) => { cola = cola.then(async () => { try { postMessage({ n, r: await HACE[que](d) }); } catch (e) { postMessage({ n, mal: e?.message || 'No pude con esa imagen.' }); } }); };

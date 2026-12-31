/* Prepara fotos: las endereza según la cámara, las reduce si son enormes y las deja en JPG o PNG. */
const giroExif = b => { if (b[0] !== 0xFF || b[1] !== 0xD8) return 1; const d = new DataView(b.buffer, b.byteOffset, b.length); let p = 2; while (p + 10 < b.length && b[p] === 0xFF) { const m = b[p + 1], n = d.getUint16(p + 2); if (m === 0xE1 && d.getUint32(p + 4) === 0x45786966) { const t = p + 10, le = d.getUint16(t) === 0x4949, i = t + d.getUint32(t + 4, le); if (i + 2 > b.length) return 1; for (let k = 0, q = d.getUint16(i, le); k < q && i + 14 + k * 12 <= b.length; k++) if (d.getUint16(i + 2 + k * 12, le) === 0x112) return d.getUint16(i + 10 + k * 12, le); return 1; } if (m === 0xDA) break; p += 2 + n; } return 1; };
export async function abrirImagen(b) { try { return await createImageBitmap(new Blob([b])); } catch { throw new Error('Esa imagen está dañada o es de un tipo que este teléfono no abre.'); } }
export const aBlob = (c, tipo, q) => new Promise((ok, no) => c.toBlob(x => x ? x.arrayBuffer().then(a => ok(new Uint8Array(a))) : no(new Error('No hay memoria para esa imagen.')), tipo, q));
const negro = c => { const m = lienzo(9, 9), g = m.getContext('2d', { willReadFrequently: true }); g.drawImage(c, 0, 0, 9, 9); const d = g.getImageData(0, 0, 9, 9).data; for (let i = 0; i < d.length; i += 4) if (d[i] | d[i + 1] | d[i + 2]) return false; return true; };
/** Dibuja una hoja. Hay teléfonos donde un trazo hace que la tarjeta gráfica suelte todo el dibujo y queda negro: entonces se dibuja en pedazos, que sí aguantan. */
export async function dibujaHoja(p, { viewport: v, ancho = v.width, alto = v.height }) {
  const una = (c, viewport) => p.render({ canvas: c, viewport, background: '#fff' }).promise, c = lienzo(ancho, alto); await una(c, v); if (!negro(c)) return c;
  const chico = lienzo(ancho / 4, alto / 4); await una(chico, v.clone({ scale: v.scale / 4, offsetX: v.offsetX / 4, offsetY: v.offsetY / 4 })); if (negro(chico)) return c;
  console.warn('hoja negra: se dibuja en pedazos'); const r = lienzo(ancho, alto), g = r.getContext('2d', { willReadFrequently: true }), L = 320;
  for (let y = 0; y < r.height; y += L) for (let x = 0; x < r.width; x += L) { const t = lienzo(Math.min(L, r.width - x), Math.min(L, r.height - y)); await una(t, v.clone({ offsetX: v.offsetX - x, offsetY: v.offsetY - y })); g.drawImage(t, x, y); }
  if (!negro(r)) return r; g.imageSmoothingQuality = 'high'; g.drawImage(chico, 0, 0, r.width, r.height); return r;
}
export function lienzo(w, h) { const c = document.createElement('canvas'); c.width = Math.max(1, Math.round(w)); c.height = Math.max(1, Math.round(h)); return c; }
export async function imagenLista(b, { max = 2200, cal = .86 } = {}) {
  const png = b[0] === 0x89 && b[1] === 0x50, jpg = b[0] === 0xFF && b[1] === 0xD8, i = await abrirImagen(b), w = i.width, h = i.height; if ((png || jpg) && Math.max(w, h) <= max && giroExif(b) === 1) { i.close(); return { bytes: b, ext: png ? 'png' : 'jpg', w, h }; }
  const k = Math.min(1, max / Math.max(w, h)), c = lienzo(w * k, h * k), g = c.getContext('2d'); g.imageSmoothingQuality = 'high'; if (!png) { g.fillStyle = '#fff'; g.fillRect(0, 0, c.width, c.height); } g.drawImage(i, 0, 0, c.width, c.height); i.close(); const r = { bytes: await aBlob(c, png ? 'image/png' : 'image/jpeg', cal), ext: png ? 'png' : 'jpg', w: c.width, h: c.height }; c.width = 0; return r;
}

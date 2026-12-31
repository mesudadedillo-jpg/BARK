/* Lo que la página le pide a la PC. Ocupa el lugar de js/puente.js de Android, con las mismas funciones. */
const RAIZ = new URL('../../', import.meta.url); // …/clave/
export const hay = true;
const post = (a, cuerpo, tipo = 'application/json') => fetch(new URL(a, RAIZ), { method: 'POST', body: cuerpo, headers: { 'Content-Type': tipo } });
const apagado = () => Object.assign(new Error('Bark se cerró. Vuelve a abrir el editor; tu trabajo quedó respaldado.'), { tipo: 'apagado' });
async function alServidor(que, datos, parte) {
  let r; try { r = await post('pedir', JSON.stringify({ que, datos })); } catch { throw apagado(); }
  if (!r.ok) throw apagado();
  const l = r.body.pipeThrough(new TextDecoderStream()).getReader(); let resto = '', fin = {};
  for (;;) { const { done, value } = await l.read(); if (done) break; resto += value; for (let i; (i = resto.indexOf('\n')) >= 0;) { const x = JSON.parse(resto.slice(0, i)); resto = resto.slice(i + 1); if ('parte' in x) parte?.(x.parte); else fin = x; } }
  if ('error' in fin) throw Object.assign(new Error(fin.error || 'cancelado'), { tipo: fin.tipo });
  return fin;
}
/** Lo que en la PC resuelve la propia página. */
const AQUI = {
  async pegar() {
    let l; try { l = await navigator.clipboard.read(); } catch { throw new Error('El navegador no me dejó leer lo copiado. Pégalo con Ctrl+V.'); }
    for (const x of l) { const t = x.types.find(t => t.startsWith('image/')); if (t) return { id: await mandar(new Uint8Array(await (await x.getType(t)).arrayBuffer())) }; }
    const r = {}; for (const x of l) for (const [t, k] of [['text/plain', 'texto'], ['text/html', 'html']]) if (x.types.includes(t)) r[k] = await (await x.getType(t)).text(); return r;
  },
  async foto() { const b = await (await import('./camara.js')).tomarFoto(); if (!b) throw Object.assign(new Error('cancelado'), { tipo: 'cancelado' }); return { id: await mandar(b), nombre: 'Foto.jpg', ext: 'jpg' }; },
  async pdf(d) {
    const c = document.getElementById('impresion').cloneNode(true), sube = new Map(), cambia = async u => { if (!sube.has(u)) sube.set(u, '_e/' + await mandar(new Uint8Array(await (await fetch(u)).arrayBuffer()))); return sube.get(u); };
    let h = c.innerHTML; for (const u of new Set(h.match(/blob:[^"'()\s<>&]+/g) || [])) h = h.replaceAll(u, await cambia(u));
    return alServidor('pdf', { ...d, html: h });
  },
  async imprimir(d) {
    document.getElementById('marco-imprimir')?.remove(); const m = document.createElement('iframe'); m.id = 'marco-imprimir'; m.style.cssText = 'position:fixed;right:0;bottom:0;width:1px;height:1px;border:0;opacity:0'; m.src = `_e/${d.id}?tipo=application/pdf`;
    await new Promise(ok => { m.onload = ok; document.body.append(m); setTimeout(ok, 8000); }); await new Promise(r => setTimeout(r, 400));
    try { m.contentWindow.focus(); m.contentWindow.print(); } catch { await alServidor('ver_pdf', d); }
    return {};
  },
};
export const pedirA = (que, datos = {}, parte) => (AQUI[que] || (d => alServidor(que, d, parte)))(datos);
export function decir(que, datos = {}) {
  if (que === 'copiar') { navigator.clipboard.writeText(datos.texto || '').catch(() => {}); return; }
  if (que === 'pantalla') { (datos.completa ? document.documentElement.requestFullscreen() : document.fullscreenElement && document.exitFullscreen())?.catch?.(() => {}); return; }
  if (que === 'salir') { if (window.barkDoc?.vista) window.barkDoc.inicio(); return; }
  if (/^(bordes|listo)$/.test(que)) return;
  post('decir', JSON.stringify({ que, datos })).catch(() => {});
}
export async function traer(ruta) { const r = await fetch(ruta); if (!r.ok) throw new Error('No pude leer el archivo.'); const n = +r.headers.get('Content-Length'); if (!(n > 5e7) || !r.body) return new Uint8Array(await r.arrayBuffer()); const b = new Uint8Array(n), l = r.body.getReader(); let k = 0; for (;;) { const { done, value } = await l.read(); if (done) break; b.set(value, k); k += value.length; } if (k !== n) throw new Error('No pude leer el archivo completo.'); return b; }
const abiertos = new WeakMap(); // lo que se abrió y su copia en la PC
export const leerArchivo = async id => { const b = await traer('_e/' + id); abiertos.set(b.buffer, id); return b; };
/** Lo grande se manda en partes, varias a la vez. Lo que sigue igual que en el archivo abierto (las fotos y videos de una presentación) no se manda: la PC lo copia de ahí. */
export async function mandar(b) {
  if (b instanceof ArrayBuffer) b = new Uint8Array(b); const P = 1 << 24, n = b.byteLength ?? b.size, corta = (i, f) => b.subarray ? b.subarray(i, f) : b.slice(i, f), manda = async (a, c) => { let r; try { r = await (await post(a, c, 'application/octet-stream')).json(); } catch { throw apagado(); } if (!r.id) throw new Error(r.error || 'No hay espacio para guardar.'); return r.id; };
  if (n <= P) return manda('nuevo', b); const id = await manda('nuevo', new Uint8Array(0)), copia = {}, faltan = []; let k = 0;
  for (const [p, de, t, u] of b.iguales || []) { const o = abiertos.get(u); if (!o) continue; (copia[o] ||= []).push([p, de, t]); if (p > k) faltan.push([k, p]); k = p + t; } if (k < n) faltan.push([k, n]);
  for (const o in copia) await pedirA('pega', { id, de: o, partes: copia[o] });
  const l = faltan.flatMap(([i, f]) => Array.from({ length: Math.ceil((f - i) / P) }, (_, q) => [i + q * P, Math.min(f, i + (q + 1) * P)])); await Promise.all(Array.from({ length: 5 }, async () => { for (let x; (x = l.shift());) await manda(`nuevo?de=${id}&en=${x[0]}`, corta(...x)); })); return id;
}
/** Empieza a recibir avisos de la PC. Se llama cuando toda la página ya está lista. */
export function escuchar(f, alCaer) { const e = new EventSource(new URL('eventos', RAIZ)); let caidas = 0; e.onopen = () => { caidas = 0; alCaer?.(false); }; e.onmessage = m => { const { que, d } = JSON.parse(m.data); f(que, d); }; e.onerror = () => { if (++caidas === 3) alCaer?.(true); }; addEventListener('pagehide', () => e.close()); return e; }

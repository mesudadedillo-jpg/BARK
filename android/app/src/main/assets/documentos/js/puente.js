/* Lo que la pantalla le pide a Android. En las pruebas de escritorio lo reemplaza window.NativoPrueba. */
const N = window.Nativo || window.NativoPrueba, esperas = new Map(); let sig = 1;
export const hay = !!N;
/** Android contesta aquí. */
window.alContestar = (id, r) => { const e = esperas.get(id); if (!e) return; if (r?.parte != null) { e.parte?.(r.parte); return; } esperas.delete(id); if (r?.error) { const x = new Error(r.error); x.tipo = r.tipo; e.no(x); } else e.ok(r); };
export const pedirA = (que, datos = {}, parte) => new Promise((ok, no) => { if (!N) return no(new Error('Esto solo funciona dentro de Bark.')); const id = 'p' + sig++; esperas.set(id, { ok, no, parte }); N.pedir(id, que, JSON.stringify(datos)); });
export const decir = (que, datos = {}) => { try { N?.decir(que, JSON.stringify(datos)); } catch { /* sin Android */ } };
export async function traer(ruta) { const r = await fetch(ruta); if (!r.ok) throw new Error('No pude leer el archivo.'); return new Uint8Array(await r.arrayBuffer()); }
/** Lee lo que Android dejó listo con ese id. */
export const leerArchivo = id => traer('_e/' + id);
/** Pasa bytes a Android por partes. Regresa el id. */
export async function mandar(b) { const id = N.nuevo(b.length), P = 768 * 1024; for (let i = 0; i < b.length; i += P) { const s = b.subarray(i, i + P); let t = ''; for (let k = 0; k < s.length; k += 8190) t += String.fromCharCode.apply(null, s.subarray(k, k + 8190)); if (!N.trozo(id, btoa(t))) throw new Error('No hay espacio para guardar.'); if (b.length > 4e6) await new Promise(r => setTimeout(r)); } return id; }

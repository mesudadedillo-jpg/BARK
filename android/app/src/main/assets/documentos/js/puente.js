/* Lo que la pantalla le pide a Android. En las pruebas de escritorio lo reemplaza window.NativoPrueba. */
import { Disco, enDisco, GRANDE } from './disco.js';
import { Zip } from './zip.js';
const N = window.Nativo || window.NativoPrueba, esperas = new Map(); let sig = 1;
export const hay = !!N;
/** Android contesta aquí. */
window.alContestar = (id, r) => { const e = esperas.get(id); if (!e) return; if (r?.parte != null) { e.parte?.(r.parte); return; } esperas.delete(id); if (r?.error) { const x = new Error(r.error); x.tipo = r.tipo; e.no(x); } else e.ok(r); };
export const pedirA = (que, datos = {}, parte) => new Promise((ok, no) => { if (!N) return no(new Error('Esto solo funciona dentro de Bark.')); const id = 'p' + sig++; esperas.set(id, { ok, no, parte }); N.pedir(id, que, JSON.stringify(datos)); });
export const decir = (que, datos = {}) => { try { N?.decir(que, JSON.stringify(datos)); } catch { /* sin Android */ } };
export async function traer(ruta) { const r = await fetch(ruta); if (!r.ok) throw new Error('No pude leer el archivo.'); return new Uint8Array(await r.arrayBuffer()); }
const SIN = 'No hay espacio en el teléfono para guardarlo. Libera un poco y vuelve a intentar.';
/** Android pega las partes de una receta sin pasarlas por aquí. */
async function armar(b) { const id = N.nuevo(b.length); if (!id) throw new Error(SIN); const P = 768 * 1024, M = 32e6; let t = performance.now(); const respira = async () => { if (performance.now() - t > 40) { await new Promise(r => setTimeout(r)); t = performance.now(); } }; for (const x of b.partes) { if (x instanceof Uint8Array) for (let i = 0; i < x.length; i += P) { const s = x.subarray(i, i + P); let q = ''; for (let k = 0; k < s.length; k += 8190) q += String.fromCharCode.apply(null, s.subarray(k, k + 8190)); if (!N.trozo(id, btoa(q))) throw new Error(SIN); await respira(); } else for (let i = 0; i < x.n; i += M) { if (!N.copia(id, x.id, x.pos, i, Math.min(M, x.n - i), !!x.zip)) throw new Error(SIN); await respira(); } } return id; }
/** Deja en el almacenamiento lo que se armó y lo regresa listo para leerse por pedazos. */
export const aDisco = async b => b instanceof Disco ? b : new Disco(await armar(b instanceof Uint8Array ? { length: b.length, partes: [b] } : b), b.length);
/** Lee lo que Android dejó listo con ese id. */
export const leerArchivo = id => traer('_e/' + id);
/** Lo mismo, pero si pesa mucho se queda allá y se lee por pedazos. */
export const traerFuente = async r => r.tam > GRANDE ? new Disco(r.id, r.tam) : leerArchivo(r.id);
/** Un documento de Office armado a pedazos, listo para abrirse. Lo que ya está en la memoria pasa igual. */
export const abrible = async b => enDisco(b) ? Zip.deDisco(await aDisco(b)) : b;
/** Pasa bytes a Android por partes. Regresa el id. */
export async function mandar(b) { if (enDisco(b)) return armar(b); const id = N.nuevo(b.length), P = 768 * 1024; if (!id) throw new Error(SIN); for (let i = 0; i < b.length; i += P) { const s = b.subarray(i, i + P); let t = ''; for (let k = 0; k < s.length; k += 8190) t += String.fromCharCode.apply(null, s.subarray(k, k + 8190)); if (!N.trozo(id, btoa(t))) throw new Error('No hay espacio para guardar.'); if (b.length > 4e6) await new Promise(r => setTimeout(r)); } return id; }

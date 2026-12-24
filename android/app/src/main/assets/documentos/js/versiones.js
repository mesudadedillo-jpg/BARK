/* Historial: cómo estaba el documento antes de cada guardado. Bark guarda hasta 30 versiones por 30 días. */
import { el, cajon, lista, tostada, mensaje, peso } from './ui.js';
import { pedirA, leerArchivo } from './puente.js';
const dia = f => { const d = new Date(f), h = new Date(), a = new Date(h - 864e5), hora = d.toLocaleTimeString('es-MX', { hour: 'numeric', minute: '2-digit' }); return (d.toDateString() === h.toDateString() ? 'Hoy' : d.toDateString() === a.toDateString() ? 'Ayer' : d.toLocaleDateString('es-MX', { day: 'numeric', month: 'long' })) + ', ' + hora; };
export async function versiones(app) {
  const d = app.doc; let l = []; const uris = [...new Set([d.copia, d.uri].filter(Boolean))]; try { for (const u of uris) l.push(...(await pedirA('versiones', { uri: u })).l.map(x => ({ ...x, u }))); } catch (e) { return tostada(mensaje(e), 5000); } l.sort((a, b) => b.cuando - a.cuando);
  const abre = (b, cuando) => app.reemplaza(b, `Así estaba ${cuando}. Guárdalo si quieres quedarte con esta versión.`);
  cajon('Versiones anteriores', [el('p', { clase: 'txt-cajon' }, 'Toca una para verla. No cambia nada hasta que guardes.'), lista([d.b0 && { t: 'Como estaba al abrirlo', d: peso(d.b0.length), i: 'des', f: () => abre(d.b0, 'al abrirlo') }, ...l.map(x => ({ t: dia(x.cuando), d: `Antes de guardar cambios · ${peso(x.tam)}`, i: 'notas', f: async () => { try { const r = await pedirA('version', { uri: x.u, n: x.n }); await abre(await leerArchivo(r.id), 'el ' + dia(x.cuando).toLowerCase()); } catch (e) { tostada(mensaje(e), 5000); } } }))]), !l.length && el('p', { clase: 'vacio' }, 'Cuando guardes cambios sobre un archivo, aquí queda cómo estaba antes, por 30 días.')], { alto: l.length > 4 });
}

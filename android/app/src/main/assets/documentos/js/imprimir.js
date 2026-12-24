/* Vista de hojas, exportar a PDF e imprimir. Lo que se ve en «Impreso» es lo mismo que sale en papel. */
import { el, $, barra, esperar, tostada, mensaje } from './ui.js';
import { Lupa } from './zoom.js';
import { pedirA, leerArchivo, mandar } from './puente.js';
import { motorPdf } from './v_pdf.js';
/** Muestra las hojas de una vista. */
export class Hojas {
  constructor(v, vista, app) { this.v = v; this.vista = vista; this.app = app; }
  async montar() {
    this.v.className = 'v-hojas'; this.caja = el('div', { clase: 'hojas' }); this.v.replaceChildren(this.caja); this.lupa = new Lupa(this.v, this.caja, { max: 5 }); barra([{ i: 'imprimir', t: 'Imprimir', f: () => this.app.imprimir() }, { i: 'guardar', t: 'Guardar PDF', f: () => this.app.convertir('pdf') }, { i: 'compartir', t: 'Compartir PDF', f: () => this.app.compartir('pdf') }, this.vista.tipo === 'pptx' && { i: 'presentar', t: 'Presentar', f: () => this.vista.presentar() }].filter(Boolean));
    try { this.l = await esperar('Acomodando las hojas…', d => this.vista.hojas(this.caja, n => d(`Acomodando las hojas… ${n}`))); } catch (e) { console.error(e); tostada(mensaje(e), 5000); this.l = []; } if (!this.caja.isConnected) return; const w = Math.max(100, ...this.l.map(h => h.offsetWidth)); this.lupa.ajustar(w, 20); this.al = () => { clearTimeout(this.t); this.t = setTimeout(() => this.donde(), 80); }; this.v.addEventListener('scroll', this.al); this.donde();
  }
  donde() { const y = this.v.getBoundingClientRect().top + this.v.clientHeight * .4; let k = this.l.findIndex(h => h.getBoundingClientRect().bottom > y); if (k < 0) k = this.l.length - 1; this.app.estado(this.l.length ? `Hoja ${k + 1} de ${this.l.length}` : ''); }
  desmontar() { this.v.removeEventListener('scroll', this.al); this.lupa?.fuera(); }
}
/** Convierte las hojas de la vista en un PDF con texto de verdad. */
export async function aPdf(vista, avance) {
  const dest = el('div', { clase: 'hojas' }), prueba = el('div', { clase: 'fuera' }, dest); document.body.append(prueba); let l; try { l = await vista.hojas(dest, avance); } catch (e) { prueba.remove(); throw e; } if (!l.length) { prueba.remove(); throw new Error('No hay nada que imprimir.'); }
  const I = $('impresion'), grupos = []; for (const h of l) { const k = h.dataset.w + 'x' + h.dataset.h, u = grupos[grupos.length - 1]; if (u?.k === k) u.h.push(h); else grupos.push({ k, w: +h.dataset.w, a: +h.dataset.h, h: [h] }); } const partes = []; try { await Promise.all([...dest.querySelectorAll('img')].map(i => i.decode?.().catch(() => {}))); await document.fonts?.ready; for (const g of grupos) { I.replaceChildren(el('div', { clase: 'hojas' }, ...g.h)); document.body.classList.add('imprimiendo'); await new Promise(r => requestAnimationFrame(() => setTimeout(r, 60))); const r = await pedirA('pdf', { w: g.w, h: g.a, n: g.h.length }); partes.push([await leerArchivo(r.id), g.h.length]); } } finally { document.body.classList.remove('imprimiendo'); I.replaceChildren(); prueba.remove(); }
  await motorPdf(); const L = window.PDFLib, d = await L.PDFDocument.create(); for (const [b, n] of partes) { const o = await L.PDFDocument.load(b, { updateMetadata: false }); const idx = o.getPageIndices().slice(0, n); for (const p of await d.copyPages(o, idx)) d.addPage(p); } d.setProducer('Bark'); d.setCreator('Bark'); return d.save();
}
export const imprimirPdf = async (b, nombre) => pedirA('imprimir', { id: await mandar(b), nombre });

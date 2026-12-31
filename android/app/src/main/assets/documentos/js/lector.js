/* Lee el documento en voz alta, párrafo por párrafo, con la voz de Bark. */
import { el, icono, panel, tostada, mensaje } from './ui.js';
import { pedirA, decir } from './puente.js';
/** Parte un párrafo en pedazos que suenan naturales. */
const pedazos = t => { const o = []; let a = ''; for (const f of t.replace(/[\u200b\u00ad]/g, '').replace(/\s+/g, ' ').match(/[^.!?…;:]+[.!?…;:]*\s*|[.!?…;:]+/g) || []) { if (a && (a + f).length > 600) { o.push(a.trim()); a = ''; } if (f.length > 700) { for (const x of f.match(/.{1,600}(?:[, ]|$)/g) || [f]) o.push(x.trim()); continue; } a += f; } if (a.trim()) o.push(a.trim()); return o.filter(x => /[\p{L}\p{N}]/u.test(x)); };
export class Lector {
  constructor(app, v) { this.app = app; this.v = v; this.turno = 0; }
  async abrir(desdeAqui) { this.P = this.v.partes?.() ?? 1; this.pi = this.v.parteActual?.() ?? 0; this.T = await this.v.trozos(this.pi); this.n = 0; if (desdeAqui != null) this.n = Math.max(0, desdeAqui); this.pinta(); return this.sigue(); }
  pinta() { const b = (i, t, f) => el('button', { clase: 'ic gr', 'aria-label': t, on: { pointerdown: e => e.preventDefault(), click: f } }, icono(i)); this.txt = el('p', { clase: 'rv-txt lee-txt' }); panel(el('div', { clase: 'revisor' }, el('div', { clase: 'fila rv-cab' }, el('b', {}, 'Leyendo en voz alta'), this.cu = el('span', { clase: 'cuenta' }), el('button', { clase: 'ic', 'aria-label': 'Cerrar', on: { click: () => this.cierra() } }, icono('no'))), this.txt, el('div', { clase: 'fila lee-m' }, b('izqf', 'Anterior', () => this.salta(-1)), this.bt = b('pausa', 'Pausa', () => this.va ? this.pausa() : this.sigue()), b('derf', 'Siguiente', () => this.salta(1))))); }
  async sigue() {
    const mio = ++this.turno; this.va = true; this.bt.replaceChildren(icono('pausa')); this.bt.setAttribute('aria-label', 'Pausa');
    for (;;) { while (this.n < this.T.length && !/[\p{L}\p{N}]/u.test(this.T[this.n].t)) this.n++; if (this.n >= this.T.length) { if (this.pi + 1 >= this.P) break; this.pi++; await this.v.irParte?.(this.pi); if (mio !== this.turno) return; this.T = await this.v.trozos(this.pi); this.n = 0; continue; } const x = this.T[this.n]; this.cu.textContent = this.P > 1 ? `${this.pi + 1} de ${this.P}` : `${Math.round(this.n / this.T.length * 100)} %`; this.txt.textContent = x.t.length > 160 ? x.t.slice(0, 157) + '…' : x.t; try { await x.ir?.(0, x.t.length); } catch { /* solo es para seguirlo con la vista */ }
      for (const p of pedazos(x.t)) { let r; try { r = await pedirA('leer', { texto: p }); } catch (e) { if (mio === this.turno) { tostada(mensaje(e), 5000); this.cierra(); } return; } if (mio !== this.turno) return; if (r.bien === false) return this.pausa(true); } this.n++; }
    if (mio === this.turno) { this.cierra(); tostada('Terminé de leer.', 2500); }
  }
  pausa(callado) { this.turno++; this.va = false; if (!callado) decir('callar'); this.bt.replaceChildren(icono('tocar')); this.bt.setAttribute('aria-label', 'Seguir'); }
  salta(d) { decir('callar'); let k = this.n + d; while (this.T[k] && !this.T[k].t.trim()) k += d; this.n = Math.max(0, Math.min(this.T.length, k)); const va = this.va; this.turno++; if (va) setTimeout(() => this.sigue(), 120); else { const x = this.T[this.n]; if (x) { this.txt.textContent = x.t.slice(0, 160); x.ir?.(0, x.t.length); } } }
  cierra() { this.turno++; this.va = false; decir('callar'); panel(null); try { this.v.finRevision?.(); } catch { /* ya se cerró la pantalla */ } if (this.app.lector === this) this.app.lector = null; }
}

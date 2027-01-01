/* Ver sin estorbos: el documento ocupa toda la pantalla y solo queda un lápiz. Un toque enseña o esconde los demás botones. */
import { $, el, icono, panel } from './ui.js';
import { decir } from './puente.js';
import { Lupa } from './zoom.js';
/** Lo que sí responde al dedo mientras se ve: las pestañas de Excel, las miniaturas y las notas. */
const VIVOS = '.pestanas,.tira,.notas,.hallado button';
export class Mira {
  constructor(app) {
    this.app = app; this.si = false; const b = (i, t, f, id) => el('button', { type: 'button', clase: 'ic', 'aria-label': t, id, on: { click: f } }, icono(i));
    this.nombre = el('b', {}); this.donde = el('span', {}); this.guarda = el('button', { type: 'button', clase: 'ic txt act', on: { click: () => app.guardar() } }, 'Guardar'); this.presenta = b('presentar', 'Presentar', () => app.vista.presentar());
    this.arriba = el('div', { clase: 'mira-arr' }, b('atras', 'Regresar', () => app.atras()), el('div', { clase: 'mira-t' }, this.nombre, this.donde), this.guarda, this.presenta, b('compartir', 'Compartir', () => app.compartir()), b('mas', 'Más opciones', () => app.mas()));
    this.lapiz = el('button', { type: 'button', id: 'lapiz', 'aria-label': 'Editar', on: { click: () => app.edita() } }, icono('editar'), el('span', {}, 'Editar')); this.pos = el('div', { clase: 'mira-pos' });
    this.caja = el('div', { id: 'mira', hidden: true }, this.arriba, this.pos, this.lapiz); document.body.append(this.caja); const v = $('vista'), vivo = e => e.target.closest?.(VIVOS);
    // Mientras se ve, los toques no llegan a las herramientas de edición: así nada se mueve ni se escribe por accidente.
    for (const n of ['pointerdown', 'pointermove', 'pointerup', 'pointercancel', 'mousedown', 'dblclick', 'beforeinput', 'paste', 'keydown']) v.addEventListener(n, e => { if (!this.si || vivo(e)) return; e.stopPropagation(); if (/^(beforeinput|paste)$/.test(n)) e.preventDefault(); }, true);
    v.addEventListener('click', e => { if (!this.si || vivo(e)) return; e.stopPropagation(); e.preventDefault(); if (String(getSelection() || '')) return; this.toque(e); }, true);
    let t0 = null; v.addEventListener('touchstart', e => { t0 = this.si && e.touches.length === 1 ? [e.touches[0].clientX, e.touches[0].clientY, Date.now()] : null; }, { passive: true, capture: true }); v.addEventListener('touchend', e => { if (!t0 || !this.si || e.target.closest?.(VIVOS)) return; const c = e.changedTouches[0], x = c.clientX - t0[0], y = c.clientY - t0[1], V = app.vista; if (V?.tipo === 'pptx' && Math.abs(x) > 55 && Math.abs(x) > Math.abs(y) * 1.6 && Date.now() - t0[2] < 700 && V.lupa.k <= V.lupa.base * 1.05) V.ver(V.i + (x < 0 ? 1 : -1)); }, { passive: true, capture: true });
    v.addEventListener('scroll', () => { if (!this.si) return; this.asoma(); if (this.mandos && Date.now() - this.t0 > 700) this.enseña(false); }, { capture: true, passive: true });
  }
  /** Entra o sale de la vista completa. */
  pon(si) {
    if (this.si === si) return; this.si = si; document.body.classList.toggle('viendo', si); this.caja.hidden = !si; clearTimeout(this.tp); this.tp = setTimeout(() => { if (this.dicho === this.si) return; this.dicho = this.si; decir('pantalla', { lectura: this.si }); }, 30); this.lupa?.fuera(); this.lupa = null; if (!si) { this.enseña(false); return; }
    document.activeElement?.blur?.(); getSelection()?.removeAllRanges(); panel(null); this.lapiz.classList.add('largo'); clearTimeout(this.tl); this.tl = setTimeout(() => this.lapiz.classList.remove('largo'), 3200); this.pinta(); this.enseña(true); clearTimeout(this.te); this.te = setTimeout(() => this.enseña(false), 2600);
  }
  /** Después de montar el documento: con dos dedos también crece la letra de Word. */
  lista() { const V = this.app.vista; if (this.si && V?.tipo === 'docx' && !this.app.hojasV) { this.lupa = new Lupa($('vista'), V.cont, { min: .7, max: 3 }); this.lupa.base = 1; } if (V?.a) V.a.readOnly = this.si; }
  enseña(si) { this.mandos = si; this.t0 = Date.now(); clearTimeout(this.te); this.caja.classList.toggle('mandos', si); document.body.classList.toggle('mandos-v', si); }
  /** En qué hoja va, un momento, mientras se desliza. */
  asoma() { if (!this.pos.textContent) return; this.pos.classList.add('ve'); clearTimeout(this.ta); this.ta = setTimeout(() => this.pos.classList.remove('ve'), 900); }
  pinta() { const a = this.app, d = a.doc; if (!d) return; this.nombre.textContent = d.nombre; this.donde.textContent = [a.sucio ? 'Sin guardar' : '', a.est].filter(Boolean).join(' · '); this.guarda.hidden = !a.sucio; this.presenta.hidden = !/^(pptx|pdf)$/.test(a.vista?.tipo); this.pos.textContent = /\d+ de \d+/.exec(a.est || '')?.[0] || ''; }
  /** Un toque: botones. Dos: acercar o regresar. */
  toque(e) { const L = this.lupa || this.app.vista?.lupa; if (this.t1) { clearTimeout(this.t1); this.t1 = 0; if (L?.base) { L.poner(L.k > L.base * 1.15 ? L.base : L.base * 2.2, e.clientX, e.clientY); return; } } this.t1 = setTimeout(() => { this.t1 = 0; this.enseña(!this.mandos); }, 240); }
}

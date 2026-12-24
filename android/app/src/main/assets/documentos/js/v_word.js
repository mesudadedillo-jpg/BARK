/* Pantalla de Word: escribir con vista cómoda de celular y ver las hojas como salen impresas. */
import { el, barra, panel, cajon, lista, pedir, tostada, esperar, aviso } from './ui.js';
import { Docx } from './docx.js';
import { Rico } from './editor.js';
import { Formato, panelBuscar } from './formato.js';
import { paginarDocx } from './paginar.js';
import { imagenLista } from './imagenes.js';
const lum = c => { const m = /rgba?\(([\d.]+), ?([\d.]+), ?([\d.]+)(?:, ?([\d.]+))?/.exec(c); return m && m[4] !== '0' ? (m[1] * .299 + m[2] * .587 + m[3] * .114) : null; };
export class VWord {
  modos = [['editar', 'Editar'], ['hojas', 'Impreso']]; tipo = 'docx';
  constructor(bytes, app) { this.app = app; this.d = new Docx(bytes); this.avisos = this.d.avisos; }
  montar(v) {
    v.className = 'v-word'; this.cont = el('div', { clase: 'escrito' }); v.replaceChildren(this.cont); const zs = this.d.render(this.cont); this.r = new Rico(this.d, () => this.app.toco()); for (const z of zs) this.r.agregar(z); this.f = new Formato(this.r, this.d, { estilos: () => this.d.listaEstilos() }); this.comodo(); this.sel = () => { if (document.activeElement?.isContentEditable) this.f.pintar(); }; document.addEventListener('selectionchange', this.sel); this.cont.addEventListener('click', e => this.toque(e)); this.barra();
  }
  desmontar() { document.removeEventListener('selectionchange', this.sel); }
  /** Ajustes solo para verse bien en el celular; no cambian el documento. */
  comodo() {
    for (const t of this.cont.querySelectorAll('table')) { const n = t.querySelectorAll(':scope>colgroup>col').length || t.rows[0]?.cells.length || 1; t.style.setProperty('--mt-min', Math.min(n * 84, 1400) + 'px'); } for (const x of this.cont.querySelectorAll('.objeto')) if (+x.dataset.w0) x.style.aspectRatio = `${x.dataset.w0}/${x.dataset.h0}`;
    for (const s of this.cont.querySelectorAll('[data-r]')) { const l = s.style.color && lum(getComputedStyle(s).color); if (l == null || l === '' || l < 200) continue; let f = null; for (let p = s; p && p !== this.cont; p = p.parentElement) { f = lum(getComputedStyle(p).backgroundColor); if (f != null) break; if (p.classList.contains('objeto')) { f = 0; break; } } if (f == null || f > 170) s.dataset.claro = 1; }
  }
  barra() { barra([...this.f.botones(), '|', { i: 'imagen', t: 'Imagen', f: () => this.imagen() }, { i: 'tabla', t: 'Tabla', f: () => this.tabla() }, { i: 'salto', t: 'Hoja nueva', f: () => { if (this.cursor()) { this.d.saltoNuevo(this.r); this.app.toco(); } } }, { i: 'buscar', t: 'Buscar', foco: true, f: () => this.buscar() }]); }
  cursor() { if (this.r.parrafos().length) return true; const p = this.cont.querySelector('.cuerpo')?.lastElementChild; if (p) { const q = p.classList.contains('p') ? p : p.querySelector('.p'); if (q) { q.closest('[contenteditable]').focus(); this.r.cursor(q, true); return this.r.parrafos().length > 0; } } tostada('Toca primero el lugar del texto.'); return false; }
  async imagen() { const s = this.guardaSel(), l = await this.app.elegir({ mimes: ['image/*'] }); if (!l?.length) return; const i = await imagenLista(l[0].bytes); s(); if (!this.cursor()) return; this.d.imagenNueva(this.r, i.bytes, i.ext, i.w, i.h); this.comodo(); this.app.toco(); }
  guardaSel() { const r = this.r.rango()?.cloneRange(); return () => { if (!r) return; const z = this.r.zonaDe(r.commonAncestorContainer); z?.focus({ preventScroll: true }); const s = getSelection(); s.removeAllRanges(); s.addRange(r); }; }
  async tabla() {
    const dentro = this.r.parrafos()[0]?.closest('[data-tc]'), s = this.guardaSel(); const nueva = async () => { const o = await pedir('Tabla nueva', [{ k: 'f', t: 'Filas', v: 3, tipo: 'numero' }, { k: 'c', t: 'Columnas', v: 3, tipo: 'numero' }], 'Insertar'); if (!o) return; s(); if (this.cursor()) { this.d.tablaNueva(this.r, Math.min(50, Math.max(1, +o.f || 3)), Math.min(10, Math.max(1, +o.c || 3))); this.comodo(); this.app.toco(); } }; if (!dentro) return nueva();
    const h = q => () => { s(); const m = this.d.editarTabla(this.r, q); if (m) tostada(m); else { this.comodo(); this.app.toco(); } }; cajon('Tabla', lista([{ t: 'Fila arriba', i: 'fila', f: h('fila-arriba') }, { t: 'Fila abajo', i: 'fila', f: h('fila-abajo') }, { t: 'Columna a la izquierda', i: 'col', f: h('col-izq') }, { t: 'Columna a la derecha', i: 'col', f: h('col-der') }, { t: 'Borrar esta fila', i: 'borrar', f: h('fila-borrar') }, { t: 'Borrar esta columna', i: 'borrar', f: h('col-borrar') }, { t: 'Borrar la tabla', i: 'borrar', peligro: true, f: h('tabla') }, { t: 'Poner otra tabla aquí', i: 'tabla', f: nueva }]));
  }
  toque(e) {
    const o = e.target.closest?.('.objeto'); this.cont.querySelector('.elegido')?.classList.remove('elegido'); if (o && !e.target.closest('.caja-texto')) { o.classList.add('elegido'); const k = f => () => { const w = parseFloat(o.style.width) / +o.dataset.w0; this.d.tamanoObjeto(o, Math.max(.1, Math.min(4, w * f))); o.style.aspectRatio = `${o.dataset.w0}/${o.dataset.h0}`; this.tocar(o); }; panel(el('div', { clase: 'chips' }, el('button', { clase: 'chip', on: { click: k(.85) } }, 'Más chica'), el('button', { clase: 'chip', on: { click: k(1.18) } }, 'Más grande'), el('button', { clase: 'chip peligro', on: { click: () => { const z = this.r.zonaDe(o.parentElement); o.remove(); panel(null); if (z) this.r.tocar(z); } } }, 'Quitar'))); return; }
    const a = e.target.closest?.('[data-url]'); if (a && this.r.rango()?.collapsed) tostada(a.dataset.url.slice(0, 90), 3500);
  }
  tocar(o) { const z = this.r.zonaDe(o.parentElement) || this.r.zonas.find(q => q.contains(o)); if (z) this.r.tocar(z); }
  buscar() { this.f.abierto = null; panel(panelBuscar({ buscar: q => this.r.buscar(q).map(r => ({ ir: () => { const s = getSelection(), f = document.activeElement; s.removeAllRanges(); s.addRange(r); (r.startContainer.parentElement || this.cont).scrollIntoView({ block: 'center' }); f?.focus({ preventScroll: true }); CSS.highlights?.set('hallado', new Highlight(r)); } })), reemplazar: (q, t) => this.r.reemplazarTodo(q, t), cerrar: () => CSS.highlights?.clear() })); }
  reemplazar(q, t) { return this.r.reemplazarTodo(q, t); }
  deshacer() { const r = this.r.deshacer(); this.comodo(); return r; } rehacer() { const r = this.r.rehacer(); this.comodo(); return r; }
  cambiado() { return this.d.cambiado(); }
  bytes() { this.r.anotar(); return this.d.guardar(); }
  texto() { return this.r.texto(); }
  /** Cambia el tamaño o la letra de todo el documento. */
  todo(f) { const s = getSelection(); for (const z of this.r.zonas) { if (!z.classList.contains('cuerpo')) continue; const r = document.createRange(); r.selectNodeContents(z); z.focus({ preventScroll: true }); s.removeAllRanges(); s.addRange(r); if (f.jc || f.interl) this.r.parrafo(f); else this.r.formato(f); } s.removeAllRanges(); document.activeElement?.blur(); this.r.anotar(); this.app.toco(); }
  async hojas(dest, avance) { this.r.anotar(); return paginarDocx(this.d, dest, avance); }
}
export { esperar, aviso };

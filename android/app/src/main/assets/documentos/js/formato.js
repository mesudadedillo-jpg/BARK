/* Barra de formato de texto: la comparten Word y PowerPoint. */
import { el, icono, bot, panel, cajon, cerrarCajon, colores, lista } from './ui.js';
import { LETRAS } from './xml.js';
const quieto = { pointerdown: e => e.preventDefault(), mousedown: e => e.preventDefault() };
export const TAMANOS = [8, 9, 10, 11, 12, 14, 16, 18, 20, 24, 28, 32, 36, 44, 54, 72];
const chip = (t, f, act, est) => el('button', { type: 'button', clase: 'chip' + (act ? ' act' : ''), estilo: est, on: { ...quieto, click: f } }, t);
export class Formato {
  /** rico, motor (ponerLista, nivel), op: {estilos} */
  constructor(rico, motor, op = {}) { this.r = rico; this.m = motor; this.op = op; this.abierto = null; }
  /** Abre y cierra un panel sin quitarle el cursor al texto. */
  panel(id, f) { if (this.abierto === id) { this.abierto = null; panel(null); return; } this.abierto = id; panel(f()); }
  hacer(f) { f(); this.r.anotar(); this.pintar(); }
  botones() {
    const r = this.r, al = k => () => this.hacer(() => r.alternar(k)); this.num = el('button', { type: 'button', clase: 'tam', 'aria-label': 'Tamaño de letra', on: { ...quieto, click: () => this.panel('tam', () => el('div', { clase: 'chips' }, ...TAMANOS.map(n => chip(String(n), () => this.hacer(() => r.tamano(n))))) ) } }, '—');
    const l = [this.op.estilos && { i: 'formato', t: 'Estilo', id: 'estilo', f: () => this.panel('estilo', () => el('div', { clase: 'chips' }, ...this.op.estilos().map(s => chip(s.nombre, () => this.hacer(() => r.parrafo({ estilo: s.id })), r.estado()?.estilo === s.id)))) },
      el('div', { clase: 'grupo-tam' }, el('button', { type: 'button', 'aria-label': 'Letra más chica', on: { ...quieto, click: () => this.hacer(() => r.tamano('-')) } }, 'A−'), this.num, el('button', { type: 'button', 'aria-label': 'Letra más grande', on: { ...quieto, click: () => this.hacer(() => r.tamano('+')) } }, 'A+')),
      { i: 'negrita', t: 'Negrita', id: 'b', f: al('b') }, { i: 'cursiva', t: 'Cursiva', id: 'i', f: al('i') }, { i: 'subrayar', t: 'Subrayar', id: 'u', f: al('u') },
      { i: 'color', t: 'Color', id: 'color', f: () => this.panel('color', () => colores(c => this.hacer(() => r.formato({ color: c })))) }, { i: 'resalta', t: 'Marcador', id: 'hl', f: () => this.panel('hl', () => el('div', { clase: 'colores' }, chip('Quitar', () => this.hacer(() => r.formato({ hl: null }))), ...['FFFF00', '00FF00', '00FFFF', 'FFB38A', 'FF9EC4', 'D9D2FF'].map(c => el('button', { 'aria-label': 'Marcador ' + c, estilo: 'background:#' + c, on: { ...quieto, click: () => this.hacer(() => r.formato({ hl: c })) } })))) },
      { i: 'izq', t: 'Alinear', id: 'jc', f: () => this.panel('jc', () => el('div', { clase: 'chips' }, ...[['left', 'izq', 'Izquierda'], ['center', 'cen', 'Centro'], ['right', 'der', 'Derecha'], ['justify', 'jus', 'Justificar']].map(([v, i, t]) => bot({ i, t, f: () => this.hacer(() => r.parrafo({ jc: v })), act: r.estado()?.jc === v })), ...[1, 1.15, 1.5, 2].map(n => chip('Renglón ' + n, () => this.hacer(() => r.parrafo({ interl: n })))))) },
      { i: 'vin', t: 'Viñetas', id: 'v', f: () => this.hacer(() => this.m.ponerLista(r, r.estado()?.lista === 'v' ? null : 'v')) }, { i: 'num', t: 'Números', id: 'n', f: () => this.hacer(() => this.m.ponerLista(r, r.estado()?.lista === 'n' ? null : 'n')) },
      { i: 'texto', t: 'Letra', id: 'font', f: () => this.panel('font', () => el('div', { clase: 'chips' }, ...LETRAS.map(f => chip(f, () => this.hacer(() => r.formato({ font: f })), r.estado()?.font === f, `font-family:"${f}"`)))) }, { i: 'mas', t: 'Más', id: 'masf', f: () => this.panel('masf', () => el('div', { clase: 'chips' }, bot({ i: 'tachar', t: 'Tachar', f: al('s') }), chip('x²', () => this.hacer(() => r.formato({ va: r.estado()?.va === 'super' ? null : 'super' }))), chip('x₂', () => this.hacer(() => r.formato({ va: r.estado()?.va === 'sub' ? null : 'sub' }))), bot({ i: 'sangn', t: 'Menos', f: () => this.hacer(() => this.m.nivel(r, -1)) }), bot({ i: 'sangm', t: 'Sangría', f: () => this.hacer(() => this.m.nivel(r, 1)) }), bot({ i: 'limpiar', t: 'Quitar formato', f: () => this.hacer(() => r.formato({ limpiar: true })) }))) }];
    return l.filter(Boolean);
  }
  pintar() { const e = this.r.estado(); if (!e) return; if (this.num) this.num.textContent = String(e.sz); for (const b of document.querySelectorAll('#barra .hb[data-id]')) { const k = b.dataset.id; b.classList.toggle('act', k === 'b' || k === 'i' || k === 'u' ? !!e[k] : k === 'v' || k === 'n' ? e.lista === k : false); } }
}
export { el, icono, cajon, cerrarCajon, lista };
/** Buscar y reemplazar para cualquier editor. f(q) → [{ir()}], r(q, t) → cuántos. */
export function panelBuscar({ buscar, reemplazar, cerrar }) {
  let l = [], i = -1; const q = el('input', { placeholder: 'Buscar', 'aria-label': 'Buscar', enterkeyhint: 'search' }), t = el('input', { placeholder: 'Cambiar por', 'aria-label': 'Cambiar por' }), n = el('span', { clase: 'cuenta' }); const ve = d => { if (!l.length) return; i = (i + d + l.length) % l.length; n.textContent = `${i + 1} de ${l.length}`; l[i].ir(); }, corre = () => { l = q.value ? buscar(q.value) : []; i = -1; n.textContent = q.value ? (l.length ? `${l.length}` : 'Nada') : ''; }; q.addEventListener('input', corre); q.addEventListener('keydown', e => { if (e.key === 'Enter') { e.preventDefault(); if (i < 0) corre(); ve(1); } });
  setTimeout(() => q.focus(), 50); return el('div', { clase: 'buscador' }, el('div', { clase: 'fila' }, q, n, el('button', { clase: 'ic', 'aria-label': 'Anterior', on: { click: () => ve(-1) } }, icono('izqf')), el('button', { clase: 'ic', 'aria-label': 'Siguiente', on: { click: () => ve(1) } }, icono('derf')), el('button', { clase: 'ic', 'aria-label': 'Cerrar', on: { click: () => { panel(null); cerrar?.(); } } }, icono('no'))), reemplazar ? el('div', { clase: 'fila' }, t, el('button', { clase: 'b2', on: { click: () => { if (!q.value) return; const k = reemplazar(q.value, t.value); n.textContent = k ? `${k} ${k === 1 ? 'cambio' : 'cambios'}` : 'Nada'; l = []; i = -1; } } }, 'Cambiar todo')) : null);
}

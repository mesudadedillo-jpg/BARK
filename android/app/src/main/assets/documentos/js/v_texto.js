/* Pantalla para texto, Markdown, HTML, CSV sin tabla y código. */
import { el, barra, panel, tostada } from './ui.js';
import { Texto, aBloquesDe } from './texto.js';
import { armarDocx } from './generador.js';
import { panelBuscar } from './formato.js';
import { VWord } from './v_word.js';
import { paginarDocx } from './paginar.js';
import { Docx } from './docx.js';
export class VTexto {
  modos = [['editar', 'Escribir'], ['hojas', 'Hoja']]; tipo = 'texto';
  constructor(bytes, app, ext) { this.app = app; this.t = new Texto(bytes, ext); this.ext = ext; this.avisos = this.t.avisos; this.sz = 15; }
  montar(v) {
    v.className = 'v-texto'; const mono = !/^(txt|md|markdown|html?)$/.test(this.ext); this.a = el('textarea', { spellcheck: false, clase: mono ? 'mono' : '', autocapitalize: mono ? 'off' : 'sentences', 'aria-label': 'Texto del documento' }); this.a.value = this.t.texto; this.a.style.fontSize = this.sz + 'px'; v.replaceChildren(this.a); this.a.addEventListener('input', () => { this.t.texto = this.a.value; this.app.toco(); });
    const pon = (a, b = '') => () => { const s = this.a.selectionStart, e = this.a.selectionEnd, x = this.a.value.slice(s, e); this.a.focus(); document.execCommand('insertText', false, a + x + b); this.a.selectionStart = this.a.selectionEnd = s + a.length + x.length; }, lin = p => () => { const s = this.a.value.lastIndexOf('\n', this.a.selectionStart - 1) + 1; this.a.focus(); this.a.selectionStart = this.a.selectionEnd = s; document.execCommand('insertText', false, p); };
    barra([{ i: 'des', t: 'Deshacer', f: () => this.deshacer() }, { i: 'reh', t: 'Rehacer', f: () => this.rehacer() }, ...(/^(md|markdown)$/.test(this.ext) ? [{ i: 'formato', t: 'Título', f: lin('## ') }, { i: 'negrita', t: 'Negrita', f: pon('**', '**') }, { i: 'cursiva', t: 'Cursiva', f: pon('*', '*') }, { i: 'vin', t: 'Viñeta', f: lin('- ') }] : []), { i: 'zoom', t: 'Letra −', f: () => this.zoom(-1) }, { i: 'zoom', t: 'Letra +', f: () => this.zoom(1) }, { i: 'ortografia', t: 'Ortografía', f: () => this.app.ortografia() }, { i: 'buscar', t: 'Buscar', foco: true, f: () => this.buscar() }]);
  }
  trozos() { let i = 0; const L = this.a.value.split('\n').map(t => { const o = { t, i }; i += t.length + 1; return o; }), mover = (k, d) => { for (const x of L) if (x.i > k) x.i += d; }; return L.map(x => ({ get t() { return x.t; }, set t(v) { x.t = v; }, ir: (a, b) => this.irA(x.i + a, x.i + b), cambiar: (a, b, t) => { this.a.setRangeText(t, x.i + a, x.i + b, 'end'); this.t.texto = this.a.value; mover(x.i, t.length - (b - a)); this.app.toco(); } })); }
  irA(i, j) { this.a.setSelectionRange(i, j); this.a.focus({ preventScroll: true }); const k = this.a.value.slice(0, i).split('\n').length; this.a.scrollTop = Math.max(0, k * this.sz * 1.5 - this.a.clientHeight / 3); }
  zoom(d) { this.sz = Math.max(9, Math.min(40, this.sz + d * 2)); this.a.style.fontSize = this.sz + 'px'; }
  buscar() { panel(panelBuscar({ buscar: q => { const l = [], T = this.a.value.toLowerCase(), x = q.toLowerCase(); for (let i = T.indexOf(x); i >= 0 && l.length < 5000; i = T.indexOf(x, i + x.length)) l.push({ ir: () => { this.a.focus(); this.a.setSelectionRange(i, i + q.length); const k = this.a.value.slice(0, i).split('\n').length; this.a.scrollTop = Math.max(0, k * this.sz * 1.5 - this.a.clientHeight / 3); } }); return l; }, reemplazar: (q, t) => this.reemplazar(q, t) })); }
  reemplazar(q, t) { let n = 0; const v = this.a.value.replace(new RegExp(q.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'), 'gi'), () => { n++; return t; }); if (n) { this.a.focus(); this.a.select(); document.execCommand('insertText', false, v); if (this.a.value !== v) { this.a.value = v; this.t.texto = v; this.app.toco(); } } return n; }
  deshacer() { this.a.focus(); return document.execCommand('undo'); } rehacer() { this.a.focus(); return document.execCommand('redo'); }
  cambiado() { return this.t.cambiado(); } bytes() { return this.t.guardar(); } texto() { return this.t.texto; }
  /** El mismo contenido como Word. */
  aWord() { return armarDocx(aBloquesDe(this.t.texto, this.ext), { estilo: 'clasico', simple: true }); }
  escribeEn(o) { const t = this.a.value; let i = t.indexOf(o.antes + o.despues); if (i < 0) i = t.indexOf(o.despues.trim() || '\u0000'); if (i >= 0) this.irA(i + (t.startsWith(o.antes, i) ? o.antes.length : 0), i + (t.startsWith(o.antes, i) ? o.antes.length : 0)); }
  async hojas(dest, avance) { const d = new Docx(this.aWord()), c = el('div', { clase: 'fuera' }); document.body.append(c); try { d.render(c); return await paginarDocx(d, dest, avance); } finally { c.remove(); } }
}
export { VWord, tostada };

/* Una imagen, para verla completa. El lápiz la lleva a «Imagen a PDF», donde se recorta y se mejora. */
import { el, barra } from './ui.js';
import { Lupa } from './zoom.js';
import { imagenLista } from './imagenes.js';
export class VImagen {
  modos = []; tipo = 'imagen'; avisos = []; dias = [];
  constructor(bytes, app) { this.b = bytes; this.app = app; }
  async montar(v) { this.v = v; v.className = 'v-imagen'; this.url = URL.createObjectURL(new Blob([this.b])); const i = el('img', { src: this.url, alt: this.app.doc?.nombre || 'Imagen', draggable: 'false' }); this.caja = el('div', { clase: 'una' }, i); v.replaceChildren(this.caja); barra([]); try { await i.decode(); } catch { throw new Error('Esa imagen está dañada o es de un tipo que este teléfono no abre.'); } this.w = i.naturalWidth; this.h = i.naturalHeight; i.width = this.w; i.height = this.h; this.lupa = new Lupa(v, this.caja, { min: .02, max: 6 }); this.cabe(); this.obs = new ResizeObserver(() => this.cabe()); this.obs.observe(v); this.app.estado(`${this.w} × ${this.h}`); }
  cabe() { const k = Math.min(this.v.clientWidth / this.w, this.v.clientHeight / this.h); if (!(k > 0) || Math.abs(k - (this.k0 || 0)) < 1e-4) return; this.k0 = k; this.lupa.base = k; this.lupa.poner(k); }
  desmontar() { this.obs?.disconnect(); this.lupa?.fuera(); URL.revokeObjectURL(this.url); }
  bytes() { return this.b; } texto() { return ''; } cambiado() { return false; } deshacer() { return false; }
  /** Para imprimirla o hacerla PDF tal cual. */
  async hojas(dest) { const i = await imagenLista(this.b, { max: 2400 }), hz = i.w > i.h, [W, H] = hz ? [792, 612] : [612, 792], k = Math.min((W - 36) / i.w, (H - 36) / i.h), u = URL.createObjectURL(new Blob([i.bytes])); const h = el('div', { clase: 'hoja', data: { w: W, h: H }, estilo: `width:${W}pt;height:${H}pt;display:grid;place-items:center` }, el('img', { src: u, alt: '', estilo: `width:${i.w * k}pt;height:${i.h * k}pt` })); dest.append(h); return [h]; }
}

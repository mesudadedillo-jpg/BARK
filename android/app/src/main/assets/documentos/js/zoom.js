/* Acercar con dos dedos y ajustar al ancho. */
export class Lupa {
  constructor(cont, dest, { min = .2, max = 5, alCambiar } = {}) {
    this.c = cont; this.d = dest; this.k = 1; this.min = min; this.max = max; this.al = alCambiar; let g = null;
    const m = t => [Math.hypot(t[0].clientX - t[1].clientX, t[0].clientY - t[1].clientY), (t[0].clientX + t[1].clientX) / 2, (t[0].clientY + t[1].clientY) / 2];
    this.oye = [['touchstart', e => { if (e.touches.length !== 2) return; const [d, x, y] = m(e.touches), r = this.d.getBoundingClientRect(); g = { d, x, y, k: this.k, ox: (x - r.left), oy: (y - r.top), f: 1 }; this.d.style.transformOrigin = `${g.ox / this.escalaPropia()}px ${g.oy / this.escalaPropia()}px`; e.preventDefault(); }], ['touchmove', e => { if (!g || e.touches.length !== 2) return; e.preventDefault(); const [d] = m(e.touches); g.f = Math.min(this.max / g.k, Math.max(this.min / g.k, d / g.d)); this.d.style.transform = `scale(${g.f})`; }], ['touchend', e => { if (!g || e.touches.length > 1) return; const q = g; g = null; this.d.style.transform = ''; this.poner(q.k * q.f, q.x, q.y); }]];
    for (const [n, f] of this.oye) cont.addEventListener(n, f, { passive: false });
  }
  escalaPropia() { return this.k * (this.d.currentCSSZoom ? 1 : 1) || 1; }
  poner(k, x, y) { k = Math.min(this.max, Math.max(this.min, k)); const c = this.c, r = c.getBoundingClientRect(), a = (x ?? r.left + r.width / 2) - r.left, b = (y ?? r.top + r.height / 3) - r.top, f = k / this.k, X = (c.scrollLeft + a) * f - a, Y = (c.scrollTop + b) * f - b; this.k = k; this.d.style.zoom = k; c.scrollLeft = X; c.scrollTop = Y; this.al?.(k); }
  ajustar(ancho, margen = 16) { const k = Math.min(1.6, (this.c.clientWidth - margen) / ancho); this.base = k; this.k = k; this.d.style.zoom = k; this.al?.(k); return k; }
  fuera() { for (const [n, f] of this.oye) this.c.removeEventListener(n, f); this.d.style.zoom = ''; }
}

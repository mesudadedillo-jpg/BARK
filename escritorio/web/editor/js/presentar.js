/* Presentar a pantalla completa: diapositivas y PDF. No se ve nada más que la hoja; clic derecho saca el puntero, la pluma, el marcador y el borrador. */
import { $, el, icono, tostada } from './ui.js';
import { app } from './app.js';
import { pedirA } from './puente.js';
import { VDia } from './v_dia.js';
import { VPdf } from './v_pdf.js';
const PX = 96 / 72, COLORES = ['ff2d3f', 'ffd21f', '19c37d', '1e8bff', 'a855f7', '111827', 'ffffff'], ANCHOS = [[3, 'Delgada'], [6, 'Mediana'], [12, 'Gruesa']];
const M = { puntero: ['puntero', 'Puntero rojo', 'L'], pluma: ['lapiz', 'Pluma', 'P'], marcador: ['resalta', 'Marcador', 'M'], borrador: ['goma', 'Borrador', 'E'] };
let va = null;
export const presentando = () => !!va;

class Presenta {
  /** f: { n, i, tam(i) → [ancho, alto] en pixeles, pinta(i, escala) → elemento de ese tamaño, notas(i), al(i) } */
  constructor(f) {
    this.f = f; this.i = Math.max(0, Math.min(f.i || 0, f.n - 1)); this.modo = 'flecha'; this.color = 'ff2d3f'; this.ancho = 6; this.tinta = new Map(); this.negro = ''; this.z = 1; this.ox = this.oy = 0; this.num = ''; this.rastro = []; this.hechas = new Map(); this.turno = 0;
    this.hoja = el('div', { clase: 'pz-hoja' }); this.lienzo = el('canvas', { clase: 'pz-tinta' }); this.luz = el('canvas', { clase: 'pz-luz' }); this.tela = el('div', { clase: 'pz-tela', hidden: true }); this.caja = el('div', { clase: 'pz-caja' }, this.hoja, this.lienzo);
    this.p = $('pantalla'); this.p.replaceChildren(this.caja, this.luz, this.tela); this.p.classList.add('pz'); this.p.classList.remove('mandos'); this.p.hidden = false; this.p.tabIndex = -1;
    this.oye = [[window, 'keydown', e => this.tecla(e), true], [window, 'resize', () => { this.acomoda(); this.pinta(true); }], [this.p, 'pointerdown', e => this.baja(e)], [this.p, 'pointermove', e => this.mueve(e)], [this.p, 'pointerup', e => this.sube(e)], [this.p, 'pointercancel', () => { this.g = null; }], [this.p, 'contextmenu', e => { e.preventDefault(); this.menu(e.clientX, e.clientY); }], [this.p, 'wheel', e => this.rueda(e), { passive: false }], [document, 'fullscreenchange', () => { if (this.navegador && !document.fullscreenElement) this.sale(); }]];
    for (const [o, n, h, c] of this.oye) o.addEventListener(n, h, c);
    this.antes = document.activeElement; document.activeElement?.blur?.(); document.body.classList.add('presentando'); this.quieto(); this.pinta(); this.crece(); this.p.focus();
  }
  // ------------------------------------------------------------ pantalla completa
  /** Windows deja la hoja tapando todo, hasta la barra de tareas y sin el letrero del navegador. Si no se puede, el navegador lo hace. */
  async crece() {
    const t = document.title, clave = 'Bark presenta ' + Math.random().toString(36).slice(2, 10); document.title = clave; let bien = false;
    try { await new Promise(r => setTimeout(r, 60)); bien = (await pedirA('presenta', { si: true, titulo: clave })).bien; } catch { /* sin Windows */ }
    this.titulo = t; if (!va) { if (bien) pedirA('presenta', { si: false }).catch(() => {}); document.title = t; return; } this.nativa = bien; if (!bien) { this.navegador = true; try { await document.documentElement.requestFullscreen({ navigationUI: 'hide' }); } catch { this.navegador = false; } }
  }
  async sale() {
    if (va !== this) return; va = null; for (const [o, n, h, c] of this.oye) o.removeEventListener(n, h, c); clearTimeout(this.tq); cancelAnimationFrame(this.ra); this.cierraMenu(); this.p.hidden = true; this.p.replaceChildren(); this.p.classList.remove('pz'); this.p.style.cursor = ''; document.body.classList.remove('presentando'); this.hechas.clear();
    if (this.titulo) document.title = this.titulo; if (document.fullscreenElement) document.exitFullscreen().catch(() => {}); if (this.nativa) await pedirA('presenta', { si: false }).catch(() => {}); if (app.vista) app.vista.salir = null; this.f.al?.(this.i);
  }
  // ------------------------------------------------------------ la hoja
  escala() { const [w, h] = this.f.tam(this.i); return Math.min(innerWidth / w, innerHeight / h); }
  acomoda() {
    const [w, h] = this.f.tam(this.i), k = this.escala(); this.W = Math.round(w * k); this.H = Math.round(h * k); const mx = Math.max(0, (this.W * this.z - innerWidth) / 2), my = Math.max(0, (this.H * this.z - innerHeight) / 2); this.ox = Math.max(-mx, Math.min(mx, this.ox)); this.oy = Math.max(-my, Math.min(my, this.oy));
    this.caja.style.cssText = `width:${this.W}px;height:${this.H}px;left:${(innerWidth - this.W) / 2}px;top:${(innerHeight - this.H) / 2}px;transform:translate(${this.ox}px,${this.oy}px) scale(${this.z})`;
    const d = devicePixelRatio, q = Math.min(3, d * Math.max(1, this.z)); for (const [c, W, H, e] of [[this.lienzo, this.W, this.H, q], [this.luz, innerWidth, innerHeight, d]]) { const a = Math.round(W * e), b = Math.round(H * e); if (c.width !== a || c.height !== b) { c.width = a; c.height = b; } } this.q = q; this.raya();
  }
  async trae(i, k) { const c = `${i}@${k.toFixed(2)}`; if (!this.hechas.has(c)) { for (const x of this.hechas.keys()) if (this.hechas.size > 5) this.hechas.delete(x); else break; this.hechas.set(c, Promise.resolve(this.f.pinta(i, k))); } return this.hechas.get(c); }
  async pinta(quieta) {
    if (this.fin) return; const mio = ++this.turno; this.acomoda(); const k = this.escala(); let n; try { n = await this.trae(this.i, k * (this.f.nitida ? this.z : 1)); } catch (e) { console.warn(e); n = el('div', { clase: 'pz-mal' }, 'No pude dibujar esta hoja.'); } if (mio !== this.turno || va !== this) return;
    if (n.parentElement !== this.hoja) { const viejas = [...this.hoja.children]; if (!quieta && viejas.length) { n.classList.remove('pz-entra'); void n.offsetWidth; n.classList.add('pz-entra'); } this.hoja.append(n); setTimeout(() => viejas.forEach(x => x !== n && x.remove()), quieta ? 0 : 220); } if (!this.f.nitida) n.style.transform = `scale(${k})`;
    this.f.va?.(this.i); if (this.i + 1 < this.f.n) setTimeout(() => { if (va === this && this.f.nitida) this.trae(this.i + 1, this.escalaDe(this.i + 1)).catch(() => {}); }, 60); if (this.notas) this.notas.textContent = this.f.notas(this.i) || 'Esta hoja no tiene notas.';
  }
  escalaDe(i) { const [w, h] = this.f.tam(i); return Math.min(innerWidth / w, innerHeight / h); }
  ir(i) { if (this.fin) { if (i >= this.f.n) return this.sale(); this.fin = false; this.tela.hidden = true; } if (this.negro) this.oscuro(''); if (i < 0) return; if (i >= this.f.n) { this.fin = true; this.tela.className = 'pz-tela'; this.tela.replaceChildren(el('p', {}, 'Fin de la presentación. Haz clic para salir.')); this.tela.hidden = false; return; } if (i === this.i) return this.pinta(true); this.i = i; this.z = 1; this.ox = this.oy = 0; this.pinta(); }
  oscuro(c) { this.negro = this.negro === c ? '' : c; this.tela.replaceChildren(); this.tela.className = 'pz-tela' + (c === 'blanco' ? ' blanca' : ''); this.tela.hidden = !this.negro; }
  zoom(k, x = innerWidth / 2, y = innerHeight / 2) { const a = this.z, z = Math.max(1, Math.min(6, a * k)); if (z === a) return; const cx = x - innerWidth / 2, cy = y - innerHeight / 2; this.ox = cx - (cx - this.ox) * z / a; this.oy = cy - (cy - this.oy) * z / a; this.z = z; this.acomoda(); if (this.f.nitida) { clearTimeout(this.tz); this.tz = setTimeout(() => this.pinta(true), 220); } }
  // ------------------------------------------------------------ tinta: vive en la memoria, nunca en el archivo
  get rayas() { if (!this.tinta.has(this.i)) this.tinta.set(this.i, []); return this.tinta.get(this.i); }
  punto(e) { const r = this.caja.getBoundingClientRect(); return [(e.clientX - r.left) / r.width, (e.clientY - r.top) / r.height, e.pointerType === 'pen' && e.pressure ? .4 + e.pressure * 1.2 : 1]; }
  raya() { const g = this.lienzo.getContext('2d'); g.setTransform(1, 0, 0, 1, 0, 0); g.clearRect(0, 0, this.lienzo.width, this.lienzo.height); for (const r of this.rayas) this.trazo(g, r); }
  trazo(g, r) {
    const w = this.lienzo.width, h = this.lienzo.height, P = r.p, u = h / 1080 * r.a * (r.m ? 4.5 : 1); g.save(); g.strokeStyle = g.fillStyle = '#' + r.c; g.lineCap = r.m ? 'butt' : 'round'; g.lineJoin = 'round'; if (r.m) { g.globalAlpha = .38; g.globalCompositeOperation = 'source-over'; }
    if (P.length < 2 || Math.max(...P.map(p => Math.abs(p[0] - P[0][0]) + Math.abs(p[1] - P[0][1]))) < .001) { g.beginPath(); g.arc(P[0][0] * w, P[0][1] * h, u / 2, 0, 7); g.fill(); g.restore(); return; }
    const fino = r.m || P.every(p => p[2] === 1); if (fino) { g.lineWidth = u; g.beginPath(); g.moveTo(P[0][0] * w, P[0][1] * h); for (let i = 1; i < P.length - 1; i++) g.quadraticCurveTo(P[i][0] * w, P[i][1] * h, (P[i][0] + P[i + 1][0]) / 2 * w, (P[i][1] + P[i + 1][1]) / 2 * h); g.lineTo(P.at(-1)[0] * w, P.at(-1)[1] * h); g.stroke(); } else for (let i = 1; i < P.length; i++) { g.lineWidth = u * (P[i - 1][2] + P[i][2]) / 2; g.beginPath(); g.moveTo(P[i - 1][0] * w, P[i - 1][1] * h); g.lineTo(P[i][0] * w, P[i][1] * h); g.stroke(); } g.restore();
  }
  goma([x, y]) { const l = this.rayas, r = this.W / this.H, R = .018, toca = (a, b) => { const dx = (b[0] - a[0]) * r, dy = b[1] - a[1], L = dx * dx + dy * dy, t = L ? Math.max(0, Math.min(1, ((x - a[0]) * r * dx + (y - a[1]) * dy) / L)) : 0; return Math.hypot((x - a[0]) * r - t * dx, y - a[1] - t * dy) < R; }, n = l.filter(q => !q.p.some((p, i) => toca(p, q.p[i + 1] || p))); if (n.length !== l.length) { this.tinta.set(this.i, n); this.raya(); } }
  borraTodo() { this.tinta.set(this.i, []); this.raya(); }
  // ------------------------------------------------------------ mouse
  pon(m) { this.modo = this.modo === m ? 'flecha' : m; this.cierraMenu(); this.rastro = []; this.luzFuera(); this.quieto(); if (this.modo === 'puntero') this.brilla(); }
  quieto() { const c = { flecha: 'default', puntero: 'none', pluma: 'crosshair', marcador: 'crosshair', borrador: GOMA }[this.modo]; this.p.style.cursor = c; clearTimeout(this.tq); if (this.modo === 'flecha') this.tq = setTimeout(() => { if (!this.m) this.p.style.cursor = 'none'; }, 1800); }
  baja(e) {
    if (e.target.closest('.pz-menu,.pz-notas')) return; if (this.m) { this.cierraMenu(); this.ojito = true; return; } if (e.button !== 0) return; this.p.setPointerCapture(e.pointerId); const pinta = /pluma|marcador/.test(this.modo) && !this.fin && !this.negro;
    if (pinta) { const r = { c: this.color, a: this.ancho, m: this.modo === 'marcador', p: [this.punto(e)] }; if (r.m && this.color === 'ff2d3f' && !this.elegido) r.c = 'ffd21f'; this.rayas.push(r); this.g = { r }; this.raya(); } else if (this.modo === 'borrador') { this.g = { goma: 1 }; this.goma(this.punto(e)); } else this.g = { x: e.clientX, y: e.clientY, ox: this.ox, oy: this.oy, toque: e.pointerType === 'touch' };
  }
  mueve(e) {
    this.quieto(); if (this.modo === 'puntero') { for (const x of e.getCoalescedEvents?.() || [e]) this.rastro.push([x.clientX, x.clientY, performance.now()]); this.aqui = [e.clientX, e.clientY]; } const g = this.g; if (!g) return;
    if (g.r) { for (const x of e.getCoalescedEvents?.() || [e]) { const p = this.punto(x), u = g.r.p.at(-1); if (Math.hypot(p[0] - u[0], p[1] - u[1]) > .0009) { if (e.shiftKey) g.r.p = [g.r.p[0], Math.abs(p[0] - g.r.p[0][0]) * this.W > Math.abs(p[1] - g.r.p[0][1]) * this.H ? [p[0], g.r.p[0][1], 1] : [g.r.p[0][0], p[1], 1]]; else g.r.p.push(p); } } this.raya(); } else if (g.goma) this.goma(this.punto(e)); else if (this.z > 1) { this.ox = g.ox + e.clientX - g.x; this.oy = g.oy + e.clientY - g.y; if (Math.hypot(e.clientX - g.x, e.clientY - g.y) > 5) g.movio = true; this.acomoda(); }
  }
  sube(e) { const g = this.g; this.g = null; if (this.ojito) { this.ojito = false; return; } if (!g || g.r || g.goma || g.movio) return; const dx = e.clientX - g.x; if (Math.abs(dx) > 50) { if (g.toque) this.ir(this.i + (dx < 0 ? 1 : -1)); return; } if (Math.hypot(dx, e.clientY - g.y) > 12) return; if (this.fin) return this.sale(); if (this.negro) return this.oscuro(''); this.ir(this.i + (g.toque && e.clientX < innerWidth * .3 ? -1 : 1)); }
  rueda(e) { e.preventDefault(); if (e.target.closest('.pz-notas')) return; if (e.ctrlKey) return this.zoom(e.deltaY < 0 ? 1.18 : 1 / 1.18, e.clientX, e.clientY); if (performance.now() - (this.tr || 0) < 320 || Math.abs(e.deltaY) < 8) return; this.tr = performance.now(); this.ir((this.fin ? this.f.n : this.i) + (e.deltaY > 0 ? 1 : -1)); }
  // ------------------------------------------------------------ puntero rojo
  brilla() {
    cancelAnimationFrame(this.ra); const g = this.luz.getContext('2d'), sigue = t => { if (this.modo !== 'puntero' || va !== this) return this.luzFuera(); this.ra = requestAnimationFrame(sigue); const d = devicePixelRatio, u = Math.max(7, innerHeight / 120) * d; g.setTransform(1, 0, 0, 1, 0, 0); g.clearRect(0, 0, this.luz.width, this.luz.height); this.rastro = this.rastro.filter(p => t - p[2] < 260);
      g.lineCap = 'round'; for (let i = 1; i < this.rastro.length; i++) { const a = this.rastro[i - 1], b = this.rastro[i], q = 1 - (t - b[2]) / 260; g.strokeStyle = `rgba(255,40,60,${.55 * q * q})`; g.lineWidth = u * 1.5 * q; g.beginPath(); g.moveTo(a[0] * d, a[1] * d); g.lineTo(b[0] * d, b[1] * d); g.stroke(); }
      if (!this.aqui) return; const [x, y] = this.aqui.map(v => v * d), r = g.createRadialGradient(x, y, 0, x, y, u * 3.4); r.addColorStop(0, 'rgba(255,40,60,.75)'); r.addColorStop(.35, 'rgba(255,40,60,.32)'); r.addColorStop(1, 'rgba(255,40,60,0)'); g.fillStyle = r; g.beginPath(); g.arc(x, y, u * 3.4, 0, 7); g.fill(); g.fillStyle = '#ff2d3f'; g.beginPath(); g.arc(x, y, u, 0, 7); g.fill(); g.fillStyle = '#ffd9dd'; g.beginPath(); g.arc(x, y, u * .42, 0, 7); g.fill(); }; this.ra = requestAnimationFrame(sigue);
  }
  luzFuera() { cancelAnimationFrame(this.ra); this.luz.getContext('2d').clearRect(0, 0, this.luz.width, this.luz.height); }
  // ------------------------------------------------------------ clic derecho
  cierraMenu() { this.m?.remove(); this.m = null; }
  menu(x, y) {
    this.cierraMenu(); this.aqui = [x, y]; const b = (i, t, k, f, c = '') => el('button', { type: 'button', clase: c, on: { click: () => { this.cierraMenu(); f(); } } }, icono(i), el('span', {}, t), k ? el('kbd', {}, k) : null), raya = () => el('hr');
    const tinta = /pluma|marcador/.test(this.modo), fila = tinta ? [el('div', { clase: 'pz-col' }, ...COLORES.map(c => el('button', { type: 'button', 'aria-label': 'Color', clase: c === this.color ? 'act' : '', estilo: 'background:#' + c, on: { click: () => { this.color = c; this.elegido = true; this.cierraMenu(); } } }))), el('div', { clase: 'pz-anc' }, ...ANCHOS.map(([a, t]) => el('button', { type: 'button', title: t, 'aria-label': t, clase: a === this.ancho ? 'act' : '', on: { click: () => { this.ancho = a; this.cierraMenu(); } } }, el('i', { estilo: `height:${a}px` }))))] : [];
    this.m = el('div', { clase: 'pz-menu', role: 'menu' }, ...Object.entries(M).map(([k, [i, t, l]]) => b(i, t, l, () => this.pon(k), this.modo === k ? 'act' : '')), ...fila, this.modo !== 'flecha' ? b('mover', 'Regresar a la flecha', 'A', () => { this.modo = 'flecha'; this.luzFuera(); this.quieto(); }) : null, this.rayas.length ? b('borrar', 'Borrar todo lo escrito', '', () => this.borraTodo()) : null, raya(),
      b('derf', 'Siguiente', '→', () => this.ir(this.i + 1)), b('izqf', 'Anterior', '←', () => this.ir(this.i - 1)), b('cuadricula', 'Ver todas', 'G', () => this.todas()), b('acercar', this.z > 1 ? 'Tamaño completo' : 'Acercar aquí', 'Z', () => this.z > 1 ? this.lejos() : this.zoom(2.2, x, y)), this.f.notas ? b('notas', this.notas ? 'Esconder mis notas' : 'Ver mis notas', 'N', () => this.verNotas()) : null, b('cuadro', 'Pantalla en negro', 'B', () => this.oscuro('negro')), raya(), b('no', 'Terminar', 'Esc', () => this.sale(), 'mal'));
    this.p.append(this.m); this.p.style.cursor = 'default'; clearTimeout(this.tq); const r = this.m.getBoundingClientRect(); this.m.style.left = Math.max(8, Math.min(x, innerWidth - r.width - 8)) + 'px'; this.m.style.top = Math.max(8, Math.min(y, innerHeight - r.height - 8)) + 'px';
  }
  lejos() { this.z = 1; this.ox = this.oy = 0; this.acomoda(); if (this.f.nitida) this.pinta(true); }
  verNotas() { if (this.notas) { this.notas.remove(); this.notas = null; return; } this.notas = el('div', { clase: 'pz-notas' }, this.f.notas(this.i) || 'Esta hoja no tiene notas.'); this.p.append(this.notas); }
  /** Todas las hojas en chico, para brincar a la que haga falta. */
  todas() {
    const w = Math.max(200, Math.min(300, innerWidth / 5.4)), c = el('div', { clase: 'pz-menu pz-todas' }, ...Array.from({ length: this.f.n }, (_, i) => { const [W, H] = this.f.tam(i); return el('button', { type: 'button', clase: i === this.i ? 'act' : '', data: { i }, on: { click: () => { this.cierraMenu(); this.ir(i); } } }, el('span', { estilo: `width:${w}px;height:${w * Math.min(H / W, 1)}px` }), el('b', {}, String(i + 1))); })); this.m = c; this.p.append(c); this.p.style.cursor = 'default'; clearTimeout(this.tq);
    const ojo = new IntersectionObserver(l => { for (const x of l) if (x.isIntersecting) { ojo.unobserve(x.target); const i = +x.target.dataset.i, s = x.target.firstChild, [W, H] = this.f.tam(i), k = Math.min(w / W, s.clientHeight / H); Promise.resolve(this.f.pinta(i, k)).then(n => { if (!this.f.nitida) { n.style.transform = `scale(${k})`; n.style.transformOrigin = '0 0'; } n.style.position = 'absolute'; n.style.left = (w - W * k) / 2 + 'px'; s.append(n); }).catch(() => {}); } }, { root: c, rootMargin: '200px' }); for (const x of c.children) ojo.observe(x); c.querySelector('.act')?.scrollIntoView({ block: 'center' }); c.querySelector('.act')?.focus();
  }
  // ------------------------------------------------------------ teclado y control de presentaciones
  tecla(e) {
    const k = e.key, l = k.toLowerCase(), c = e.ctrlKey || e.metaKey; if (k === 'Tab' && this.m) return; if (/^(F5|F11|F1)$/.test(k) || !/^(F\d+|Alt|Shift|Control|Meta|Audio.*|Media.*)$/.test(k)) e.preventDefault(); e.stopImmediatePropagation();
    if (k === 'Escape') return this.sale(); if (this.m) { if ((k === 'Enter' || k === ' ') && this.m.contains(document.activeElement)) return document.activeElement.click(); if (/^Arrow/.test(k)) { const b = [...this.m.querySelectorAll('button')], i = b.indexOf(document.activeElement); return b[(i + (/Right|Down/.test(k) ? 1 : -1) + b.length) % b.length]?.focus(); } this.cierraMenu(); }
    if (c) { if (l === 'z') { this.rayas.pop(); this.raya(); } else if (l === '+' || l === '=') this.zoom(1.3); else if (l === '-') this.zoom(1 / 1.3); else if (l === '0') this.lejos(); else if (l === 'l') this.pon('puntero'); else if (l === 'p') this.pon('pluma'); else if (l === 'i') this.pon('marcador'); else if (l === 'e') this.pon('borrador'); else if (l === 'a') { this.modo = 'flecha'; this.luzFuera(); this.quieto(); } return; }
    if (/^\d$/.test(k)) { this.num += k; clearTimeout(this.tn); this.tn = setTimeout(() => { this.num = ''; }, 2500); return; } if (k === 'Enter' && this.num) { const n = +this.num; this.num = ''; return this.ir(Math.max(0, Math.min(this.f.n - 1, n - 1))); }
    if (/^(ArrowRight|ArrowDown|PageDown| |Enter|MediaTrackNext)$/.test(k)) return this.ir(this.fin ? this.f.n : this.i + 1); if (/^(ArrowLeft|ArrowUp|PageUp|Backspace|MediaTrackPrevious)$/.test(k)) return this.ir(this.fin ? this.f.n - 1 : this.i - 1);
    if (k === 'Home') this.ir(0); else if (k === 'End') this.ir(this.f.n - 1); else if (l === 'l') this.pon('puntero'); else if (l === 'p') this.pon('pluma'); else if (l === 'm') this.pon('marcador'); else if (l === 'e') this.pon('borrador'); else if (l === 'a') { this.modo = 'flecha'; this.luzFuera(); this.quieto(); } else if (l === 'g') this.todas(); else if (l === 'n' && this.f.notas) this.verNotas(); else if (l === 'z') this.z > 1 ? this.lejos() : this.zoom(2.2, ...(this.aqui || [])); else if (l === 'b' || k === '.') this.oscuro('negro'); else if (l === 'w' || k === ',') this.oscuro('blanco'); else if (k === '+') this.zoom(1.3); else if (k === '-') this.zoom(1 / 1.3);
  }
}
const GOMA = `url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='28' height='28'%3E%3Ccircle cx='14' cy='14' r='11' fill='%23ffffff66' stroke='%23000' stroke-width='1.5'/%3E%3C/svg%3E") 14 14, cell`;

// ---------------------------------------------------------------- de dónde salen las hojas
VDia.prototype.presentar = function () {
  if (va || !this.p.dias.length) return; this.suelta(); app.revisor?.cierra(); const v = this;
  va = new Presenta({ n: this.p.dias.length, i: this.i, tam: () => [this.p.w * PX, this.p.h * PX], pinta: i => { const d = this.p.render(i); d.classList.add('pz-dia'); return d; }, notas: i => this.p.notas(i), al: i => { if (v.zona?.isConnected) v.ver(i); else v.i = i; } }); this.salir = () => va?.sale();
};
VPdf.prototype.presentar = async function () {
  if (va) return; if (this.ed) await this.terminaEditar(); this.suelta?.(true); const T = [], p = this.p, i = this.modo === 'paginas' ? [...this.elegidas || []][0] || 0 : this.actual(); for (let k = 0; k < p.n; k++) { const x = this.vps?.[k] || T[0]; T.push(x ? x.width ? [x.width, x.height] : x : [816, 1056]); }
  const mide = async k => { const x = (await p.pagina(k)).getViewport({ scale: PX }); T[k] = [x.width, x.height]; }; await mide(i); let cola = Promise.resolve();
  va = new Presenta({ n: p.n, i, nitida: true, tam: k => T[k], pinta: async (k, esc) => { await mide(k); const [w, h] = T[k], r = Math.min(innerWidth / w, innerHeight / h), z = esc > r * 1.01 ? esc / r : 1, q = Math.min(devicePixelRatio, 4096 / (w * r * z), 4096 / (h * r * z)), chica = esc < r * .9, base = chica ? esc : r * z; const c = await (cola = cola.catch(() => {}).then(async () => p.dibujar(k, (await p.pagina(k)).getViewport({ scale: PX * base * q })))); const d = document.createElement('canvas'); d.width = c.width; d.height = c.height; d.getContext('2d').drawImage(c, 0, 0); d.className = 'pz-pag'; d.style.cssText = chica ? `width:${w * esc}px;height:${h * esc}px` : 'width:100%;height:100%'; if (va?.i === k && !chica) va.acomoda(); return d; }, al: k => { if (this.modo !== 'paginas') this.ir(k); } }); this.salir = () => va?.sale();
};
void tostada;

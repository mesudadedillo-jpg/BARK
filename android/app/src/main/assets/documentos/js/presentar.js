/* Presentar: la diapositiva o la página sola, sin nada encima. Lo demás sale al dejar el dedo presionado o con clic derecho.
   Lo que se escribe aquí vive solo mientras se presenta: el archivo no cambia. */
import { $, el, icono, llena } from './ui.js';
import { decir } from './puente.js';
const COLORES = [['#FF3B30', 'Rojo'], ['#FFD60A', 'Amarillo'], ['#30D158', 'Verde'], ['#0A84FF', 'Azul'], ['#111111', 'Negro'], ['#FFFFFF', 'Blanco']], GRUESOS = [['Delgado', .0032], ['Medio', .006], ['Grueso', .011]];
const HERR = [['pasar', 'mano', 'Pasar'], ['puntero', 'puntero', 'Puntero'], ['pluma', 'lapiz', 'Pluma'], ['marcador', 'resalta', 'Marcador'], ['borrador', 'goma', 'Borrador']], ORILLA = 28;
const lejos = (p, a, b) => { const x = b[0] - a[0], y = b[1] - a[1], q = x * x + y * y, t = q ? Math.max(0, Math.min(1, ((p[0] - a[0]) * x + (p[1] - a[1]) * y) / q)) : 0; return Math.hypot(p[0] - a[0] - t * x, p[1] - a[1] - t * y); };
let visto = false;
export class Presentar {
  /** o: {app, n, i, hoja(i, W, H) → {e, w, h} (el dibujo y su tamaño, o una promesa), notas(i), alSalir(i), parada: true si las hojas son verticales} */
  constructor(o) {
    Object.assign(this, o); this.herr = 'pasar'; this.color = { pluma: COLORES[0][0], marcador: COLORES[1][0] }; this.grueso = 1; this.tinta = new Map(); this.lams = new Map(); this.dedos = new Map(); this.z = { k: 1, x: 0, y: 0 };
    this.p = $('pantalla'); this.esc = el('div', { clase: 'escena' }); this.punto = el('div', { clase: 'laser', hidden: true }); this.vivo = el('canvas', { clase: 'vivo' }); this.negro = el('div', { clase: 'negro', hidden: true });
    this.p.replaceChildren(this.esc, this.vivo, this.negro, this.punto); this.p.hidden = false; this.p.className = ''; document.body.classList.add('presentando');
    this.oye = [[this.p, 'pointerdown', e => this.baja(e)], [this.p, 'pointermove', e => this.mueve(e)], [this.p, 'pointerup', e => this.sube(e)], [this.p, 'pointercancel', e => this.cancela(e)], [this.p, 'contextmenu', e => { e.preventDefault(); if (e.pointerType === 'mouse' || this.raton) this.menu(e.clientX, e.clientY); }], [this.p, 'wheel', e => { if (this.men || Date.now() - (this.tw || 0) < 350) return; this.tw = Date.now(); this.va(e.deltaY > 0 ? 1 : -1); }], [window, 'keydown', e => this.tecla(e)], [window, 'resize', () => { clearTimeout(this.tr); this.tr = setTimeout(() => this.arma(), 60); }]];
    for (const [q, n, f] of this.oye) q.addEventListener(n, f, { passive: false }); decir('pantalla', { completa: true, parada: !!this.parada }); this.arma();
    if (!visto) { visto = true; const t = el('div', { clase: 'pista-p' }, 'Deja el dedo presionado para ver el menú'); this.p.append(t); setTimeout(() => t.remove(), 3200); }
  }
  // ------------------------------------------------------------ hojas
  get W() { return this.p.clientWidth || innerWidth; } get H() { return this.p.clientHeight || innerHeight; }
  /** Vuelve a dibujar todo, por ejemplo al girar el teléfono. */
  arma() { if (this.fin) return; this.cierraMenu(); for (const l of this.lams.values()) l.e.remove(); this.lams.clear(); this.z = { k: 1, x: 0, y: 0 }; this.pon(0); }
  /** Una lámina ocupa toda la pantalla; dentro van la hoja y su tinta. */
  lam(i) {
    if (i < 0 || i > this.n) return null; if (this.lams.has(i)) return this.lams.get(i); const e = el('div', { clase: 'lam' }), l = { i, e }; this.lams.set(i, l); this.esc.append(e);
    if (i === this.n) { e.append(el('div', { clase: 'fin-p' }, 'Fin de la presentación')); return l; }
    const listo = r => { if (!r || this.lams.get(i) !== l) return; const W = this.W, H = this.H, k = Math.min(W / r.w, H / r.h), w = r.w * k, h = r.h * k; l.caja = el('div', { clase: 'hoja-p', estilo: `width:${w}px;height:${h}px;left:${(W - w) / 2}px;top:${(H - h) / 2}px` }); if (!r.lista) { r.e.style.transformOrigin = '0 0'; r.e.style.transform = `scale(${k})`; } l.tinta = el('canvas', { clase: 'tinta' }); l.caja.append(r.e, l.tinta); e.replaceChildren(l.caja); l.w = w; l.h = h; this.pintaTinta(l); this.videos(l); };
    let r; try { r = this.hoja(i, this.W, this.H); } catch (x) { console.error(x); } if (r?.then) r.then(listo, x => { console.error(x); e.append(el('div', { clase: 'fin-p' }, 'No pude dibujar esta hoja')); }); else listo(r); return l;
  }
  /** Acomoda la lámina actual con la de antes y la de después a los lados, corridas dx. */
  pon(dx, suave, corre = suave) {
    const W = this.W; for (const q of [0, 1, -1]) { const l = q && corre ? this.lams.get(this.i + q) : this.lam(this.i + q); if (!l) continue; // mientras se desliza no se dibuja la que sigue: eso lo trababa
      l.e.style.transition = suave ? 'transform .24s cubic-bezier(.2,.8,.3,1)' : 'none'; l.e.style.transform = `translateX(${q * W + dx}px)`; l.e.style.visibility = !q || dx || suave ? '' : 'hidden'; }
    for (const [i, l] of this.lams) if (Math.abs(i - this.i) > 2) { l.e.remove(); this.lams.delete(i); } this.escala();
  }
  escala() { const l = this.lams.get(this.i), z = this.z; if (l?.caja) l.caja.style.transform = z.k === 1 ? '' : `translate(${z.x}px,${z.y}px) scale(${z.k})`; }
  va(q, desde = 0) {
    const a = this.i + q; if (this.negro.hidden === false) { this.negro.hidden = true; return; } if (a < 0) return this.pon(0, true); if (a > this.n) return this.sale(); this.paraVideos(); this.z = { k: 1, x: 0, y: 0 }; this.escala(); this.pon(desde); this.i = a; const W = this.W; this.lam(a); this.pon(desde + q * W, false, true); void this.esc.offsetWidth; this.pon(0, true); clearTimeout(this.tv); this.tv = setTimeout(() => { if (!this.fin && !this.dx) this.pon(0); }, 280); this.alCambiar?.(a);
  }
  ir(i) { const q = Math.max(0, Math.min(this.n - 1, i)); if (q === this.i) return; if (Math.abs(q - this.i) === 1) return this.va(q - this.i); this.paraVideos(); this.i = q; this.z = { k: 1, x: 0, y: 0 }; this.pon(0); }
  // ------------------------------------------------------------ dedos y ratón
  baja(e) {
    if (e.target.closest?.('.menu-p,.notas-p,video,.tocar-v')) return; this.raton = e.pointerType === 'mouse'; if (this.raton && e.button) return; e.preventDefault(); if (this.men) { this.cierraMenu(); this.nada = true; } this.quitaNotas();
    // Lo que empieza pegado a la orilla es del gesto de atrás de Android.
    const o = !this.raton && !this.escribiendo && (e.clientX < ORILLA || e.clientX > this.W - ORILLA); try { this.p.setPointerCapture(e.pointerId); } catch { /* ya se fue */ }
    this.dedos.set(e.pointerId, { x0: e.clientX, y0: e.clientY, x: e.clientX, y: e.clientY, t: e.timeStamp, o }); clearTimeout(this.tl);
    if (this.dedos.size === 2) { this.tira(); const [a, b] = [...this.dedos.values()]; this.dos = { d: Math.hypot(a.x - b.x, a.y - b.y), cx: (a.x + b.x) / 2, cy: (a.y + b.y) / 2, z: { ...this.z } }; this.dx = 0; this.pon(0); return; } if (this.dedos.size > 2) return;
    // Si el teléfono venía atrasado dibujando, el dedo pudo moverse sin que se supiera todavía: se espera otro poco antes de abrir el menú.
    const d0 = this.dedos.get(e.pointerId), abre = () => { if (this.dedos.get(e.pointerId) !== d0 || d0.mov || this.dedos.size > 1 || this.nada || this.fin) return; this.nada = true; this.tira(); decir('vibra'); this.menu(d0.x, d0.y); }, espera = ms => { const c = Date.now() + ms; this.tl = setTimeout(() => Date.now() - c > 60 ? espera(140) : requestAnimationFrame(() => setTimeout(abre)), ms); }; espera(this.herr === 'puntero' ? 850 : 480);
    if (this.nada) return; if (this.herr === 'puntero') this.laser(e); else if (this.escribiendo) this.empieza(e);
  }
  get escribiendo() { return /^(pluma|marcador|borrador)$/.test(this.herr); }
  mueve(e) {
    const d = this.dedos.get(e.pointerId); if (!d) { if (e.pointerType === 'mouse') { this.raton = true; this.asoma(); if (this.herr === 'puntero' && !this.men) this.laser(e); } return; } d.x = e.clientX; d.y = e.clientY; const dx = d.x - d.x0, dy = d.y - d.y0; if (!d.mov && Math.hypot(dx, dy) > 9) { d.mov = true; if (this.herr !== 'puntero' || Math.hypot(dx, dy) > 9) clearTimeout(this.tl); } if (this.nada) return;
    if (this.dos) { if (this.dedos.size < 2) return; const [a, b] = [...this.dedos.values()], q = Math.hypot(a.x - b.x, a.y - b.y), cx = (a.x + b.x) / 2, cy = (a.y + b.y) / 2, o = this.dos; o.corre = cx - o.cx; o.abre = q / o.d; if (Math.abs(o.abre - 1) > .12 || o.z.k > 1) o.lupa = true; if (o.lupa) this.acerca(o.z.k * o.abre, o, cx, cy); return; }
    if (this.herr === 'puntero') return this.laser(e); if (this.escribiendo) return this.sigue(e); if (!d.mov || d.o) return;
    if (this.z.k > 1) { const o = d.z ??= { ...this.z }; this.z.x = o.x + dx; this.z.y = o.y + dy; this.topes(); return this.escala(); } this.dx = this.i + (dx < 0 ? 1 : -1) < 0 ? dx * .25 : dx; this.pon(this.dx);
  }
  sube(e) { // con el teléfono atrasado, el último movimiento puede llegar junto con soltar: cuenta hasta dónde llegó el dedo
    const d = this.dedos.get(e.pointerId); if (!d) return; this.dedos.delete(e.pointerId); clearTimeout(this.tl); if (e.clientX || e.clientY) { d.x = e.clientX; d.y = e.clientY; if (Math.hypot(d.x - d.x0, d.y - d.y0) > 9) d.mov = true; } if (this.nada) { if (!this.dedos.size) this.nada = false; return; }
    if (this.dos) { if (this.dedos.size) return; const o = this.dos; this.dos = null; if (!o.lupa && Math.abs(o.corre || 0) > 60) this.va(o.corre < 0 ? 1 : -1); else if (this.z.k < 1.08) { this.z = { k: 1, x: 0, y: 0 }; this.escala(); } return; }
    if (this.escribiendo) return this.acaba(e); const dx = d.x - d.x0, ms = e.timeStamp - d.t; if (this.herr === 'puntero') { if (!this.raton) this.punto.hidden = true; if (!d.mov && ms < 300) this.va(d.x < this.W * .33 ? -1 : 1); return; }
    if (d.mov) { this.dx = 0; if (d.o || this.z.k > 1) return; if (Math.abs(dx) > this.W * .16 || Math.abs(dx) > 32 && Math.abs(dx) / ms > .35) this.va(dx < 0 ? 1 : -1, dx); else this.pon(0, true); return; } this.va(d.x < this.W * .33 ? -1 : 1);
  }
  /** Android se quedó con el gesto. Si empezó en la orilla era el de atrás: se deja todo como estaba. */
  cancela(e) {
    const d = this.dedos.get(e.pointerId), dx = d ? d.x - d.x0 : 0, pasa = d?.mov && !d.o && !this.dos && !this.nada && this.herr === 'pasar' && this.z.k <= 1 && Math.abs(dx) > this.W * .16;
    this.dedos.delete(e.pointerId); clearTimeout(this.tl); this.dos = null; this.dx = 0; if (!this.dedos.size) this.nada = false; this.tira(); this.punto.hidden = true;
    if (pasa) this.va(dx < 0 ? 1 : -1, dx); else this.pon(0, true); // si el dedo ya iba a media pantalla, sí quería pasar
  }
  acerca(k, o, cx, cy) { k = Math.max(1, Math.min(5, k)); const l = this.lams.get(this.i); if (!l?.caja) return; const X = l.caja.offsetLeft + l.w / 2, Y = l.caja.offsetTop + l.h / 2, r = k / o.z.k; this.z = { k, x: cx - X - (o.cx - X - o.z.x) * r, y: cy - Y - (o.cy - Y - o.z.y) * r }; this.topes(); this.escala(); }
  topes() { const l = this.lams.get(this.i), z = this.z; if (!l?.caja) return; const mx = Math.max(0, (l.w * z.k - this.W) / 2), my = Math.max(0, (l.h * z.k - this.H) / 2); z.x = Math.max(-mx, Math.min(mx, z.x)); z.y = Math.max(-my, Math.min(my, z.y)); }
  tecla(e) {
    if (e.key === 'Escape') { e.preventDefault(); return this.salir(); } if (e.target.closest?.('button') && /^(Enter| )$/.test(e.key)) return; const k = e.key.toLowerCase(), H = { l: 'puntero', p: 'pluma', m: 'marcador', e: 'borrador', a: 'pasar' };
    if (/^(arrowright|arrowdown|pagedown| |enter|n|audiovolumedown)$/.test(k)) this.va(1); else if (/^(arrowleft|arrowup|pageup|backspace|audiovolumeup)$/.test(k)) this.va(-1); else if (k === 'home') this.ir(0); else if (k === 'end') this.ir(this.n - 1); else if (k === 'b' || k === '.') this.negro.hidden = !this.negro.hidden; else if (k === 'z' && e.ctrlKey) this.deshace(); else if (k === 'contextmenu') this.menu(this.W / 2, this.H / 2); else if (H[k]) this.elige(H[k]); else return; e.preventDefault();
  }
  /** La flecha del ratón se esconde sola. */
  asoma() { this.p.classList.add('raton'); clearTimeout(this.ta); this.ta = setTimeout(() => this.p.classList.remove('raton'), 2000); }
  laser(e) { const t = e.pointerType !== 'mouse', y = e.clientY - (t ? 46 : 0); this.punto.hidden = false; this.punto.style.transform = `translate(${e.clientX}px,${y}px)`; }
  // ------------------------------------------------------------ tinta
  /** De la pantalla a la hoja: 0 a 1 a lo ancho; lo alto va en la misma medida. */
  enHoja(e, l) { const r = l.caja.getBoundingClientRect(); return [(e.clientX - r.left) / r.width, (e.clientY - r.top) / r.width]; }
  empieza(e) { const l = this.lams.get(this.i); if (!l?.caja) return; const q = this.enHoja(e, l); if (this.herr === 'borrador') { this.va0 = true; this.borra(q, l); return; } this.tr0 = { m: this.herr === 'marcador', c: this.color[this.herr], g: GRUESOS[this.grueso][1] * (this.herr === 'marcador' ? 4.5 : 1), p: [q] }; this.pintaVivo(); }
  sigue(e) { const l = this.lams.get(this.i); if (!l?.caja) return; if (this.herr === 'borrador') { if (this.va0) this.borra(this.enHoja(e, l), l); return; } if (!this.tr0) return; for (const x of e.getCoalescedEvents?.() || [e]) { const q = this.enHoja(x.clientX != null ? x : e, l), u = this.tr0.p.at(-1); if (Math.hypot(q[0] - u[0], q[1] - u[1]) > .0012) this.tr0.p.push(q); } if (!this.raf) this.raf = requestAnimationFrame(() => { this.raf = 0; this.pintaVivo(); }); }
  acaba() { this.va0 = this.goma = false; const l = this.lams.get(this.i), t = this.tr0; this.tr0 = null; if (t && l?.caja) { this.guardaPaso(); this.de(this.i).push(t); this.pintaTinta(l); } this.limpiaVivo(); }
  /** Lo que iba a medias se tira: resultó ser otro gesto. */
  tira() { this.tr0 = null; this.va0 = false; if (this.goma) this.deshace(); this.goma = false; this.limpiaVivo(); }
  de(i) { if (!this.tinta.has(i)) this.tinta.set(i, []); return this.tinta.get(i); }
  guardaPaso() { (this.pasos ??= []).push([this.i, [...this.de(this.i)]]); if (this.pasos.length > 100) this.pasos.shift(); }
  deshace() { const p = this.pasos?.pop(); if (!p) return; this.tinta.set(p[0], p[1]); const l = this.lams.get(p[0]); if (l?.caja) this.pintaTinta(l); }
  borra(q, l) { const t = this.de(this.i), r = t.filter(x => !(x.p.length > 1 ? x.p.some((a, k) => k && lejos(q, x.p[k - 1], a) < .018 + x.g / 2) : Math.hypot(q[0] - x.p[0][0], q[1] - x.p[0][1]) < .022)); if (r.length === t.length) return; if (!this.goma) this.guardaPaso(); this.goma = true; /* una pasada del borrador es un solo paso */ this.tinta.set(this.i, r); this.pintaTinta(l); }
  borraTodo() { if (!this.de(this.i).length) return; this.guardaPaso(); this.tinta.set(this.i, []); const l = this.lams.get(this.i); if (l?.caja) this.pintaTinta(l); }
  trazo(g, t, k, x0 = 0, y0 = 0) { const P = t.p, X = a => x0 + a[0] * k, Y = a => y0 + a[1] * k; g.globalAlpha = t.m ? .42 : 1; g.strokeStyle = g.fillStyle = t.c; g.lineWidth = Math.max(1.5, t.g * k); g.lineCap = t.m ? 'butt' : 'round'; g.lineJoin = 'round'; if (P.length === 1) { g.beginPath(); g.arc(X(P[0]), Y(P[0]), g.lineWidth * .7, 0, 7); g.fill(); return; } g.beginPath(); g.moveTo(X(P[0]), Y(P[0])); for (let i = 1; i < P.length - 1; i++) g.quadraticCurveTo(X(P[i]), Y(P[i]), (X(P[i]) + X(P[i + 1])) / 2, (Y(P[i]) + Y(P[i + 1])) / 2); g.lineTo(X(P.at(-1)), Y(P.at(-1))); g.stroke(); }
  pintaTinta(l) { const c = l.tinta, t = this.tinta.get(l.i) || [], q = Math.min(2, devicePixelRatio) * 1.25; if (!t.length) { c.width = c.height = 0; return; } c.width = Math.round(l.w * q); c.height = Math.round(l.h * q); const g = c.getContext('2d'); for (const x of t) this.trazo(g, x, c.width); }
  pintaVivo() { const t = this.tr0, l = this.lams.get(this.i), c = this.vivo; if (!t || !l?.caja) return; const q = Math.min(2, devicePixelRatio), r = l.caja.getBoundingClientRect(), W = Math.round(this.W * q), H = Math.round(this.H * q); if (c.width !== W || c.height !== H) { c.width = W; c.height = H; } const g = c.getContext('2d'); g.clearRect(0, 0, W, H); this.trazo(g, t, r.width * q, r.left * q, r.top * q); }
  limpiaVivo() { if (this.vivo.width) this.vivo.width = this.vivo.height = 0; }
  // ------------------------------------------------------------ videos de la presentación
  videos(l) { for (const m of l.caja.querySelectorAll('.media[data-v]')) { const b = el('button', { type: 'button', clase: 'tocar-v', 'aria-label': 'Reproducir', on: { click: () => { const v = el('video', { src: m.dataset.v, controls: true, playsInline: true, on: { error: () => { v.replaceWith(el('div', { clase: 'fin-p' }, 'Este video usa un formato que el teléfono no reproduce')); } } }); m.replaceChildren(v); v.play().catch(() => {}); } } }, icono('tocar')); m.replaceChildren(b); } }
  paraVideos() { for (const v of this.esc.querySelectorAll('video')) v.pause(); }
  // ------------------------------------------------------------ menú
  elige(h) { this.herr = h; this.p.dataset.h = h; if (h !== 'puntero') this.punto.hidden = true; const w = this.W, a = this.H; decir('bordes', { l: this.escribiendo ? [[0, 0, ORILLA + 12, a], [w - ORILLA - 12, 0, w, a]] : [] }); }
  menu(x, y) {
    this.cierraMenu(); this.punto.hidden = true; const cierra = f => () => { f(); this.cierraMenu(); }, H = this.herr, tin = H === 'marcador' ? 'marcador' : 'pluma', b = (i, t, f, act) => el('button', { type: 'button', clase: act ? 'act' : '', on: { click: f } }, icono(i), el('span', {}, t));
    const m = this.men = el('div', { clase: 'menu-p', role: 'menu' }, el('div', { clase: 'herr' }, HERR.map(([k, i, t]) => b(i, t, cierra(() => this.elige(k)), k === H))),
      el('div', { clase: 'tintas' }, COLORES.map(([c, t]) => el('button', { type: 'button', 'aria-label': t, clase: this.escribiendo && H !== 'borrador' && this.color[tin] === c ? 'act' : '', estilo: `--c:${c}`, on: { click: cierra(() => { this.color[tin] = c; this.elige(tin); }) } })), el('i', {}), GRUESOS.map(([t], k) => el('button', { type: 'button', 'aria-label': t, clase: 'g' + (k === this.grueso ? ' act' : ''), estilo: `--g:${4 + k * 4}px`, on: { click: cierra(() => { this.grueso = k; if (!/pluma|marcador/.test(this.herr)) this.elige('pluma'); }) } }))),
      el('div', { clase: 'otros' }, b('des', 'Deshacer', cierra(() => this.deshace())), b('borrar', 'Borrar lo escrito', cierra(() => this.borraTodo())), b('apaga', 'Pantalla negra', cierra(() => { this.negro.hidden = !this.negro.hidden; })), this.notas && b('notas', 'Notas', cierra(() => this.enseñaNotas())), b('no', 'Salir', () => this.sale())),
      el('div', { clase: 'donde-p' }, el('button', { type: 'button', 'aria-label': 'Anterior', on: { click: () => { this.va(-1); this.numero(); } } }, icono('izqf')), this.num = el('input', { type: 'range', min: 1, max: this.n, value: Math.min(this.i + 1, this.n), 'aria-label': 'Ir a', on: { input: () => { this.txt.textContent = `${this.num.value} de ${this.n}`; }, change: () => this.ir(+this.num.value - 1) } }), el('button', { type: 'button', 'aria-label': 'Siguiente', on: { click: () => { if (this.i < this.n - 1) this.va(1); this.numero(); } } }, icono('derf')), this.txt = el('span', {}))); this.numero();
    this.p.append(m); const w = m.offsetWidth, h = m.offsetHeight; m.style.left = Math.max(10, Math.min(this.W - w - 10, x - w / 2)) + 'px'; m.style.top = Math.max(10, Math.min(this.H - h - 10, y - h - 24 > 10 ? y - h - 24 : y + 24)) + 'px';
  }
  numero() { if (!this.men) return; this.num.value = Math.min(this.i + 1, this.n); llena(this.num); this.txt.textContent = `${Math.min(this.i + 1, this.n)} de ${this.n}`; }
  cierraMenu() { this.men?.remove(); this.men = null; }
  enseñaNotas() { this.quitaNotas(); this.not = el('div', { clase: 'notas-p' }, this.notas(Math.min(this.i, this.n - 1)) || 'Esta diapositiva no tiene notas.'); this.p.append(this.not); }
  quitaNotas() { this.not?.remove(); this.not = null; }
  // ------------------------------------------------------------ salir
  /** El gesto de atrás: primero suelta lo que esté abierto o la pluma, y luego termina. */
  salir() { if (this.men) return this.cierraMenu(); if (this.not) return this.quitaNotas(); if (this.herr !== 'pasar') return this.elige('pasar'); this.sale(); }
  sale() { if (this.fin) return; this.fin = true; for (const [q, n, f] of this.oye) q.removeEventListener(n, f); for (const t of ['tl', 'tr', 'tv', 'ta']) clearTimeout(this[t]); this.p.hidden = true; this.p.replaceChildren(); this.p.className = ''; delete this.p.dataset.h; document.body.classList.remove('presentando'); decir('bordes', { l: [] }); decir('pantalla', { completa: false }); this.alSalir(Math.min(this.i, this.n - 1)); }
}

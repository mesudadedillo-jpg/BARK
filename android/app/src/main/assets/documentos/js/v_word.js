/* Pantalla de Word: escribir con vista cómoda de celular y ver las hojas como salen impresas. */
import { el, barra, panel, cajon, lista, pedir, tostada, esperar, aviso } from './ui.js';
import { Docx } from './docx.js';
import { Rico } from './editor.js';
import { Formato, panelBuscar } from './formato.js';
import { paginarDocx } from './paginar.js';
import { imagenLista } from './imagenes.js';
import { Marcas, panelPalabra } from './revisor.js';
import { menuWord, traerImagen, fechaHoy } from './agregar.js';
import { recortar, girar } from './foto.js';
const lum = c => { const m = /rgba?\(([\d.]+), ?([\d.]+), ?([\d.]+)(?:, ?([\d.]+))?/.exec(c); return m && m[4] !== '0' ? (m[1] * .299 + m[2] * .587 + m[3] * .114) : null; };
export class VWord {
  modos = [['editar', 'Escribir'], ['hojas', 'Hoja']]; tipo = 'docx';
  constructor(bytes, app) { this.app = app; this.d = new Docx(bytes); this.avisos = this.d.avisos; }
  montar(v) {
    this.v0 = v; v.className = 'v-word'; this.cont = el('div', { clase: 'escrito' }); v.replaceChildren(this.cont); const zs = this.d.render(this.cont); this.r = new Rico(this.d, () => this.app.toco()); for (const z of zs) this.r.agregar(z); this.f = new Formato(this.r, this.d, { estilos: () => this.d.listaEstilos() }); this.comodo(); this.sel = () => { if (document.activeElement?.isContentEditable) this.f.pintar(); }; document.addEventListener('selectionchange', this.sel); this.cont.addEventListener('click', e => this.toque(e)); this.barra(); this.m = new Marcas(this.r, this.app);
  }
  desmontar() { const V = this.v0?.getBoundingClientRect(); this.voy = null; if (V) { const l = [...this.cont.querySelectorAll('.cuerpo .p')], s = this.r.parrafos()[0], y = V.top + V.height * .3; const i = s && s.getBoundingClientRect().bottom > V.top && s.getBoundingClientRect().top < V.bottom ? l.indexOf(s) : l.findIndex(p => p.getBoundingClientRect().bottom > y); if (i > 0) this.voy = i; } this.sueltaImagen(true); this.m?.fuera(); document.removeEventListener('selectionchange', this.sel); }
  /** Ajustes solo para verse bien en el celular; no cambian el documento. */
  comodo() {
    for (const t of this.cont.querySelectorAll('table')) { const n = t.querySelectorAll(':scope>colgroup>col').length || t.rows[0]?.cells.length || 1; t.style.setProperty('--mt-min', Math.min(n * 84, 1400) + 'px'); } for (const x of this.cont.querySelectorAll('.objeto')) if (+x.dataset.w0) { x.style.aspectRatio = `${x.dataset.w0}/${x.dataset.h0}`; this.alAncho(x); }
    for (const s of this.cont.querySelectorAll('[data-r]')) { const l = s.style.color && lum(getComputedStyle(s).color); if (l == null || l === '' || l < 200) continue; let f = null; for (let p = s; p && p !== this.cont; p = p.parentElement) { f = lum(getComputedStyle(p).backgroundColor); if (f != null) break; if (p.classList.contains('objeto')) { f = 0; break; } } if (f == null || f > 170) s.dataset.claro = 1; }
  }
  /** Las fotos ocupan aquí la misma parte del renglón que en la hoja: al achicarlas se nota de inmediato. */
  alAncho(x, w = +x.dataset.w0) { if (x.dataset.ancla || !x.querySelector('img') || x.closest('td,.caja-texto') || x.parentElement?.closest('.objeto')) return; const s = this.d.secciones[0]; x.style.setProperty('--pw', Math.min(100, w / (s.w - s.ml - s.mr) * 100).toFixed(2) + '%'); }
  barra() { if (this.img?.isConnected) return this.barraImagen(); barra([{ i: 'agregar', t: 'Agregar', clase: 'mas-b', f: () => { this.guarda = this.guardaSel(); document.activeElement?.blur(); menuWord(this); } }, ...this.f.botones(), '|', { i: 'ortografia', t: 'Ortografía', f: () => this.app.ortografia() }, { i: 'buscar', t: 'Buscar', foco: true, f: () => this.buscar() }]); }
  /** Regresa el cursor a donde estaba antes de abrir el menú. */
  vuelve() { this.guarda?.(); this.guarda = null; }
  async agregarCosa(q, o = {}) { if (/imagen|foto/.test(q)) { const i = await traerImagen(this.app, { 'pegar-imagen': 'pegar', foto: 'foto' }[q] || 'galeria'); if (i) this.ponImagen(i); return; } if (!this.cursor()) return; if (q === 'pegar-texto') { const { pedirA } = await import('./puente.js'), p = await pedirA('pegar'); if (p.texto) { this.r.escribir(p.texto); this.r.anotar(); } else tostada('No hay texto copiado.'); } if (q === 'fecha') document.execCommand('insertText', false, fechaHoy()); if (q === 'hoja') this.d.saltoNuevo(this.r); if (q === 'tabla') { if (!o.f) return this.tabla(); this.d.tablaNueva(this.r, Math.min(50, o.f), Math.min(10, o.c || 3)); this.comodo(); } this.app.toco(); }
  cursor() { if (this.r.parrafos().length) return true; const p = this.cont.querySelector('.cuerpo')?.lastElementChild; if (p) { const q = p.classList.contains('p') ? p : p.querySelector('.p'); if (q) { q.closest('[contenteditable]').focus(); this.r.cursor(q, true); return this.r.parrafos().length > 0; } } tostada('Toca primero el lugar del texto.'); return false; }
  ponImagen(i) { this.vuelve(); if (!this.cursor()) return; const n = this.d.imagenNueva(this.r, i.bytes, i.ext, i.w, i.h); this.comodo(); this.app.toco(); document.activeElement?.blur(); const x = n?.querySelector('.objeto'); if (x) { x.scrollIntoView({ block: 'center' }); this.elegirImagen(x); } }
  // ------------------------------------------------------------ imágenes con el dedo
  elegirImagen(x) { this.sueltaImagen(true); this.img = x; x.classList.add('elegido'); document.activeElement?.blur(); const a = el('i', { clase: 'asa img-asa', data: { extra: 1 } }); x.append(a); const falta = 30 - ((window.innerWidth || 400) - x.getBoundingClientRect().right); if (falta > 0) a.style.setProperty('margin-right', falta - 16 + 'px', 'important'); a.addEventListener('pointerdown', e => { e.preventDefault(); e.stopPropagation(); const r = x.getBoundingClientRect(), w = parseFloat(x.style.width), k = w / r.width; let n = w; a.setPointerCapture(e.pointerId); const X = e.clientX, m = e => { n = Math.max(18, w + (e.clientX - X) * k * (x.closest('.p')?.style.textAlign === 'center' ? 2 : 1)); x.style.width = n + 'pt'; this.alAncho(x, n); }, u = () => { a.removeEventListener('pointermove', m); this.finAsa = performance.now(); this.cambiaImagen({ w: n, h: n * x.dataset.h0 / x.dataset.w0 }); }; a.addEventListener('pointermove', m); a.addEventListener('pointerup', u, { once: true }); }); this.barraImagen(); }
  sueltaImagen(callado) { const x = this.img; if (!x) return false; this.img = null; x.classList.remove('elegido'); x.querySelector('[data-extra]')?.remove(); if (!callado) this.barra(); return true; }
  cambiaImagen(c) { const x = this.img; x.querySelector('[data-extra]')?.remove(); this.d.cambiarObjeto(x, c); this.comodo(); this.tocar(x); this.r.anotar(); this.elegirImagen(x); }
  barraImagen() {
    const x = this.img, f = this.d.fotoDe(x), W = +x.dataset.w0, H = +x.dataset.h0, p = x.closest('.p'), al = v => () => { this.r.ponerP(p, { jc: v }); this.tocar(x); this.r.anotar(); };
    barra([{ i: 'ok', t: 'Listo', act: true, f: () => this.sueltaImagen() }, { i: 'mover', t: 'Mover libre', f: () => this.moverLibre() }, f && { i: 'recortar', t: 'Recortar', f: () => this.recorta() }, f && { i: 'girar', t: 'Girar', f: () => this.gira() }, { i: 'zoom', t: 'Más grande', f: () => this.cambiaImagen({ w: W * 1.15, h: H * 1.15 }) }, { i: 'zoom', t: 'Más chica', f: () => this.cambiaImagen({ w: W * .87, h: H * .87 }) }, p && !f?.pos && { i: 'izq', t: 'Izquierda', f: al('left') }, p && !f?.pos && { i: 'cen', t: 'Centro', f: al('center') }, p && !f?.pos && { i: 'der', t: 'Derecha', f: al('right') }, f?.pos && { i: 'jus', t: 'En el texto', f: () => this.cambiaImagen({ pos: null }) }, f && { i: 'cambiar', t: 'Cambiar', f: async () => { const i = await traerImagen(this.app, 'galeria'); if (i) this.otra(i); } }, { i: 'borrar', t: 'Quitar', f: () => { const z = this.r.zonaDe(x.parentElement); this.sueltaImagen(); x.remove(); if (z) { this.r.tocar(z); this.r.anotar(); } } }]);
  }
  otra(i) { const w = +this.img.dataset.w0; this.cambiaImagen({ img: this.d.imagenDistinta(this.img, i.bytes, i.ext), rec: [0, 0, 0, 0], w, h: w * i.h / i.w }); }
  async recorta(x = this.img) { const f = this.d.fotoDe(x), W = +x.dataset.w0, H = +x.dataset.h0, a = f.rec, r = await recortar(f.url, a); if (!r) return null; const kx = (100 - r[0] - r[2]) / (100 - a[0] - a[2]), ky = (100 - r[1] - r[3]) / (100 - a[1] - a[3]); let w = W * kx, h = H * ky; const k = Math.min(1, 468 / w); w *= k; h *= k; const c = { rec: r, w, h }; if (x === this.img) this.cambiaImagen(c); return c; }
  async gira() { const f = this.d.fotoDe(this.img), g = await girar(f.bytes(), 90), [l, t, r, b] = f.rec, W = +this.img.dataset.w0, H = +this.img.dataset.h0, k = Math.min(1, 468 / H); this.cambiaImagen({ img: this.d.imagenDistinta(this.img, g.bytes, g.ext), rec: [b, l, t, r], w: H * k, h: W * k }); }
  /** En las hojas de verdad: ahí se arrastra y queda justo donde se suelta. */
  async moverLibre() { const id = this.img.dataset.x; this.sueltaImagen(true); await this.app.modo('hojas'); this.app.hojasV?.elige?.(id); }
  guardaSel() { const r = this.r.rango()?.cloneRange(); return () => { if (!r) return; const z = this.r.zonaDe(r.commonAncestorContainer); z?.focus({ preventScroll: true }); const s = getSelection(); s.removeAllRanges(); s.addRange(r); }; }
  async tabla() {
    const dentro = this.r.parrafos()[0]?.closest('[data-tc]'), s = this.guardaSel(); const nueva = async () => { const o = await pedir('Tabla nueva', [{ k: 'f', t: 'Filas', v: 3, tipo: 'numero' }, { k: 'c', t: 'Columnas', v: 3, tipo: 'numero' }], 'Insertar'); if (!o) return; s(); if (this.cursor()) { this.d.tablaNueva(this.r, Math.min(50, Math.max(1, +o.f || 3)), Math.min(10, Math.max(1, +o.c || 3))); this.comodo(); this.app.toco(); } }; if (!dentro) return nueva();
    const h = q => () => { s(); const m = this.d.editarTabla(this.r, q); if (m) tostada(m); else { this.comodo(); this.app.toco(); } }; cajon('Tabla', lista([{ t: 'Fila arriba', i: 'fila', f: h('fila-arriba') }, { t: 'Fila abajo', i: 'fila', f: h('fila-abajo') }, { t: 'Columna a la izquierda', i: 'col', f: h('col-izq') }, { t: 'Columna a la derecha', i: 'col', f: h('col-der') }, { t: 'Borrar esta fila', i: 'borrar', f: h('fila-borrar') }, { t: 'Borrar esta columna', i: 'borrar', f: h('col-borrar') }, { t: 'Borrar la tabla', i: 'borrar', peligro: true, f: h('tabla') }, { t: 'Poner otra tabla aquí', i: 'tabla', f: nueva }]));
  }
  fuente(id) { return this.cont.querySelector(`.cuerpo [data-x="${CSS.escape(id)}"]`); }
  margenes() { const s = this.d.secciones[0]; return { ml: s.ml, mr: s.mr, mt: s.mt, mb: s.mb }; }
  /** Desde la vista impresa: cambia la imagen y, si hace falta, la cuelga del párrafo de la hoja donde quedó. */
  libre(id, k, c) { const x = this.fuente(id); if (!x) return; const z = this.cont.querySelector('.cuerpo'), p = x.closest('.p'), q = k == null ? null : z.querySelectorAll('.p')[k]; if (c.pos && !this.d.fotoDe(x)?.env && !c.env) c = { ...c, env: 'cuadro' }; else if (c.pos && !c.env) c = { ...c, env: this.d.fotoDe(x)?.env || 'delante' }; if (q && q !== p && !q.contains(x)) { q.prepend(x); if (p && !p.textContent.replace(/\u200b/g, '').trim() && !p.querySelector('[data-x]') && !p.dataset.sect && p.parentElement.children.length > 1) p.remove(); } this.d.cambiarObjeto(x, c); this.r.tocar(z); this.r.anotar(); this.app.toco(); }
  quitaImagen(id) { const x = this.fuente(id), z = this.cont.querySelector('.cuerpo'); if (!x) return; x.remove(); this.r.tocar(z); this.r.anotar(); this.app.toco(); }
  toque(e) {
    if (e.target.closest?.('[data-extra]') || performance.now() - (this.finAsa || -999) < 400) return; const o = e.target.closest?.('.objeto'); if (o && !e.target.closest('.caja-texto')) { if (o !== this.img) this.elegirImagen(o); return; } if (this.img) this.sueltaImagen();
    const a = e.target.closest?.('[data-url]'); if (a && this.r.rango()?.collapsed) tostada(a.dataset.url.slice(0, 90), 3500); const f = !this.app.revisor && this.m?.en(e.clientX, e.clientY); if (f) panelPalabra(this.app, this.m, f); else if (document.querySelector('#panel .revisor') && !this.app.revisor) panel(null);
  }
  tocar(o) { const z = this.r.zonaDe(o.parentElement) || this.r.zonas.find(q => q.contains(o)); if (z) this.r.tocar(z); }
  buscar() { this.f.abierto = null; panel(panelBuscar({ buscar: q => this.r.buscar(q).map(r => ({ ir: () => { const s = getSelection(), f = document.activeElement; s.removeAllRanges(); s.addRange(r); (r.startContainer.parentElement || this.cont).scrollIntoView({ block: 'center' }); f?.focus({ preventScroll: true }); CSS.highlights?.set('hallado', new Highlight(r)); } })), reemplazar: (q, t) => this.r.reemplazarTodo(q, t), cerrar: () => CSS.highlights?.clear() })); }
  trozos() { return this.r.trozos(); } marcas() { this.m?.pinta(); } finRevision() { CSS.highlights?.delete('hallado'); this.m?.pinta(); }
  reemplazar(q, t) { return this.r.reemplazarTodo(q, t); }
  deshacer() { this.sueltaImagen(true); const r = this.r.deshacer(); this.comodo(); this.barra(); return r; } rehacer() { this.sueltaImagen(true); const r = this.r.rehacer(); this.comodo(); this.barra(); return r; }
  cambiado() { return this.d.cambiado(); }
  bytes() { this.sueltaImagen(true); this.r.anotar(); return this.d.guardar(); }
  texto() { return this.r.texto(); }
  /** Cambia el tamaño o la letra de todo el documento. */
  todo(f) { const s = getSelection(); for (const z of this.r.zonas) { if (!z.classList.contains('cuerpo')) continue; const r = document.createRange(); r.selectNodeContents(z); z.focus({ preventScroll: true }); s.removeAllRanges(); s.addRange(r); if (f.jc || f.interl) this.r.parrafo(f); else this.r.formato(f); } s.removeAllRanges(); document.activeElement?.blur(); this.r.anotar(); this.app.toco(); }
  /** En qué párrafo voy, para abrir las hojas ahí mismo; y de regreso, para escribir donde se tocó la hoja. */
  dondeVoy() { return this.voy ?? null; }
  escribeEn(o) { const p = this.cont.querySelectorAll('.cuerpo .p')[o.k]; if (!p) return; const L = [], w = document.createTreeWalker(p, NodeFilter.SHOW_TEXT); let t = ''; while (w.nextNode()) { L.push([w.currentNode, t.length]); t += w.currentNode.data; } let i = t.indexOf(o.antes + o.despues); i = i < 0 ? 0 : i + o.antes.length; p.closest('[contenteditable]')?.focus({ preventScroll: true }); const [n, a] = L.filter(([, a]) => a <= i).at(-1) || []; if (n) { const s = getSelection(), r = document.createRange(); r.setStart(n, Math.min(n.length, i - a)); r.collapse(true); s.removeAllRanges(); s.addRange(r); } else this.r.cursor(p, true); p.scrollIntoView({ block: 'center' }); this.f.pintar(); }
  async hojas(dest, avance) { this.r.anotar(); return paginarDocx(this.d, dest, avance); }
}
export { esperar, aviso };

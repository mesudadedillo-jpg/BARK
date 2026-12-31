/* PDF como en un editor de texto: un clic y se escribe donde se tocó, con toda la barra de formato. Las hojas que son foto se reconocen solas. */
import { $, el, icono, barra, bot, panel, colores, tostada, mensaje } from './ui.js';
import { Pdf } from './pdf.js';
import { VPdf } from './v_pdf.js';
import { lienzo, aBlob } from './imagenes.js';
import { traer } from './puente.js';
import { TAMANOS } from './formato.js';
import { leerFoto, limpiar, formado, avisaListo, mirando } from './reconocer.js';
import { tintas } from './leido.js';
const PX = 96 / 72, V = VPdf.prototype, D = Pdf.prototype, area = c => (c[2] - c[0]) * (c[3] - c[1]), quieto = { pointerdown: e => e.preventDefault(), mousedown: e => e.preventDefault() };
const chip = (t, f, act, est) => el('button', { type: 'button', clase: 'chip' + (act ? ' act' : ''), estilo: est, on: { ...quieto, click: f } }, t);
// ------------------------------------------------------------ letras de Windows dentro del PDF
const DE_PC = ['Verdana', 'Tahoma', 'Georgia', 'Segoe UI', 'Trebuchet MS', 'Comic Sans MS', 'Century Gothic', 'Garamond', 'Impact', 'Consolas'], junta = s => String(s || '').replace(/^[A-Z]{6}\+/, '').replace(/[^a-z]/gi, '').toLowerCase(), dePc = n => { const j = junta(n); return j && DE_PC.find(x => j.startsWith(junta(x).replace(/ms$/, ''))); };
export const LETRAS_PDF = ['Arial', 'Calibri', 'Times New Roman', 'Cambria', 'Courier New', ...DE_PC], como = f => ({ nombre: f, serif: /Times|Cambria|Georgia|Garamond/.test(f), mono: /Courier|Consolas/.test(f) });
const fuente = D.fuente; D.fuente = async function (d, x) { const n = dePc(x.nombre); if (n) { const k = `${n}-${x.b ? 'b' : ''}${x.i ? 'i' : ''}`; d._f ??= new Map(); if (d._f.has(k)) return d._f.get(k); try { d.registerFontkit(globalThis.fontkit); const f = await d.embedFont(await traer('fuentes-pc/' + encodeURIComponent(k) + '.ttf'), { subset: true }); d._f.set(k, f); return f; } catch { /* esa letra no está en esta PC: sigue la parecida */ } } return fuente.call(this, d, x); };
const cssDe = V.cssDe; V.cssDe = function (s) { const n = dePc(s.nombre), c = cssDe.call(this, s) + (s.u ? ';text-decoration:underline' : ''); return n ? c.replace(/font-family:[^;]*/, `font-family:"${n}",sans-serif`) : c; };
// ------------------------------------------------------------ qué es texto de verdad y qué no
/** Lo llama pdf.js por cada imagen de la hoja: si es un parche nuestro y si tapa lo de abajo. */
window.barkFoto4 = (xo, q, F) => { try { const d = xo?.lookup?.(F.PDFName.of(q.n || ''))?.dict, t = k => d?.has(F.PDFName.of(k)); return { tapa: !!t('BkTapa'), opaca: !!d && !t('SMask') && !t('Mask') && !t('ImageMask') && !q.gs?.length }; } catch { return {}; } };
const objetos = D.objetos; D.objetos = async function (i) {
  const o = await objetos.call(this, i); if (o._pc) return o; o._pc = true; const F = o.imagenes.filter(q => q.fondo && q.opaca); o.imagenes = o.imagenes.filter(q => !q.tapa);
  // Los escáneres dejan el texto invisible encima o debajo de la foto: sirve para buscar, pero cambiarlo no cambia lo que se ve.
  o.ocultas = o.textos.filter(t => t.oculta || F.some(f => f.z > t.z)); if (o.ocultas.length) o.textos = o.textos.filter(t => !o.ocultas.includes(t)); o.foto = !!F.length && !o.textos.length; return o;
};
// ------------------------------------------------------------ reconocer las hojas que se ven
const clave = async (p, i) => { const g = await p.pagina(i); return `${g.ref?.num ?? 'h' + i}:${g.rotate}`; };
V.leeSolo = async function (i) {
  if (mirando() || this.modo !== 'editar' || this.p.soloVer || !this.vps?.[i] || this.ed) return; const o = await this.p.objetos(i).catch(() => null), m = this.vers; if (!o || m !== this.vers) return; this.ocr ??= new Map(); const k = await clave(this.p, i), r = this.ocr.get(k); if (r === 'va') return; if (r) return this.muestraLeido(i, r);
  const A = area(o.pag); if (!o.imagenes.some(q => area(q.caja) > A * .015) && (o.textos.length || o.figuras.length < 4)) { this.ocr.set(k, []); return; }
  this.ocr.set(k, 'va'); formado(this.p.n > 1 ? `Reconociendo el texto de la hoja ${i + 1}…` : 'Reconociendo el texto…', async () => { let P = null; try { if (this.caja.children[i]?._ve && !mirando() && await clave(this.p, i) === k) P = await this.leeHojaPc(i); } finally { if (P) this.ocr.set(k, P); else this.ocr.delete(k); } if (P?.length && this.vps?.[i] && await clave(this.p, i) === k) { await this.muestraLeido(i, P, true); avisaListo('Reconocí el texto de la imagen. Haz clic en él para editarlo.'); } });
};
V.leeHojaPc = async function (i) {
  const p = await this.p.pagina(i), o = await this.p.objetos(i), v0 = p.getViewport({ scale: 1 }), k = Math.min(3.4, 2800 / Math.max(v0.width, v0.height)), v = p.getViewport({ scale: k }), z = await this.p.dibujar(i, v), caja = c => { const a = v.convertToViewportPoint(c[0], c[1]), b = v.convertToViewportPoint(c[2], c[3]); return [Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[0], b[0]), Math.max(a[1], b[1])]; }, ya = o.textos.map(t => caja(t.caja));
  const P = await leerFoto(z, l => { const x = l.x + l.w / 2, y = l.y + l.h / 2; return ya.some(c => x > c[0] && x < c[2] && y > c[1] && y < c[3]); }), pdf = (x, y, w, h) => { const a = v.convertToPdfPoint(x, y), b = v.convertToPdfPoint(x + w, y + h); return [Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[0], b[0]), Math.max(a[1], b[1])]; }; z.width = 0;
  return P.map(q => ({ tipo: 'leido', t: q.t, caja: pdf(q.x, q.y, q.w, q.h), sz: Math.max(3, Math.round(q.sz / k * 10) / 10), salto: q.salto / k, alinea: q.alinea, sangria: q.sangria / k, ancho: q.w / k, b: q.b, i: q.i, color: q.color, ...como(q.fuente), y: 0, l: q.l.map(l => ({ t: l.t.trim(), caja: pdf(l.x, l.y, l.w, l.h), o: v.convertToPdfPoint(l.x, l.base) })) }));
};
/** Se enseña solo lo que sigue siendo imagen: lo ya convertido o borrado no vuelve a salir. */
V.muestraLeido = async function (i, P, brilla) {
  const d = this.hoja(i); if (!P.length || !d?._k) return; const o = await this.p.objetos(i), c = d.firstChild, k = c.width / this.vps[i].width; let D2 = null; try { D2 = c.getContext('2d', { willReadFrequently: true }).getImageData(0, 0, c.width, c.height).data; } catch { return; }
  const vivos = P.filter(x => { const g = x.caja; if (o.textos.some(t => { const w = Math.min(t.caja[2], g[2]) - Math.max(t.caja[0], g[0]), h = Math.min(t.caja[3], g[3]) - Math.max(t.caja[1], g[1]); return w > 0 && h > 0 && w * h > .4 * Math.min(area(g), area(t.caja)); })) return false; const r = this.vista4(i, x.l[0].caja), t = tintas(D2, c.width, c.height, r[0] * k, r[1] * k, r[2] * k, r[3] * k); return Math.hypot(...t.tinta.map((v, n) => v - t.papel[n])) > 34; });
  (this.leidas ??= new Map()).set(i, vivos); if (!brilla) return; for (const x of vivos) { const r = this.vista4(i, x.caja); d.lastChild.append(el('i', { clase: 'destello', estilo: `left:${r[0] - 2}px;top:${r[1] - 2}px;width:${r[2] + 4}px;height:${r[3] + 4}px` })); } setTimeout(() => d.querySelectorAll('.destello').forEach(x => x.remove()), 1800);
};
const dibuja = V.dibuja; V.dibuja = async function (d) { await dibuja.call(this, d); if (d._k && d._ve) { clearTimeout(d._lee); d._lee = setTimeout(() => { if (d.isConnected && d._ve) this.leeSolo(+d.dataset.i); }, 450); } };
V.ajusta = function () { if (!this.caja || mirando()) return; for (const d of this.caja.children) if (d._ve && d._k) this.leeSolo(+d.dataset.i); };
// ------------------------------------------------------------ de imagen a texto, en su lugar
/** Tapa las letras de la foto con el color que tenían alrededor y escribe encima las mismas palabras como texto. */
V.vuelveTexto = async function (i, x, borra) {
  const c = x.caja, m = Math.max(2, x.sz * .35), G = [c[0] - m, c[1] - m, c[2] + m, c[3] + m], r = this.vista4(i, G), o = await this.p.objetos(i), l = [], ks = (o.ocultas || []).filter(t => t.r.some(q => { const X = q.x + q.w / 2, Y = q.y + q.sz * .3; return X > G[0] && X < G[2] && Y > G[1] && Y < G[3]; })).flatMap(t => t.r.filter(q => { const X = q.x + q.w / 2, Y = q.y + q.sz * .3; return X > G[0] && X < G[2] && Y > G[1] && Y < G[3]; }).flatMap(q => q.ks)); if (ks.length && o.cuadra) l.push({ tipo: 'pieza', que: 'borra', ks });
  const z = await this.pedazo(i, G, 2400), k = z.width / r[2]; limpiar(z, x.l.map(q => { const a = this.vista4(i, q.caja); return { x: (a[0] - r[0]) * k, y: (a[1] - r[1]) * k, w: a[2] * k, h: a[3] * k }; })); const giro = this.vps[i].rotation || 0; let t = z; if (giro) { t = giro % 180 ? lienzo(z.height, z.width) : lienzo(z.width, z.height); const g = t.getContext('2d'); g.translate(t.width / 2, t.height / 2); g.rotate(-giro * Math.PI / 180); g.drawImage(z, -z.width / 2, -z.height / 2); }
  l.push({ tipo: 'imagen', tapa: true, bytes: await aBlob(t, 'image/png'), ext: 'png', x: G[0], y: G[1], w: G[2] - G[0], h: G[3] - G[1] }); z.width = t.width = 0; if (!borra) for (const q of x.l) l.push({ tipo: 'texto', t: q.t, sz: x.sz, color: x.color, b: x.b, i: x.i, serif: x.serif, mono: x.mono, nombre: x.nombre, x: q.o[0], y: q.o[1], ang: giro * Math.PI / 180 });
  if (!await this.varias(i, l, borra ? 'Borrando…' : 'Cambiando…')) return false; const L = this.leidas?.get(i), n = L?.indexOf(x) ?? -1; if (n >= 0) L.splice(n, 1); this.suelta(true); if (!borra) await this.reelige(i, 'texto', c); return borra || this.sel?.x.tipo === 'texto';
};
V.borraLeido = async function () { const { i, x } = this.sel; if (await this.vuelveTexto(i, x, true)) { this.suelta(); tostada('Borré ese texto.', 4000, { t: 'Deshacer', f: () => this.deshacer() }); } };
V.mueveLeido = async function (n) { const { i, x } = this.sel, r = this.sel.r, g = this.vista4(i, x.caja), dx = r[0] - g[0], dy = r[1] - g[1]; void n; if (await this.vuelveTexto(i, x)) await this.cambiaPieza({ que: 'mueve', M: this.corre(i, dx, dy) }, 'Moviendo…'); };
V.escribeLeido = function () {
  const { i, x } = this.sel, s = { nuevo: true, sz: x.sz, css: x.color, color: x.color, b: x.b, i: x.i, nombre: x.nombre, serif: x.serif, mono: x.mono }; this.abreEditor(i, { E: [s], T: [{ s: 0, t: x.t }], r: this.sel.r, sz: x.sz, salto: x.salto, alinea: x.alinea, ancho: x.l.length > 1 ? x.ancho * 1.012 : Math.max(x.ancho * 1.02, this.libreDe(i, x)), uno: x.l.length === 1, listo: async (E, T, op) => { if (!T.map(q => q.t).join('').trim()) return this.borraLeido(); if (!await this.vuelveTexto(i, x)) return; await this.reescribe(i, this.sel.x, E.map(e => ({ ...e, otra: true })), T, { ...x.l.length > 1 && { ancho: x.ancho * 1.012 }, alinea: x.alinea, ...Object.fromEntries(Object.entries(op || {}).filter(([, v]) => v != null)) }); } });
};
V.libreDe = function (i, x) { const v = this.p.cacheO.get(i)?.pag, c = x.caja; let d = (v ? v[2] : c[2]) - 30; for (const q of this.leidas?.get(i) || []) if (q !== x && q.caja[0] >= c[2] - 1 && q.caja[1] < c[3] && q.caja[3] > c[1]) d = Math.min(d, q.caja[0] - 5); return Math.max(c[2] - c[0], d - c[0]); };
// ------------------------------------------------------------ un clic y se escribe
const tocaPieza = V.tocaPieza; V.tocaPieza = async function (q) {
  if (this.ed) { if (this.ed.e.contains(q.e?.target)) return; await this.terminaEditar(); if (this.ocupado || this.ed) return; } if (this.ocupado) return; let x = null; try { x = (await this.pieza_en(q.i, q.p[0], q.p[1])).x; } catch { return; }
  if (!/^(texto|leido)$/.test(x?.tipo) || !this.puede()) return tocaPieza.call(this, q); this.quitaBurbuja(); if (this.sel?.x !== x) this.elige(q.i, x); await this.escribePieza(); const e = this.ed?.e; if (!e || !q.e) return; const r = document.caretRangeFromPoint?.(q.e.clientX, q.e.clientY); if (r && e.contains(r.startContainer)) { const s = getSelection(); s.removeAllRanges(); s.addRange(r); }
};
V.pista = () => {}; // aquí se escribe desde el primer clic: la explicación del teléfono no aplica
const abreEditor = V.abreEditor; V.abreEditor = function (i, o) {
  const pon = this.lupa.poner, ve = Element.prototype.scrollIntoView, k = this.lupa.k; if (o.sz * PX * k > 7) this.lupa.poner = () => {}; try { abreEditor.call(this, i, o); } finally { delete this.lupa.poner; if (this.lupa.poner !== pon) this.lupa.poner = pon; } const e = this.ed.e; e.scrollIntoView = a => { const r = e.getBoundingClientRect(), v = this.v.getBoundingClientRect(); if (r.top < v.top || r.bottom > v.bottom && r.height < v.height || r.left < v.left) ve.call(e, { ...a, block: 'nearest' }); };
  e.addEventListener('keydown', v => { if (v.key === 'Escape') { v.preventDefault(); v.stopPropagation(); this.terminaEditar(); } else if ((v.ctrlKey || v.metaKey) && /^[biu]$/i.test(v.key)) { v.preventDefault(); v.stopPropagation(); this.alterna(v.key.toLowerCase()); } }); if (!o.nuevo) this.agarre(i, e);
};
/** El asa de la orilla: se arrastra para mover el párrafo sin salir de escribir. */
V.agarre = function (i, e) { const a = el('button', { type: 'button', clase: 'agarre', title: 'Arrastra para mover', 'aria-label': 'Mover', estilo: `left:${e.offsetLeft - 5}px;top:${e.offsetTop - 2}px;transform:translateX(-100%) scale(${1 / this.lupa.k})` }, icono('mover')); e.parentElement.append(a); this.asa = a; a.addEventListener('pointerdown', async v => { v.preventDefault(); v.stopPropagation(); const [x, y, id] = [v.clientX, v.clientY, v.pointerId]; await this.terminaEditar(); if (!this.sel) return; const r = this.hoja(i).getBoundingClientRect(); this.gs = { x, y, k: r.width / this.vps[i].width, r: this.sel.r, H: r, id }; try { this.caja.setPointerCapture(id); } catch { this.gs = null; } }); };
const terminaEditar = V.terminaEditar; V.terminaEditar = async function (no) { this.asa?.remove(); this.asa = null; const i = this.ed?.i; await terminaEditar.call(this, no); if (i != null && !this.ed) setTimeout(() => { if (!this.ed && !this.sel) this.leeSolo(i); }, 60); };
V.alterna = function (k) { const v = !this.enCursor()[k]; this.estila(s => ({ ...s, [k]: v, otra: s.nuevo ? undefined : true })); };
// ------------------------------------------------------------ la barra, igual al escribir que con el párrafo elegido
const AL = [['i', 'izq', 'Izquierda'], ['c', 'cen', 'Centro'], ['d', 'der', 'Derecha'], ['j', 'jus', 'Justificar']], REN = [1, 1.15, 1.5, 2];
function botones({ letra, sz, act, tam, fuente: pon, alterna, color, alinea, al, renglon }) {
  return [el('button', { type: 'button', clase: 'letra-pc', title: 'Tipo de letra', on: { ...quieto, click: () => panel(el('div', { clase: 'chips' }, ...LETRAS_PDF.map(f => chip(f, () => { panel(null); pon(f); }, f === letra, `font-family:"${f}"`)))) } }, letra || 'Letra'),
    el('div', { clase: 'grupo-tam' }, el('button', { type: 'button', 'aria-label': 'Letra más chica', on: { ...quieto, click: () => tam(Math.max(3, Math.ceil(sz()) - 1)) } }, 'A−'), el('button', { type: 'button', clase: 'tam', 'aria-label': 'Tamaño de letra', on: { ...quieto, click: () => panel(el('div', { clase: 'chips' }, ...TAMANOS.map(n => chip(String(n), () => { panel(null); tam(n); }, Math.abs(n - sz()) < .3)))) } }, String(Math.round(sz() * 10) / 10)), el('button', { type: 'button', 'aria-label': 'Letra más grande', on: { ...quieto, click: () => tam(Math.floor(sz()) + 1) } }, 'A+')),
    { i: 'negrita', t: 'Negrita', id: 'b', act: act.b, f: () => alterna('b') }, { i: 'cursiva', t: 'Cursiva', id: 'i', act: act.i, f: () => alterna('i') }, { i: 'subrayar', t: 'Subrayar', id: 'u', act: act.u, f: () => alterna('u') }, { i: 'color', t: 'Color', f: () => panel(colores(c => color('#' + c))) }, '|',
    ...al ? AL.map(([v, i, t]) => ({ i, t, act: al === v, f: () => alinea(v) })) : [], renglon && { i: 'jus', t: 'Renglones', f: () => panel(el('div', { clase: 'chips' }, ...REN.map(n => chip('Renglón ' + n, () => { panel(null); renglon(n); })))) }];
}
const nombre = s => dePc(s.nombre) || (/calibri|carlito/i.test(s.nombre || '') ? 'Calibri' : /cambria|caladea/i.test(s.nombre || '') ? 'Cambria' : s.mono ? 'Courier New' : s.serif ? 'Times New Roman' : 'Arial');
V.barraEditor = function () {
  const E = () => this.enCursor(), f = g => { this.estila(g); this.pintaBarra(); }, d = this.ed, s = E(); this.ultB = null;
  barra([{ i: 'ok', t: 'Listo', act: true, f: () => this.terminaEditar() }, { i: 'no', t: 'Cancelar', f: () => this.terminaEditar(true) }, '|', ...botones({ letra: nombre(s), sz: () => E().sz, act: s, tam: n => f(q => ({ ...q, sz: n })), fuente: n => f(q => ({ ...q, ...como(n), otra: true })), alterna: k => { this.alterna(k); this.pintaBarra(); }, color: c => f(q => ({ ...q, color: c })), al: !d.nuevo && d.alinea, alinea: v => { d.alinea = v; d.cambioA = true; d.e.style.textAlign = { i: 'left', c: 'center', d: 'right', j: 'justify' }[v]; this.pintaBarra(); } })]);
};
/** Que la barra diga cómo es la letra donde está el cursor. */
V.pintaBarra = function () { if (!this.ed) return; const s = this.enCursor(), B = $('barra'); for (const k of ['b', 'i', 'u']) B.querySelector(`.hb[data-id="${k}"]`)?.classList.toggle('act', !!s[k]); const t = B.querySelector('.tam'), l = B.querySelector('.letra-pc'); if (t) t.textContent = String(Math.round(s.sz * 10) / 10); if (l) l.textContent = nombre(s); AL.forEach(([v, , n]) => B.querySelector(`.hb[aria-label="${n}"]`)?.classList.toggle('act', this.ed.alinea === v)); };
document.addEventListener('selectionchange', () => { const v = window.barkPc?.app.vista; if (v?.tipo === 'pdf' && v.ed) v.pintaBarra(); });
const barraPieza = V.barraPieza; V.barraPieza = function () {
  const { x, i } = this.sel; if (!/^(texto|leido)$/.test(x.tipo)) return barraPieza.call(this); const listo = f => async (...a) => { if (this.sel?.x.tipo === 'leido' && !await this.vuelveTexto(i, this.sel.x)) return; return f(...a); }, r = x.r?.[0], s = x.tipo === 'leido' ? x : { nombre: r?.nombre, serif: r?.serif, mono: r?.mono, b: r?.negrita, i: r?.cursiva, u: x.figs?.length > 0 }, F = (g, op) => this.formatoPieza(g, op);
  barra([{ i: 'ok', t: 'Listo', f: () => this.suelta() }, { i: 'texto', t: 'Escribir', act: true, f: () => this.escribePieza() }, '|', ...botones({ letra: nombre(s), sz: () => x.sz, act: s, tam: listo(n => F(() => ({ sz: n }))), fuente: listo(n => F(() => ({ ...como(n), otra: true }))), alterna: listo(k => F(q => ({ [k]: !(k === 'b' ? q.b : s[k]), otra: true }))), color: listo(c => F(() => ({ color: c }))), al: x.alinea, alinea: listo(v => F(null, { alinea: v })), renglon: x.l?.length > 1 || x.r?.length > 1 ? listo(n => { this.sel.x.salto = this.sel.x.sz * 1.15 * n; return F(null, {}); }) : null }), '|', { i: 'duplicar', t: 'Duplicar', f: listo(() => this.cambiaPieza({ que: 'copia', M: this.corre(i, 12, 12) }, 'Duplicando…', [12, 12])) }, { i: 'borrar', t: 'Borrar', f: () => x.tipo === 'leido' ? this.borraLeido() : this.borraPieza() }]);
};
// El subrayado de un párrafo son rayas sueltas en el PDF: al volver a escribirlo se cambian por las nuevas.
const trozosDe = V.trozosDe; V.trozosDe = async function (i, x) { const r = await trozosDe.call(this, i, x); if (x.figs?.length) for (const s of r.E) s.u = true; return r; };
const reescribe = V.reescribe; V.reescribe = function (i, x, E, T, op = {}) { return reescribe.call(this, i, x, E, T, { ...op, figs: x.figs }); };
void $; void mensaje; void bot;

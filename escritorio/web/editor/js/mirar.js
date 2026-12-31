/* Vista completa: al abrir un archivo solo se ve el archivo. El lápiz trae las herramientas y el ojo regresa aquí. */
import { $, el, icono, tostada } from './ui.js';
import { app } from './app.js';
import { pedirA } from './puente.js';
const Z = $('vista'), B = document.body, V = () => app.vista; let pend = false, reloj = 0;
export const mira = { get si() { return B.classList.contains('viendo'); } };
const b = (i, t, f, c = 'ic') => el('button', { type: 'button', clase: c, 'aria-label': t, title: t, on: { click: f } }, icono(i));
const nombre = el('b'), donde = el('span', { clase: 'mc-n' }), pantalla = b('pantalla', 'Pantalla completa (F11)', () => { const d = document; (d.fullscreenElement ? d.exitFullscreen() : d.documentElement.requestFullscreen()).catch(() => tostada('Usa la tecla F11.')); }), pres = b('presentar', 'Presentar (F5)', () => V()?.presentar?.());
const guarda = el('button', { type: 'button', clase: 'b1 mc-g', hidden: true, title: 'Guardar (Ctrl+S)', on: { click: async () => { await app.guardar(); cuenta(); } } }, 'Guardar');
const cab = el('div', { id: 'mira-cab', hidden: true }, b('atras', 'Volver al inicio', vuelve), nombre, donde, el('i', { estilo: 'flex:1' }), guarda, b('alejar', 'Alejar', () => zoom(-1)), b('acercar', 'Acercar', () => zoom(1)), pres, pantalla);
const lapiz = el('button', { type: 'button', id: 'lapiz', hidden: true, on: { click: () => editar() } }), ant = b('izqf', 'Anterior', () => pasa(-1), 'mira-f izq'), sig = b('derf', 'Siguiente', () => pasa(1), 'mira-f der'); ant.hidden = sig.hidden = true;
B.append(cab, ant, sig, lapiz);
const zoom = n => { mira.zoom?.(n); cuenta(); };
async function vuelve() { if (!await app.puedeSalir()) return; app.sucio = false; if (document.fullscreenElement) document.exitFullscreen().catch(() => {}); await app.inicio(); }
function pasa(n) { const v = V(); if (v?.tipo !== 'pptx') return; v.irParte(Math.max(0, Math.min(v.partes() - 1, v.i + n))); cuenta(); }
function cuenta() { const v = V(), d = v?.tipo === 'pptx'; guarda.hidden = !app.sucio; donde.textContent = d ? `${v.i + 1} de ${v.partes()}` : app.est && !/%/.test(app.est) ? app.est : ''; ant.hidden = sig.hidden = !d || !mira.si; if (d) { ant.disabled = !v.i; sig.disabled = v.i >= v.partes() - 1; } }
/** Al mover el mouse por en medio solo se despierta el lápiz: la barra sale al acercarse arriba y no tapa lo que lees. */
function asoma(arriba = true) { if (!arriba && !cab.classList.contains('ve')) { B.classList.remove('quieto'); clearTimeout(reloj); reloj = setTimeout(() => B.classList.add('quieto'), 2600); return; } cab.classList.add('ve'); B.classList.remove('quieto'); clearTimeout(reloj); reloj = setTimeout(() => { if (cab.matches(':hover,:focus-within')) return asoma(); cab.classList.remove('ve'); B.classList.add('quieto'); }, 2600); }
/** Quita o regresa las barras sin cambiar lo que se ve. */
function barras(si) {
  const v = V(); B.classList.toggle('viendo', si); cab.hidden = lapiz.hidden = !si; $('b-ver').hidden = si || !v; if (!si) { ant.hidden = sig.hidden = true; clearTimeout(reloj); B.classList.remove('quieto'); }
  if (v?.a instanceof HTMLTextAreaElement) v.a.readOnly = si; if (!si || !v) return; nombre.textContent = app.doc?.nombre || ''; pres.hidden = v.tipo !== 'pptx'; const s = v.soloVer; lapiz.replaceChildren(icono(s ? 'mas' : 'lapiz'), el('span', {}, s ? 'Herramientas' : 'Editar')); lapiz.title = (s ? 'Herramientas' : 'Editar') + ' (Ctrl+E)'; document.activeElement?.blur?.(); getSelection().removeAllRanges(); cuenta(); asoma();
}
const acomoda = () => { const v = V(); if (v?.tipo === 'pptx' && app.m === 'editar') requestAnimationFrame(() => { if (V() === v) { v.ver(v.i); cuenta(); } }); else v?.ajusta?.(); };
export async function ver() { const v = V(); if (!v || mira.si) return; app.revisor?.cierra(); v.sueltaImagen?.(true); v.desmontarEdicion?.(); v.elegir && v.tipo === 'pptx' && v.elegir(null); barras(true); if (v.tipo === 'docx' && app.m !== 'hojas') await app.modo('hojas'); acomoda(); }
export async function editar() { if (!mira.si) return; const v = V(); barras(false); if (v?.tipo === 'docx' && app.m !== 'editar') await app.modo('editar'); acomoda(); v?.marcas?.(); if (v?.a instanceof HTMLTextAreaElement) v.a.focus({ preventScroll: true }); }
// ------------------------------------------------------------ al abrir
const abrir = app.abrir, modo = app.modo, inicio = app.inicio;
app.abrir = async function (d) { const si = d.ver ?? !(d.nuevo || d.orden || d.recuperado || d.clave); pend = si; if (si) B.classList.add('viendo'); else barras(false); const antes = this.vista; let r; try { r = await abrir.call(this, d); } finally { pend = false; } const v = V(); if (!v) { barras(false); return r; } if (v === antes && r === false) return r; barras(si); if (si) acomoda(); return r; };
app.modo = function (m) { if (pend && m === 'editar' && V()?.tipo === 'docx') return modo.call(this, m).then(() => modo.call(this, 'hojas')); if (mira.si && !pend && m !== 'hojas' && V()?.tipo === 'docx') barras(false); return modo.call(this, m); };
const pinta = app.pintaEstado; app.pintaEstado = function () { pinta.call(this); guarda.hidden = !this.sucio; };
const toco = app.toco; app.toco = function () { toco.call(this); if (mira.si) { cuenta(); asoma(); } };
app.inicio = function () { barras(false); return inicio.call(this); };
// ------------------------------------------------------------ mientras se mira no se cambia nada
const libre = e => !mira.si || V()?.soloVer || e.target.closest?.('.pestanas,.mandos-p');
for (const n of ['pointerdown', 'mousedown', 'click', 'dblclick', 'beforeinput', 'cut', 'paste', 'drop', 'keydown']) Z.addEventListener(n, e => { if (libre(e)) return; if (n === 'keydown') { if (!/^(Arrow|Page|Home|End|Tab)/.test(e.key) && !(e.ctrlKey && /^[ac]$/i.test(e.key))) e.preventDefault(); } else if (/input|cut|paste|drop/.test(n)) e.preventDefault(); e.stopImmediatePropagation(); if (n === 'dblclick') tostada('Para cambiar algo toca el lápiz.', 2200); }, true);
document.addEventListener('keydown', e => {
  const c = e.ctrlKey || e.metaKey, k = e.key.toLowerCase(); if (c && k === 'e' && V()) { e.preventDefault(); e.stopImmediatePropagation(); mira.si ? editar() : ver(); return; } if (!mira.si || !$('pantalla').hidden) return;
  if (c && /^[fhjs]$/.test(k) && !V()?.soloVer || e.key === 'F7') { e.preventDefault(); e.stopImmediatePropagation(); if (k === 's') { if (app.sucio) app.guardar(e.shiftKey ? { modo: 'como' } : {}).then(cuenta); } else editar().then(() => document.dispatchEvent(new KeyboardEvent('keydown', { key: e.key, code: e.code, ctrlKey: e.ctrlKey, bubbles: true }))); return; }
  if (V()?.tipo === 'pptx' && !c) { const n = { ArrowRight: 1, ArrowDown: 1, PageDown: 1, ' ': 1, ArrowLeft: -1, ArrowUp: -1, PageUp: -1 }[e.key]; if (n) { e.preventDefault(); e.stopImmediatePropagation(); pasa(n); } } else if (!c && /^(Arrow(Up|Down)|Page(Up|Down)|Home|End| )/.test(e.key) && !V()?.soloVer && V()?.tipo !== 'xlsx') { const z = app.m === 'hojas' || V()?.tipo === 'pdf' ? Z : V()?.a; if (z instanceof Element) { e.preventDefault(); const h = z.clientHeight * .9; if (e.key === 'Home' || e.key === 'End') z.scrollTop = e.key === 'Home' ? 0 : z.scrollHeight; else z.scrollBy(0, { ArrowUp: -70, ArrowDown: 70, PageUp: -h, PageDown: h, ' ': h }[e.key]); } }
}, true);
let rueda = 0; Z.addEventListener('wheel', e => { if (!mira.si || e.ctrlKey || V()?.tipo !== 'pptx') return; if (performance.now() - rueda > 380 && Math.abs(e.deltaY) > 12) { rueda = performance.now(); pasa(e.deltaY > 0 ? 1 : -1); } }, { passive: true });
for (const n of ['pointermove', 'keydown']) addEventListener(n, e => { if (mira.si) asoma(!(e.clientY > 90) || e.pointerType === 'touch'); }, { passive: true });
Z.addEventListener('scroll', () => { if (mira.si) setTimeout(cuenta, 120); }, true); void pedirA;

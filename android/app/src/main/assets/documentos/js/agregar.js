/* El menú «Agregar»: botones grandes para el pulgar. Cada pantalla dice cómo mete cada cosa. */
import { el, icono, cajon, cerrarCajon, pedir, tostada, mensaje, esperar } from './ui.js';
import { pedirA, leerArchivo } from './puente.js';
import { imagenLista } from './imagenes.js';
import { htmlABloques } from './texto.js';
const SIMBOLOS = '¿ ¡ « » “ ” — – … • · ° ª º § © ® ™ € £ ¥ ¢ $ % ‰ ± × ÷ = ≠ ≈ ≤ ≥ < > ∞ √ ∑ ∫ π Δ Ω μ α β γ θ λ σ ½ ¼ ¾ ¹ ² ³ → ← ↑ ↓ ⇒ ⇔ ✓ ✗ ★ ☆ ☐ ☑ ♥ 😀 👍 🎉 ⚠️'.split(' ');
export const fechaHoy = () => new Date().toLocaleDateString('es-MX', { day: 'numeric', month: 'long', year: 'numeric' });
/** grid: [{t, i, f}] */
export const cuadricula = l => el('div', { clase: 'cuadricula' }, ...l.filter(Boolean).map(o => el('button', { type: 'button', on: { click: () => { cerrarCajon(); o.f(); } } }, icono(o.i), el('span', {}, o.t))));
/** De dónde sale la imagen. Regresa {bytes, ext, w, h} o null. */
export async function traerImagen(app, de) {
  try { let b = null; if (de === 'foto') b = (await app.foto())?.bytes; else if (de === 'pegar') { const r = await pedirA('pegar'); if (!r.id) { tostada(r.texto ? 'Lo que copiaste es texto. Usa «Pegar texto».' : 'No hay una imagen copiada. En tu galería o navegador mantén presionada la imagen y toca «Copiar».', 5000); return null; } b = await leerArchivo(r.id); } else b = (await app.elegir({ mimes: ['image/*'] }))?.[0]?.bytes; return b ? await esperar('Preparando la imagen…', () => imagenLista(b)) : null; } catch (e) { if (e.tipo !== 'cancelado') tostada(mensaje(e), 5000); return null; }
}
export async function pegado() { try { return await pedirA('pegar'); } catch (e) { tostada(mensaje(e), 4000); return {}; } }
export const pedirLiga = texto => pedir('Enlace', [{ k: 't', t: 'Texto que se ve', v: texto || '' }, { k: 'u', t: 'Dirección', d: 'https://…', pide: true }], 'Poner');
export const simbolos = f => cajon('Símbolos', el('div', { clase: 'simbolos' }, ...SIMBOLOS.map(s => el('button', { type: 'button', on: { click: () => { cerrarCajon(); f(s); } } }, s))));
/** Pega conservando negritas, cursivas, subrayado, tamaño y color. */
export function pegarConFormato(r, html) {
  const b = htmlABloques(html).filter(x => x.r || x.filas); if (!b.length) return false; const puesto = []; b.forEach((x, i) => { if (i) document.execCommand('insertParagraph'); for (const t of x.r || [{ t: (x.filas || []).map(f => f.map(c => Array.isArray(c.r) ? c.r.map(q => q.t).join("") : c.r ?? "").join('\t')).join('\n') }]) { const s = String(t.t || '').replace(/\s+/g, ' '); if (!s) continue; document.execCommand('insertText', false, s); const f = {}; if (t.b || x.t === 'titulo') f.b = true; if (t.i) f.i = true; if (t.u) f.u = true; if (t.sz) f.sz = t.sz; else if (x.t === 'titulo') f.sz = [20, 16, 14, 13][(x.n || 1) - 1] || 12; if (/^[0-9a-f]{6}$/i.test(t.color || '')) f.color = t.color; const g = getSelection(), n = g.anchorNode, o = g.anchorOffset; if (Object.keys(f).length && n?.nodeType === 3 && o >= s.length) { const q = document.createRange(); q.setStart(n, o - s.length); q.setEnd(n, o); g.removeAllRanges(); g.addRange(q); r.formato(f); g.collapseToEnd(); } puesto.push(s); } }); return puesto.length > 0;
}
/** Menú para Word. */
export function menuWord(v) {
  const modelo = !!v.app.doc?.modelo;
  const con = f => () => { v.vuelve(); if (v.cursor()) f(); }, im = de => async () => { const i = await traerImagen(v.app, de); if (i) v.ponImagen(i); };
  cajon('Agregar', [cuadricula([modelo && { t: 'Dato que cambia', i: 'campo', f: async () => { v.vuelve(); (await import('./portadas.js')).datoNuevo(v); } }, { t: 'Imagen', i: 'imagen', f: im('galeria') }, { t: 'Tomar foto', i: 'camara', f: im('foto') }, { t: 'Pegar imagen', i: 'pegar', f: im('pegar') }, { t: 'Pegar texto', i: 'texto', f: async () => { const p = await pegado(); if (!p.texto) return tostada(p.id ? 'Lo que copiaste es una imagen. Usa «Pegar imagen».' : 'No hay texto copiado.'); con(() => { v.r.escribir(p.texto); v.r.anotar(); })(); } }, { t: 'Pegar con formato', i: 'formato', f: async () => { const p = await pegado(); if (!p.texto && !p.html) return tostada('No hay texto copiado.'); con(() => { if (!p.html || !pegarConFormato(v.r, p.html)) v.r.escribir(p.texto || ''); v.r.anotar(); v.app.toco(); })(); } }, { t: 'Tabla', i: 'tabla', f: () => { v.vuelve(); v.tabla(); } }, { t: 'Hoja nueva', i: 'salto', f: con(() => { v.d.saltoNuevo(v.r); v.app.toco(); }) }, { t: 'Viñetas', i: 'vin', f: con(() => { v.d.ponerLista(v.r, 'v'); v.r.anotar(); }) }, { t: 'Lista con números', i: 'num', f: con(() => { v.d.ponerLista(v.r, 'n'); v.r.anotar(); }) }, { t: 'Fecha de hoy', i: 'campo', f: con(() => { document.execCommand('insertText', false, fechaHoy()); }) }, { t: 'Símbolo', i: 'valor', f: () => simbolos(s => con(() => document.execCommand('insertText', false, s))()) }, !modelo && { t: 'Portada', i: 'portada', f: async () => (await import('./portadas.js')).portadas(v.app) }])], { alto: true });
}

/* Sobre qué texto trabaja Bark: lo seleccionado, el párrafo donde está el cursor o todo el documento. */
import { app } from './app.js';
const VACIO = /[\u200b\u00ad]/g;
/** El editor de texto con formato que está abierto (Word o la diapositiva), si hay. */
export const rico = () => app.vista?.r?.bloques ? app.vista.r : null;
const area = () => app.vista?.a instanceof HTMLTextAreaElement ? app.vista.a : null;
let ultimo = null;
document.addEventListener('selectionchange', () => { const r = rico()?.rango(); if (r) ultimo = r.cloneRange(); });
export const olvida = () => { ultimo = null; };
/** El rango vivo o el último que hubo, para no perderlo al ir a otro panel. */
export function rangoVivo() { const r = rico(); if (!r) return null; const a = r.rango(); if (a) return a; return ultimo && ultimo.startContainer.isConnected && r.zonaDe(ultimo.commonAncestorContainer) ? ultimo : null; }
/** → {texto, que: 'seleccion'|'parrafo'|'todo', aplicar(t), insertar(t)} o null si aquí no se escribe. */
export function objetivo({ todo } = {}) {
  const R = rico(), A = area(), v = app.vista; if (!v) return null;
  if (A) {
    const T = A.value; let i = A.selectionStart, j = A.selectionEnd, que = 'seleccion'; if (todo) { i = 0; j = T.length; que = 'todo'; } else if (i === j) { que = 'parrafo'; i = T.lastIndexOf('\n', i - 1) + 1; j = T.indexOf('\n', j); if (j < 0) j = T.length; }
    const pon = (a, b, t) => { A.focus(); A.setSelectionRange(a, b); if (!document.execCommand(t ? 'insertText' : 'delete', false, t)) A.setRangeText(t, a, b, 'end'); if (v.t) v.t.texto = A.value; v.pinta?.(); app.toco(); };
    return { texto: T.slice(i, j), que, antes: T.slice(Math.max(0, i - 1200), i), aplicar: t => { if (T !== A.value) { const k = A.value.indexOf(T.slice(i, j)); if (k < 0) throw new Error('El texto cambió mientras tanto. Selecciónalo otra vez.'); j = k + j - i; i = k; } pon(i, j, t); }, insertar: t => pon(j, j, (T && !/\n$/.test(T.slice(0, j)) ? '\n' : '') + t) };
  }
  if (!R) return null;
  const B = R.bloques(), limpio = s => s.replace(VACIO, ''), r = todo ? null : rangoVivo(); let l, que;
  if (r && !r.collapsed) { que = 'seleccion'; l = B.filter(b => r.intersectsNode(b.p)).map(b => { const q = document.createRange(); q.selectNodeContents(b.p); let a = 0, c = b.s.length; for (const [n, k] of b.t) { if (n === r.startContainer) a = k + r.startOffset; if (n === r.endContainer) c = k + r.endOffset; } return { b, a, c }; }).filter(x => x.c > x.a); }
  else if (r) { que = 'parrafo'; const p = R.parrafoDe(r.startContainer), b = B.find(b => b.p === p); l = b ? [{ b, a: 0, c: b.s.length }] : []; }
  if (!l?.length) { que = 'todo'; l = B.map(b => ({ b, a: 0, c: b.s.length })); }
  l = l.filter(x => limpio(x.b.s.slice(x.a, x.c)).trim()); const textos = l.map(x => x.b.s.slice(x.a, x.c)), ult = l.at(-1)?.b.p ?? B.at(-1)?.p;
  return { texto: textos.map(limpio).join('\n'), que, antes: l[0] ? l[0].b.s.slice(0, l[0].a) : '',
    aplicar(t) {
      const n = t.replace(/\r/g, '').split('\n').filter(x => x.trim()); for (const x of l) if (!x.b.p.isConnected) throw new Error('El texto cambió mientras tanto. Selecciónalo otra vez.');
      if (n.length === l.length) { for (let k = l.length - 1; k >= 0; k--) { const viejo = textos[k], nuevo = /^\s/.test(viejo) && !/^\s/.test(n[k]) ? viejo.match(/^\s+/)[0] + n[k] : n[k]; if (viejo !== nuevo) menudo(R, l[k].b.p, l[k].a, viejo, nuevo); } }
      else { const f = busca(R, l[0].b.p), g = busca(R, l.at(-1).b.p), q = document.createRange(), a = R.rangoDe(f, l[0].a, l[0].c), z = R.rangoDe(g, l.at(-1).a, l.at(-1).c); q.setStart(a.startContainer, a.startOffset); q.setEnd(z.endContainer, z.endOffset); foco(R, q); R.escribir(n.join('\n')); }
      R.anotar(); app.toco(); app.vista.marcas?.(); },
    insertar(t) { if (!ult) return; const q = document.createRange(); q.selectNodeContents(ult); q.collapse(false); foco(R, q); R.escribir((limpio(ult.textContent).trim() ? '\n' : '') + t); R.anotar(); app.toco(); app.vista.marcas?.(); } };
}
const busca = (R, p) => R.bloques().find(b => b.p === p);
function foco(R, q) { R.zonaDe(q.commonAncestorContainer)?.closest('[contenteditable=true]')?.focus({ preventScroll: true }); const s = getSelection(); s.removeAllRanges(); s.addRange(q); }
/** Cambia solo las palabras distintas, para no perder negritas ni colores del resto. */
function menudo(R, p, a, viejo, nuevo) { for (const [i, j, t] of cambios(viejo, nuevo).reverse()) { const b = busca(R, p); if (i === j) { const r = R.rangoDe(b, a + Math.max(0, i - 1), a + Math.max(1, i)), c = r.toString(); R.reemplazar(r, i ? c + t : t + c); } else R.reemplazar(R.rangoDe(b, a + i, a + j), t); } }
/** [[desde, hasta, texto nuevo]] a nivel de palabra. */
export function cambios(a, b) { const o = []; let i = 0; for (const [q, t] of diferencias(a, b)) { if (q === '=') i += t.length; else if (q === '-') { const u = o.at(-1); if (u && u[1] === i) u[1] = i + t.length; else o.push([i, i + t.length, '']); i += t.length; } else { const u = o.at(-1); if (u && u[1] === i) u[2] += t; else o.push([i, i, t]); } } return o; }
/** [['='|'-'|'+', texto]] */
export function diferencias(a, b) {
  const p = s => s.match(/\s+|[\p{L}\p{N}]+|[^\s\p{L}\p{N}]/gu) || [], A = p(a), B = p(b), n = A.length, m = B.length; if (n * m > 4e6) return [['-', a], ['+', b]];
  const T = new Uint32Array((n + 1) * (m + 1)), W = m + 1; for (let i = n - 1; i >= 0; i--) for (let j = m - 1; j >= 0; j--) T[i * W + j] = A[i] === B[j] ? T[(i + 1) * W + j + 1] + 1 : Math.max(T[(i + 1) * W + j], T[i * W + j + 1]);
  const o = [], pon = (q, t) => { if (o.at(-1)?.[0] === q) o.at(-1)[1] += t; else o.push([q, t]); }; let i = 0, j = 0; while (i < n && j < m) if (A[i] === B[j]) { pon('=', A[i++]); j++; } else if (T[(i + 1) * W + j] >= T[i * W + j + 1]) pon('-', A[i++]); else pon('+', B[j++]); while (i < n) pon('-', A[i++]); while (j < m) pon('+', B[j++]); return o;
}

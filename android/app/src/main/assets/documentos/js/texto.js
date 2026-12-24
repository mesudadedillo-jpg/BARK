/* Texto, Markdown, HTML y código: conserva la codificación, los saltos de línea y la marca del archivo original. */
import { partir } from './generador.js';
const W1252 = '€\u0081‚ƒ„…†‡ˆ‰Š‹Œ\u008dŽ\u008f\u0090‘’“”•–—˜™š›œ\u009džŸ';
export function decodificar(b) {
  if (b[0] === 0xEF && b[1] === 0xBB && b[2] === 0xBF) return { t: new TextDecoder().decode(b.subarray(3)), cod: 'utf-8', marca: true };
  if (b[0] === 0xFF && b[1] === 0xFE) return { t: new TextDecoder('utf-16le').decode(b.subarray(2)), cod: 'utf-16le', marca: true }; if (b[0] === 0xFE && b[1] === 0xFF) return { t: new TextDecoder('utf-16be').decode(b.subarray(2)), cod: 'utf-16be', marca: true };
  try { return { t: new TextDecoder('utf-8', { fatal: true }).decode(b), cod: 'utf-8', marca: false }; } catch { return { t: new TextDecoder('windows-1252').decode(b), cod: 'windows-1252', marca: false }; }
}
export function codificar(t, cod, marca) {
  if (cod.startsWith('utf-16')) { const le = cod.endsWith('le'), r = new Uint8Array(t.length * 2 + 2), d = new DataView(r.buffer); d.setUint16(0, 0xFEFF, le); for (let i = 0; i < t.length; i++) d.setUint16(i * 2 + 2, t.charCodeAt(i), le); return r; }
  if (cod === 'windows-1252') { const r = new Uint8Array(t.length); let ok = true; for (let i = 0; i < t.length; i++) { const c = t.charCodeAt(i); if (c < 128 || c >= 160 && c < 256) r[i] = c; else { const k = W1252.indexOf(t[i]); if (k < 0) { ok = false; break; } r[i] = 128 + k; } } if (ok) return r; }
  const u = new TextEncoder().encode(t); if (!marca) return u; const r = new Uint8Array(u.length + 3); r.set([0xEF, 0xBB, 0xBF]); r.set(u, 3); return r;
}
export class Texto {
  constructor(bytes, ext = 'txt') { this.original = bytes; this.ext = ext; const d = decodificar(bytes); this.cod = d.cod; this.marca = d.marca; const n = (d.t.match(/\r\n/g) || []).length, s = (d.t.match(/\n/g) || []).length; this.fin = n && n >= s / 2 ? '\r\n' : !s && d.t.includes('\r') ? '\r' : '\n'; this.mezcla = n > 0 && n !== s; this.t = this.inicial = d.t.replace(/\r\n?/g, '\n'); this.avisos = d.cod === 'windows-1252' ? ['Es un texto guardado con una codificación vieja. La respeto al guardar.'] : []; }
  get texto() { return this.t; } set texto(v) { this.t = v; } cambiado() { return this.t !== this.inicial; }
  guardar() { return this.cambiado() ? codificar(this.fin === '\n' ? this.t : this.t.replace(/\n/g, this.fin), this.cod, this.marca) : this.original; }
}
/** Trozos con formato de una línea de Markdown. */
export function enLinea(s) { const l = []; let u = 0; for (const m of s.matchAll(/`([^`]+)`|\*\*(.+?)\*\*|__(.+?)__|(?<![\w*])\*([^*\s][^*]*)\*|(?<!\w)_([^_\s][^_]*)_(?!\w)|~~(.+?)~~|!?\[([^\]]*)\]\(([^)\s]+)[^)]*\)|<(https?:[^>]+)>/g)) { if (m.index > u) l.push({ t: s.slice(u, m.index) }); u = m.index + m[0].length; const k = m[1] ? { t: m[1], font: 'Courier New', hl: 'EEF1F4' } : m[2] || m[3] ? { t: m[2] || m[3], b: true } : m[4] || m[5] ? { t: m[4] || m[5], i: true } : m[6] ? { t: m[6], s: true } : m[9] ? { t: m[9], url: m[9] } : { t: m[7] || m[8], url: m[8] }; l.push(k); } if (u < s.length) l.push({ t: s.slice(u) }); return l.map(x => ({ ...x, t: x.t.replace(/\\([\\`*_{}[\]()#+\-.!~|>])/g, '$1') })); }
export function mdABloques(t) {
  const L = t.split('\n'), b = []; let par = []; const cierra = () => { if (par.length) { b.push({ t: 'p', r: enLinea(par.join(' ')) }); par = []; } };
  for (let i = 0; i < L.length; i++) { const l = L[i]; let m;
    if (/^\s*(```|~~~)/.test(l)) { cierra(); const c = []; const f = l.trim().slice(0, 3); while (++i < L.length && !L[i].trim().startsWith(f)) c.push(L[i]); for (const x of c) b.push({ t: 'p', r: [{ t: x || ' ', font: 'Courier New', sz: 9.5 }], despues: 0, sangria: 12 }); b.push({ t: 'p', r: '', despues: 0 }); }
    else if ((m = /^(#{1,6})\s+(.*?)\s*#*$/.exec(l))) { cierra(); b.push({ t: 'titulo', n: m[1].length, r: enLinea(m[2]) }); } else if (/^\s*([-*_])(\s*\1){2,}\s*$/.test(l)) { cierra(); b.push({ t: 'p', r: [{ t: '─'.repeat(40), color: 'BFC7CE' }], jc: 'center' }); }
    else if ((m = /^(\s*)([-*+]|\d+[.)])\s+(.*)$/.exec(l))) { cierra(); const c = /^\[([ xX])\]\s+/.exec(m[3]); b.push({ t: 'p', r: enLinea(c ? (c[1] === ' ' ? '☐ ' : '☑ ') + m[3].slice(c[0].length) : m[3]), lista: { tipo: /\d/.test(m[2]) ? 'n' : 'v', nivel: Math.min(5, Math.floor(m[1].replace(/\t/g, '  ').length / 2)) } }); }
    else if (/^\s*>/.test(l)) { cierra(); const c = [l]; while (/^\s*>/.test(L[i + 1] || '')) c.push(L[++i]); b.push({ t: 'p', estilo: 'Quote', r: enLinea(c.map(x => x.replace(/^\s*>\s?/, '')).join(' ')) }); }
    else if (l.includes('|') && /^\s*\|?\s*:?-+:?\s*(\|\s*:?-+:?\s*)*\|?\s*$/.test(L[i + 1] || '')) { cierra(); const f = x => x.trim().replace(/^\||\|$/g, '').split('|').map(c => enLinea(c.trim())), q = [f(l)]; i++; while ((L[i + 1] || '').includes('|')) q.push(f(L[++i])); b.push({ t: 'tabla', cab: true, filas: q }); }
    else if (!l.trim()) cierra(); else { par.push(l.trim()); if (/ {2}$|\\$/.test(l)) { par[par.length - 1] = par[par.length - 1].replace(/\\$/, '') + '\n'; } } } cierra(); return b;
}
/** HTML → bloques. Se lee sin ejecutarlo ni cargar nada de fuera. */
export function htmlABloques(t) {
  const d = new DOMParser().parseFromString(t, 'text/html'), b = []; let act = null; const FUERA = /^(SCRIPT|STYLE|NOSCRIPT|TEMPLATE|IFRAME|OBJECT|EMBED|SVG|HEAD|NAV|BUTTON|SELECT|INPUT)$/i, cierra = () => { if (act && act.r.some(x => x.t.trim())) b.push(act); act = null; };
  const h = (n, f, cx) => { for (const c of n.childNodes) { if (c.nodeType === 3) { const s = c.data.replace(/\s+/g, ' '); if (s.trim() || act && s) { act ??= { t: 'p', r: [], ...cx }; act.r.push({ ...f, t: act.r.length ? s : s.trimStart() }); } continue; } if (c.nodeType !== 1 || FUERA.test(c.tagName)) continue; const T = c.tagName, g = { ...f }; if (/^(B|STRONG)$/.test(T)) g.b = true; if (/^(I|EM)$/.test(T)) g.i = true; if (/^(U|INS)$/.test(T)) g.u = true; if (/^(S|DEL)$/.test(T)) g.s = true; if (/^(CODE|PRE|KBD)$/.test(T)) g.font = 'Courier New'; if (T === 'A' && /^https?:/i.test(c.getAttribute('href') || '')) g.url = c.getAttribute('href');
    if (T === 'BR') { act?.r.push({ t: '\n' }); continue; } if (T === 'TABLE') { cierra(); const q = [...c.rows].map(r => [...r.cells].map(x => ({ r: x.textContent.trim().replace(/\s+/g, ' '), span: x.colSpan }))).filter(r => r.length); if (q.length) b.push({ t: 'tabla', cab: !!c.querySelector('th'), filas: q }); continue; } const H = /^H([1-6])$/.exec(T);
    if (H) { cierra(); act = { t: 'titulo', n: +H[1], r: [] }; h(c, f, cx); cierra(); } else if (T === 'LI') { cierra(); const o = c.parentElement?.tagName === 'OL'; let nivel = -1; for (let p = c.parentElement; p; p = p.parentElement) if (/^(UL|OL)$/.test(p.tagName)) nivel++; act = { t: 'p', r: [], lista: { tipo: o ? 'n' : 'v', nivel: Math.max(0, nivel) } }; h(c, g, cx); cierra(); } else if (/^(P|DIV|SECTION|ARTICLE|MAIN|HEADER|FOOTER|BLOCKQUOTE|UL|OL|PRE|FIGURE|DL|DT|DD|BODY|HR|ADDRESS|FORM)$/.test(T)) { cierra(); h(c, g, T === 'BLOCKQUOTE' ? { estilo: 'Quote' } : cx); cierra(); } else h(c, g, cx); } }; h(d.body, {}, {}); cierra(); return b;
}
export const textoABloques = (t, mono) => t.split('\n').map(l => ({ t: 'p', r: [{ t: l, ...(mono ? { font: 'Courier New', sz: 9.5 } : {}) }], despues: mono ? 0 : 4 }));
export const aBloquesDe = (t, ext) => /^(md|markdown)$/.test(ext) ? mdABloques(t) : /^html?$/.test(ext) ? htmlABloques(t) : textoABloques(t, ext !== 'txt');
export { partir };

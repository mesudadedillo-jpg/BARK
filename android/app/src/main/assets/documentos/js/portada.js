/* Portadas que se guardan como modelo: un Word de una hoja con datos entre llaves, como {Materia}.
   Aquí se llenan, se ponen al principio de otro Word con su propio diseño, se quitan y se sacan de un documento. */
import { Docx } from './docx.js';
import { hijo, hijos, todos, ruta, at, escribir, enOrden, trozo, NS } from './xml.js';
import { armarDocx } from './generador.js';
const MARCA = 'BarkPortada', PRE = 'BkP', CAMPO = /\{([^{}\n]{1,40})\}/g;
export const clave = s => String(s).normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().trim().replace(/\s+/g, ' ');
const bonito = s => { s = s.trim().replace(/\s+/g, ' '); return s === s.toUpperCase() && s.length > 3 ? s[0] + s.slice(1).toLowerCase() : s; };
const val = (e, n, v) => { const W = e.namespaceURI; v == null ? e.removeAttributeNS(W, n) : e.setAttributeNS(W, 'w:' + n, v); };
/** Las letras de un párrafo, sin las de sus cuadros de texto. */
const letras = p => todos(p, 't').filter(t => { for (let q = t.parentNode; q; q = q.parentNode) if (q.localName === 'p') return q === p; return false; });
const texto = p => letras(p).map(t => t.textContent).join('');
const poner = (t, s) => { t.textContent = s; t.setAttributeNS('http://www.w3.org/XML/1998/namespace', 'xml:space', 'preserve'); };
const abrir = b => b instanceof Docx ? b : new Docx(b);
const cerrar = d => { d.zip.poner(d.parte, escribir(d.doc)); return d.zip.guardar(); };
/** Los datos que cambian, en el orden en que salen: ['Título', 'Materia', …]. */
export function camposDe(b) { const d = abrir(b), r = new Map(); for (const p of todos(d.cuerpo, 'p')) for (const m of texto(p).matchAll(CAMPO)) if (!r.has(clave(m[1]))) r.set(clave(m[1]), bonito(m[1])); return [...r.values()]; }
/** Cambia desde a hasta b del texto de un párrafo; lo nuevo toma la letra de donde empezaba. */
function cambia(p, a, b, s) {
  let n = 0, primero = null; for (const t of letras(p)) { const L = t.textContent, x = n, y = n + L.length; n = y; if (y <= a || x >= b) continue; const i = Math.max(0, a - x), f = Math.min(L.length, b - x); if (!primero) { primero = t; poner(t, L.slice(0, i) + '\u0001' + L.slice(f)); } else poner(t, L.slice(f)); }
  if (!primero) return; const [an, de] = primero.textContent.split('\u0001'), l = s.split('\n'), D = primero.ownerDocument, W = primero.namespaceURI; if (l.length === 1) return poner(primero, an + s + de);
  poner(primero, an + l[0]); let u = primero; l.slice(1).forEach((x, i) => { const br = D.createElementNS(W, 'w:br'), t = D.createElementNS(W, 'w:t'); poner(t, x + (i === l.length - 2 ? de : '')); u.after(br, t); u = t; });
}
/** Pone los datos. Un renglón cuyos datos se dejaron vacíos no sale. */
export function llenar(b, valores) {
  const d = abrir(b), V = new Map(Object.entries(valores).map(([k, v]) => [clave(k), String(v ?? '').trim()]));
  for (const p of todos(d.cuerpo, 'p')) {
    const l = [...texto(p).matchAll(CAMPO)]; if (!l.length) continue; const v = l.map(m => { let s = V.get(clave(m[1])) ?? ''; if (s && m[1].length > 3 && m[1] === m[1].toUpperCase() && m[1] !== m[1].toLowerCase()) s = s.toUpperCase(); return s; });
    if (v.every(s => !s) && !todos(p, 'drawing').length && !todos(p, 'pict').length && !ruta(p, 'pPr', 'sectPr') && hijos(p.parentNode, 'p').length > 1) { const nx = p.nextElementSibling; p.remove(); hueco(p, nx); continue; }
    for (let i = l.length - 1; i >= 0; i--) { const t = letras(p), largo = v[i].length; let n = 0; for (const x of t) { const r = x.parentNode, sz = ruta(r, 'rPr', 'sz'); if (n + x.textContent.length > l[i].index && n <= l[i].index && sz && +at(sz, 'val') >= 56 && largo > 26) { const k = Math.max(.5, Math.sqrt(26 / largo)); for (const q of [sz, ruta(r, 'rPr', 'szCs')]) if (q) val(q, 'val', String(Math.round(+at(q, 'val') * k))); } n += x.textContent.length; } cambia(p, l[i].index, l[i].index + l[i][0].length, v[i]); }
  }
  // Una portada no lleva número de hoja.
  for (const t of ['headerReference', 'footerReference']) for (const x of todos(d.cuerpo, t)) x.remove();
  return cerrar(d);
}
/** Al quitar un renglón vacío, su espacio pasa al siguiente para que el diseño no se suba. */
function hueco(p, nx) { const s = ruta(p, 'pPr', 'spacing'), a = s ? (+at(s, 'after') || 0) + (+at(s, 'before') || 0) : 0; if (a < 400 || nx?.localName !== 'p') return; const D = nx.ownerDocument, W = nx.namespaceURI; let pr = hijo(nx, 'pPr'); if (!pr) { pr = D.createElementNS(W, 'w:pPr'); nx.prepend(pr); } let q = hijo(pr, 'spacing'); if (!q) { q = D.createElementNS(W, 'w:spacing'); enOrden(pr, q, ['pStyle', 'keepNext', 'keepLines', 'pageBreakBefore', 'framePr', 'widowControl', 'numPr', 'suppressLineNumbers', 'pBdr', 'shd', 'tabs', 'spacing', 'ind', 'jc', 'rPr', 'sectPr']); } val(q, 'before', String((+at(q, 'before') || 0) + a)); }

const marcada = d => hijos(d.cuerpo).find(e => todos(e, 'bookmarkStart').some(m => at(m, 'name') === MARCA));
export const tienePortada = b => !!marcada(abrir(b));
function quitar(d) { const m = marcada(d); if (!m) return false; let e = d.cuerpo.firstElementChild; while (e) { const s = e.nextElementSibling; e.remove(); if (e === m) break; e = s; } if (!hijos(d.cuerpo).some(x => x.localName !== 'sectPr')) d.cuerpo.prepend(d.el('p')); return true; }
export function quitarPortada(b) { const d = abrir(b); return quitar(d) ? cerrar(d) : null; }

/** Letras y colores del tema, escritos tal cual, para que se vean igual en un documento con otro tema. */
function sinTema(n, S) {
  for (const f of todos(n, 'rFonts')) for (const [t, a] of [['asciiTheme', 'ascii'], ['hAnsiTheme', 'hAnsi'], ['cstheme', 'cs'], ['eastAsiaTheme', 'eastAsia']]) { const v = at(f, t); if (v) { if (a !== 'eastAsia') val(f, a, S.tema.fuente(v)); val(f, t, null); } }
  for (const c of todos(n, 'color')) if (at(c, 'themeColor') && c.namespaceURI === S.W) { const h = S.colorW(c); if (h) val(c, 'val', h); for (const a of ['themeColor', 'themeTint', 'themeShade']) val(c, a, null); }
  for (const c of todos(n, 'shd')) if (at(c, 'themeFill')) { const h = S.sombra(c); if (h) val(c, 'fill', h); for (const a of ['themeFill', 'themeFillTint', 'themeFillShade']) val(c, a, null); }
  for (const c of todos(n, 'schemeClr')) { const h = S.tema.c[{ tx1: 'dk1', bg1: 'lt1', tx2: 'dk2', bg2: 'lt2' }[at(c, 'val')] || at(c, 'val')]; if (h && c.namespaceURI === NS.a) { const k = c.ownerDocument.createElementNS(NS.a, 'a:srgbClr'); k.setAttribute('val', h); while (c.firstChild) k.append(c.firstChild); c.replaceWith(k); } }
}
/** Trae los estilos que usa la portada, con otro nombre: así no se mezclan con los del documento. */
function traerEstilos(S, D, bloques) {
  if (!D.estilos || !S.estilos) return; const R = D.estilos.documentElement, W = D.W, SR = S.estilos.documentElement, por = new Map(hijos(SR, 'style').map(e => [at(e, 'styleId'), e])), base = hijos(SR, 'style').find(e => at(e, 'type') === 'paragraph' && /^(1|true|on)$/.test(at(e, 'default') || '')), idb = base && at(base, 'styleId');
  for (const e of hijos(R, 'style')) if ((at(e, 'styleId') || '').startsWith(PRE)) e.remove(); const usa = new Set(idb ? [idb] : []), n = (e, x) => { const s = hijo(e, x); return s && at(s, 'val'); };
  for (const b of bloques) for (const t of ['pStyle', 'rStyle', 'tblStyle']) for (const s of todos(b, t)) { const v = at(s, 'val'); if (por.has(v)) { usa.add(v); val(s, 'val', PRE + v); } else s.remove(); } for (const b of bloques) for (const p of [b, ...todos(b, 'p')]) if (p.localName === 'p' && p.namespaceURI === W && !ruta(p, 'pPr', 'pStyle')) { let q = hijo(p, 'pPr'); if (!q) { q = D.el('pPr'); p.prepend(q); } q.prepend(D.el('pStyle', { val: PRE + (idb || '0') })); }
  for (const id of usa) { const b = n(por.get(id), 'basedOn'); if (b && por.has(b)) usa.add(b); }
  const dd = hijo(SR, 'docDefaults'), rd = ruta(dd, 'rPrDefault', 'rPr')?.cloneNode(true) || S.el('rPr'), pd = ruta(dd, 'pPrDefault', 'pPr')?.cloneNode(true) || S.el('pPr'); const falta = (p, t, a, o) => { let e = hijo(p, t); if (!e) { e = S.el(t); enOrden(p, e, o); } for (const k in a) if (at(e, k) == null && at(e, k + 'Theme') == null) val(e, k, a[k]); }, OR = ['rFonts', 'b', 'bCs', 'i', 'iCs', 'caps', 'smallCaps', 'color', 'spacing', 'w', 'kern', 'position', 'sz', 'szCs', 'highlight', 'u', 'lang'], OP = ['keepNext', 'keepLines', 'widowControl', 'pBdr', 'shd', 'tabs', 'spacing', 'ind', 'contextualSpacing', 'jc'];
  falta(rd, 'rFonts', { ascii: 'Times New Roman', hAnsi: 'Times New Roman' }, OR); falta(rd, 'sz', { val: '20' }, OR); falta(rd, 'color', { val: 'auto' }, OR); falta(pd, 'spacing', { before: '0', after: '0', line: '240', lineRule: 'auto' }, OP); falta(pd, 'jc', { val: 'left' }, OP);
  const mete = (tipo, id, nombre, de, partes) => { const e = D.estilos.createElementNS(W, 'w:style'); val(e, 'type', tipo); val(e, 'customStyle', '1'); val(e, 'styleId', id); const p = (t, v) => { const x = D.estilos.createElementNS(W, 'w:' + t); if (v != null) val(x, 'val', v); e.append(x); }; p('name', nombre); if (de) p('basedOn', de); p('semiHidden'); for (const x of partes) { const c = D.estilos.importNode(x, true); sinTema(c, S); for (const q of todos(c, 'numPr')) q.remove(); e.append(c); } R.append(e); };
  mete('paragraph', PRE + '0', 'Portada base', null, [pd, rd]); for (const id of usa) { const e = por.get(id), t = at(e, 'type') || 'paragraph', b = n(e, 'basedOn'); mete(t, PRE + id, 'Portada ' + (n(e, 'name') || id), b && por.has(b) ? PRE + b : t === 'paragraph' ? PRE + '0' : null, hijos(e).filter(x => /^(pPr|rPr|tblPr|trPr|tcPr|tblStylePr)$/.test(x.localName))); }
  D.zip.poner(D.pq.porTipo(D.parte, 'styles')[0], escribir(D.estilos));
}
/** Pone la portada (ya llena) como primera hoja. Si había otra de Bark, la cambia. */
export function ponerPortada(destino, portada) {
  const D = abrir(destino), S = abrir(portada); quitar(D); let l = hijos(S.cuerpo).filter(e => e.localName !== 'sectPr').map(e => D.doc.importNode(e, true));
  // Fuera: el salto del final, listas, comentarios y marcas. La sección ya empieza hoja.
  while (l.length > 1 && l.at(-1).localName === 'p' && !texto(l.at(-1)).trim() && !todos(l.at(-1), 'drawing').length && !todos(l.at(-1), 'pict').length) l.pop();
  for (const b of l) { for (const t of ['bookmarkStart', 'bookmarkEnd', 'commentRangeStart', 'commentRangeEnd', 'commentReference', 'numPr', 'sectPr', 'proofErr', 'lastRenderedPageBreak']) for (const x of todos(b, t)) x.remove(); for (const x of todos(b, 'br')) if (at(x, 'type') === 'page') x.remove(); sinTema(b, S); }
  let id = 90000 + Math.floor(Math.random() * 9000); for (const b of l) { for (const x of todos(b, 'docPr')) x.setAttribute('id', String(id++)); for (const x of [b, ...b.getElementsByTagName('*')]) for (const a of [...x.attributes]) if (a.namespaceURI === NS.r) { const n = S.pq.porId(S.parte, a.value), u = S.pq.enlace(S.parte, a.value); if (n && /\/media\//.test(n)) { const ext = n.split('.').pop().toLowerCase(); x.setAttributeNS(NS.r, 'r:' + a.localName, D.pq.agregarImagen(D.parte, D.carpeta, S.zip.bytes(n), ext).id); } else if (u && x.localName === 'hyperlink') x.setAttributeNS(NS.r, 'r:id', D.pq.agregarRel(D.parte, 'hyperlink', u, true)); else x.removeAttributeNS(NS.r, a.localName); } }
  traerEstilos(S, D, l); let f = l.at(-1); if (f?.localName !== 'p') { f = D.el('p'); const p = D.el('pPr'); p.append(D.el('pStyle', { val: PRE + '0' }), D.el('spacing', { before: '0', after: '0', line: '20', lineRule: 'exact' })); f.append(p); l.push(f); }
  const o = hijos(S.cuerpo, 'sectPr')[0], sp = D.el('sectPr'); for (const x of hijos(o)) if (/^(pgSz|pgMar|pgBorders|vAlign)$/.test(x.localName)) sp.append(D.doc.importNode(x, true)); if (!hijo(sp, 'pgSz')) { sp.append(D.el('pgSz', { w: '12240', h: '15840' }), D.el('pgMar', { top: '1440', right: '1440', bottom: '1440', left: '1440', header: '720', footer: '720', gutter: '0' })); } let pr = hijo(f, 'pPr'); if (!pr) { pr = D.el('pPr'); f.prepend(pr); } pr.append(sp);
  const ids = todos(D.doc.documentElement, 'bookmarkStart').map(x => +at(x, 'id') || 0), k = String(Math.max(0, ...ids) + 1); pr.after(D.el('bookmarkStart', { id: k, name: MARCA }), D.el('bookmarkEnd', { id: k }));
  const sig = [...todos(D.cuerpo, 'sectPr')][0], t = sig && hijo(sig, 'type'); if (t && at(t, 'val') === 'continuous') t.remove(); D.cuerpo.prepend(...l); return cerrar(D);
}

/** De un Word cualquiera, solo su primera hoja. */
export function primeraHoja(b) {
  const d = abrir(b), l = hijos(d.cuerpo), fin = hijos(d.cuerpo, 'sectPr')[0]; let k = l.length, sec = fin; for (let i = 0; i < l.length; i++) { const e = l[i]; if (e.localName === 'sectPr') break; if (i && ruta(e, 'pPr', 'pageBreakBefore')) { k = i; break; } const s = ruta(e, 'pPr', 'sectPr'); if (s) { s.remove(); sec = s; k = i + 1; break; } const br = todos(e, 'br').find(x => at(x, 'type') === 'page') || i && todos(e, 'lastRenderedPageBreak')[0]; if (br) { if (br.localName === 'br') { const antes = texto(e); br.remove(); k = antes.trim() || todos(e, 'drawing').length ? i + 1 : i; } else k = i; break; } } if (k === l.length || l[k]?.localName === 'sectPr') k = Math.min(k, 30);
  l.slice(k).forEach(e => e.remove()); if (!l.slice(0, k).length) d.cuerpo.append(d.el('p')); if (sec) { for (const x of hijos(sec)) if (/^(headerReference|footerReference|titlePg|type|pgNumType|footnotePr|endnotePr)$/.test(x.localName)) x.remove(); d.cuerpo.append(sec); }
  for (const t of ['commentRangeStart', 'commentRangeEnd', 'commentReference', 'bookmarkStart', 'bookmarkEnd', 'footnoteReference', 'endnoteReference']) for (const x of todos(d.cuerpo, t)) x.remove();
  // Las fotos del resto del documento no se guardan con el modelo.
  const usa = new Set([...d.cuerpo.getElementsByTagName('*')].flatMap(x => [...x.attributes].filter(a => a.namespaceURI === NS.r).map(a => a.value))); for (const r of [...d.pq.relsDe(d.parte).lista]) if (/^(image|header|footer|comments|footnotes|endnotes|chart|package|oleObject|hyperlink)$/.test(r.tipo) && !usa.has(r.id)) { const n = r.externo ? null : d.pq.resolver(d.parte, r.destino); d.pq.quitarRel(d.parte, r.id); if (n && /\/media\//.test(n) && !d.zip.nombres().some(x => x.endsWith('.rels') && d.zip.texto(x).includes(n.split('/').pop()))) d.zip.partes.delete(n); }
  return cerrar(d);
}
/** Los renglones con texto, y cuáles parecen datos que cambian («Materia: Cálculo» → Materia). */
export function renglones(b) {
  const d = abrir(b), r = []; todos(d.cuerpo, 'p').forEach((p, i) => { const t = texto(p).trim(); if (!t || t.length > 200) return; const m = /^([^:{}]{2,28}):\s*(.+)$/.exec(t); r.push(m ? { i, t, nombre: bonito(m[1]), valor: m[2], cambia: true } : /^\{[^{}]+\}$/.test(t) ? { i, t, nombre: t.slice(1, -1), valor: t, cambia: true } : { i, t, nombre: '', valor: t, cambia: false }); }); return r;
}
/** l: [{i, nombre, valor}]: esos valores se vuelven {nombre}. */
export function hacerCampos(b, l) { const d = abrir(b), P = todos(d.cuerpo, 'p'); for (const x of l) { const p = P[x.i], t = texto(p), a = t.lastIndexOf(x.valor); if (a >= 0) cambia(p, a, a + x.valor.length, `{${x.nombre.replace(/[{}\n]/g, '').trim().slice(0, 40)}}`); } return cerrar(d); }

// ------------------------------------------------------------------ diseños para empezar
const c = (t, x = {}, p = {}) => ({ t: 'p', jc: 'center', r: [{ t, ...x }], ...p }), par = (a, b, p = {}) => ({ t: 'p', r: [{ t: a + ': ', b: true }, { t: b }], ...p });
export const DISENOS = [
  { id: 'escolar', nombre: 'Escolar formal', et: ['Escuela'], f: () => armarDocx([c('{UNIVERSIDAD}', { b: true, sz: 18 }, { antes: 20, despues: 6 }), c('{Carrera}', { sz: 14 }, { despues: 110 }), c('{Título}', { b: true, sz: 28, color: '1F3864' }, { despues: 14 }), c('{Tipo de trabajo}', { i: true, sz: 14 }, { despues: 100 }), ...['Materia', 'Docente', 'Alumno', 'Matrícula', 'Grupo'].map(x => par(x, `{${x}}`, { jc: 'center', despues: 8 })), c('{Lugar y fecha}', { sz: 12 }, { antes: 70 })], { estilo: 'clasico', simple: true }) },
  { id: 'equipo', nombre: 'Trabajo en equipo', et: ['Escuela'], f: () => armarDocx([c('{Universidad}', { b: true, sz: 16, color: '0B2B3C' }, { antes: 6, despues: 4 }), c('{Carrera}', { sz: 12, color: '5A6570' }, { despues: 90 }), c('{Título}', { b: true, sz: 30, color: '0E7C86' }, { despues: 80 }), c('Integrantes', { b: true, sz: 13, color: '0E7C86' }, { despues: 6 }), c('{Integrantes}', { sz: 13 }, { despues: 50 }), par('Materia', '{Materia}', { jc: 'center', despues: 6 }), par('Docente', '{Docente}', { jc: 'center', despues: 6 }), par('Grupo', '{Grupo}', { jc: 'center', despues: 40 }), c('{Fecha}', { sz: 12, color: '5A6570' })], { estilo: 'oceano', simple: true }) },
  ...[['moderna', 'Moderna azul', 'oceano', ['Escuela']], ['noche', 'Moderna morada', 'noche', ['Escuela']], ['coral', 'Moderna naranja', 'coral', ['Escuela']]].map(([id, nombre, estilo, et]) => ({ id, nombre, et, f: () => armarDocx([{ t: 'portada', rotulo: '{Materia}', titulo: '{Título}', sub: '{Subtítulo}', datos: ['{Nombre}', '{Grupo}', '{Docente}', '{Fecha}'] }], { estilo }) })),
  { id: 'empresa', nombre: 'Propuesta de negocio', et: ['Trabajo'], f: () => armarDocx([{ t: 'portada', rotulo: '{Empresa}', titulo: '{Título}', sub: 'Preparado para {Cliente}', datos: ['{Contacto}', '{Fecha}'] }], { estilo: 'grafito' }) },
  { id: 'sencilla', nombre: 'Sencilla', et: ['General'], f: () => armarDocx([{ t: 'p', r: [{ t: '{Título}', b: true, sz: 36, color: '1A1B1E' }], antes: 200, despues: 10 }, { t: 'p', r: [{ t: '{Subtítulo}', sz: 16, color: '5A6570' }], despues: 220 }, { t: 'p', r: [{ t: '{Nombre}', b: true, sz: 13 }], despues: 2 }, { t: 'p', r: [{ t: '{Fecha}', sz: 12, color: '5A6570' }] }], { estilo: 'grafito', simple: true }) },
];

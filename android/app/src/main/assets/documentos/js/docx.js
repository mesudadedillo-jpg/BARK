/* Word (.docx, .docm, .dotx). Lee el XML original, lo muestra como texto editable y al guardar
   cambia solo los párrafos tocados. Macros, comentarios, campos y lo que no se entiende se conservan sin ejecutarse. */
import { Zip } from './zip.js';
import { leer, escribir, hijo, hijos, ruta, todos, at, num, si, enOrden, quitarHijo, trozo, Paquete, Tema, NS, matiz, familia, alto, claro, esc } from './xml.js';
import { firma, trozos, jf, jpf, VACIO } from './editor.js';
import { forma, imagen, geometria, EMU } from './dibujo.js';
import { grafica } from './graficas.js';

const RPR = 'rStyle rFonts b bCs i iCs caps smallCaps strike dstrike outline shadow emboss imprint noProof snapToGrid vanish webHidden color spacing w kern position sz szCs highlight u effect bdr shd fitText vertAlign rtl cs em lang eastAsianLayout specVanish oMath'.split(' ');
const PPR = 'pStyle keepNext keepLines pageBreakBefore framePr widowControl numPr suppressLineNumbers pBdr shd tabs suppressAutoHyphens kinsoku wordWrap overflowPunct topLinePunct autoSpaceDE autoSpaceDN bidi adjustRightInd snapToGrid spacing ind contextualSpacing mirrorIndents suppressOverlap jc textDirection textAlignment textboxTightWrap outlineLvl divId cnfStyle rPr sectPr pPrChange'.split(' ');
const MARCADOR = { black: '000000', blue: '0000FF', cyan: '00FFFF', green: '00FF00', magenta: 'FF00FF', red: 'FF0000', yellow: 'FFFF00', white: 'FFFFFF', darkBlue: '00008B', darkCyan: '008B8B', darkGreen: '006400', darkMagenta: '800080', darkRed: '8B0000', darkYellow: '808000', darkGray: 'A9A9A9', lightGray: 'D3D3D3' };
const SIMBOLO = { F0B7: '•', F0A7: '▪', F0D8: '➢', F0FC: '✓', F0A8: '◻', F06F: 'o', F076: '❖', F0E0: '→', F02D: '-', F0B0: '°', F0D7: '×', F0B1: '±', F0A3: '≤', F0B3: '≥', F0FE: '☑' };
const tw = v => parseFloat(v) / 20;
const pt = v => Math.round(v * 100) / 100 + 'pt';
const E = (t, c, s) => { const e = document.createElement(t); if (c) e.className = c; if (s) e.style.cssText = s; return e; };
const mezcla = (...o) => { const r = {}; for (const x of o) if (x) for (const k in x) if (x[k] !== undefined) r[k] = k === 'ind' && r.ind ? { ...r.ind, ...x.ind } : k === 'bordes' && r.bordes ? { ...r.bordes, ...x.bordes } : x[k]; return r; };
const romano = n => { let s = ''; for (const [v, t] of [[1000, 'm'], [900, 'cm'], [500, 'd'], [400, 'cd'], [100, 'c'], [90, 'xc'], [50, 'l'], [40, 'xl'], [10, 'x'], [9, 'ix'], [5, 'v'], [4, 'iv'], [1, 'i']]) while (n >= v) { s += t; n -= v; } return s; };
const letra = n => { let s = ''; for (const c = String.fromCharCode(97 + (n - 1) % 26), k = Math.ceil(n / 26); s.length < k;) s += c; return s; };
const cuenta = (n, f) => ({ decimal: n, decimalZero: String(n).padStart(2, '0'), lowerLetter: letra(n), upperLetter: letra(n).toUpperCase(), lowerRoman: romano(n), upperRoman: romano(n).toUpperCase(), ordinal: n + '.º', none: '' })[f] ?? n;
const ESTRUCTURA = new Set(['bookmarkStart', 'bookmarkEnd', 'commentRangeStart', 'commentRangeEnd', 'proofErr', 'permStart', 'permEnd', 'moveFromRangeStart', 'moveFromRangeEnd', 'moveToRangeStart', 'moveToRangeEnd', 'fldChar', 'instrText', 'delInstrText', 'commentReference', 'annotationRef', 'softHyphen', 'customXmlInsRangeStart', 'customXmlInsRangeEnd', 'customXmlDelRangeStart', 'customXmlDelRangeEnd']);
const ENVUELVE = new Set(['hyperlink', 'ins', 'moveTo', 'smartTag', 'sdt', 'fldSimple', 'bdo', 'dir', 'customXml']);

export class Docx {
  constructor(bytes) {
    this.zip = Zip.abrir(bytes); this.original = bytes instanceof Zip ? bytes.fuente : bytes; this.pq = new Paquete(this.zip);
    this.parte = this.pq.porTipo('', 'officeDocument')[0] || this.zip.real('word/document.xml'); if (!this.parte) throw new Error('El archivo no tiene un documento de Word adentro.');
    this.carpeta = this.parte.split('/')[0]; this.doc = this.pq.xml(this.parte); this.W = this.doc.documentElement.namespaceURI; this.cuerpo = hijo(this.doc.documentElement, 'body'); if (!this.cuerpo) throw new Error('El documento de Word está dañado: no tiene contenido.');
    const uno = t => this.pq.porTipo(this.parte, t)[0];
    this.estilos = this.pq.xml(uno('styles')); this.pNum = uno('numbering'); this.numeracion = this.pq.xml(this.pNum); this.tema = new Tema(this.pq.xml(uno('theme'))); this.ajustes = this.pq.xml(uno('settings')); this.pNotas = uno('footnotes'); this.pFinales = uno('endnotes');
    this.nodos = new Map(); this.firmas = new Map(); this.sig = 1; this.zonas = []; this.cache = new Map(); this.leerEstilos(); this.leerNumeros(); this.avisos = [];
    if (this.zip.nombres().some(n => /vbaProject\.bin$/i.test(n))) this.avisos.push('Trae macros. Bark no las ejecuta; se quedan dentro del archivo.');
    if (todos(this.cuerpo, 'ins').length + todos(this.cuerpo, 'del').length) this.avisos.push('Trae cambios marcados (control de cambios). Los verás en color, y se conservan.');
    if (hijo(this.ajustes?.documentElement, 'documentProtection')) this.avisos.push('Quien lo hizo pidió limitar la edición de este documento.');
    this.pdt = tw(at(hijo(this.ajustes?.documentElement, 'defaultTabStop'), 'val') || 720);
  }
  reg(n) { const id = String(this.sig++); this.nodos.set(id, n); return id; }
  el(n, a = {}) { const e = this.doc.createElementNS(this.W, 'w:' + n); for (const k in a) if (a[k] != null) e.setAttributeNS(this.W, 'w:' + k, a[k]); return e; }

  // ------------------------------------------------------------ propiedades
  colorW(e, pref = '') { if (!e) return undefined; const t = at(e, pref ? pref + 'Color' : 'themeColor'); if (t && t !== 'none') { let h = this.tema.c[{ text1: 'dk1', background1: 'lt1', text2: 'dk2', background2: 'lt2', dark1: 'dk1', light1: 'lt1', dark2: 'dk2', light2: 'lt2', hyperlink: 'hlink', followedHyperlink: 'folHlink' }[t] || t]; if (h) { const ti = at(e, pref ? pref + 'Tint' : 'themeTint'), sh = at(e, pref ? pref + 'Shade' : 'themeShade'); if (ti) h = matiz(h, 1 - parseInt(ti, 16) / 255); if (sh) h = matiz(h, parseInt(sh, 16) / 255 - 1); return h; } } const v = at(e, pref ? pref.replace('theme', '').toLowerCase() || 'fill' : 'val'); return !v ? undefined : v === 'auto' ? 'auto' : /^[0-9a-f]{6}$/i.test(v) ? v.toUpperCase() : undefined; }
  sombra(e) { if (!e) return undefined; const f = this.colorW(e, 'themeFill') ?? at(e, 'fill'), v = at(e, 'val'), p = /^pct(\d+)/.exec(v || ''); if (p && f) return f === 'auto' ? matiz('000000', 1 - p[1] / 100) : f; return !f || f === 'auto' ? null : f; }
  leerR(r) {
    if (!r) return null; const o = {}, h = n => hijo(r, n), f = h('rFonts');
    if (h('rStyle')) o.estilo = at(h('rStyle'), 'val'); if (f) { const t = this.tema.fuente(at(f, 'asciiTheme') || at(f, 'hAnsiTheme')) || at(f, 'ascii') || at(f, 'hAnsi'); if (t) o.font = t; }
    for (const [k, n] of [['b', 'b'], ['i', 'i'], ['caps', 'caps'], ['small', 'smallCaps'], ['vanish', 'vanish']]) if (h(n)) o[k] = si(h(n)); if (h('strike') || h('dstrike')) o.s = !!(si(h('strike')) || si(h('dstrike')));
    if (h('u')) { const v = at(h('u'), 'val'); o.u = v && v !== 'none' ? ({ double: 'double', dotted: 'dotted', dash: 'dashed', wave: 'wavy' }[v] || 'solid') : false; }
    if (h('color')) o.color = this.colorW(h('color')); if (h('sz')) o.sz = num(h('sz'), 'val') / 2; if (h('highlight')) o.hl = MARCADOR[at(h('highlight'), 'val')] || null; else if (h('shd')) o.hl = this.sombra(h('shd'));
    if (h('vertAlign')) o.va = { superscript: 'super', subscript: 'sub' }[at(h('vertAlign'), 'val')] || null; if (h('spacing')) o.esp = tw(at(h('spacing'), 'val')); if (h('position')) o.sube = num(h('position'), 'val') / 2; if (h('bdr') && at(h('bdr'), 'val') !== 'none') o.caja = this.borde(h('bdr'));
    return o;
  }
  borde(b) { if (!b) return undefined; const v = at(b, 'val'); if (!v || v === 'nil' || v === 'none') return 'none'; const c = this.colorW(b), g = Math.max(.5, num(b, 'sz', 4) / 8); return `${pt(g)} ${{ double: 'double', dotted: 'dotted', dashed: 'dashed', dashSmallGap: 'dashed', dotDash: 'dashed' }[v] || 'solid'} #${!c || c === 'auto' ? '000000' : c}`; }
  bordes(e) { if (!e) return undefined; const r = {}; for (const [n, k] of [['top', 'top'], ['left', 'left'], ['start', 'left'], ['bottom', 'bottom'], ['right', 'right'], ['end', 'right'], ['insideH', 'h'], ['insideV', 'v'], ['between', 'entre']]) { const b = hijo(e, n); if (b) { r[k] = this.borde(b); if (at(b, 'space')) r[k + 'E'] = num(b, 'space'); } } return r; }
  leerP(p) {
    if (!p) return null; const o = {}, h = n => hijo(p, n);
    if (h('pStyle')) o.estilo = at(h('pStyle'), 'val'); if (h('jc')) o.jc = { start: 'left', end: 'right', both: 'justify', distribute: 'justify' }[at(h('jc'), 'val')] || at(h('jc'), 'val');
    const d = h('ind'); if (d) { const i = {}; const l = at(d, 'left') ?? at(d, 'start'), r = at(d, 'right') ?? at(d, 'end'); if (l != null) i.l = tw(l); if (r != null) i.r = tw(r); if (at(d, 'hanging') != null) i.f = -tw(at(d, 'hanging')); else if (at(d, 'firstLine') != null) i.f = tw(at(d, 'firstLine')); o.ind = i; }
    const s = h('spacing'); if (s) { if (at(s, 'before') != null) o.antes = tw(at(s, 'before')); if (at(s, 'after') != null) o.despues = tw(at(s, 'after')); if (at(s, 'beforeAutospacing') === '1') o.antes = 14; if (at(s, 'afterAutospacing') === '1') o.despues = 14; if (at(s, 'line') != null) o.linea = { v: num(s, 'line'), r: at(s, 'lineRule') || 'auto' }; }
    const n = h('numPr'); if (n) { if (hijo(n, 'numId')) o.num = at(hijo(n, 'numId'), 'val'); if (hijo(n, 'ilvl')) o.nivel = num(hijo(n, 'ilvl'), 'val'); }
    if (h('shd')) o.shd = this.sombra(h('shd')); if (h('pBdr')) o.bordes = this.bordes(h('pBdr')); for (const [k, x] of [['kn', 'keepNext'], ['kl', 'keepLines'], ['salto', 'pageBreakBefore'], ['ctx', 'contextualSpacing'], ['bidi', 'bidi']]) if (h(x)) o[k] = si(h(x));
    if (h('tabs')) o.tabs = hijos(h('tabs')).map(t => ({ p: tw(at(t, 'pos')), t: at(t, 'val'), l: at(t, 'leader') })); if (h('outlineLvl')) o.nivelT = num(h('outlineLvl'), 'val'); return o;
  }

  // ------------------------------------------------------------ estilos y listas
  leerEstilos() {
    this.est = new Map(); const r = this.estilos?.documentElement, d = hijo(r, 'docDefaults'); this.defR = { font: 'Times New Roman', sz: 10, ...this.leerR(ruta(d, 'rPrDefault', 'rPr')) }; this.defP = { antes: 0, despues: 0, ...this.leerP(ruta(d, 'pPrDefault', 'pPr')) };
    for (const s of hijos(r, 'style')) { const id = at(s, 'styleId'), o = { id, x: s, tipo: at(s, 'type'), def: at(s, 'default') === '1', nombre: at(hijo(s, 'name'), 'val') || id, base: at(hijo(s, 'basedOn'), 'val'), sig: at(hijo(s, 'next'), 'val'), q: !!hijo(s, 'qFormat'), r: this.leerR(hijo(s, 'rPr')), p: this.leerP(hijo(s, 'pPr')) }; this.est.set(id, o); if (o.def && o.tipo === 'paragraph') this.normal = id; if (o.def && o.tipo === 'table') this.tablaNormal = id; }
  }
  cadena(id) { const l = []; for (let e = this.est.get(id), k = 0; e && k < 20; e = this.est.get(e.base), k++) l.unshift(e); return l; }
  estiloP(id) { id = this.est.has(id) ? id : this.normal; if (!this.cache.has(id)) { const c = this.cadena(id); this.cache.set(id, { r: mezcla(...c.map(e => e.r)), p: mezcla(...c.map(e => e.p)) }); } return this.cache.get(id); }
  estiloR(id) { const k = 'r:' + id; if (!this.cache.has(k)) this.cache.set(k, mezcla(...this.cadena(id).map(e => e.r))); return this.cache.get(k); }
  listaEstilos() { const N = { Normal: 'Normal', 'heading 1': 'Título 1', 'heading 2': 'Título 2', 'heading 3': 'Título 3', 'heading 4': 'Título 4', Title: 'Título del documento', Subtitle: 'Subtítulo', Quote: 'Cita', 'Intense Quote': 'Cita destacada', 'List Paragraph': 'Párrafo de lista', 'No Spacing': 'Sin espacio' }; return [...this.est.values()].filter(e => e.tipo === 'paragraph' && (e.q || e.def)).map(e => ({ id: e.id, nombre: N[e.nombre] || e.nombre })).slice(0, 24); }
  leerNumeros() {
    this.abs = new Map(); this.nums = new Map(); const r = this.numeracion?.documentElement; if (!r) return;
    const nivel = l => ({ ini: num(hijo(l, 'start'), 'val', 1), fmt: at(hijo(l, 'numFmt') || ruta(l, 'AlternateContent', 'Fallback', 'numFmt'), 'val') || 'decimal', t: at(hijo(l, 'lvlText'), 'val') ?? '', suf: at(hijo(l, 'suff'), 'val') || 'tab', p: this.leerP(hijo(l, 'pPr')), r: this.leerR(hijo(l, 'rPr')), f: at(ruta(l, 'rPr', 'rFonts'), 'ascii') || '', legal: !!hijo(l, 'isLgl'), reinicia: hijo(l, 'lvlRestart') ? num(hijo(l, 'lvlRestart'), 'val') : null });
    for (const a of hijos(r, 'abstractNum')) { const m = []; for (const l of hijos(a, 'lvl')) m[num(l, 'ilvl')] = nivel(l); this.abs.set(at(a, 'abstractNumId'), { m, enlace: at(hijo(a, 'numStyleLink'), 'val') }); }
    for (const n of hijos(r, 'num')) { const o = { a: at(hijo(n, 'abstractNumId'), 'val'), ini: {}, niv: {} }; for (const v of hijos(n, 'lvlOverride')) { const i = num(v, 'ilvl'); if (hijo(v, 'startOverride')) o.ini[i] = num(hijo(v, 'startOverride'), 'val'); if (hijo(v, 'lvl')) o.niv[i] = nivel(hijo(v, 'lvl')); } this.nums.set(at(n, 'numId'), o); }
  }
  nivelDe(id, i) { const n = this.nums.get(String(id)); if (!n) return null; let a = this.abs.get(n.a); if (a && !a.m.length && a.enlace) { const x = this.est.get(a.enlace)?.p?.num; a = this.abs.get(this.nums.get(x)?.a) || a; } return n.niv[i] || a?.m[i] || null; }

  /** Propiedades finales de un párrafo: defecto → tabla → estilo → lista → directo. */
  efectivo(pPr, ctx) {
    const d = this.leerP(pPr) || {}, e = this.estiloP(d.estilo), base = mezcla(this.defP, ctx?.p, e.p), n = d.num ?? base.num, i = d.nivel ?? (d.num != null ? 0 : base.nivel) ?? 0, l = n && n !== '0' ? this.nivelDe(n, i) : null;
    const p = d.num != null ? mezcla(base, l?.p, d) : l ? mezcla(this.defP, ctx?.p, l.p, e.p, d) : mezcla(base, d); if (d.num === '0' && !d.ind && base.num) p.ind = { l: 0, f: 0 };
    p.num = l ? n : null; p.nivel = i; return { p, r: mezcla(this.defR, ctx?.r, e.r), l };
  }
  cssR(o, base) {
    let s = ''; if (o.font) s += `font-family:${familia(o.font)};`; if (o.sz) s += `font-size:${pt(o.va ? o.sz * .65 : o.sz)};`; else if (o.va) s += 'font-size:65%;'; if (o.b != null) s += `font-weight:${o.b ? 700 : 400};`; if (o.i != null) s += `font-style:${o.i ? 'italic' : 'normal'};`;
    if (o.color) s += `color:${o.color === 'auto' ? (base ? '#000' : 'inherit') : '#' + o.color};`; if (o.u || o.s) s += `text-decoration:${[o.u && 'underline', o.s && 'line-through'].filter(Boolean).join(' ')}${o.u && o.u !== 'solid' && o.u !== true ? ' ' + o.u : ''};`; else if ((o.u === false || o.s === false) && !base) s += 'text-decoration:none;display:inline-block;'.slice(0, 21);
    if (o.hl) s += `background:#${o.hl};`; else if (o.hl === null && !base) s += 'background:none;'; if (o.va) s += `vertical-align:${o.va};line-height:0;`; else if (o.va === null && !base) s += 'vertical-align:baseline;'; if (o.caps) s += 'text-transform:uppercase;'; else if (o.caps === false) s += 'text-transform:none;'; if (o.small) s += 'font-variant:small-caps;'; if (o.esp) s += `letter-spacing:${pt(o.esp)};`; if (o.vanish) s += 'display:none;'; if (o.sube) s += `position:relative;top:${pt(-o.sube)};`; if (o.caja) s += `border:${o.caja};`; return s;
  }
  cssP({ p, r }) {
    let s = this.cssR(r, true), f = alto(r.font), i = p.ind || {}; const caja = p.shd || p.bordes && Object.keys(p.bordes).length;
    s += p.jc ? `text-align:${p.jc};` : ''; s += `margin:${caja ? pt(p.antes || 0) : 0} ${pt(i.r || 0)} ${pt(p.despues || 0)} ${pt(i.l || 0)};padding-top:${caja ? 0 : pt(p.antes || 0)};text-indent:${pt(i.f || 0)};`;
    s += p.linea ? (p.linea.r === 'auto' ? `line-height:${(p.linea.v / 240 * f).toFixed(3)};` : `line-height:${p.linea.r === 'atLeast' ? `max(${pt(tw(p.linea.v))},${f}em)` : pt(tw(p.linea.v))};`) : `line-height:${f};`;
    if (p.shd) s += `background:#${p.shd};`; if (p.bordes) for (const k of ['top', 'left', 'bottom', 'right']) if (p.bordes[k] && p.bordes[k] !== 'none') s += `border-${k}:${p.bordes[k]};padding-${k}:${pt(p.bordes[k + 'E'] || 1)};`; if (p.bidi) s += 'direction:rtl;'; return s;
  }

  // ------------------------------------------------------------ mostrar
  /** Arma las zonas editables dentro de [cont]. */
  render(cont) {
    cont.textContent = ''; this.zonas = []; this.campos = [];
    const secs = [...todos(this.cuerpo, 'sectPr').filter(s => s.parentNode.localName === 'pPr' && this.enCuerpo(s)), ...hijos(this.cuerpo, 'sectPr')]; this.secciones = secs.map(s => this.seccion(s)); if (!this.secciones.length) this.secciones = [this.seccion(null)];
    let ant = {}; for (const s of this.secciones) { for (const k of ['enc', 'pie']) for (const t of ['default', 'first', 'even']) s[k][t] ??= ant[k]?.[t]; ant = s; }
    const partes = new Map(); for (const s of this.secciones) for (const k of ['enc', 'pie']) for (const t of ['default', 'first', 'even']) { const n = s[k][t]; if (n && !partes.has(n) && (t !== 'first' || s.primera) && (t !== 'even' || this.pares)) partes.set(n, { k, t }); }
    const zona = (clase, parte, xml, rot) => { const z = E('div', 'zona ' + clase); z.dataset.zona = clase; this.bloques(z, xml, { parte }); z.dataset.rotulo = rot || ''; const o = { el: z, parte, xml, clase, inicial: firma(z) }; this.zonas.push(o); return z; };
    const T = { default: '', first: ' de la primera página', even: ' de páginas pares' };
    for (const [n, { k, t }] of partes) if (k === 'enc') cont.append(zona('enc', n, this.pq.xml(n).documentElement, 'Encabezado' + T[t]));
    cont.append(zona('cuerpo', this.parte, this.cuerpo));
    for (const [p, rot] of [[this.pNotas, 'Nota'], [this.pFinales, 'Nota final']]) { const x = this.pq.xml(p); if (!x) continue; let k = 0; for (const f of hijos(x.documentElement)) { if (at(f, 'type') && at(f, 'type') !== 'normal') continue; const z = zona('nota', p, f, rot + ' ' + (++k)); z.dataset.nota = (p === this.pNotas ? 'f' : 'e') + at(f, 'id'); cont.append(z); } }
    for (const [n, { k, t }] of partes) if (k === 'pie') cont.append(zona('pie', n, this.pq.xml(n).documentElement, 'Pie de página' + T[t]));
    for (const z of this.zonas) this.refrescar(z.el); return this.zonas.map(z => z.el);
  }
  enCuerpo(s) { let p = s.parentNode.parentNode; return p?.parentNode === this.cuerpo || !p?.closest?.('txbxContent'); }
  get pares() { return si(hijo(this.ajustes?.documentElement, 'evenAndOddHeaders')); }
  seccion(s) {
    const z = hijo(s, 'pgSz'), m = hijo(s, 'pgMar'), c = hijo(s, 'cols'), o = { w: tw(at(z, 'w') || 12240), h: tw(at(z, 'h') || 15840), mt: Math.abs(tw(at(m, 'top') || 1440)), mr: tw(at(m, 'right') || 1440), mb: Math.abs(tw(at(m, 'bottom') || 1440)), ml: tw(at(m, 'left') || 1440), hd: tw(at(m, 'header') || 720), ft: tw(at(m, 'footer') || 720), cols: num(c, 'num', 1), sep: tw(at(c, 'space') || 720), primera: si(hijo(s, 'titlePg')), tipo: at(hijo(s, 'type'), 'val') || 'nextPage', ini: at(hijo(s, 'pgNumType'), 'start'), enc: {}, pie: {}, xml: s };
    for (const [n, k] of [['headerReference', 'enc'], ['footerReference', 'pie']]) for (const r of hijos(s, n)) o[k][at(r, 'type') || 'default'] = this.pq.porId(this.parte, at(r, 'id')); return o;
  }
  bloques(cont, xml, ctx) {
    for (const e of hijos(xml)) switch (e.localName) {
      case 'p': cont.append(this.parrafo(e, ctx)); break; case 'tbl': cont.append(this.tabla(e, ctx)); break;
      case 'sdt': case 'customXml': case 'ins': case 'moveTo': { const d = E('div', 'grupo'); d.dataset.b = this.reg(e); this.bloques(d, e.localName === 'sdt' ? hijo(e, 'sdtContent') : e, ctx); cont.append(d); break; }
      case 'sectPr': case 'tcPr': case 'trPr': case 'sdtPr': case 'sdtEndPr': case 'customXmlPr': break;
      default: { const x = E('i', 'bloque'); x.dataset.x = this.reg(e); x.contentEditable = 'false'; if (ESTRUCTURA.has(e.localName) || e.localName === 'del' || e.localName === 'moveFrom') x.hidden = true; else x.textContent = e.localName === 'altChunk' ? 'Documento incrustado (se conserva)' : 'Contenido que se conserva'; cont.append(x); }
    }
  }
  parrafo(e, ctx) {
    const d = E('div', 'p'), id = this.reg(e); d.dataset.p = id; if (ctx?.tabla) d._ctx = ctx.tabla; const pPr = hijo(e, 'pPr'); if (ctx?.tabla) this.ctxT ??= new Map(), this.ctxT.set(id, ctx.tabla);
    this.linea(d, e, { ...ctx }); if (!d.textContent && !d.querySelector('img,svg,[data-x]:not([hidden])')) d.append(E('br')); const s = hijo(pPr, 'sectPr'); if (s) d.dataset.sect = '1';
    this.pintarP(d); this.firmas.set(id, firma(d)); return d;
  }
  linea(d, xml, ctx) {
    for (const e of hijos(xml)) {
      const n = e.localName; if (n === 'pPr' || /Pr$/.test(n)) continue;
      if (n === 'r') { this.trozo(d, e, ctx); continue; }
      if (ENVUELVE.has(n)) {
        const w = E('span', n === 'hyperlink' ? 'enlace' : n === 'ins' || n === 'moveTo' ? 'agregado' : ''); w.dataset.w = this.reg(e); if (n === 'hyperlink') { const u = this.pq.enlace(ctx.parte, at(e, 'id')); if (u) w.dataset.url = u; } if (n === 'fldSimple') { const c = /^\s*(PAGE|NUMPAGES|SECTIONPAGES)\b/i.exec(at(e, 'instr') || ''); if (c) w.dataset.campo = c[1].toUpperCase(); }
        this.linea(w, n === 'sdt' ? hijo(e, 'sdtContent') : e, ctx); d.append(w); continue;
      }
      const x = E('span'); x.dataset.x = this.reg(e); x.contentEditable = 'false';
      if (n === 'del' || n === 'moveFrom') { x.className = 'quitado'; x.textContent = [...todos(e, 'delText'), ...todos(e, 't')].map(t => t.textContent).join(''); } else if (n === 'oMath' || n === 'oMathPara') { x.className = 'formula'; x.textContent = mate(e); } else x.hidden = true; d.append(x);
    }
  }
  trozo(d, r, ctx) {
    const s = E('span'), id = this.reg(r); s.dataset.r = id; let visible = false;
    for (const e of hijos(r)) {
      const n = e.localName, x = E('span'); let v = true;
      if (n === 'rPr' || n === 'lastRenderedPageBreak') continue; if (n === 't') { s.append(e.textContent.replace(/[\r\n]+/g, ' ')); visible = true; continue; }
      if (n === 'br' && at(e, 'type') !== 'page' && at(e, 'type') !== 'column' || n === 'cr') { const b = E('br'); b.dataset.x = this.reg(e); s.append(b); visible = true; continue; }
      x.dataset.x = this.reg(e); x.contentEditable = 'false';
      if (n === 'tab' || n === 'ptab') { x.className = 'tab'; x.textContent = '\u2003'; } else if (n === 'br') { x.className = 'salto'; x.dataset.salto = at(e, 'type'); x.textContent = 'Salto de página'; } else if (n === 'noBreakHyphen') x.textContent = '-'; else if (n === 'sym') x.textContent = SIMBOLO[(at(e, 'char') || '').toUpperCase()] || String.fromCharCode(parseInt(at(e, 'char') || '25A1', 16) & 0xFFFF);
      else if (n === 'footnoteReference' || n === 'endnoteReference') { x.className = 'nota-ref'; x.dataset.ref = (n[0] === 'f' ? 'f' : 'e') + at(e, 'id'); x.textContent = '*'; } else if (n === 'footnoteRef' || n === 'endnoteRef') { x.className = 'nota-ref'; x.dataset.propia = '1'; x.textContent = '*'; }
      else if (n === 'drawing' || n === 'pict' || n === 'object' || n === 'AlternateContent') { try { this.dibujo(x, e, ctx); } catch { x.className = 'sin-imagen'; x.textContent = 'Dibujo que se conserva'; } }
      else if (n === 'pgNum') x.dataset.campo = 'PAGE';
      else {
        v = false; x.hidden = true;
        if (n === 'fldChar') { const t = at(e, 'fldCharType'), c = this.campos[this.campos.length - 1]; if (t === 'begin') this.campos.push({ i: '', f: 0 }); else if (t === 'separate' && c) c.f = 1; else if (t === 'end' && c) { this.campos.pop(); const m = /^\s*(PAGE|NUMPAGES)\b/i.exec(c.i); if (m && !c.puesto) { x.hidden = false; x.dataset.campo = m[1].toUpperCase(); x.textContent = '1'; v = true; } } }
        if (n === 'instrText') { const c = this.campos[this.campos.length - 1]; if (c) c.i += e.textContent; }
      }
      visible ||= v; s.append(x);
    }
    const c = this.campos[this.campos.length - 1]; if (c?.f && s.textContent && !c.puesto) { const m = /^\s*(PAGE|NUMPAGES)\b/i.exec(c.i); if (m) { s.dataset.campo = m[1].toUpperCase(); c.puesto = 1; } }
    if (!visible) s.hidden = !s.textContent; this.pintarR(s); this.firmas.set(id, firma(s)); d.append(s);
  }

  // ------------------------------------------------------------ pintar (lo usa el editor)
  rPrDe(s) { const o = this.nodos.get(s.dataset.r), f = jf(s); let r = hijo(o, 'rPr')?.cloneNode(true) || null; if (!o && !r) r = this.plantilla(s)?.cloneNode(true) || null; if (Object.keys(f).length) r = this.aplicarR(r || this.el('rPr'), f); return r; }
  plantilla(s) { const p = s.closest?.('.p'); let h = s.previousElementSibling; while (h && !h.dataset?.r) h = h.previousElementSibling; const o = this.nodos.get(h?.dataset.r) || this.nodos.get(p?.querySelector('[data-r]')?.dataset.r); if (o) return hijo(o, 'rPr'); const m = ruta(this.nodos.get(p?.dataset.p), 'pPr', 'rPr')?.cloneNode(true); if (m) for (const c of hijos(m)) if (!RPR.includes(c.localName)) c.remove(); return m || null; }
  pintarR(s) { const o = this.leerR(this.rPrDe(s)) || {}; s.style.cssText = this.cssR(mezcla(o.estilo ? this.estiloR(o.estilo) : null, o)); }
  pPrDe(d) { const o = this.nodos.get(d.dataset.p), f = jpf(d), p = hijo(o, 'pPr')?.cloneNode(true) || null; return Object.keys(f).length ? this.aplicarP(p || this.el('pPr'), f) : p; }
  pintarP(d) {
    const e = this.efectivo(this.pPrDe(d), this.ctxT?.get(d.dataset.p)); d.style.cssText = this.cssP(e); const { p, l } = e; for (const k of ['num', 'marca', 'kn', 'kl', 'salto', 'ctx', 'nivelt', 'tipo']) delete d.dataset[k];
    if (l) { d.dataset.num = p.num + ':' + p.nivel; d.dataset.tipo = l.fmt === 'bullet' ? 'v' : 'n'; const r = mezcla({ color: e.r.color }, l.r), S = /symbol|wingdings|webdings/i.test(l.f); d.style.setProperty('--ma', pt(Math.max(-(p.ind?.f || 0), 0))); d.style.setProperty('--mf', S ? '"Liberation Sans",sans-serif' : r.font ? familia(r.font) : 'inherit'); d.style.setProperty('--mc', r.color && r.color !== 'auto' ? '#' + r.color : 'inherit'); d.style.setProperty('--mb', r.b != null ? (r.b ? 700 : 400) : 'inherit'); d.style.setProperty('--mt', r.sz ? pt(r.sz) : 'inherit'); }
    if (p.kn) d.dataset.kn = 1; if (p.kl) d.dataset.kl = 1; if (p.salto) d.dataset.salto = 1; if (p.ctx) d.dataset.ctx = this.leerP(this.pPrDe(d))?.estilo || 'n'; if (p.nivelT != null && p.nivelT < 9) d.dataset.nivelt = p.nivelT; d._tabs = p.tabs; if (p.tabs) d.dataset.tabs = JSON.stringify(p.tabs); else delete d.dataset.tabs;
  }
  estiloDe(d) { return this.leerP(this.pPrDe(d))?.estilo || this.normal; }
  /** Números de lista, notas y espacios entre párrafos iguales: se recalculan tras cada cambio. */
  refrescar(z) {
    const cu = new Map();
    for (const d of z.querySelectorAll('.p')) {
      const c = d.dataset.ctx; if (c) { const s = d.nextElementSibling, a = d.previousElementSibling; d.classList.toggle('pega-abajo', s?.dataset.ctx === c); d.classList.toggle('pega-arriba', a?.dataset.ctx === c); }
      const k = d.dataset.num; if (!k) { if (d.dataset.marca) delete d.dataset.marca; continue; }
      const [n, i0] = k.split(':'), i = +i0, l = this.nivelDe(n, i), o = this.nums.get(n); if (!l || !o) continue;
      let q = cu.get(o.a); if (!q) cu.set(o.a, q = { v: [], ini: new Set() }); if (!q.ini.has(n)) { q.ini.add(n); for (const x in o.ini) { q.v[x] = o.ini[x] - 1; q['f' + x] = 1; } }
      for (let x = 0; x < i; x++) q.v[x] ??= this.nivelDe(n, x)?.ini ?? 1; q.v[i] = q.v[i] == null ? l.ini : q.v[i] + 1; q.v.length = Math.min(q.v.length, i + 1);
      let t = l.fmt === 'bullet' ? [...l.t].map(ch => { const h = ch.charCodeAt(0).toString(16).toUpperCase(); return SIMBOLO[h] || (/symbol|wingdings/i.test(l.f) ? { '·': '•', '§': '▪', 'Ø': '➢', 'ü': '✓', 'q': '❑', 'v': '❖' }[ch] : null) || (h[0] === 'F' && h.length === 4 ? '•' : ch); }).join('') : l.t.replace(/%(\d)/g, (_, x) => cuenta(q.v[x - 1] ?? 1, l.legal ? 'decimal' : (this.nivelDe(n, x - 1)?.fmt || 'decimal')));
      t += l.suf === 'space' ? ' ' : ''; if (d.dataset.marca !== t) d.dataset.marca = t || VACIO;
    }
    let f = 0, e = 0; for (const x of z.querySelectorAll('[data-ref]')) { const t = x.dataset.ref[0] === 'f' ? String(++f) : romano(++e); if (x.textContent !== t) x.textContent = t; const nz = this.zonas.find(o => o.el.dataset.nota === x.dataset.ref); nz?.el.querySelectorAll('[data-propia]').forEach(q => { q.textContent = t; }); }
    this.tabuladores(z);
  }
  tabuladores(z) {
    if (!z.offsetWidth) return; const esc = z.getBoundingClientRect().width / z.offsetWidth || 1, px = 96 / 72;
    for (const t of z.querySelectorAll('.tab')) {
      const p = t.closest('.p'); if (!p) continue; const c = p.parentElement, cs = getComputedStyle(c), x0 = c.getBoundingClientRect().left + parseFloat(cs.paddingLeft) * esc, x = (t.getBoundingClientRect().left - x0) / esc / px, ps = getComputedStyle(p), izq = parseFloat(ps.marginLeft) / px, der = c.clientWidth / px - parseFloat(ps.marginRight) / px;
      let l = []; try { l = JSON.parse(p.dataset.tabs || '[]').filter(s => s.t !== 'clear' && s.t !== 'bar').sort((a, b) => a.p - b.p); } catch { /* sin tabuladores */ }
      let s = l.find(q => q.p > x + .5); if (!s && parseFloat(ps.textIndent) < 0 && izq > x + .5) s = { p: izq, t: 'left' }; if (!s) s = { p: (Math.floor((x + .5) / this.pdt) + 1) * this.pdt, t: 'left' };
      let a = Math.min(s.p, Math.max(der, x + 2)) - x; if (/right|end|center|decimal/.test(s.t)) { const r = document.createRange(); r.setStartAfter(t); r.setEndAfter(p.lastChild); const sig = [...p.querySelectorAll('.tab')].find(q => t.compareDocumentPosition(q) & 4); if (sig) r.setEndBefore(sig); const w = r.getBoundingClientRect().width / esc / px; a -= s.t === 'center' ? w / 2 : w; }
      t.style.width = pt(Math.max(1, a)); t.classList.toggle('puntos', s.l === 'dot' || s.l === 'middleDot'); t.classList.toggle('raya', s.l === 'underscore' || s.l === 'hyphen');
    }
  }
  /** Enter: después de un título sigue el estilo que diga el documento. */
  nuevoP(p, a) { if (p.textContent.replaceAll(VACIO, '').trim()) return; const s = this.est.get(this.estiloDe(a))?.sig; if (s && s !== this.estiloDe(a)) { p.querySelectorAll('[data-r],[data-nr]').forEach(x => x.replaceWith(...x.childNodes)); delete p.dataset.p; p.dataset.pf = JSON.stringify({ estilo: s }); this.pintarP(p); } delete p.dataset.sect; }

  // ------------------------------------------------------------ dibujos
  cx(parte) { return { tema: this.tema, imagen: id => this.pq.imagen(this.pq.porId(parte, id)) }; }
  dibujo(x, e, ctx) {
    if (e.localName === 'AlternateContent') { const c = hijo(e, 'Choice'), f = hijo(e, 'Fallback'); const d = todos(c, 'drawing')[0]; if (d) return this.dibujo(x, d, ctx); const p = f?.firstElementChild; if (p) return this.dibujo(x, p, ctx); }
    if (e.localName !== 'drawing') return this.vml(x, e, ctx);
    if (x.dataset.f) e = this.conCambios(e, jf(x)); const c = e.firstElementChild, t = hijo(c, 'extent'), f = {}, w = f.w || num(t, 'cx') / EMU, h = f.h || num(t, 'cy') / EMU; x.className = 'objeto'; x.style.cssText = `width:${pt(w)};height:${pt(h)};`; x.dataset.w0 = w; x.dataset.h0 = h; const alt = at(hijo(c, 'docPr'), 'descr'); if (alt) x.setAttribute('aria-label', alt);
    if (c.localName === 'anchor') {
      const ph = hijo(c, 'positionH'), pv = hijo(c, 'positionV'), a = { hr: at(ph, 'relativeFrom'), vr: at(pv, 'relativeFrom'), h: hijo(ph, 'posOffset') ? num2(hijo(ph, 'posOffset')) / EMU : null, v: hijo(pv, 'posOffset') ? num2(hijo(pv, 'posOffset')) / EMU : null, ha: hijo(ph, 'align')?.textContent, va: hijo(pv, 'align')?.textContent, w, alto: h, atras: at(c, 'behindDoc') === '1', z: num(c, 'relativeHeight') };
      const sq = hijo(c, 'wrapSquare') || hijo(c, 'wrapTight') || hijo(c, 'wrapThrough'), dl = num(c, 'distL') / EMU, dr = num(c, 'distR') / EMU, dt = num(c, 'distT') / EMU, db = num(c, 'distB') / EMU;
      if (sq) { const der = a.ha === 'right' || a.ha === 'outside' || (a.h ?? 0) > 180; x.style.cssText += `float:${der ? 'right' : 'left'};margin:${pt(dt)} ${pt(der ? 0 : dr || 9)} ${pt(db)} ${pt(der ? dl || 9 : Math.max(0, a.hr === 'column' ? a.h || 0 : 0))};`; x.classList.add('flota'); if (a.vr === 'page' || a.vr === 'margin') { x.dataset.cuadro = JSON.stringify(a); } }
      else if (hijo(c, 'wrapTopAndBottom')) { x.classList.add('solo'); if (a.vr === 'page' || a.vr === 'margin') x.dataset.cuadro = JSON.stringify({ ...a, solo: 1 }); x.style.margin = `${pt(dt)} ${a.ha === 'center' ? 'auto' : 0} ${pt(db)} ${a.ha === 'center' ? 'auto' : pt(Math.max(0, a.h || 0))}`; }
      else { x.classList.add('ancla'); x.dataset.ancla = JSON.stringify(a); x.style.left = pt((a.hr === 'page' ? -72 : 0) + (a.h || 0)); x.style.top = pt(a.vr === 'paragraph' || a.vr === 'line' ? a.v || 0 : 0); x.style.zIndex = a.atras ? -1 : 2; }
    }
    this.grafico(x, ruta(c, 'graphic', 'graphicData'), w, h, ctx);
  }
  grafico(x, g, w, h, ctx) {
    for (const e of Array.isArray(g) ? g : hijos(g)) {
      if (e.localName === 'pic') { const sp = hijo(e, 'spPr'), geo = at(hijo(sp, 'prstGeom'), 'prst'), b = ruta(e, 'blipFill', 'blip'); const i = imagen(this.pq.imagen(this.pq.porId(ctx.parte, at(b, 'embed'))), w, h, ruta(e, 'blipFill', 'srcRect'), geo === 'ellipse' ? '50%' : geo === 'roundRect' ? '16% / 16%' : ''); i.style.width = i.style.height = '100%'; giro(i, hijo(sp, 'xfrm')); x.append(i); }
      else if (e.localName === 'wsp') this.caja(x, e, w, h, ctx);
      else if (e.localName === 'chart') { const n = this.pq.porId(ctx.parte, at(e, 'id')); x.append(n ? grafica(this.pq.xml(n), w, h, this.tema) : document.createTextNode('Gráfica')); }
      else if (e.localName === 'wgp' || e.localName === 'grpSp' || e.localName === 'wpc') this.grupo(x, e, w, h, ctx);
      else { x.classList.add('sin-imagen'); x.append('Dibujo que se conserva'); }
    }
  }
  grupo(x, g, w, h, ctx) {
    const t = ruta(g, 'grpSpPr', 'xfrm'), o = hijo(t, 'chOff'), c = hijo(t, 'chExt'), sx = c && num(c, 'cx') ? w / (num(c, 'cx') / EMU) : 1, sy = c && num(c, 'cy') ? h / (num(c, 'cy') / EMU) : 1;
    for (const e of hijos(g)) { if (!/^(wsp|pic|grpSp|graphicFrame)$/.test(e.localName)) continue; const q = ruta(e, e.localName === 'grpSp' ? 'grpSpPr' : 'spPr', 'xfrm') || hijo(e, 'xfrm'), f = hijo(q, 'off'), s = hijo(q, 'ext'), W = num(s, 'cx') / EMU * sx, H = num(s, 'cy') / EMU * sy, d = E('span', 'pieza', `left:${pt((num(f, 'x') - num(o, 'x')) / EMU * sx)};top:${pt((num(f, 'y') - num(o, 'y')) / EMU * sy)};width:${pt(W)};height:${pt(H)}`); if (e.localName !== 'grpSp') giro(d, q); if (e.localName === 'grpSp') this.grupo(d, e, W, H, ctx); else this.grafico(d, [e], W, H, ctx); x.append(d); }
  }
  caja(x, e, w, h, ctx) {
    const sp = hijo(e, 'spPr'), s = forma(sp, hijo(e, 'style'), w, h, this.cx(ctx.parte)); if (s) x.append(s); const t = ruta(e, 'txbx', 'txbxContent'), b = hijo(e, 'bodyPr'); giro(x, hijo(sp, 'xfrm')); if (!t) return;
    const R = geometria(sp, w, h).r || [0, 0, w, h], c = E('div', 'caja'); c.style.cssText = `padding:${pt(num(b, 'tIns', 45720) / EMU + Math.max(0, R[1]))} ${pt(num(b, 'rIns', 91440) / EMU + Math.max(0, w - R[2]))} ${pt(num(b, 'bIns', 45720) / EMU + Math.max(0, h - R[3]))} ${pt(num(b, 'lIns', 91440) / EMU + Math.max(0, R[0]))};justify-content:${{ ctr: 'center', b: 'flex-end' }[at(b, 'anchor')] || 'flex-start'};`;
    const fr = this.tema.color(hijo(hijo(e, 'style'), 'fontRef')), i = E('div', 'caja-texto'); if (fr) i.style.color = '#' + fr.h; if (!ctx.soloVer) { i.dataset.caja = this.reg(t._de || t); i.contentEditable = 'true'; } this.bloques(i, t, ctx); c.append(i); x.append(c);
    if (hijo(b, 'spAutoFit')) x.style.height = 'auto', x.style.minHeight = pt(h), c.style.position = 'relative';
  }
  vml(x, e, ctx) {
    const s = todos(e, 'shape')[0] || todos(e, 'rect')[0] || todos(e, 'roundrect')[0], im = todos(e, 'imagedata')[0], st = at(s, 'style') || '', m = n => { const r = new RegExp('(?:^|;)\\s*' + n + ':\\s*([\\d.]+)(pt|in|px)?').exec(st); return r ? r[1] * ({ in: 72, px: .75 }[r[2]] || 1) : 0; }, w = m('width') || 120, h = m('height') || 40; x.className = 'objeto'; x.style.cssText = `width:${pt(w)};height:${pt(h)};`;
    if (im) { const i = imagen(this.pq.imagen(this.pq.porId(ctx.parte, at(im, 'id'))), w, h); i.style.width = i.style.height = '100%'; x.append(i); return; } const t = todos(e, 'txbxContent')[0]; if (t) { const c = E('div', 'caja-texto'); c.dataset.caja = this.reg(t._de || t); c.contentEditable = 'true'; this.bloques(c, t, ctx); x.style.height = 'auto'; x.append(c); return; }
    if (at(s, 'fillcolor') || todos(e, 'textpath')[0]) { x.textContent = at(todos(e, 'textpath')[0], 'string') || ''; return; } x.classList.add('sin-imagen'); x.textContent = e.localName === 'object' ? 'Objeto incrustado (se conserva)' : 'Dibujo que se conserva';
  }

  // ------------------------------------------------------------ tablas
  tabla(e, ctx) {
    const t = E('table'), pr = hijo(e, 'tblPr'), est = at(hijo(pr, 'tblStyle'), 'val') || this.tablaNormal, cad = this.cadena(est), look = hijo(pr, 'tblLook'), lv = parseInt(at(look, 'val') || '04A0', 16), L = { fr: at(look, 'firstRow') ? at(look, 'firstRow') === '1' : !!(lv & 0x20), lr: at(look, 'lastRow') ? at(look, 'lastRow') === '1' : !!(lv & 0x40), fc: at(look, 'firstColumn') ? at(look, 'firstColumn') === '1' : !!(lv & 0x80), lc: at(look, 'lastColumn') ? at(look, 'lastColumn') === '1' : !!(lv & 0x100), h: at(look, 'noHBand') ? at(look, 'noHBand') !== '1' : !(lv & 0x200), v: at(look, 'noVBand') ? at(look, 'noVBand') !== '1' : !(lv & 0x400) };
    t.dataset.t = this.reg(e); const B = mezcla(...cad.map(s => this.bordes(ruta(s.x, 'tblPr', 'tblBorders'))), this.bordes(hijo(pr, 'tblBorders'))), M = {}; for (const m of [...cad.map(s => ruta(s.x, 'tblPr', 'tblCellMar')), hijo(pr, 'tblCellMar')]) for (const k of hijos(m)) M[{ start: 'left', end: 'right' }[k.localName] || k.localName] = tw(at(k, 'w') || 0); const mar = { top: 0, bottom: 0, left: 5.4, right: 5.4, ...M };
    const cond = c => { const r = { r: {}, p: {}, b: {} }; for (const s of cad) for (const x of hijos(s.x, 'tblStylePr')) if (at(x, 'type') === c) { r.hay = true; Object.assign(r.r, this.leerR(hijo(x, 'rPr'))); Object.assign(r.p, this.leerP(hijo(x, 'pPr'))); Object.assign(r.b, this.bordes(ruta(x, 'tcPr', 'tcBorders'))); const f = this.sombra(ruta(x, 'tcPr', 'shd')); if (f !== undefined) r.f = f; } return r.hay ? r : null; }; const C = {}; for (const c of ['firstRow', 'lastRow', 'firstCol', 'lastCol', 'band1Horz', 'band2Horz', 'band1Vert', 'band2Vert', 'nwCell', 'neCell', 'swCell', 'seCell']) C[c] = cond(c);
    const base = { r: mezcla(...cad.map(s => s.r)), p: mezcla(...cad.map(s => s.p)) }, grid = hijos(hijo(e, 'tblGrid'), 'gridCol').map(g => tw(at(g, 'w') || 0)), sumaG = grid.reduce((a, b) => a + b, 0), W = hijo(pr, 'tblW'), wt = at(W, 'type');
    if (sumaG) { const cg = E('colgroup'); for (const g of grid) { const c = E('col'); c.style.width = pt(g); cg.append(c); } t.append(cg); } const ind = hijo(pr, 'tblInd'), jc = at(hijo(pr, 'jc'), 'val'); let ancho = wt === 'pct' ? (/%/.test(at(W, 'w')) ? at(W, 'w') : num(W, 'w') / 50 + '%') : wt === 'dxa' && num(W, 'w') ? pt(tw(at(W, 'w'))) : sumaG ? pt(sumaG) : 'auto';
    t.style.cssText = `width:${ancho};${sumaG ? 'table-layout:fixed;' : ''}${jc === 'center' ? 'margin-left:auto;margin-right:auto;' : jc === 'right' || jc === 'end' ? 'margin-left:auto;' : `margin-left:${pt(tw(at(ind, 'w') || 0) - (ind ? 0 : mar.left))};`}`;
    const pf = hijo(pr, 'tblpPr'); if (pf && num(pf, 'tblpX') > 3000) t.style.cssText += 'float:right;margin-left:9pt;';
    const filas = this.filas(e), cuerpo = E('tbody'), abiertas = []; t.append(cuerpo);
    filas.forEach(({ fila, id }, fi) => {
      const tr = E('tr'), fp = hijo(fila, 'trPr'); tr.dataset.tr = id; if (hijo(fp, 'tblHeader') && si(hijo(fp, 'tblHeader'))) tr.dataset.cab = 1; if (hijo(fp, 'cantSplit') && si(hijo(fp, 'cantSplit'))) tr.dataset.entera = 1; const ha = hijo(fp, 'trHeight'); if (ha) tr.style.height = pt(tw(at(ha, 'val') || 0)); let col = num(hijo(fp, 'gridBefore'), 'val'); if (col) { const v = E('td', 'hueco'); v.colSpan = col; v.dataset.x = this.reg(fp); v.contentEditable = 'false'; tr.append(v); }
      const cel = []; for (const c of hijos(fila)) { if (c.localName === 'tc') cel.push(c); else if (c.localName === 'sdt') cel.push(...hijos(hijo(c, 'sdtContent'), 'tc')); }
      cel.forEach((c, ci) => {
        const cp = hijo(c, 'tcPr'), sp = num(hijo(cp, 'gridSpan'), 'val', 1), vm = hijo(cp, 'vMerge'); if (vm && at(vm, 'val') !== 'restart') { const a = abiertas[col]; if (a) { a.rowSpan++; (a._seguidas ??= []).push(c); a.dataset.sig = (a.dataset.sig ? a.dataset.sig + ',' : '') + this.reg(c); } col += sp; return; }
        const td = E('td'); td.dataset.tc = this.reg(c); if (sp > 1) td.colSpan = sp; for (let k = 0; k < sp; k++) abiertas[col + k] = vm ? td : null;
        const fp0 = fi === 0 && L.fr, up = fi === filas.length - 1 && L.lr, fc = col === 0 && L.fc, uc = ci === cel.length - 1 && L.lc, ord = [];
        if (L.v) ord.push(((col - (L.fc ? 1 : 0)) % 2 ? C.band2Vert : C.band1Vert)); if (L.h && !fp0 && !up) ord.push(((fi - (L.fr ? 1 : 0)) % 2 ? C.band2Horz : C.band1Horz)); if (fc) ord.push(C.firstCol); if (uc) ord.push(C.lastCol); if (fp0) ord.push(C.firstRow); if (up) ord.push(C.lastRow); if (fp0 && fc) ord.push(C.nwCell); if (fp0 && uc) ord.push(C.neCell); if (up && fc) ord.push(C.swCell); if (up && uc) ord.push(C.seCell);
        const cs = ord.filter(Boolean), b = { top: fi ? B.h : B.top, bottom: fi < filas.length - 1 ? B.h : B.bottom, left: ci ? B.v : B.left, right: ci < cel.length - 1 ? B.v : B.right }; for (const s of cs) { const esFila = s === C.firstRow || s === C.lastRow || s === C.band1Horz || s === C.band2Horz; for (const k of ['top', 'bottom', 'left', 'right']) if (s.b[k]) { if (esFila && (k === 'left' && ci || k === 'right' && ci < cel.length - 1)) continue; b[k] = s.b[k]; } if (s.b.v && esFila) { if (ci) b.left = s.b.v; if (ci < cel.length - 1) b.right = s.b.v; } } Object.assign(b, this.bordes(hijo(cp, 'tcBorders')));
        let f; for (const s of cs) if (s.f !== undefined) f = s.f; const sd = this.sombra(hijo(cp, 'shd')); if (sd !== undefined && (sd || at(hijo(cp, 'shd'), 'val') !== 'clear' || f === undefined)) f = sd; const mm = { ...mar }; for (const k of hijos(hijo(cp, 'tcMar'))) mm[{ start: 'left', end: 'right' }[k.localName] || k.localName] = tw(at(k, 'w') || 0);
        let s = `padding:${pt(mm.top)} ${pt(mm.right)} ${pt(mm.bottom)} ${pt(mm.left)};vertical-align:${{ center: 'middle', bottom: 'bottom' }[at(hijo(cp, 'vAlign'), 'val')] || 'top'};`; for (const k of ['top', 'bottom', 'left', 'right']) if (b[k]) s += `border-${k}:${b[k]};`; if (f) s += `background:#${f};`; const td0 = at(hijo(cp, 'textDirection'), 'val'); if (/btLr|tbRl/.test(td0 || '')) s += `writing-mode:vertical-rl;${td0 === 'btLr' ? 'transform:rotate(180deg);' : ''}`; if (!sumaG && at(hijo(cp, 'tcW'), 'type') === 'dxa') s += `width:${pt(tw(at(hijo(cp, 'tcW'), 'w')))};`; td.style.cssText = s;
        const r = mezcla(base.r, ...cs.map(q => q.r)), p = mezcla(base.p, ...cs.map(q => q.p)); if (r.color === undefined && f && !claro(f)) r.color = 'FFFFFF'; this.bloques(td, c, { ...ctx, tabla: { r, p } }); tr.append(td); col += sp;
      }); cuerpo.append(tr);
    }); this.firmas.set(t.dataset.t, firma(t)); return t;
  }
  filas(e) { const r = []; for (const f of hijos(e)) { if (f.localName === 'tr') r.push({ fila: f, id: this.reg(f) }); else if (f.localName === 'sdt') for (const g of hijos(hijo(f, 'sdtContent'), 'tr')) r.push({ fila: g, id: this.reg(g) }); } return r; }

  // ------------------------------------------------------------ aplicar cambios al XML
  aplicarR(r, f) {
    const pon = (n, a) => enOrden(r, this.el(n, a), RPR); if (f.limpiar) for (const c of hijos(r)) if (c.localName !== 'rStyle' && c.localName !== 'lang') c.remove();
    for (const k of ['b', 'i']) if (k in f) { pon(k, f[k] ? {} : { val: '0' }); pon(k + 'Cs', f[k] ? {} : { val: '0' }); } if ('s' in f) { quitarHijo(r, 'dstrike'); pon('strike', f.s ? {} : { val: '0' }); } if ('u' in f) pon('u', { val: f.u ? 'single' : 'none' });
    if (f.sz) { pon('sz', { val: Math.round(f.sz * 2) }); pon('szCs', { val: Math.round(f.sz * 2) }); } if (f.font) pon('rFonts', { ascii: f.font, hAnsi: f.font, cs: f.font, eastAsia: f.font }); if ('color' in f) pon('color', { val: f.color || 'auto' });
    if ('hl' in f) { quitarHijo(r, 'shd'); quitarHijo(r, 'highlight'); if (!f.hl) pon('highlight', { val: 'none' }); else { const n = Object.keys(MARCADOR).find(k => MARCADOR[k] === f.hl); n ? pon('highlight', { val: n }) : pon('shd', { val: 'clear', color: 'auto', fill: f.hl }); } } if ('va' in f) pon('vertAlign', { val: { super: 'superscript', sub: 'subscript' }[f.va] || 'baseline' }); return r;
  }
  aplicarP(p, f) {
    const pon = (n, a) => enOrden(p, this.el(n, a), PPR), junta = (n, a) => { const v = hijo(p, n); if (!v) return pon(n, a); for (const k in a) a[k] == null ? [...v.attributes].filter(x => x.localName === k).forEach(x => v.removeAttributeNode(x)) : v.setAttributeNS(this.W, 'w:' + k, a[k]); return v; };
    if ('estilo' in f) { if (f.estilo && f.estilo !== this.normal) pon('pStyle', { val: f.estilo }); else quitarHijo(p, 'pStyle'); for (const n of ['ind', 'spacing', 'jc', 'numPr', 'keepNext', 'outlineLvl']) quitarHijo(p, n); }
    if (f.jc) pon('jc', { val: { justify: 'both', left: 'left' }[f.jc] || f.jc });
    if ('num' in f) { if (!f.num) { quitarHijo(p, 'numPr'); quitarHijo(p, 'ind'); if (this.estiloP(at(hijo(p, 'pStyle'), 'val')).p.num) { const n = pon('numPr', {}); n.append(this.el('ilvl', { val: 0 }), this.el('numId', { val: 0 })); } } else { const n = pon('numPr', {}); n.append(this.el('ilvl', { val: f.nivel || 0 }), this.el('numId', { val: f.num })); quitarHijo(p, 'ind'); } }
    else if ('nivel' in f && hijo(p, 'numPr')) { const n = hijo(p, 'numPr'); let i = hijo(n, 'ilvl'); if (!i) { i = this.el('ilvl'); n.prepend(i); } i.setAttributeNS(this.W, 'w:val', f.nivel); quitarHijo(p, 'ind'); }
    if ('sangria' in f) junta('ind', { left: Math.round(f.sangria * 20), start: null }); if ('interl' in f) junta('spacing', { line: Math.round(f.interl * 240), lineRule: 'auto' }); if ('antes' in f) junta('spacing', { before: Math.round(f.antes * 20), beforeAutospacing: null }); if ('despues' in f) junta('spacing', { after: Math.round(f.despues * 20), afterAutospacing: null }); if ('salto' in f) pon('pageBreakBefore', f.salto ? {} : { val: '0' }); return p;
  }
  /** Traduce la orden «lista» del editor a una lista real del documento. */
  ponerLista(rico, tipo) {
    const l = rico.parrafos(); if (!l.length) return; let id = 0;
    if (tipo) { const a = l[0].previousElementSibling; id = a?.dataset.tipo === tipo && a.dataset.num ? a.dataset.num.split(':')[0] : this.nuevaLista(tipo); } for (const p of l) rico.ponerP(p, { num: id, nivel: +(p.dataset.num?.split(':')[1] || 0) }); const z = rico.zonaDe(l[0]); this.refrescar(z); rico.tocar(z);
  }
  nivel(rico, d) { rico.parrafo(p => p.dataset.num ? { nivel: Math.max(0, Math.min(8, +p.dataset.num.split(':')[1] + d)) } : { sangria: Math.max(0, parseFloat(p.style.marginLeft || 0) + d * 36) }); }
  nuevaLista(tipo) {
    if (!this.numeracion) { const n = this.carpeta + '/numbering.xml'; this.zip.poner(n, `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n<w:numbering xmlns:w="${this.W}"/>`); this.pq.tipo(n, 'application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml'); this.pq.agregarRel(this.parte, 'numbering', 'numbering.xml'); this.pNum = n; this.numeracion = this.pq.xml(n); }
    const r = this.numeracion.documentElement, a = Math.max(-1, ...[...this.abs.keys()].map(Number)) + 1, n = Math.max(0, ...[...this.nums.keys()].map(Number)) + 1;
    const niv = Array.from({ length: 9 }, (_, i) => tipo === 'v' ? ['bullet', ['•', '◦', '▪'][i % 3]] : [['decimal', 'lowerLetter', 'lowerRoman'][i % 3], `%${i + 1}.`]);
    const x = trozo(this.numeracion, `<w:abstractNum w:abstractNumId="${a}"><w:multiLevelType w:val="hybridMultilevel"/>${niv.map(([f, t], i) => `<w:lvl w:ilvl="${i}"><w:start w:val="1"/><w:numFmt w:val="${f}"/><w:lvlText w:val="${t}"/><w:lvlJc w:val="left"/><w:pPr><w:ind w:left="${720 * (i + 1)}" w:hanging="360"/></w:pPr></w:lvl>`).join('')}</w:abstractNum>`, { w: this.W }); r.insertBefore(x, hijo(r, 'num') || hijo(r, 'numIdMacAtCleanup'));
    r.insertBefore(trozo(this.numeracion, `<w:num w:numId="${n}"><w:abstractNumId w:val="${a}"/></w:num>`, { w: this.W }), hijo(r, 'numIdMacAtCleanup')); this.leerNumeros(); this.numSucia = true; return String(n);
  }

  // ------------------------------------------------------------ insertar
  bloqueNuevo(rico, xml) { const p = rico.parrafos()[0], z = rico.zonaDe(p); if (!p) return null; const c = E('div'); const r = this.doc.createElementNS(this.W, 'w:body'); r.append(xml); this.bloques(c, r, { parte: this.zonas.find(q => q.el === z)?.parte }); const n = c.firstElementChild; const id = n.dataset.p || n.dataset.t; if (id) this.firmas.set(id, null); const vacio = !p.textContent.replaceAll(VACIO, '') && !p.querySelector('[data-x]') && !p.dataset.sect; p.after(n); if (vacio && p.nextElementSibling?.nextElementSibling) p.remove(); if (n.tagName === 'TABLE' && !n.nextElementSibling) { const q = E('div', 'p'); q.append(E('br')); n.after(q); this.pintarP(q); } this.refrescar(z); rico.tocar(z); return n; }
  /** Quita un objeto y pone en su lugar varios bloques. xml: textos con el XML de cada uno. Regresa el primero. */
  porBloques(rico, x, xml) {
    const p = x.closest('.p'), z = rico.zonaDe(p.parentElement), parte = this.zonas.find(q => q.el === z)?.parte || this.parte, c = E('div'), r = this.doc.createElementNS(this.W, 'w:body'); for (const t of xml) r.append(trozo(this.doc, t, { w: this.W, wp: NS.wp, a: NS.a, pic: NS.pic, r: NS.r })); this.bloques(c, r, { parte }); const l = [...c.children]; if (!l.length) return null;
    for (const n of l) { const id = n.dataset.p || n.dataset.t; if (id) this.firmas.set(id, null); } p.after(...l); x.remove(); if (!p.textContent.replaceAll(VACIO, '').trim() && !p.querySelector('[data-x]') && !p.dataset.sect) p.remove(); else if (!p.firstChild) p.append(E('br')); const u = l.at(-1); if (u.tagName === 'TABLE' && !u.nextElementSibling) { const q = E('div', 'p'); q.append(E('br')); u.after(q); this.pintarP(q); } this.refrescar(z); rico.tocar(z); return l[0];
  }
  tablaNueva(rico, f, c) {
    const p = rico.parrafos()[0]; if (!p) return; const ancho = Math.round((p.parentElement.dataset.tc ? 200 : this.secciones[0].w - this.secciones[0].ml - this.secciones[0].mr) * 20 / c), B = this.est.has('TableGrid') ? '<w:tblStyle w:val="TableGrid"/>' : '', b = n => `<w:${n} w:val="single" w:sz="4" w:space="0" w:color="BFBFBF"/>`;
    const n = this.bloqueNuevo(rico, trozo(this.doc, `<w:tbl><w:tblPr>${B}<w:tblW w:w="${ancho * c}" w:type="dxa"/><w:tblBorders>${['top', 'left', 'bottom', 'right', 'insideH', 'insideV'].map(b).join('')}</w:tblBorders><w:tblLook w:val="04A0"/></w:tblPr><w:tblGrid>${`<w:gridCol w:w="${ancho}"/>`.repeat(c)}</w:tblGrid>${`<w:tr>${`<w:tc><w:tcPr><w:tcW w:w="${ancho}" w:type="dxa"/></w:tcPr><w:p><w:pPr><w:spacing w:before="60" w:after="60"/></w:pPr></w:p></w:tc>`.repeat(c)}</w:tr>`.repeat(f)}</w:tbl>`, { w: this.W })); if (n) rico.cursor(n.querySelector('.p')); return n;
  }
  imagenNueva(rico, bytes, ext, wpx, hpx) {
    const p = rico.parrafos()[0], z = rico.zonaDe(p); if (!p) return; const parte = this.zonas.find(q => q.el === z)?.parte || this.parte, { id } = this.pq.agregarImagen(parte, this.carpeta, bytes, ext), S = this.secciones[0], M = p.parentElement.dataset.tc ? 180 : S.w - S.ml - S.mr; let w = wpx * .75, h = hpx * .75; const k = Math.min(1, M / w, (S.h - S.mt - S.mb) * .8 / h); w *= k; h *= k; const cx = Math.round(w * EMU), cy = Math.round(h * EMU), n = 1000 + this.sig;
    return this.bloqueNuevo(rico, trozo(this.doc, `<w:p><w:pPr><w:jc w:val="center"/></w:pPr><w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0"><wp:extent cx="${cx}" cy="${cy}"/><wp:docPr id="${n}" name="Imagen ${n}"/><a:graphic><a:graphicData uri="${NS.pic}"><pic:pic><pic:nvPicPr><pic:cNvPr id="${n}" name="Imagen ${n}"/><pic:cNvPicPr/></pic:nvPicPr><pic:blipFill><a:blip r:embed="${id}"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill><pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="${cx}" cy="${cy}"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>`, { w: this.W, wp: NS.wp, a: NS.a, pic: NS.pic, r: NS.r }));
  }
  saltoNuevo(rico) { const n = this.bloqueNuevo(rico, trozo(this.doc, '<w:p><w:r><w:br w:type="page"/></w:r></w:p>', { w: this.W })); if (n && !n.nextElementSibling) { const q = E('div', 'p'); q.append(E('br')); n.after(q); this.pintarP(q); rico.cursor(q); } }
  /** Cambia una imagen: {w, h, rec, pos: {x, y}|null, env, img}. Se guarda en data-f y se vuelve a dibujar con el mismo código que la escribe en el archivo. */
  cambiarObjeto(x, c) { const f = { ...jf(x), ...c }; for (const k of ['w', 'h']) if (f[k]) f[k] = Math.round(f[k] * 10) / 10; x.dataset.f = JSON.stringify(f); const o = this.nodos.get(x.dataset.x), z = this.zonas.find(z => z.el.contains(x)); if (!o) return; delete x.dataset.ancla; delete x.dataset.cuadro; x.replaceChildren(); this.dibujo(x, o, { parte: z?.parte || this.parte }); }
  tamanoObjeto(x, k) { this.cambiarObjeto(x, { w: +x.dataset.w0 * k, h: +x.dataset.h0 * k }); }
  /** La imagen de un objeto, si es una foto que se pueda recortar: {url, bytes(), rec, img} */
  fotoDe(x) { const o = this.nodos.get(x.dataset.x); if (!o) return null; const e = this.conCambios(o, jf(x)), g = todos(e, 'pic')[0]; if (!g || todos(e, 'wgp').length || todos(e, 'txbxContent').length) return null; const z = this.zonas.find(z => z.el.contains(x)), n = this.pq.porId(z?.parte || this.parte, at(ruta(g, 'blipFill', 'blip'), 'embed')), r = ruta(g, 'blipFill', 'srcRect'); if (!n) return null; return { url: this.pq.imagen(n), bytes: () => this.zip.trae(n), rec: ['l', 't', 'r', 'b'].map(k => num(r, k) / 1000), pos: !!todos(e, 'anchor').length, env: todos(e, 'anchor').length ? (todos(e, 'wrapSquare').length ? 'cuadro' : todos(e, 'wrapTopAndBottom').length ? 'solo' : at(todos(e, 'anchor')[0], 'behindDoc') === '1' ? 'detras' : 'delante') : null }; }
  imagenDistinta(x, bytes, ext) { const z = this.zonas.find(z => z.el.contains(x)); return this.pq.agregarImagen(z?.parte || this.parte, this.carpeta, bytes, ext).id; }
  conCambios(o, f) {
    const c = o.cloneNode(true), de = todos(o, 'txbxContent'); todos(c, 'txbxContent').forEach((n, i) => { n._de = de[i]._de || de[i]; }); if (!f || !Object.keys(f).length) return c; const d = c.ownerDocument, P = (n, a = {}, t) => { const e = d.createElementNS(NS.wp, 'wp:' + n); for (const k in a) e.setAttribute(k, a[k]); if (t != null) e.textContent = t; return e; };
    if (f.w) { const W = Math.round(f.w * EMU), H = Math.round(f.h * EMU), e = todos(c, 'extent')[0]; if (e) { e.setAttribute('cx', W); e.setAttribute('cy', H); } for (const x of todos(c, 'xfrm').slice(0, 1)) { const q = hijo(x, 'ext'); if (q) { q.setAttribute('cx', W); q.setAttribute('cy', H); } } }
    const bf = todos(c, 'blipFill')[0], bl = hijo(bf, 'blip'); if (f.img && bl) { bl.setAttributeNS(NS.r, 'r:embed', f.img); hijo(bl, 'extLst')?.remove(); } if (f.rec && bf) { hijo(bf, 'srcRect')?.remove(); if (f.rec.some(v => v > 0)) { const s = d.createElementNS(NS.a, 'a:srcRect'); ['l', 't', 'r', 'b'].forEach((k, i) => { if (f.rec[i] > 0) s.setAttribute(k, Math.round(f.rec[i] * 1000)); }); bl.after(s); } }
    if ('pos' in f) { const v = todos(c, 'inline')[0] || todos(c, 'anchor')[0]; if (v) { const Q = v.localName === 'inline', n = f.pos ? P('anchor', { distT: 0, distB: 0, distL: 114300, distR: 114300, simplePos: 0, relativeHeight: Q ? 251658240 + (this.sig % 9000) : at(v, 'relativeHeight') || 251658240, behindDoc: f.env === 'detras' ? 1 : 0, locked: 0, layoutInCell: 1, allowOverlap: 1 }) : P('inline', { distT: 0, distB: 0, distL: 0, distR: 0 }), de = k => hijo(v, k)?.cloneNode(true);
      if (f.pos) { n.append(P('simplePos', { x: 0, y: 0 })); for (const [k, x] of [['positionH', f.pos.x], ['positionV', f.pos.y]]) { const h = P(k, { relativeFrom: 'page' }); h.append(P('posOffset', {}, String(Math.round(x * EMU)))); n.append(h); } } n.append(de('extent')); const ee = de('effectExtent'); if (ee) n.append(ee); if (f.pos) n.append(f.env === 'cuadro' ? P('wrapSquare', { wrapText: 'bothSides' }) : f.env === 'solo' ? P('wrapTopAndBottom') : P('wrapNone')); for (const k of ['docPr', 'cNvGraphicFramePr', 'graphic']) { const x = de(k); if (x) n.append(x); } v.replaceWith(n); } } return c;
  }
  /** fila: 'arriba' | 'abajo' | 'borrar'; columna: 'izq' | 'der' | 'borrar' */
  editarTabla(rico, que) {
    const td = rico.parrafos()[0]?.closest('[data-tc]'); if (!td) return 'Toca primero una celda de la tabla.'; const tr = td.parentElement, t = tr.closest('table'), z = rico.zonaDe(td), unidas = [...t.querySelectorAll(':scope>tbody>tr>td')].some(c => c.rowSpan > 1 || c.colSpan > 1);
    const vaciar = c => { const p = c.querySelector('.p')?.cloneNode(false) || E('div', 'p'); delete p.dataset.marca; p.append(E('br')); c.replaceChildren(p); return c; };
    if (que === 'tabla') { const s = t.nextElementSibling || t.previousElementSibling; t.remove(); rico.normalizar(z); if (s) rico.cursor(s); }
    else { if (unidas) return 'Esta tabla tiene celdas unidas. Aquí puedes cambiar su texto, pero no agregar ni quitar filas o columnas.';
      if (/^fila/.test(que)) { if (que === 'fila-borrar') { if (t.rows.length < 2) return this.editarTabla(rico, 'tabla'); const s = tr.nextElementSibling || tr.previousElementSibling; tr.remove(); rico.cursor(s.querySelector('.p')); } else { const n = tr.cloneNode(true); delete n.dataset.cab; n.querySelectorAll(':scope>td').forEach(vaciar); que === 'fila-arriba' ? tr.before(n) : tr.after(n); rico.cursor(n.querySelector('.p')); } }
      else { const i = [...tr.children].indexOf(td), cols = t.querySelectorAll(':scope>colgroup>col'); if (que === 'col-borrar') { if (tr.children.length < 2) return this.editarTabla(rico, 'tabla'); for (const f of t.rows) f.children[i]?.remove(); cols[i]?.remove(); } else { for (const f of t.rows) { const c = f.children[i]; if (c) { const n = vaciar(c.cloneNode(true)); que === 'col-izq' ? c.before(n) : c.after(n); } } if (cols[i]) cols[i].after(cols[i].cloneNode()); } const l = [...t.querySelectorAll(':scope>colgroup>col')], a = [...cols].reduce((s, c) => s + parseFloat(c.style.width), 0), b = l.reduce((s, c) => s + parseFloat(c.style.width), 0); for (const c of l) c.style.width = pt(parseFloat(c.style.width) * a / b); t.dataset.f = JSON.stringify({ cols: l.map(c => parseFloat(c.style.width)) }); if (td.isConnected) rico.cursor(td.querySelector('.p')); }
    } this.refrescar(z); rico.tocar(z); return null;
  }

  // ------------------------------------------------------------ guardar
  cambiado() { return this.zonas.some(z => firma(z.el) !== z.inicial); }
  guardar() {
    const cam = this.zonas.filter(z => firma(z.el) !== z.inicial); if (!cam.length) return this.original;
    const zip = this.zip.clonar(), porParte = new Map(); for (const z of cam) porParte.set(z.parte, [...(porParte.get(z.parte) || []), z]);
    this.usados = new Map(); this.ids = new Set();
    for (const [n, l] of porParte) {
      const src = this.pq.xml(n), d = src.cloneNode(false), raiz = d.importNode ? d.importNode(src.documentElement, false) : src.documentElement.cloneNode(false); const D = document.implementation.createDocument(null, null); const R = D.importNode(src.documentElement, false); D.appendChild(R); void raiz;
      const nuevo = new Map(l.map(z => [z.xml, z])), copia = (de, a) => { for (const c of de.childNodes) { if (nuevo.has(c)) { const k = c.cloneNode(false); this.llenar(k, nuevo.get(c).el, c); equilibrar(k); a.appendChild(D.adoptNode(k)); } else a.appendChild(D.importNode(c, true)); } };
      if (nuevo.has(src.documentElement)) { const k = src.documentElement.cloneNode(false); this.llenar(k, nuevo.get(src.documentElement).el, src.documentElement); equilibrar(k); while (k.firstChild) R.appendChild(D.adoptNode(k.firstChild)); } else copia(src.documentElement, R);
      zip.poner(n, escribir(D));
    }
    if (this.numSucia) zip.poner(this.pNum, escribir(this.numeracion)); return zip.guardar();
  }
  llenar(k, cont, orig) {
    for (const c of hijos(orig)) if (/^(tcPr|sdtPr|sdtEndPr|customXmlPr)$/.test(c.localName)) k.append(c.cloneNode(true));
    let ultimo = null; for (const e of cont.children) { const n = this.bloque(e); if (n) { k.append(n); ultimo = n; } }
    if (/^(tc|txbxContent|hdr|ftr|footnote|endnote)$/.test(k.localName) && ultimo?.localName !== 'p' || k.localName === 'body' && !ultimo) k.append(this.el('p')); for (const c of hijos(orig)) if (c.localName === 'sectPr') k.append(c.cloneNode(true));
  }
  bloque(e) {
    const d = e.dataset; if ('t' in d) return this.tablaX(e); if ('b' in d) { const o = this.nodos.get(d.b), k = o.cloneNode(false); if (o.localName === 'sdt') { for (const c of hijos(o)) if (c.localName !== 'sdtContent') k.append(c.cloneNode(true)); const s = this.el('sdtContent'); this.llenar(s, e, hijo(o, 'sdtContent')); k.append(s); } else this.llenar(k, e, o); return k; }
    if ('x' in d) return this.nodos.get(d.x)?.cloneNode(true); return e.classList.contains('p') ? this.parrafoX(e) : null;
  }
  parrafoX(e) {
    const id = e.dataset.p, o = this.nodos.get(id), ya = this.usados.get(id); if (o && !ya && firma(e) === this.firmas.get(id)) { const c = o.cloneNode(true); this.usados.set(id, c); return c; }
    const k = o ? o.cloneNode(false) : this.el('p'); if (ya) for (const a of [...k.attributes]) if (/paraId|textId/.test(a.localName)) k.removeAttributeNode(a);
    const p = this.pPrDe(e); if (p?.childNodes.length) k.append(p); if (ya) { const s = ruta(ya, 'pPr', 'sectPr'); if (s) s.remove(); } if (o) this.usados.set(id, k); this.actual = e; this.lineaX(k, trozos(e)); return k;
  }
  lineaX(k, l) {
    for (let i = 0; i < l.length; i++) {
      const t = l[i]; if ('w' in t) { const o = this.nodos.get(t.w), w = o.cloneNode(false); let d = w; for (const c of hijos(o)) if (/Pr$/.test(c.localName)) w.append(c.cloneNode(true)); if (o.localName === 'sdt') { d = this.el('sdtContent'); w.append(d); } this.lineaX(d, t.h); if (d.childNodes.length || o.localName === 'sdt') k.append(w); continue; }
      if (!t.span) { if ('x' in t) { const n = this.nodos.get(t.x); if (n) k.append(n.parentNode?.localName === 'r' || /^(drawing|br|tab)$/.test(n.localName) ? this.run([t]) : n.cloneNode(true)); } else k.append(this.run([t])); continue; }
      const g = [t]; while (l[i + 1]?.span === t.span) g.push(l[++i]); k.append(this.run(g, t.span));
    }
  }
  run(g, s) {
    const id = s?.dataset.r, o = this.nodos.get(id); if (o && !s.dataset.f && firma(s) === this.firmas.get(id) && !s.closest('[data-w]')?.closest('[data-x]')) return o.cloneNode(true);
    const r = o ? o.cloneNode(false) : this.el('r'); let p = s ? this.rPrDe(s) : this.plantilla2(); if (p?.childNodes.length) r.append(p.parentNode ? p.cloneNode(true) : p);
    for (const t of g) {
      if ('t' in t) t.t.split(/(\t|\n)/).forEach(q => { if (q === '\t') r.append(this.el('tab')); else if (q === '\n') r.append(this.el('br')); else if (q) { const e = this.el('t'); e.textContent = q.replace(/[\x00-\x08\x0B\x0C\x0E-\x1F]/g, ''); e.setAttribute('xml:space', 'preserve'); r.append(e); } }); else if ('br' in t) r.append(this.el('br')); else this.objetoX(r, t);
    } return r;
  }
  plantilla2() { const f = this.actual?.querySelector('[data-r]'); return hijo(this.nodos.get(f?.dataset.r), 'rPr')?.cloneNode(true) || this.plantilla({ closest: () => this.actual, previousElementSibling: null })?.cloneNode(true) || null; }
  objetoX(r, t) {
    const o = this.nodos.get(t.x); if (!o) return; const c = this.conCambios(o, t.f && JSON.parse(t.f)), dom = t.span?.querySelector(`[data-x="${t.x}"]`) || this.actual?.querySelector(`[data-x="${t.x}"]`);
    for (const b of dom?.querySelectorAll('[data-caja]') || []) { const ox = this.nodos.get(b.dataset.caja), a = todos(o, 'txbxContent'), i = a.indexOf(ox); if (i < 0) continue; const k = ox.cloneNode(false); this.llenar(k, b, ox); const viejo = this.actual; const z = todos(c, 'txbxContent'); z[i].replaceWith(k); this.actual = viejo; /* la copia para Word viejo (Fallback) lleva el mismo texto */ const m = a.length / 2; if (o.localName === 'AlternateContent' && todos(hijo(o, 'Choice'), 'txbxContent').length === m) todos(c, 'txbxContent')[(i + m) % a.length]?.replaceWith(k.cloneNode(true)); }
    r.append(c);
  }
  tablaX(t) {
    const o = this.nodos.get(t.dataset.t); if (firma(t) === this.firmas.get(t.dataset.t) && !t.dataset.f && !this.usados.get('t' + t.dataset.t)) { this.usados.set('t' + t.dataset.t, 1); return o.cloneNode(true); } this.usados.set('t' + t.dataset.t, 1);
    const k = o.cloneNode(false), dentro = [...t.querySelectorAll(':scope>tbody>tr')], porId = new Map(); for (const f of dentro) porId.set(f.dataset.tr, [...(porId.get(f.dataset.tr) || []), f]);
    const f = jf(t), intacta = dentro.length === this.cuentaFilas(o) && porId.size === dentro.length;
    const una = (tr) => { const src = this.nodos.get(tr.dataset.tr), n = src.cloneNode(false), cel = new Map(); for (const td of tr.children) if (td.dataset.tc) cel.set(td.dataset.tc, [...(cel.get(td.dataset.tc) || []), td]); const orden = [...tr.children].filter(x => x.dataset.tc), ids = new Map([...this.nodos].filter(([, v]) => v.parentNode === src || v.parentNode?.parentNode?.parentNode === src).map(([i, v]) => [v, i])); const mismas = orden.every((x, i) => i === 0 || true) && [...cel.values()].every(l => l.length === 1) && this.celdasVivas(src).every(c => cel.has(ids.get(c))); const vista = c => { const id = ids.get(c), l = id && cel.get(id); if (l) return this.celdaX(l[0], f); const vm = hijo(hijo(c, 'tcPr'), 'vMerge'); return vm ? c.cloneNode(true) : null; };
      for (const c of hijos(src)) { if (c.localName === 'tc') { if (mismas) { const x = vista(c); if (x) n.append(x); } else if (!n.querySelector?.(':scope>*') || !n._puestas) { n._puestas = 1; for (const td of orden) n.append(this.celdaX(td, f)); } } else if (c.localName === 'sdt' && todos(c, 'tc').length) { const s = c.cloneNode(true), so = hijos(hijo(c, 'sdtContent'), 'tc'); hijos(hijo(s, 'sdtContent'), 'tc').forEach((q, i) => { const x = vista(so[i]); if (x) q.replaceWith(x); }); n.append(s); } else n.append(c.cloneNode(true)); } if (porId.get(tr.dataset.tr)[0] !== tr) for (const a of [...n.attributes]) if (/paraId|textId/.test(a.localName)) n.removeAttributeNode(a); return n; };
    let puestas = false; for (const c of hijos(o)) {
      if (c.localName === 'tblGrid' && f.cols) { const g = this.el('tblGrid'); for (const w of f.cols) g.append(this.el('gridCol', { w: Math.round(w * 20) })); k.append(g); } else if (c.localName === 'tr') { if (intacta) { const tr = dentro.find(x => this.nodos.get(x.dataset.tr) === c); if (tr) k.append(una(tr)); } else if (!puestas) { puestas = true; for (const tr of dentro) k.append(una(tr)); } } else if (c.localName === 'sdt' && todos(c, 'tr').length) { const s = c.cloneNode(true), so = hijos(hijo(c, 'sdtContent'), 'tr'); hijos(hijo(s, 'sdtContent'), 'tr').forEach((q, i) => { const tr = dentro.find(x => this.nodos.get(x.dataset.tr) === so[i]); tr ? q.replaceWith(una(tr)) : q.remove(); }); if (intacta) k.append(s); else if (!puestas) { puestas = true; for (const tr of dentro) k.append(una(tr)); } } else k.append(c.cloneNode(true));
    } return k;
  }
  cuentaFilas(o) { let n = 0; for (const f of hijos(o)) n += f.localName === 'tr' ? 1 : f.localName === 'sdt' ? hijos(hijo(f, 'sdtContent'), 'tr').length : 0; return n; }
  celdasVivas(tr) { const l = []; for (const c of hijos(tr)) l.push(...(c.localName === 'tc' ? [c] : c.localName === 'sdt' ? hijos(hijo(c, 'sdtContent'), 'tc') : [])); return l.filter(c => { const v = hijo(hijo(c, 'tcPr'), 'vMerge'); return !v || at(v, 'val') === 'restart'; }); }
  celdaX(td, f) { const o = this.nodos.get(td.dataset.tc), k = o.cloneNode(false); this.llenar(k, td, o); if (f.cols) { const i = [...td.parentElement.children].indexOf(td), w = hijo(hijo(k, 'tcPr'), 'tcW'); if (w && f.cols[i]) { w.setAttributeNS(this.W, 'w:w', Math.round(f.cols[i] * 20)); w.setAttributeNS(this.W, 'w:type', 'dxa'); } } return k; }
}

const num2 = e => parseFloat(e?.textContent) || 0;
function giro(e, x) { const r = num(x, 'rot') / 60000, f = at(x, 'flipH') === '1', g = at(x, 'flipV') === '1'; if (r || f || g) e.style.transform = `${r ? `rotate(${r}deg)` : ''}${f ? 'scaleX(-1)' : ''}${g ? 'scaleY(-1)' : ''}`; }
function mate(e) {
  const f = n => hijos(n).map(v).join(''), v = n => { const h = k => hijo(n, k), q = s => s.length > 1 && /[+\-*/ ]/.test(s) ? `(${s})` : s; switch (n.localName) { case 't': return n.textContent; case 'f': return q(f(h('num'))) + '/' + q(f(h('den'))); case 'sSup': return f(h('e')) + '^' + q(f(h('sup'))); case 'sSub': return f(h('e')) + '_' + q(f(h('sub'))); case 'sSubSup': return f(h('e')) + '_' + q(f(h('sub'))) + '^' + q(f(h('sup'))); case 'rad': return '√(' + f(h('e')) + ')'; case 'nary': return (at(ruta(n, 'naryPr', 'chr'), 'val') || '∫') + (h('sub') ? '_' + q(f(h('sub'))) : '') + (h('sup') ? '^' + q(f(h('sup'))) : '') + ' ' + f(h('e')); case 'd': return '(' + hijos(n, 'e').map(f).join(', ') + ')'; case 'ctrlPr': case 'rPr': return ''; default: return /Pr$/.test(n.localName) ? '' : f(n); } }; return v(e);
}
/** Si al borrar texto quedó medio campo o medio marcador, se quita la otra mitad: así Word no lo marca como dañado. */
function equilibrar(k) {
  const pila = [], fuera = []; for (const c of todos(k, 'fldChar')) { const t = at(c, 'fldCharType'); if (t === 'begin') pila.push([c]); else if (!pila.length) fuera.push(c); else { pila[pila.length - 1].push(c); if (t === 'end') pila.pop(); } } for (const l of pila) fuera.push(...l); for (const c of fuera) c.remove();
  if (pila.length) { let prof = 0; const w = [...k.getElementsByTagNameNS('*', '*')].filter(n => n.localName === 'fldChar' || n.localName === 'instrText'); for (const n of w) { if (n.localName === 'fldChar') prof += { begin: 1, end: -1 }[at(n, 'fldCharType')] || 0; else if (prof <= 0) n.remove(); } }
  for (const [a, b] of [['bookmarkStart', 'bookmarkEnd'], ['commentRangeStart', 'commentRangeEnd'], ['permStart', 'permEnd']]) { const A = todos(k, a), B = todos(k, b), ia = new Set(A.map(e => at(e, 'id'))), ib = new Set(B.map(e => at(e, 'id'))); for (const e of A) if (!ib.has(at(e, 'id'))) e.remove(); for (const e of B) if (!ia.has(at(e, 'id'))) e.remove(); const v = new Set(); for (const e of A) if (v.has(at(e, 'id'))) e.remove(); else v.add(at(e, 'id')); }
}
export { esc };

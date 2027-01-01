/* Ayudas para leer y escribir XML por nombre local, sin depender del prefijo que use cada programa. */
export function leer(t, nombre = 'una parte') {
  if (/<!DOCTYPE|<!ENTITY/i.test(t.slice(0, 2000))) throw new Error('El archivo trae ' + nombre + ' con definiciones que no son de un documento normal. No lo abrí.');
  const d = new DOMParser().parseFromString(t.replace(/^\uFEFF/, ''), 'application/xml');
  if (d.getElementsByTagName('parsererror').length) throw new Error('El archivo está dañado: no pude leer ' + nombre + '. No lo modifiqué.');
  return d;
}
export const escribir = d => '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n' + new XMLSerializer().serializeToString(d.documentElement || d);
export const hijos = (e, n) => { const r = []; if (e) for (let c = e.firstElementChild; c; c = c.nextElementSibling) if (!n || c.localName === n) r.push(c); return r; };
export const hijo = (e, n) => { if (e) for (let c = e.firstElementChild; c; c = c.nextElementSibling) if (c.localName === n) return c; return null; };
export const ruta = (e, ...n) => { for (const x of n) { e = hijo(e, x); if (!e) return null; } return e; };
export const todos = (e, n) => e ? [...e.getElementsByTagNameNS('*', n)] : [];
export function at(e, n) { if (!e) return null; for (const a of e.attributes) if (a.localName === n) return a.value; return null; }
export const num = (e, n, def = 0) => { const v = parseFloat(at(e, n)); return Number.isFinite(v) ? v : def; };
export const si = e => { if (!e) return undefined; const v = at(e, 'val'); return !(v === '0' || v === 'false' || v === 'off' || v === 'none'); };
export const esc = s => String(s ?? '').replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c]).replace(/[\x00-\x08\x0B\x0C\x0E-\x1F\uFFFE\uFFFF]/g, '');
/** Mete un hijo respetando el orden que exige el esquema. */
export function enOrden(padre, nuevo, orden) {
  const v = hijo(padre, nuevo.localName); if (v) { padre.replaceChild(nuevo, v); return nuevo; }
  const k = orden.indexOf(nuevo.localName);
  for (let c = padre.firstElementChild; c; c = c.nextElementSibling) { const j = orden.indexOf(c.localName); if (j > k || j < 0 && c.localName.endsWith('Change')) { padre.insertBefore(nuevo, c); return nuevo; } }
  padre.appendChild(nuevo); return nuevo;
}
export const quitarHijo = (e, n) => { const c = hijo(e, n); if (c) c.remove(); };
/** Crea un pedazo de XML a partir de texto, con los espacios de nombres que hagan falta. */
export function trozo(doc, xml, ns) {
  const d = leer('<r ' + Object.entries(ns).map(([k, v]) => `xmlns:${k}="${v}"`).join(' ') + '>' + xml + '</r>', 'un pedazo');
  return doc.importNode(d.documentElement.firstElementChild, true);
}

export const NS = {
  r: 'http://schemas.openxmlformats.org/officeDocument/2006/relationships',
  rel: 'http://schemas.openxmlformats.org/package/2006/relationships',
  ct: 'http://schemas.openxmlformats.org/package/2006/content-types',
  a: 'http://schemas.openxmlformats.org/drawingml/2006/main',
  w: 'http://schemas.openxmlformats.org/wordprocessingml/2006/main',
  wp: 'http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing',
  pic: 'http://schemas.openxmlformats.org/drawingml/2006/picture',
  p: 'http://schemas.openxmlformats.org/presentationml/2006/main',
  s: 'http://schemas.openxmlformats.org/spreadsheetml/2006/main',
};
const MIME = { png: 'image/png', jpg: 'image/jpeg', jpeg: 'image/jpeg', gif: 'image/gif', bmp: 'image/bmp', webp: 'image/webp', svg: 'image/svg+xml', tif: 'image/tiff', tiff: 'image/tiff' };

/** Paquete de Office: relaciones, tipos de contenido y medios. */
export class Paquete {
  constructor(zip) { this.zip = zip; this.rels = new Map(); this.urls = new Map(); this.xmls = new Map(); this.sucios = new Set(); if (!zip.tiene('[Content_Types].xml')) throw new Error('El archivo no es un documento de Office válido.'); this.tipos = leer(zip.texto('[Content_Types].xml'), 'el índice'); }
  xml(n) { if (!n) return null; n = this.zip.real(n); if (!n) return null; if (!this.xmls.has(n)) this.xmls.set(n, leer(this.zip.texto(n), '«' + n + '»')); return this.xmls.get(n); }
  relsDe(parte) {
    if (this.rels.has(parte)) return this.rels.get(parte);
    const i = parte.lastIndexOf('/'), n = parte.slice(0, i + 1) + '_rels/' + parte.slice(i + 1) + '.rels', real = this.zip.real(n);
    const doc = real ? leer(this.zip.texto(real), 'sus enlaces') : leer(`<Relationships xmlns="${NS.rel}"/>`);
    const o = { nombre: real || n, doc, base: parte.slice(0, i + 1), lista: hijos(doc.documentElement, 'Relationship').map(e => ({ id: at(e, 'Id'), tipo: (at(e, 'Type') || '').split('/').pop(), destino: at(e, 'Target') || '', externo: at(e, 'TargetMode') === 'External' })) };
    this.rels.set(parte, o); return o;
  }
  resolver(parte, destino) {
    if (destino.startsWith('/')) return this.zip.real(destino);
    const t = (this.relsDe(parte).base + destino).split('/'), r = []; for (const x of t) if (x === '..') r.pop(); else if (x !== '.' && x) r.push(x); return this.zip.real(r.join('/'));
  }
  porId(parte, id) { const r = this.relsDe(parte).lista.find(x => x.id === id); return r && !r.externo ? this.resolver(parte, r.destino) : null; }
  enlace(parte, id) { const r = this.relsDe(parte).lista.find(x => x.id === id); return r && r.externo ? r.destino : null; }
  porTipo(parte, tipo) { return this.relsDe(parte).lista.filter(x => x.tipo === tipo && !x.externo).map(x => this.resolver(parte, x.destino)).filter(Boolean); }
  /** Dirección local de una imagen, o null si el navegador no sabe mostrarla (EMF, WMF, TIFF). */
  imagen(n) {
    if (!n) return null; if (this.urls.has(n)) return this.urls.get(n);
    const m = MIME[n.split('.').pop().toLowerCase()]; let u = null;
    if (m && !m.includes('tiff')) u = this.zip.url(n, m); if (!u && m && !m.includes('tiff')) { const b = this.zip.bytes(n); if (b) u = URL.createObjectURL(new Blob([b], { type: m })); }
    this.urls.set(n, u); return u;
  }
  agregarRel(parte, tipo, destino, externo) {
    const o = this.relsDe(parte); let k = 1; while (o.lista.some(x => x.id === 'rIdBark' + k)) k++;
    const id = 'rIdBark' + k, e = o.doc.createElementNS(NS.rel, 'Relationship');
    const T = tipo.includes('://') ? tipo : NS.r + '/' + tipo;
    e.setAttribute('Id', id); e.setAttribute('Type', T); e.setAttribute('Target', destino); if (externo) e.setAttribute('TargetMode', 'External');
    o.doc.documentElement.appendChild(e); o.lista.push({ id, tipo: T.split('/').pop(), destino, externo: !!externo }); this.zip.poner(o.nombre, escribir(o.doc)); return id;
  }
  quitarRel(parte, id) { const o = this.relsDe(parte); o.lista = o.lista.filter(x => x.id !== id); hijos(o.doc.documentElement).filter(e => at(e, 'Id') === id).forEach(e => e.remove()); this.zip.poner(o.nombre, escribir(o.doc)); }
  tipo(parte, contenido) {
    const r = this.tipos.documentElement, e = this.tipos.createElementNS(NS.ct, 'Override'); hijos(r, 'Override').filter(x => at(x, 'PartName') === '/' + parte).forEach(x => x.remove());
    if (contenido) { e.setAttribute('PartName', '/' + parte); e.setAttribute('ContentType', contenido); r.appendChild(e); } this.zip.poner('[Content_Types].xml', escribir(this.tipos));
  }
  extension(ext, contenido) {
    const r = this.tipos.documentElement; if (hijos(r, 'Default').some(x => (at(x, 'Extension') || '').toLowerCase() === ext)) return;
    const e = this.tipos.createElementNS(NS.ct, 'Default'); e.setAttribute('Extension', ext); e.setAttribute('ContentType', contenido); r.insertBefore(e, r.firstChild); this.zip.poner('[Content_Types].xml', escribir(this.tipos));
  }
  agregarImagen(parte, carpeta, bytes, ext) {
    ext = ext === 'jpeg' ? 'jpg' : ext; this.extension(ext, MIME[ext]); let k = 1; while (this.zip.real(`${carpeta}/media/bark${k}.${ext}`)) k++;
    const n = `${carpeta}/media/bark${k}.${ext}`; this.zip.poner(n, bytes);
    const base = this.relsDe(parte).base, sube = base.slice(carpeta.length + 1).split('/').filter(Boolean).map(() => '../').join('');
    return { id: this.agregarRel(parte, 'image', sube + `media/bark${k}.${ext}`), nombre: n };
  }
}

// ------------------------------------------------------------------ colores del tema
const rgb = h => [0, 2, 4].map(i => parseInt(h.slice(i, i + 2), 16));
const hex = a => a.map(v => Math.round(Math.max(0, Math.min(255, v))).toString(16).padStart(2, '0')).join('').toUpperCase();
function aHsl([r, g, b]) { r /= 255; g /= 255; b /= 255; const M = Math.max(r, g, b), m = Math.min(r, g, b), l = (M + m) / 2, d = M - m; if (!d) return [0, 0, l]; const s = l > .5 ? d / (2 - M - m) : d / (M + m); const h = M === r ? (g - b) / d + (g < b ? 6 : 0) : M === g ? (b - r) / d + 2 : (r - g) / d + 4; return [h / 6, s, l]; }
function deHsl([h, s, l]) { if (!s) return [l, l, l].map(v => v * 255); const q = l < .5 ? l * (1 + s) : l + s - l * s, p = 2 * l - q; const f = t => { t = (t + 1) % 1; return t < 1 / 6 ? p + (q - p) * 6 * t : t < .5 ? q : t < 2 / 3 ? p + (q - p) * (2 / 3 - t) * 6 : p; }; return [f(h + 1 / 3), f(h), f(h - 1 / 3)].map(v => v * 255); }
export function matiz(h, tinte) { // tint de Excel y themeTint/themeShade de Word: de -1 a 1
  const x = aHsl(rgb(h)); x[2] = tinte < 0 ? x[2] * (1 + tinte) : x[2] * (1 - tinte) + tinte; return hex(deHsl(x));
}
const NOMBRES = { black: '000000', white: 'FFFFFF', red: 'FF0000', green: '008000', blue: '0000FF', yellow: 'FFFF00', gray: '808080', cyan: '00FFFF', magenta: 'FF00FF', orange: 'FFA500', darkBlue: '00008B', lightGray: 'D3D3D3', silver: 'C0C0C0', navy: '000080' };
const UNCOLOR = /^(srgb|sys|prst|scrgb|hsl|scheme)Clr$/;
/** Office aclara y oscurece con la luz de verdad, no con los números del color: así salen sus mismos tonos. */
const luz = v => (v /= 255) <= .04045 ? v / 12.92 : ((v + .055) / 1.055) ** 2.4, deLuz = v => 255 * (v <= .0031308 ? v * 12.92 : 1.055 * v ** (1 / 2.4) - .055);
export class Tema {
  constructor(doc) {
    this.c = { dk1: '000000', lt1: 'FFFFFF', dk2: '44546A', lt2: 'E7E6E6', accent1: '4472C4', accent2: 'ED7D31', accent3: 'A5A5A5', accent4: 'FFC000', accent5: '5B9BD5', accent6: '70AD47', hlink: '0563C1', folHlink: '954F72' };
    this.mayor = 'Calibri Light'; this.menor = 'Calibri'; this.rellenos = []; this.fondos = []; this.lineas = []; this.efectos = [];
    const t = ruta(doc?.documentElement, 'themeElements'); if (!t) return;
    for (const e of hijos(hijo(t, 'clrScheme'))) { const s = e.firstElementChild; if (s) this.c[e.localName] = (at(s, 'lastClr') || at(s, 'val') || '000000').toUpperCase(); }
    this.mayor = at(ruta(t, 'fontScheme', 'majorFont', 'latin'), 'typeface') || this.mayor; this.menor = at(ruta(t, 'fontScheme', 'minorFont', 'latin'), 'typeface') || this.menor;
    this.rellenos = hijos(ruta(t, 'fmtScheme', 'fillStyleLst')); this.fondos = hijos(ruta(t, 'fmtScheme', 'bgFillStyleLst')); this.lineas = hijos(ruta(t, 'fmtScheme', 'lnStyleLst')); this.efectos = hijos(ruta(t, 'fmtScheme', 'effectStyleLst'));
  }
  fuente(n) { return !n ? null : /^\+mj/.test(n) || /^major/.test(n) ? this.mayor : /^\+mn/.test(n) || /^minor/.test(n) ? this.menor : n; }
  /** Color de DrawingML: devuelve {h:'RRGGBB', a:0..1} */
  color(e, mapa, ph) {
    const c = e && (UNCOLOR.test(e.localName) ? e : hijos(e).find(x => UNCOLOR.test(x.localName))); if (!c) return null;
    let h, v = at(c, 'val');
    if (c.localName === 'srgbClr') h = v; else if (c.localName === 'sysClr') h = at(c, 'lastClr') || (v === 'window' ? 'FFFFFF' : '000000');
    else if (c.localName === 'prstClr') h = NOMBRES[v] || '808080';
    else if (c.localName === 'scrgbClr') h = hex(['r', 'g', 'b'].map(k => num(c, k) / 100000 * 255));
    else if (c.localName === 'hslClr') h = hex(deHsl([num(c, 'hue') / 21600000, num(c, 'sat') / 100000, num(c, 'lum') / 100000]));
    else { if (v === 'phClr') { if (!ph) return null; h = ph.h; } else { v = mapa?.[v] || { bg1: 'lt1', tx1: 'dk1', bg2: 'lt2', tx2: 'dk2' }[v] || v; h = this.c[v] || '808080'; } }
    let x = rgb(h), a = v === 'phClr' && ph ? ph.a : 1;
    for (const m of hijos(c)) {
      const k = num(m, 'val') / 100000;
      if (m.localName === 'alpha') a = k;
      else if (m.localName === 'shade') x = x.map(q => deLuz(luz(q) * k)); else if (m.localName === 'tint') x = x.map(q => deLuz(1 - (1 - luz(q)) * k));
      else if (/^(lum|sat|hue)(Mod|Off)$/.test(m.localName)) { const s = aHsl(x), i = m.localName[0] === 'l' ? 2 : m.localName[0] === 's' ? 1 : 0; if (m.localName.endsWith('Mod')) s[i] *= k; else s[i] += i === 0 ? num(m, 'val') / 21600000 : k; s[1] = Math.min(1, Math.max(0, s[1])); s[2] = Math.min(1, Math.max(0, s[2])); x = deHsl(s); }
      else if (m.localName === 'gray') { const g = x[0] * .3 + x[1] * .59 + x[2] * .11; x = [g, g, g]; } else if (m.localName === 'inv') x = x.map(q => 255 - q);
    }
    return { h: hex(x), a };
  }
}
export const css = c => !c ? 'transparent' : c.a < 1 ? `rgba(${rgb(c.h).join(',')},${+c.a.toFixed(3)})` : '#' + c.h;
export const claro = h => { const [r, g, b] = rgb(h); return r * .299 + g * .587 + b * .114 > 150; };

// ------------------------------------------------------------------ letras: las libres con las mismas medidas que las de Office
const PAR = [[/^(calibri|carlito|aptos|segoe|corbel|candara)/i, 'Carlito', 1.2207], [/^(cambria|caladea|constantia)/i, 'Caladea', 1.172], [/^(arial|helvetica|liberation sans|arimo|verdana|tahoma|trebuchet)/i, 'Liberation Sans', 1.149], [/^(times|liberation serif|tinos|georgia|garamond|book antiqua|palatino|century|baskerville|didot|playfair|merriweather|lora)/i, 'Liberation Serif', 1.149], [/(courier|consolas|mono|cousine|menlo|cascadia)/i, 'Liberation Mono', 1.133]];
export function familia(n) { for (const [r, f] of PAR) if (r.test(n || '')) return `"${n.replace(/["\\;]/g, '')}","${f}",sans-serif`; return n ? `"${n.replace(/["\\;]/g, '')}","Liberation Sans",sans-serif` : 'inherit'; }
export function alto(n) { for (const [r, , k] of PAR) if (r.test(n || '')) return k; return 1.17; }
export function archivoFuente(n, b, i) { let f = 'Liberation Sans'; for (const [r, x] of PAR) if (r.test(n || '')) f = x; const s = (b ? 'Bold' : '') + (i && !/Mono/.test(f) ? 'Italic' : ''); return f.replace(' ', '') + '-' + (s || 'Regular') + '.ttf'; }
export const LETRAS = ['Calibri', 'Cambria', 'Arial', 'Times New Roman', 'Courier New', 'Georgia', 'Verdana', 'Aptos'];

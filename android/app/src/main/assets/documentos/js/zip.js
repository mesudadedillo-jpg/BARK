/* Contenedor ZIP de los documentos de Office y OpenDocument.
   Lo que no se cambia se vuelve a escribir tal cual venía, sin descomprimirlo: así no se puede dañar. */
import { Receta } from './disco.js';
const dv = u => new DataView(u.buffer, u.byteOffset, u.byteLength);
const TXT = new TextDecoder('utf-8'), ENC = new TextEncoder();
const LIMITE = 1.6e9; // una sola parte descomprimida: más que esto no cabe en la memoria (o es una bomba ZIP)
const n64 = (d, p) => d.getUint32(p, true) + d.getUint32(p + 4, true) * 4294967296, CORTADO = 'El archivo está dañado: su índice está cortado. No lo modifiqué.', DANADO = 'El archivo está dañado o incompleto: no encontré su índice. No lo modifiqué.';

let tabla;
export function crc32(u) {
  if (!tabla) { tabla = new Uint32Array(256); for (let i = 0; i < 256; i++) { let c = i; for (let k = 0; k < 8; k++) c = c & 1 ? 0xEDB88320 ^ (c >>> 1) : c >>> 1; tabla[i] = c >>> 0; } }
  let c = 0xFFFFFFFF; for (let i = 0; i < u.length; i++) c = tabla[(c ^ u[i]) & 255] ^ (c >>> 8); return (c ^ 0xFFFFFFFF) >>> 0;
}

export class Zip {
  constructor() { this.partes = new Map(); this.leido = 0; }

  /** El mismo archivo, sin cargarlo: se lee el índice y lo que es texto; las fotos y videos se quedan en el almacenamiento. */
  static async deDisco(D) {
    const T = D.length, k = Math.min(T, 65557 + 76), cola = await D.lee(T - k, k), z = new Zip(), q = Zip.final(cola, T - k); let f = q; if (q.en64 != null) { const b = await D.lee(q.en64, 56), d = dv(b); if (d.getUint32(0, true) !== 0x06064b50) throw new Error(CORTADO); f = { n: n64(d, 32), tam: n64(d, 40), pos: n64(d, 48) }; }
    if (f.pos + f.tam > T) throw new Error(CORTADO); const c = f.pos >= T - k ? cola.subarray(f.pos - (T - k)) : await D.lee(f.pos, f.tam), l = Zip.indice(c, 0, f.n); z.fuente = D;
    for (const e of l) { if (e.pos + 30 > T) throw new Error('El archivo está dañado: falta «' + e.nombre + '». No lo modifiqué.'); e.disco = D; z.partes.set(e.nombre, e); }
    // Lo que no es foto ni video se trae de una vez, juntando lo que está pegado.
    const ya = l.filter(e => !/\/(media|embeddings)\//i.test(e.nombre) || e.tc < 4096).sort((a, b) => a.pos - b.pos), G = []; for (const e of ya) { const fin = e.pos + 30 + e.nombre.length * 3 + 1100 + e.tc, g = G.at(-1); if (g && e.pos - g.fin < 65536 && fin - g.ini < 32e6) { g.fin = Math.max(g.fin, fin); g.l.push(e); } else G.push({ ini: e.pos, fin, l: [e] }); }
    for (const g of G) { const b = await D.lee(g.ini, g.fin - g.ini), d = dv(b); for (const e of g.l) { const p = e.pos - g.ini; if (d.getUint32(p, true) !== 0x04034b50) throw new Error('El archivo está dañado: falta «' + e.nombre + '». No lo modifiqué.'); const i = p + 30 + d.getUint16(p + 26, true) + d.getUint16(p + 28, true); e.comp = i + e.tc <= b.length ? b.slice(i, i + e.tc) : await D.lee(g.ini + i, e.tc); } }
    return z;
  }
  /** Busca el final del ZIP: {n, tam, pos}, o {en64} si es de los muy grandes. */
  static final(u, base) { const d = dv(u); for (let i = u.length - 22; i >= Math.max(0, u.length - 65557); i--) if (d.getUint32(i, true) === 0x06054b50) { const n = d.getUint16(i + 10, true), tam = d.getUint32(i + 12, true), pos = d.getUint32(i + 16, true); if (n === 0xFFFF || pos === 0xFFFFFFFF || tam === 0xFFFFFFFF) { if (i < 20 || d.getUint32(i - 20, true) !== 0x07064b50) { if (pos === 0xFFFFFFFF) throw new Error(CORTADO); } else return { en64: n64(d, i - 12), base }; } return { n, tam, pos }; } throw new Error(DANADO); }
  /** El índice: una lista de {nombre, metodo, fecha, crc, tam, tc, ext, utf, pos}. */
  static indice(u, p, n) {
    const d = dv(u), l = []; for (let i = 0; i < n; i++) {
      if (p + 46 > u.length || d.getUint32(p, true) !== 0x02014b50) throw new Error(CORTADO); const ban = d.getUint16(p + 8, true), e = { metodo: d.getUint16(p + 10, true), fecha: d.getUint32(p + 12, true), crc: d.getUint32(p + 16, true), tc: d.getUint32(p + 20, true), tam: d.getUint32(p + 24, true), ext: d.getUint32(p + 38, true), utf: ban & 0x800, pos: d.getUint32(p + 42, true) }, ln = d.getUint16(p + 28, true), le = d.getUint16(p + 30, true), lc = d.getUint16(p + 32, true); e.nombre = TXT.decode(u.subarray(p + 46, p + 46 + ln));
      for (let x = p + 46 + ln, f = x + le; x + 4 <= f;) { const t = d.getUint16(x, true), k = d.getUint16(x + 2, true); if (t === 1) { let y = x + 4; for (const c of ['tam', 'tc', 'pos']) if (e[c] === 0xFFFFFFFF && y + 8 <= f) { e[c] = n64(d, y); y += 8; } } x += 4 + k; }
      if (ban & 1) throw new Error('El archivo está protegido con contraseña. Ábrelo donde lo creaste, quítale la contraseña y vuelve a intentarlo.'); p += 46 + ln + le + lc; l.push(e);
    } return l;
  }
  static abrir(u) {
    if (u instanceof Zip) return u.clonar();
    const z = new Zip(), d = dv(u); let f = Zip.final(u, 0); if (f.en64 != null) { if (f.en64 + 56 > u.length || d.getUint32(f.en64, true) !== 0x06064b50) throw new Error(CORTADO); f = { n: n64(d, f.en64 + 32), pos: n64(d, f.en64 + 48) }; }
    for (const e of Zip.indice(u, f.pos, f.n)) {
      if (e.pos + 30 > u.length || d.getUint32(e.pos, true) !== 0x04034b50) throw new Error('El archivo está dañado: falta «' + e.nombre + '». No lo modifiqué.');
      const ini = e.pos + 30 + d.getUint16(e.pos + 26, true) + d.getUint16(e.pos + 28, true); if (ini + e.tc > u.length) throw new Error('El archivo está incompleto: «' + e.nombre + '» está cortado. No lo modifiqué.');
      const { pos, tc, ...x } = e; void pos; void tc; z.partes.set(e.nombre, { ...x, comp: u.subarray(ini, ini + e.tc) });
    }
    return z;
  }

  nombres() { return [...this.partes.keys()]; }
  tiene(n) { return this.partes.has(n); }
  /** Encuentra una parte aunque cambien mayúsculas o la diagonal del principio. */
  real(n) { n = n.replace(/^\//, ''); if (this.partes.has(n)) return n; const m = n.toLowerCase(); return this.nombres().find(x => x.toLowerCase() === m); }

  bytes(n) {
    const e = this.partes.get(this.real(n)); if (!e) return null;
    if (e.datos) return e.datos;
    if (!e.comp) throw new Error('«' + n + '» se lee aparte.'); if (e.tam > LIMITE) throw new Error('«' + n + '» no cabe en la memoria de este teléfono.');
    let r;
    if (e.metodo === 0) r = e.comp;
    else if (e.metodo === 8) { try { r = fflate.inflateSync(e.comp, { out: new Uint8Array(e.tam) }); } catch { throw new Error('El archivo está dañado: no pude leer «' + n + '». No lo modifiqué.'); } }
    else throw new Error('«' + n + '» usa una compresión que no conozco.');
    if (r.length !== e.tam || crc32(r) !== e.crc) throw new Error('El archivo está dañado: «' + n + '» no coincide con su comprobación. No lo modifiqué.');
    return r;
  }
  /** Igual, pero también para lo que se quedó en el almacenamiento. */
  async trae(n) { const e = this.partes.get(this.real(n)); if (!e || e.datos || e.comp) return this.bytes(n); const r = await fetch(e.disco.parte(e, 'application/octet-stream')); if (!r.ok) throw new Error('No pude leer «' + n + '».'); return new Uint8Array(await r.arrayBuffer()); }
  /** Dirección directa de una parte que está en el almacenamiento, o null si ya está en la memoria. */
  url(n, mime) { const e = this.partes.get(this.real(n)); return e && !e.datos && !e.comp && e.disco ? e.disco.parte(e, mime) : null; }
  texto(n) {
    const b = this.bytes(n); if (!b) return null;
    if (b[0] === 0xFF && b[1] === 0xFE) return new TextDecoder('utf-16le').decode(b);
    if (b[0] === 0xFE && b[1] === 0xFF) return new TextDecoder('utf-16be').decode(b);
    return TXT.decode(b);
  }
  poner(n, v, sinComprimir) {
    const datos = typeof v === 'string' ? ENC.encode(v) : v; n = this.real(n) || n;
    this.partes.set(n, { ...(this.partes.get(n) || {}), nombre: n, datos, sinComprimir, disco: null });
  }
  quitar(n) { this.partes.delete(this.real(n)); }
  clonar() { const z = new Zip(); z.fuente = this.fuente; for (const [k, e] of this.partes) z.partes.set(k, { ...e }); return z; }

  /** Bytes, o una receta si trae partes en el almacenamiento. Lo que no cambió va tal cual venía. */
  guardar() {
    const L = [], centro = []; let pos = 0, varias = false; const a = new Date(), hoy = (((a.getFullYear() - 1980) << 25) | ((a.getMonth() + 1) << 21) | (a.getDate() << 16) | (a.getHours() << 11) | (a.getMinutes() << 5) | (a.getSeconds() >> 1)) >>> 0, M = 0xFFFFFFFF, p64 = (d, p, v) => { d.setUint32(p, v % 4294967296, true); d.setUint32(p + 4, Math.floor(v / 4294967296), true); };
    for (const e of this.partes.values()) {
      let { comp, metodo, crc, tam, fecha } = e, tc = comp?.length ?? e.tc;
      if (e.datos) { crc = crc32(e.datos); tam = e.datos.length; fecha = hoy; if (e.sinComprimir) { comp = e.datos; metodo = 0; } else { comp = fflate.deflateSync(e.datos, { level: 6 }); metodo = 8; } tc = comp.length; }
      const nb = ENC.encode(e.nombre), ascii = nb.length === e.nombre.length, ban = ascii && !e.utf ? 0 : 0x800, g64 = tam >= M || tc >= M, x64 = g64 || pos >= M, v = x64 ? 45 : 20;
      const l = new Uint8Array(30 + nb.length + (g64 ? 20 : 0)), d = dv(l);
      d.setUint32(0, 0x04034b50, true); d.setUint16(4, v, true); d.setUint16(6, ban, true); d.setUint16(8, metodo, true); d.setUint32(10, fecha, true); d.setUint32(14, crc, true); d.setUint32(18, g64 ? M : tc, true); d.setUint32(22, g64 ? M : tam, true); d.setUint16(26, nb.length, true); l.set(nb, 30); if (g64) { d.setUint16(28, 20, true); const q = 30 + nb.length; d.setUint16(q, 1, true); d.setUint16(q + 2, 16, true); p64(d, q + 4, tam); p64(d, q + 12, tc); }
      const c = new Uint8Array(46 + nb.length + (x64 ? 28 : 0)), g = dv(c);
      g.setUint32(0, 0x02014b50, true); g.setUint16(4, v, true); g.setUint16(6, v, true); g.setUint16(8, ban, true); g.setUint16(10, metodo, true); g.setUint32(12, fecha, true); g.setUint32(16, crc, true); g.setUint32(20, x64 ? M : tc, true); g.setUint32(24, x64 ? M : tam, true); g.setUint16(28, nb.length, true); g.setUint32(38, e.ext || 0, true); g.setUint32(42, x64 ? M : pos, true); c.set(nb, 46); if (x64) { g.setUint16(30, 28, true); const q = 46 + nb.length; g.setUint16(q, 1, true); g.setUint16(q + 2, 24, true); p64(g, q + 4, tam); p64(g, q + 12, tc); p64(g, q + 20, pos); }
      L.push(l); if (comp) L.push(comp); else { L.push({ id: e.disco.id, pos: e.pos, n: tc, zip: true }); varias = true; } centro.push(c); pos += l.length + tc;
    }
    const tc = centro.reduce((s, c) => s + c.length, 0), n = centro.length, z64 = pos >= M || pos + tc >= M || n >= 0xFFFF, fin = new Uint8Array(22 + (z64 ? 76 : 0)), d = dv(fin); let o = 0;
    if (z64) { d.setUint32(0, 0x06064b50, true); p64(d, 4, 44); d.setUint16(12, 45, true); d.setUint16(14, 45, true); p64(d, 24, n); p64(d, 32, n); p64(d, 40, tc); p64(d, 48, pos); d.setUint32(56, 0x07064b50, true); p64(d, 64, pos + tc); d.setUint32(72, 1, true); o = 76; }
    d.setUint32(o, 0x06054b50, true); d.setUint16(o + 8, Math.min(n, 0xFFFF), true); d.setUint16(o + 10, Math.min(n, 0xFFFF), true); d.setUint32(o + 12, z64 ? M : tc, true); d.setUint32(o + 16, z64 ? M : pos, true);
    const T = [...L, ...centro, fin]; if (varias) return new Receta(junta(T)); const r = new Uint8Array(pos + tc + fin.length); let p = 0; for (const x of T) { r.set(x, p); p += x.length; } return r;
  }
}
/** Pega los pedazos chicos seguidos, para mandarlos juntos. */
function junta(l) { const r = []; let b = [], n = 0; const echa = () => { if (!n) return; const u = new Uint8Array(n); let p = 0; for (const x of b) { u.set(x, p); p += x.length; } r.push(u); b = []; n = 0; }; for (const x of l) { if (x instanceof Uint8Array) { b.push(x); n += x.length; if (n > 16e6) echa(); } else { echa(); r.push(x); } } echa(); return r; }

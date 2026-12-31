/* Contenedor ZIP de los documentos de Office y OpenDocument.
   Lo que no se cambia se vuelve a escribir tal cual venía, sin descomprimirlo: así no se puede dañar. */
const dv = u => new DataView(u.buffer, u.byteOffset, u.byteLength);
const TXT = new TextDecoder('utf-8'), ENC = new TextEncoder();
const LIMITE = 700e6; // descomprimido: más que esto no cabe en un teléfono (o es una bomba ZIP)

let tabla;
export function crc32(u) {
  if (!tabla) { tabla = new Uint32Array(256); for (let i = 0; i < 256; i++) { let c = i; for (let k = 0; k < 8; k++) c = c & 1 ? 0xEDB88320 ^ (c >>> 1) : c >>> 1; tabla[i] = c >>> 0; } }
  let c = 0xFFFFFFFF; for (let i = 0; i < u.length; i++) c = tabla[(c ^ u[i]) & 255] ^ (c >>> 8); return (c ^ 0xFFFFFFFF) >>> 0;
}

export class Zip {
  constructor() { this.partes = new Map(); this.leido = 0; }

  static abrir(u) {
    const z = new Zip(), d = dv(u);
    let f = -1;
    for (let i = u.length - 22; i >= Math.max(0, u.length - 65557); i--) if (d.getUint32(i, true) === 0x06054b50) { f = i; break; }
    if (f < 0) throw new Error('El archivo está dañado o incompleto: no encontré su índice. No lo modifiqué.');
    const n = d.getUint16(f + 10, true); let p = d.getUint32(f + 16, true), total = 0;
    if (n === 0xFFFF || p === 0xFFFFFFFF) throw new Error('El archivo es demasiado grande para abrirlo aquí.');
    for (let i = 0; i < n; i++) {
      if (p + 46 > u.length || d.getUint32(p, true) !== 0x02014b50) throw new Error('El archivo está dañado: su índice está cortado. No lo modifiqué.');
      const banderas = d.getUint16(p + 8, true), metodo = d.getUint16(p + 10, true), fecha = d.getUint32(p + 12, true), crc = d.getUint32(p + 16, true), tc = d.getUint32(p + 20, true), tam = d.getUint32(p + 24, true);
      const ln = d.getUint16(p + 28, true), le = d.getUint16(p + 30, true), lc = d.getUint16(p + 32, true), ext = d.getUint32(p + 38, true), pos = d.getUint32(p + 42, true);
      const nombre = TXT.decode(u.subarray(p + 46, p + 46 + ln)); p += 46 + ln + le + lc;
      if (banderas & 1) throw new Error('El archivo está protegido con contraseña. Ábrelo donde lo creaste, quítale la contraseña y vuelve a intentarlo.');
      if (pos + 30 > u.length || d.getUint32(pos, true) !== 0x04034b50) throw new Error('El archivo está dañado: falta «' + nombre + '». No lo modifiqué.');
      const ini = pos + 30 + d.getUint16(pos + 26, true) + d.getUint16(pos + 28, true);
      if (ini + tc > u.length) throw new Error('El archivo está incompleto: «' + nombre + '» está cortado. No lo modifiqué.');
      total += tam; if (total > LIMITE) throw new Error('El archivo es demasiado grande para abrirlo aquí.');
      z.partes.set(nombre, { nombre, metodo, fecha, crc, tam, ext, utf: banderas & 0x800, comp: u.subarray(ini, ini + tc) });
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
    let r;
    if (e.metodo === 0) r = e.comp;
    else if (e.metodo === 8) { try { r = fflate.inflateSync(e.comp, { out: new Uint8Array(e.tam) }); } catch { throw new Error('El archivo está dañado: no pude leer «' + n + '». No lo modifiqué.'); } }
    else throw new Error('«' + n + '» usa una compresión que no conozco.');
    if (r.length !== e.tam || crc32(r) !== e.crc) throw new Error('El archivo está dañado: «' + n + '» no coincide con su comprobación. No lo modifiqué.');
    return r;
  }
  texto(n) {
    const b = this.bytes(n); if (!b) return null;
    if (b[0] === 0xFF && b[1] === 0xFE) return new TextDecoder('utf-16le').decode(b);
    if (b[0] === 0xFE && b[1] === 0xFF) return new TextDecoder('utf-16be').decode(b);
    return TXT.decode(b);
  }
  poner(n, v, sinComprimir) {
    const datos = typeof v === 'string' ? ENC.encode(v) : v; n = this.real(n) || n;
    this.partes.set(n, { ...(this.partes.get(n) || {}), nombre: n, datos, sinComprimir });
  }
  quitar(n) { this.partes.delete(this.real(n)); }
  clonar() { const z = new Zip(); for (const [k, e] of this.partes) z.partes.set(k, { ...e }); return z; }

  guardar() {
    const locales = [], centro = []; let pos = 0;
    const a = new Date(), hoy = (((a.getFullYear() - 1980) << 25) | ((a.getMonth() + 1) << 21) | (a.getDate() << 16) | (a.getHours() << 11) | (a.getMinutes() << 5) | (a.getSeconds() >> 1)) >>> 0;
    for (const e of this.partes.values()) {
      let { comp, metodo, crc, tam, fecha } = e;
      if (e.datos) { crc = crc32(e.datos); tam = e.datos.length; fecha = hoy; if (e.sinComprimir) { comp = e.datos; metodo = 0; } else { comp = fflate.deflateSync(e.datos, { level: 6 }); metodo = 8; } }
      const nb = ENC.encode(e.nombre), ascii = nb.length === e.nombre.length, ban = ascii && !e.utf ? 0 : 0x800;
      const l = new Uint8Array(30 + nb.length), d = dv(l);
      d.setUint32(0, 0x04034b50, true); d.setUint16(4, 20, true); d.setUint16(6, ban, true); d.setUint16(8, metodo, true); d.setUint32(10, fecha, true); d.setUint32(14, crc, true); d.setUint32(18, comp.length, true); d.setUint32(22, tam, true); d.setUint16(26, nb.length, true); l.set(nb, 30);
      const c = new Uint8Array(46 + nb.length), g = dv(c);
      g.setUint32(0, 0x02014b50, true); g.setUint16(4, 20, true); g.setUint16(6, 20, true); g.setUint16(8, ban, true); g.setUint16(10, metodo, true); g.setUint32(12, fecha, true); g.setUint32(16, crc, true); g.setUint32(20, comp.length, true); g.setUint32(24, tam, true); g.setUint16(28, nb.length, true); g.setUint32(38, e.ext || 0, true); g.setUint32(42, pos, true); c.set(nb, 46);
      locales.push(l, comp); centro.push(c); pos += l.length + comp.length;
    }
    const tc = centro.reduce((s, c) => s + c.length, 0), fin = new Uint8Array(22), d = dv(fin);
    d.setUint32(0, 0x06054b50, true); d.setUint16(8, centro.length, true); d.setUint16(10, centro.length, true); d.setUint32(12, tc, true); d.setUint32(16, pos, true);
    const r = new Uint8Array(pos + tc + 22); let p = 0;
    for (const x of [...locales, ...centro, fin]) { r.set(x, p); p += x.length; }
    return r;
  }
}

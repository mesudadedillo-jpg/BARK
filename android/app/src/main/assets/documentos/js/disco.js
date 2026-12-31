/* Archivos pesados: se quedan en el almacenamiento y de ahí se lee solo el pedazo que hace falta.
   Al guardar tampoco pasan por la memoria: se arma una receta («de aquí a allá, tal cual; luego estos bytes nuevos») y Android pega las partes. */
/** Desde este tamaño ya no se carga entero. */
export const GRANDE = 24e6;
/** Los archivos de trabajo que están en uso, para tirarlos al cerrar. */
export const vivos = new Set();
export class Disco {
  constructor(id, tam) { this.id = id; this.length = tam; vivos.add(id); }
  /** n bytes desde i. */
  async lee(i, n) { i = Math.max(0, i); n = Math.min(n, this.length - i); if (n <= 0) return new Uint8Array(0); const r = await fetch(`_e/${this.id}?i=${i}&n=${n}`); if (!r.ok) throw new Error('No pude leer el archivo. Ábrelo otra vez.'); const b = new Uint8Array(await r.arrayBuffer()); if (b.length !== n) throw new Error('No pude leer completo el archivo. Ábrelo otra vez.'); return b; }
  async todo() { try { return await this.lee(0, this.length); } catch (e) { if (e instanceof RangeError || /alloc|memory|length/i.test(e.message)) throw new Error(sinMemoria(this.length)); throw e; } }
  /** Dirección de una parte de un ZIP, para que la pantalla la pida solo cuando la enseña. */
  parte(e, mime) { return `_z/${this.id}?l=${e.pos}&c=${e.tc}&n=${e.tam}&m=${e.metodo}&t=${encodeURIComponent(mime)}`; }
  get partes() { return [{ id: this.id, pos: 0, n: this.length }]; }
}
/** Un archivo por armar. l: bytes sueltos o {id, pos, n} de un archivo guardado ({zip: true}: pos es el encabezado de una parte del ZIP). */
export class Receta {
  constructor(l) { this.partes = l; this.length = l.reduce((s, x) => s + (x.n ?? x.length), 0); }
  /** Se puede leer como si ya estuviera armado (si no trae partes de ZIP). */
  async lee(i, n) { n = Math.min(n, this.length - i); const r = new Uint8Array(Math.max(0, n)); let p = 0; for (const x of this.partes) { const k = x.n ?? x.length, a = Math.max(i, p), b = Math.min(i + n, p + k); if (a < b) r.set(x instanceof Uint8Array ? x.subarray(a - p, b - p) : await Disco.prototype.lee.call({ id: x.id, length: x.pos + x.n }, x.pos + a - p, b - a), a - i); p += k; } return r; }
  async todo() { return Disco.prototype.todo.call(this); }
}
export const enDisco = b => b instanceof Disco || b instanceof Receta;
export const sinMemoria = n => `A este teléfono no le alcanza la memoria para cambiar un archivo de ${Math.round(n / 1e6)} MB. Verlo y presentarlo sí se puede. Cierra otras apps y vuelve a intentar.`;

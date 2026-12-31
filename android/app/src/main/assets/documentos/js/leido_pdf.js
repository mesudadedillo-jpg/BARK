/* Hojas que son una foto: se leen solas al editar y su texto queda igual que el de cualquier PDF, para escribir, mover y darle formato ahí mismo.
   La foto no se toca hasta que la persona cambia algo; entonces se tapa solo ese renglón con el color de su papel y se escribe texto de verdad. */
import { el, icono, tostada, mensaje } from './ui.js';
import { lienzo, aBlob } from './imagenes.js';
import { Metro, parrafos, sinRayas } from './letras.js';
const PX = 96 / 72, hex = c => '#' + c.map(v => Math.max(0, Math.min(255, Math.round(v))).toString(16).padStart(2, '0')).join('');
let metro = null; const med = l => { const s = [...l].sort((a, b) => a - b); return s[s.length >> 1]; };
const medida = async () => { metro ??= new Metro(); await metro.listas(); return metro; };
/** Lee un lienzo. k: pixeles por punto. Regresa {l: párrafos, I: pixeles} */
export async function leerParrafos(z, k, avance) { const { leerBloques } = await import('./ocr.js'), s = sinRayas(z), [bl, m] = await Promise.all([leerBloques(s || z, avance), medida()]), px = c => c.getContext('2d', { willReadFrequently: true }).getImageData(0, 0, z.width, z.height), I = px(z); return { l: await parrafos(bl, I, k, m), I, S: s ? px(s) : I, raya: s && (([x0, y0, x1, y1]) => { let n = 0; for (let y = Math.max(0, y0 | 0); y < Math.min(z.height, y1); y += 2) for (let x = Math.max(0, x0 | 0); x < Math.min(z.width, x1); x++) n += s.rayas[y * z.width + x]; return n; }) }; }

/** Con qué tapar un pedazo: un color si el papel es parejo, o un retazo hecho con el papel de alrededor si tiene sombra. */
async function parche(I, x0, y0, x1, y1) {
  x0 = Math.max(0, Math.floor(x0)); y0 = Math.max(0, Math.floor(y0)); x1 = Math.min(I.width, Math.ceil(x1)); y1 = Math.min(I.height, Math.ceil(y1)); const D = I.data, W = I.width, w = x1 - x0, h = y1 - y0, nx = Math.max(1, Math.min(48, Math.round(w / Math.max(10, h)))), ny = 2, C = [];
  for (let j = 0; j < ny; j++) for (let i = 0; i < nx; i++) { const a = x0 + w * i / nx, b = x0 + w * (i + 1) / nx, c = y0 + h * j / ny, d = y0 + h * (j + 1) / ny, l = []; const sx = Math.max(1, (b - a) / 14 | 0), sy = Math.max(1, (d - c) / 8 | 0); for (let y = c | 0; y < d; y += sy) for (let x = a | 0; x < b; x += sx) { const q = (y * W + x) * 4; l.push([D[q], D[q + 1], D[q + 2], D[q] + D[q + 1] + D[q + 2]]); } C.push(l); }
  // El papel es lo que más hay; la tinta queda del lado contrario.
  const orilla = []; for (let x = x0; x < x1; x += Math.max(1, w >> 6)) for (const y of [y0, y1 - 1]) { const q = (y * W + x) * 4; orilla.push(D[q] + D[q + 1] + D[q + 2]); } const papel = med(orilla), cel = C.map(l => { const p = l.filter(v => Math.abs(v[3] - papel) < 75); return p.length > 3 ? [0, 1, 2].map(k => med(p.map(v => v[k]))) : null; }), ll = cel.filter(Boolean); if (!ll.length) return { color: '#ffffff' };
  const m = [0, 1, 2].map(k => med(ll.map(v => v[k]))), dif = Math.max(...[0, 1, 2].map(k => Math.max(...ll.map(v => v[k])) - Math.min(...ll.map(v => v[k])))); if (dif <= 6) return { color: hex(m) };
  const c = lienzo(nx, ny), g = c.getContext('2d'), P = g.createImageData(nx, ny); cel.forEach((v, i) => { const q = v || m; P.data.set([q[0], q[1], q[2], 255], i * 4); }); g.putImageData(P, 0, 0); const gw = Math.min(900, Math.max(8, w / 2)), z = lienzo(gw, Math.max(6, gw * h / w)), t = z.getContext('2d'); t.imageSmoothingEnabled = true; t.imageSmoothingQuality = 'high'; t.drawImage(c, .5, .5, Math.max(.01, nx - 1), ny - 1, 0, 0, z.width, z.height); return { img: await aBlob(z, 'image/jpeg', .9), ext: 'jpg' };
}

export const leido = {
  /** Al tocar el lápiz o cambiar de hoja: si la que se ve es una foto, se lee en segundo plano. */
  async leeSola() { if (document.body.classList.contains('viendo') || this.modo !== 'editar' || this.leyendo || this.p.soloVer || this.noLee) return; const i = this.actual(); let o; try { o = await this.p.objetos(i); } catch { return; } if (!o.foto || this.leidas?.has(o.firma) || i !== this.actual()) return; await this.leeHoja(i, { sola: true }); },
  /** Lee la hoja, o solo una foto de la hoja (caja), y deja su texto listo para tocarlo. */
  async leeHoja(i, { sola, caja } = {}) {
    if (this.leyendo) return tostada('Todavía estoy leyendo la otra hoja.'); const o = await this.p.objetos(i), firma = o.firma, vers = this.vers, d = this.hoja(i), dice = el('span', {}, 'Reconociendo el texto…'), mia = this.leyendo = {}; mia.chip = el('div', { clase: 'leyendo' }, el('i', {}), dice, el('button', { type: 'button', 'aria-label': 'Cancelar', on: { click: async e => { e.stopPropagation(); mia.no = true; if (sola) this.noLee = true; mia.chip.remove(); if (this.leyendo === mia) this.leyendo = null; (await import('./ocr.js')).cerrarOcr(); } } }, icono('no'))); this.v.parentElement.append(mia.chip);
    try {
      const vp = this.vps[i], r = caja ? this.vista4(i, caja) : [0, 0, vp.width, vp.height], q = Math.min(300 / 72, 2600 / Math.max(r[2], r[3]) * PX), p = await this.p.pagina(i), v = p.getViewport({ scale: q, offsetX: -r[0] * q / PX, offsetY: -r[1] * q / PX }), z = await this.p.dibujar(i, v, r[2] * q / PX, r[3] * q / PX), { l, I } = await leerParrafos(z, q, x => { dice.textContent = `Reconociendo el texto… ${Math.round(x * 100)} %`; }); z.width = 0; if (mia.no) return;
      const H = I.height; for (const x of l) this.ubica(x, { q, r, V: vp, H, I });
      const L = (this.leidas ??= new Map()), antes = L.get(firma) || []; L.set(firma, [...antes, ...l]); if (vers !== this.vers && !d.isConnected) return; if (!l.length) { if (!sola) tostada('No encontré letras que leer ahí.'); return; }
      this.enseñaLeido(i); tostada(l.length === 1 ? 'Reconocí el texto. Tócalo para cambiarlo.' : `Reconocí ${l.length} textos. Toca uno para cambiarlo.`, 7000, caja ? undefined : { t: 'Pasar toda la hoja', f: () => this.pasaTodo(i) });
    } catch (e) { if (!mia.no) { console.error(e); if (!sola) tostada(mensaje(e), 5000); } } finally { mia.chip.remove(); if (this.leyendo === mia) this.leyendo = null; }
  },
  /** Le dice a un párrafo leído en qué parte de la hoja está. x.pto: de sus puntos derechos a los del PDF. */
  ubica(x, { q, r, V, H, I }) {
    const co = Math.cos(x.angv), se = -Math.sin(x.angv), px = (X, Y) => { const a = X * q, b = H - Y * q; return [a * co - b * se, a * se + b * co]; }, pdf = (a, b) => V.convertToPdfPoint(r[0] + a * PX / q, r[1] + b * PX / q); x.pto = (X, Y) => pdf(...px(X, Y)); const A = x.pto(0, 0), B = x.pto(100, 0); x.ang = Math.atan2(B[1] - A[1], B[0] - A[0]); if (Math.abs(x.ang) < 1e-4) x.ang = 0;
    const c = x.caja, P = [[c[0], c[1]], [c[2], c[1]], [c[0], c[3]], [c[2], c[3]]].map(([a, b]) => x.pto(a, b)); x.marco = c; x.caja = [Math.min(...P.map(p => p[0])), Math.min(...P.map(p => p[1])), Math.max(...P.map(p => p[0])), Math.max(...P.map(p => p[1]))]; x.ks = []; x.figs = []; x.W = I.width / q;
    // Un renglón solo, centrado o pegado a la derecha, conserva su lugar al cambiarlo.
    if (x.r.length === 1) { const a = x.marco[0], b = x.W - x.marco[2]; if (Math.abs(a - b) < 7 && a > 40) x.alinea = 'c'; else if (b < a * .45 && a > x.W * .4) x.alinea = 'd'; }
    x.haceTapas = async () => { const m = x.sz * q * .09, L = []; for (const l of x.r) { const cajas = Math.abs(x.angv) > .006 ? l.tapa.map((w, n) => [w[0], w[1], l.tapa[n + 1] ? Math.max(w[2], l.tapa[n + 1][0]) : w[2], w[3]]) : [l.linea]; for (const c of cajas) { const [a, b, e, f] = [c[0] - m * 1.3, c[1] - m, c[2] + m * 1.3, c[3] + m]; L.push({ q: [pdf(a, b), pdf(e, b), pdf(e, f), pdf(a, f)], ...await parche(I, a, b, e, f) }); } } return L; };
  },
  /** Lo leído que sigue siendo parte de la foto: lo que ya se cambió quedó tapado y ahora es texto normal. */
  vivas(i, o = this.p.cacheO.get(i)) { const l = o && this.leidas?.get(o.firma); if (!l) return []; if (!o.tapas.length) return l; const toca = (a, b) => a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3]; return l.filter(x => { const c = x.caja, m = [c[0] + (c[2] - c[0]) * .2, c[1] + (c[3] - c[1]) * .35, c[2] - (c[2] - c[0]) * .2, c[3] - (c[3] - c[1]) * .35]; return !o.tapas.some(t => toca(t, m)); }); },
  enseñaLeido(i, ms = 2200) { const d = this.hoja(i)?.lastChild; if (!d) return; for (const x of this.vivas(i)) { const r = this.vista4(i, x.caja); d.append(el('i', { clase: 'destello largo', estilo: `left:${r[0] - 2}px;top:${r[1] - 2}px;width:${r[2] + 4}px;height:${r[3] + 4}px` })); } setTimeout(() => d.querySelectorAll('.destello.largo').forEach(e => e.remove()), ms); },
  /** Lo que se va a escribir en el PDF en lugar de un párrafo de la foto. */
  async piezaLeida(i, x, E, T, op = {}) {
    const o = this.p.cacheO.get(i), t = T.map(q => q.t).join(''), y = { tipo: 'parrafo', leido: true, ks: [], figs: [], estilos: [], trozos: [], debajo: true, trazos: !!o?.trazos.length, zonas: [], tapas: [] };
    if (!op.copia) { y.tapas = await x.haceTapas(); y.zonas = y.tapas.map(({ q }) => [Math.min(...q.map(p => p[0])), Math.min(...q.map(p => p[1])), Math.max(...q.map(p => p[0])), Math.max(...q.map(p => p[1]))]); if (y.trazos && !o.imagenes.some(m => m.caja[0] < x.caja[2] && m.caja[2] > x.caja[0] && m.caja[1] < x.caja[3] && m.caja[3] > x.caja[1])) y.tapas = []; } if (!t.trim()) return y;
    const R = x.r, f = R[0], uno = R.length === 1, al = op.alinea || x.alinea, usados = [...new Set(T.map(q => q.s))], est = usados.map(k => ({ ...E[k], k: undefined, otra: true })), sz = Math.max(...est.map(s => s.sz)), factor = sz / x.sz, x0 = Math.min(...R.map(r => r.x)), xf = Math.max(...R.map(r => r.x + r.w)); let ancho = op.ancho || xf - x0, X = x0;
    if (uno && !op.ancho) { const c = x0 + f.w / 2; if (al === 'c') { ancho = 2 * Math.max(f.w / 2, Math.min(c, x.W - c) - 30); X = c - ancho / 2; } else if (al === 'd') { ancho = Math.max(f.w, xf - 30); X = xf - ancho; } else ancho = Math.max(f.w * 1.02, x.W - x0 - Math.min(x0, 40)); }
    const san = !uno && /^(i|j)$/.test(al) ? f.x - Math.min(...R.slice(1).map(r => r.x)) : 0; if (san < -1) { X = Math.min(...R.slice(1).map(r => r.x)); ancho += san; } const M = op.M, p0 = x.pto(X, f.y); let P = p0, k = 1; if (M) { P = [M[0] * p0[0] + M[2] * p0[1] + M[4], M[1] * p0[0] + M[3] * p0[1] + M[5]]; k = Math.sqrt(Math.abs(M[0] * M[3] - M[1] * M[2])) || 1; }
    Object.assign(y, { estilos: est.map(s => ({ ...s, sz: s.sz * k })), trozos: T.map(q => ({ s: usados.indexOf(q.s), t: q.t })), sz: sz * k, salto: Math.max(x.salto, uno ? sz / factor * 1.15 : 0) * Math.max(.5, factor) * k, ancho: ancho * k, alinea: al, sangria: Math.abs(san) > 1 ? san * k : 0, hol: .006, x: P[0], y: P[1], ang: x.ang + (M ? Math.atan2(M[1], M[0]) : 0) }); return y;
  },
  async reescribeLeido(i, x, E, T, op = {}) {
    if (!this.puede()) return false; const y = await this.piezaLeida(i, x, E, T, op), hay = y.trozos.length; if (!await this.guardaPieza(i, y, op.dice || (hay ? 'Cambiando el texto…' : 'Borrando…'))) return false; this.suelta(true); if (!hay) { panel0(this); return true; }
    const n = y.nRenglones || x.r.length, c = Math.cos(y.ang), s = Math.sin(y.ang), P = [[0, y.sz * .8], [y.ancho, y.sz * .8], [0, -(n - 1) * y.salto - y.sz * .2], [y.ancho, -(n - 1) * y.salto - y.sz * .2]].map(([a, b]) => [y.x + a * c - b * s, y.y + a * s + b * c]); await this.reelige(i, 'texto', [Math.min(...P.map(p => p[0])), Math.min(...P.map(p => p[1])), Math.max(...P.map(p => p[0])), Math.max(...P.map(p => p[1]))]); return true;
  },
  /** Toda la hoja a texto de una vez. Se puede deshacer con un toque. */
  async pasaTodo(i = this.actual()) { if (!this.puede()) return false; const l = this.vivas(i, await this.p.objetos(i)); if (!l.length) return tostada('En esta hoja ya no queda texto por pasar.'); this.suelta(); const r = await this.conEspera('Pasando la hoja a texto…', async () => { this.p.recordar(); try { for (const x of l) this.p.lista(i).push({ ...await this.piezaLeida(i, x, x.E, x.T), id: this.p.sig++ }); this.p.cambios++; await this.p.aplicar(); } catch (e) { await this.p.cancela(); throw e; } await this.redibuja(i); this.app.toco(); return true; }); if (r) tostada('La hoja ya es texto. Lo que era foto o dibujo se quedó igual.', 6000, { t: 'Deshacer', f: () => this.deshacer() }); return !!r; },
};
const panel0 = v => { v.barra(); };

/* Encuentra lo que ya trae una página PDF (párrafos, imágenes, figuras) y lo mueve, agranda, duplica o quita
   reescribiendo solo sus instrucciones de dibujo: la letra y la foto siguen siendo las del archivo. */
import { instrucciones } from './contenido.js';
export const mul = (a, b) => [a[0] * b[0] + a[1] * b[2], a[0] * b[1] + a[1] * b[3], a[2] * b[0] + a[3] * b[2], a[2] * b[1] + a[3] * b[3], a[4] * b[0] + a[5] * b[2] + b[4], a[4] * b[1] + a[5] * b[3] + b[5]];
export const inv = m => { const d = m[0] * m[3] - m[1] * m[2]; if (Math.abs(d) < 1e-12) return null; return [m[3] / d, -m[1] / d, -m[2] / d, m[0] / d, (m[2] * m[5] - m[3] * m[4]) / d, (m[1] * m[4] - m[0] * m[5]) / d]; };
export const punto = (m, x, y) => [m[0] * x + m[2] * y + m[4], m[1] * x + m[3] * y + m[5]];
const ID = [1, 0, 0, 1, 0, 0], caja = P => [Math.min(...P.map(p => p[0])), Math.min(...P.map(p => p[1])), Math.max(...P.map(p => p[0])), Math.max(...P.map(p => p[1]))];
export const cajaDe = (m, x0, y0, x1, y1) => caja([punto(m, x0, y0), punto(m, x1, y0), punto(m, x0, y1), punto(m, x1, y1)]);
export const juntar = (a, b) => !a ? b : !b ? a : [Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[2], b[2]), Math.max(a[3], b[3])];
export const tocan = (a, b, m = 0) => a[0] - m < b[2] && b[0] - m < a[2] && a[1] - m < b[3] && b[1] - m < a[3];
const foto4 = e => { const c = cajaDe(e.ctm, 0, 0, 1, 1), q = cruza(e.clip, c); return { entera: c, caja: q[2] > q[0] && q[3] > q[1] ? q : c }; };
const cruza = (a, b) => !a ? b : [Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.min(a[2], b[2]), Math.min(a[3], b[3])], dentro = (a, b, m = .6) => !b || a[0] >= b[0] - m && a[1] >= b[1] - m && a[2] <= b[2] + m && a[3] <= b[3] + m;
export const num = v => String(Math.abs(v) < 1e-6 ? 0 : +v.toFixed(5)), mat = m => m.map(num).join(' ');
const texto = a => typeof a === 'number' ? num(a) : a.n !== undefined ? '/' + a.n : a.s ? `<${a.s.map(x => x.toString(16).padStart(2, '0')).join('')}>` : a.a ? `[${a.a.map(texto).join(' ')}]` : a.d ? `<<${Object.entries(a.d).map(([k, v]) => `/${k} ${texto(v)}`).join(' ')}>>` : 'v' in a ? String(a.v) : a.op || '';
export const orden = o => [...o.args.map(texto), o.op].join(' ');

/** Recorre el contenido y apunta cada texto, imagen y figura con el estado que tenía el dibujo en ese momento. */
export function recorrer(b, ins = instrucciones(b), esForma = () => false) {
  const T = [], I = [], F = [], formas = []; let k = 0, z = 0, suelto = false, e = { ctm: ID, clip: null, est: {}, gs: [], f: null, tr: 0 }; const pila = []; let ruta = null; const marcas = []; let tapas = 0;
  const pon = (n, o) => { e.est = { ...e.est, [n]: orden(o) }; }, pt = (x, y) => ruta && ruta.P.push(punto(e.ctm, x, y)), abre = o => { ruta ??= { ini: o.ini, P: [], cx: 0, cy: 0 }; };
  for (const o of ins) {
    const a = o.args, n = a.length, tapa = tapas > 0; if (!pila.length && !/^(q|Q|BMC|BDC|EMC|MP|DP|BX|EX)$/.test(o.op)) suelto = true;
    switch (o.op) {
      case 'BMC': case 'BDC': marcas.push(a[0]?.n === 'BkTapa'); if (marcas.at(-1)) tapas++; break; case 'EMC': if (marcas.pop()) tapas--; break;
      case 'q': pila.push({ ...e }); break; case 'Q': if (pila.length) e = pila.pop(); else suelto = true; break; case 'cm': if (n >= 6) e.ctm = mul(a.slice(0, 6), e.ctm); break;
      case 'gs': e.gs = [...e.gs.filter(x => x !== a[0]?.n), a[0]?.n].filter(Boolean); break; case 'w': case 'J': case 'j': case 'M': case 'd': case 'i': case 'ri': pon(o.op, o); break;
      case 'g': case 'rg': case 'k': e.est = { ...e.est, cs: '', col: orden(o) }; break; case 'cs': e.est = { ...e.est, cs: orden(o), col: '' }; break; case 'sc': case 'scn': pon('col', o); break;
      case 'G': case 'RG': case 'K': e.est = { ...e.est, CS: '', COL: orden(o) }; break; case 'CS': e.est = { ...e.est, CS: orden(o), COL: '' }; break; case 'SC': case 'SCN': pon('COL', o); break;
      case 'Tf': e.f = { n: a[0]?.n, sz: a[1] }; break; case 'Tr': e.tr = a[0] || 0; break; case 'BT': break;
      case 'Tj': case 'TJ': case "'": case '"': T.push({ k: k++, z: z++, o, ...e }); break;
      case 'Do': if (esForma(a[0]?.n)) { formas.push({ o, z: z++, ...e }); break; } I.push({ tapa, z: z++, o, ini: o.ini, fin: o.fin, n: a[0]?.n, ...e, ...foto4(e) }); break;
      case 'BI': I.push({ z: z++, o, ini: o.ini, fin: o.fin, n: null, ...e, ...foto4(e) }); break;
      case 'm': abre(o); ruta.cx = a[0]; ruta.cy = a[1]; pt(a[0], a[1]); break; case 'l': abre(o); ruta.cx = a[0]; ruta.cy = a[1]; pt(a[0], a[1]); break; case 'c': abre(o); pt(a[0], a[1]); pt(a[2], a[3]); pt(a[4], a[5]); break; case 'v': case 'y': abre(o); pt(a[0], a[1]); pt(a[2], a[3]); break; case 're': abre(o); pt(a[0], a[1]); pt(a[0] + a[2], a[1]); pt(a[0], a[1] + a[3]); pt(a[0] + a[2], a[1] + a[3]); break; case 'h': break;
      case 'W': case 'W*': if (ruta) ruta.w = true; break;
      case 'n': case 'S': case 's': case 'f': case 'F': case 'f*': case 'B': case 'B*': case 'b': case 'b*': if (ruta?.P.length) { const c = caja(ruta.P); if (o.op !== 'n') F.push({ tapa, z: z++, ini: ruta.ini, fin: o.fin, w: !!ruta.w, relleno: !/^[Ss]$/.test(o.op), trazo: !/^[fF]/.test(o.op), ...e, caja: e.clip ? cruza(e.clip, c) : c, entera: c }); if (ruta.w) e.clip = cruza(e.clip, c); } ruta = null; break;
      case 'sh': F.push({ z: z++, ini: o.ini, fin: o.fin, w: true, sombra: true, ...e, caja: e.clip || [-1e5, -1e5, 1e5, 1e5], entera: e.clip || [-1e5, -1e5, 1e5, 1e5] }); break; default:
    }
  }
  return { T, I, F, formas, suelto, abiertas: pila.length };
}

/** Lo que hay que escribir para volver a dibujar algo igual en otro lugar. */
export const estado = (x, sinColor) => [...x.gs.map(n => `/${n} gs`), ...Object.entries(x.est).filter(([k, v]) => v && !(sinColor && /^(cs|col)$/.test(k))).map(([, v]) => v)].join('\n');
const sin = (b, x) => new TextDecoder('latin1').decode(b.subarray(x.ini, x.fin));
const recorte = (x, M) => x.clip && !dentro(x.entera, x.clip) ? `${mat(M)} cm ${num(x.clip[0])} ${num(x.clip[1])} ${num(x.clip[2] - x.clip[0])} ${num(x.clip[3] - x.clip[1])} re W n ${mat(inv(M) || ID)} cm\n` : '';
export const dibujaImagen = (b, x, M, rec) => `q\n${recorte(x, M)}${estado(x)}\n${mat(mul(x.ctm, M))} cm\n${rec ? rec.map(num).join(' ') + ' re W n\n' : ''}${x.nueva ? `/${x.nueva} Do` : sin(b, x)}\nQ\n`;
export const dibujaFigura = (b, x, M) => `q\n${recorte(x, M)}${estado(x)}\n${mat(mul(x.ctm, M))} cm\n${sin(b, x)}\nQ\n`;
/** t: el texto como lo leyó pdf.js (posición exacta); x: sus instrucciones. */
export const dibujaTexto = (t, x, M) => { const o = x.o, s = o.op === 'TJ' ? orden(o) : `${texto(o.args[o.args.length - 1])} Tj`; return `q\n${estado(x)}\nBT\n/${x.f.n} ${num(x.f.sz)} Tf ${num(t.tc)} Tc ${num(t.tw)} Tw ${num(t.th * 100)} Tz ${x.tr} Tr\n${mat(mul(t.m, M))} Tm\n${s}\nET\nQ\n`; };
export const cabe = dentro;

/** Junta los renglones en párrafos: misma letra, mismo margen y un salto de línea parejo. */
export function bloques(rs) {
  const r = rs.map((x, n) => ({ ...x, n })).filter(x => Math.abs(x.ang || 0) < .02).sort((a, b) => Math.abs(b.y - a.y) > .5 ? b.y - a.y : a.x - b.x), cols = [], vineta = /^\s*(?:[•▪◦‣●○■□–—*·-]|\(?\d{1,3}[.)]|[a-zA-Z][.)])\s+/;
  // Cuánto hueco queda a la derecha de cada renglón antes de otro texto o del margen: si la palabra que sigue cabía ahí, el salto lo puso la persona.
  if (r.length && r.length < 900) { const mx = Math.max(...r.map(v => v.x + v.w)), mn = Math.min(...r.map(v => v.x)); for (const v of r) { v.corto = v.w < (mx - mn) * .5; if (!v.corto) { v.libre = null; continue; } const f = v.x + v.w; let m = mx; for (const q of r) if (q.x > f && q.x < m && Math.abs(q.y - v.y) < v.sz * 1.3) m = q.x - v.sz; v.libre = m - f; } }
  for (const x of r) {
    let q = null, m = 1e9; for (const c of cols) { const u = c[c.length - 1], dy = u.y - x.y, al = Math.max(u.sz, x.sz); if (dy < al * .7 || dy > al * 2.45 || Math.abs(u.sz - x.sz) > al * .12) continue; const c0 = Math.min(...c.map(v => v.x)), c1 = Math.max(...c.map(v => v.x + v.w)); if (x.x > c1 || x.x + x.w < c0) continue; const izq = Math.abs(x.x - c0) < al * 3.2 || Math.abs(x.x - u.x) < al * .6, cen = Math.abs(x.x + x.w / 2 - (u.x + u.w / 2)) < al * .5, der = Math.abs(x.x + x.w - u.x - u.w) < al * .4; if (!izq && !cen && !der) continue; if (c.salto && dy - c.salto > al * .22) continue; if (dy < m) { m = dy; q = c; } }
    if (q) { q.salto = Math.min(q.salto ?? m, m); q.push(x); } else cols.push([x]);
  }
  const l = []; for (const c of cols) { const der = Math.max(...c.map(v => v.x + v.w)); let b = [c[0]]; for (let i = 1; i < c.length; i++) { const u = c[i - 1], x = c[i], pal = /^\s*(\S+)/.exec(x.t)?.[1] || '', cw = x.w / Math.max(1, x.t.length), hay = der - (u.x + u.w), cen = Math.abs(x.x + x.w / 2 - (u.x + u.w / 2)) < x.sz * .5 && Math.abs(x.x - u.x) > x.sz * .5; const corta = u.libre != null && !cen && u.libre + 1 > (pal.length + 1) * cw * 1.2 + x.sz * .3 && (/^[^\s:]{2,18}(?: [^\s:]{1,12})?:(?:\s|$)/.test(x.t) && /^\s*\p{Lu}/u.test(x.t) || c.length <= 5 && u.corto && x.corto && /^\s*[\p{Lu}\d]/u.test(x.t)) || u.y - x.y - c.salto > x.sz * .22 || u.y - x.y > x.sz * 1.6 && (u.t.length < 28 && x.t.length < 28 || !!u.negrita !== !!x.negrita) || !cen && hay > (pal.length + 1) * cw * 1.15 + x.sz * .3 || vineta.test(x.t) || !cen && x.x - u.x > x.sz * .9 && b.length > 1 && !vineta.test(b[0].t) || u.negrita !== x.negrita && u.negrita && u.ts.every(t => t.font === u.ts[0].font) && x.ts[0].font !== u.ts[0].font; if (corta) { l.push(b); b = []; } b.push(x); } l.push(b); }
  for (const x of rs.filter(x => Math.abs(x.ang || 0) >= .02)) l.push([x]);
  return l.map(b => { const g = b[0].ang || 0; let c; if (Math.abs(g) < .02) c = [Math.min(...b.map(x => x.x)), Math.min(...b.map(x => x.y - x.sz * .26)), Math.max(...b.map(x => x.x + x.w)), Math.max(...b.map(x => x.y + x.sz * .86))]; else { const x = b[0], m = [Math.cos(g), Math.sin(g), -Math.sin(g), Math.cos(g), x.x, x.y]; c = cajaDe(m, 0, -x.sz * .26, x.w, x.sz * .86); } return { tipo: 'texto', r: b, caja: c, ang: g, sz: b[0].sz, ks: b.flatMap(x => x.ks), alinea: alineacion(b), salto: b.length > 1 ? (b[0].y - b[b.length - 1].y) / (b.length - 1) : b[0].sz * 1.2 }; });
}
function alineacion(b) { if (b.length < 2) return 'i'; const t = b[0].sz * .35, L = b.map(x => x.x), R = b.map(x => x.x + x.w), C = b.map(x => x.x + x.w / 2), igual = (v, m = t) => Math.max(...v) - Math.min(...v) < m; if (igual(L.slice(1).length ? L.slice(1) : L) && igual(R.slice(0, -1), t * .6) && b.length > 2) return 'j'; if (igual(L)) return 'i'; if (igual(C)) return 'c'; if (igual(R)) return 'd'; return 'i'; }

/** Junta figuras que se tocan: un logotipo de muchas líneas se mueve como una sola pieza. */
export function figuras(F, pag) {
  const A = (pag[2] - pag[0]) * (pag[3] - pag[1]), area = c => Math.max(0, c[2] - c[0]) * Math.max(0, c[3] - c[1]), l = F.map((x, n) => ({ x, n })).filter(({ x }) => { const c = x.caja; return !(x.w && !x.sombra) && !x.tapa && c[2] - c[0] > -1 && c[3] - c[1] > -1 && area(c) < A * .5 && tocan(c, pag, 1); }); if (l.length > 2500) return [];
  const p = l.map((_, i) => i), raiz = i => { while (p[i] !== i) i = p[i] = p[p[i]]; return i; }; for (let i = 0; i < l.length; i++) for (let j = i + 1; j < l.length; j++) if (tocan(l[i].x.caja, l[j].x.caja, 1.5)) p[raiz(i)] = raiz(j);
  const g = new Map(); l.forEach((x, i) => { const r = raiz(i); if (!g.has(r)) g.set(r, []); g.get(r).push(x); }); return [...g.values()].map(v => ({ tipo: 'figura', figs: v.map(x => x.n), caja: v.reduce((c, x) => juntar(c, x.x.caja), null), z: Math.max(...v.map(x => x.x.z)) })).filter(v => area(v.caja) < A * .6 && (v.caja[2] - v.caja[0] > 4 || v.caja[3] - v.caja[1] > 4));
}

/** Pasa al contenido de la página lo que venía empacado en una forma, para poder tocarlo pieza por pieza. */
export function desempacar(d, p, L, leer) {
  const N = L.PDFName.of, G = ['Font', 'XObject', 'ExtGState', 'ColorSpace', 'Pattern', 'Shading', 'Properties'], enc = new TextEncoder(), val = o => o && d.context.lookup(o); let hubo = false, vueltas = 0;
  for (; vueltas < 6; vueltas++) {
    const b = leer(), res = val(p.node.Resources()) || d.context.obj({}), xo = val(res.get(N('XObject'))), forma = n => { const x = xo instanceof L.PDFDict && val(xo.get(N(n))); return x instanceof L.PDFStream && String(x.dict.get(N('Subtype'))) === '/Form' ? x : null; }, R = recorrer(b, instrucciones(b), n => !!forma(n)), cortes = [];
    for (const f of R.formas) {
      const s = forma(f.o.args[0].n), D = s.dict, n = o => o?.asNumber?.() ?? 0, arr = k => { const a = val(D.get(N(k))); return a instanceof L.PDFArray ? Array.from({ length: a.size() }, (_, i) => n(val(a.get(i)))) : null; }, M = arr('Matrix') || ID, bb = arr('BBox'), fr = val(D.get(N('Resources'))); if (D.get(N('OC')) || !bb || D.get(N('Group')) && f.gs.length) continue; const pat = fr instanceof L.PDFDict && val(fr.get(N('Pattern'))); if (pat instanceof L.PDFDict && pat.keys().length && mul(M, f.ctm).some((v, i) => Math.abs(v - ID[i]) > 1e-4)) continue; if (s._veces > 40) continue; s._veces = (s._veces || 0) + 1;
      let c; try { c = s instanceof L.PDFRawStream ? L.decodePDFRawStream(s).decode() : s.getUnencodedContents?.() || s.getContents(); } catch { continue; } if (c.length > 3e6) continue; const nom = {}; if (fr instanceof L.PDFDict) for (const g of G) { const o = val(fr.get(N(g))); if (!(o instanceof L.PDFDict)) continue; let q = val(res.get(N(g))); if (!(q instanceof L.PDFDict)) { q = d.context.obj({}); res.set(N(g), q); } nom[g] = {}; for (const [k, v] of o.entries()) { const viejo = k.decodeText?.() ?? String(k).slice(1); let nuevo = null; for (const [k2, v2] of q.entries()) if (v2 === v && v instanceof L.PDFRef) { nuevo = k2.decodeText?.() ?? String(k2).slice(1); break; } if (!nuevo) { let i = q.keys().length; do nuevo = `Bk${g[0]}${i++}`; while (q.get(N(nuevo))); q.set(N(nuevo), v); } nom[g][viejo] = nuevo; } }
      const ins = instrucciones(c), out = [], cs = v => /^(Device|Pattern$|CalRGB|CalGray)/.test(v); let k = 0; const cambia = (o, i, g) => { const v = o.args[i]?.n, w = v !== undefined && nom[g]?.[v]; if (!w || g === 'ColorSpace' && cs(v)) return; o.args[i] = { n: w }; o.toca = true; }; for (const o of ins) { switch (o.op) { case 'Tf': cambia(o, 0, 'Font'); break; case 'Do': cambia(o, 0, 'XObject'); break; case 'gs': cambia(o, 0, 'ExtGState'); break; case 'cs': case 'CS': cambia(o, 0, 'ColorSpace'); break; case 'scn': case 'SCN': cambia(o, o.args.length - 1, 'Pattern'); break; case 'sh': cambia(o, 0, 'Shading'); break; case 'BDC': case 'DP': cambia(o, 1, 'Properties'); break; default: } if (o.toca) { out.push(c.subarray(k, o.ini), enc.encode(orden(o))); k = o.fin; } } out.push(c.subarray(k));
      const abre = recorrer(c, ins).abiertas; cortes.push([f.o, [enc.encode(`q ${mat(M)} cm ${num(bb[0])} ${num(bb[1])} ${num(bb[2] - bb[0])} ${num(bb[3] - bb[1])} re W n\n`), ...out, enc.encode('\nQ'.repeat(1 + abre) + '\n')]]);
    }
    if (!cortes.length) break; hubo = true; if (!p.node.get(N('Resources'))) p.node.set(N('Resources'), res); poner(d, p, L, pegar(b, cortes));
  } return hubo;
}
export function pegar(b, cortes, antes = [], despues = []) { const m = new Map(cortes.map(([o, v]) => [o.ini, [o, v]])), l = [...m.values()].sort((x, y) => x[0].ini - y[0].ini), out = [...antes]; let k = 0; for (const [o, v] of l) { if (o.ini < k) continue; out.push(b.subarray(k, o.ini), ...v); k = o.fin; } out.push(b.subarray(k), ...despues); const n = new Uint8Array(out.reduce((s, x) => s + x.length, 0)); let q = 0; for (const x of out) { n.set(x, q); q += x.length; } return n; }
export const poner = (d, p, L, b) => { p.node.set(L.PDFName.of('Contents'), d.context.register(d.context.flateStream(b))); p.contentStream = undefined; p.contentStreamRef = undefined; };

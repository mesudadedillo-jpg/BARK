/* Lee las instrucciones de una página PDF y dice en qué bytes está cada texto, para cambiar solo ese pedazo. */
const BL = new Set([0, 9, 10, 12, 13, 32]), DE = new Set([40, 41, 60, 62, 91, 93, 123, 125, 47, 37]);
export function instrucciones(b) {
  const l = []; let i = 0, args = [], ini = -1; const n = b.length, ch = String.fromCharCode;
  const salta = () => { for (;;) { while (i < n && BL.has(b[i])) i++; if (b[i] === 37) { while (i < n && b[i] !== 10 && b[i] !== 13) i++; continue; } return; } };
  const cadena = () => { const r = []; let p = 1; i++; while (i < n) { const c = b[i++]; if (c === 92) { const e = b[i++]; if (e >= 48 && e <= 55) { let v = e - 48; for (let k = 0; k < 2 && b[i] >= 48 && b[i] <= 55; k++) v = v * 8 + b[i++] - 48; r.push(v & 255); } else if (e === 13) { if (b[i] === 10) i++; } else if (e !== 10) r.push({ 110: 10, 114: 13, 116: 9, 98: 8, 102: 12 }[e] ?? e); } else if (c === 40) { p++; r.push(c); } else if (c === 41) { if (!--p) break; r.push(c); } else r.push(c); } return { s: r }; };
  const hexa = () => { const r = []; let h = ''; i++; while (i < n && b[i] !== 62) { const c = ch(b[i++]); if (/[0-9a-f]/i.test(c)) h += c; } i++; if (h.length % 2) h += '0'; for (let k = 0; k < h.length; k += 2) r.push(parseInt(h.substr(k, 2), 16)); return { s: r }; };
  const valor = () => { salta(); if (i >= n) return undefined; const c = b[i]; if (c === 40) return cadena(); if (c === 60) { if (b[i + 1] === 60) { i += 2; const d = {}; for (;;) { salta(); if (i >= n) break; if (b[i] === 62) { i += 2; break; } const k = valor(); d[k?.n ?? ''] = valor(); } return { d }; } return hexa(); } if (c === 91) { i++; const a = []; for (;;) { salta(); if (i >= n) break; if (b[i] === 93) { i++; break; } a.push(valor()); } return { a }; } if (c === 47) { let s = ''; i++; while (i < n && !BL.has(b[i]) && !DE.has(b[i])) s += ch(b[i++]); return { n: s }; } if (DE.has(c)) { i++; return { op: ch(c) }; } let s = ''; while (i < n && !BL.has(b[i]) && !DE.has(b[i])) s += ch(b[i++]); return /^[+-]?(\d+\.?\d*|\.\d+)(-\d+)?$/.test(s) ? parseFloat(s) : s === 'true' ? { v: true } : s === 'false' ? { v: false } : s === 'null' ? { v: null } : /^[+-]*[\d.]+/.test(s) && !/[a-z]/i.test(s) ? parseFloat(s.replace(/^-+/, '-')) || 0 : { op: s }; };
  while (i < n) {
    salta(); if (i >= n) break; if (ini < 0) ini = i; const v = valor(); if (v === undefined) break; if (!v?.op) { args.push(v); continue; }
    if (v.op === 'BI') { for (;;) { salta(); const k = valor(); if (k === undefined || k?.op === 'ID') break; } i++; while (i < n && !(b[i] === 69 && b[i + 1] === 73 && BL.has(b[i - 1]) && (i + 2 >= n || BL.has(b[i + 2])))) i++; i += 2; }
    l.push({ op: v.op, args, ini, fin: i }); args = []; ini = -1;
  } return l;
}
const mul = (a, b) => [a[0] * b[0] + a[1] * b[2], a[0] * b[1] + a[1] * b[3], a[2] * b[0] + a[3] * b[2], a[2] * b[1] + a[3] * b[3], a[4] * b[0] + a[5] * b[2] + b[4], a[4] * b[1] + a[5] * b[3] + b[5]];
const M = m => Array.isArray(m) ? m : [m[0], m[1], m[2], m[3], m[4], m[5]];
/** Recorre las órdenes de dibujo de pdf.js y saca cada texto: dónde está, qué letra usa y qué dice. */
export function textos(lista, O) {
  const r = []; let k = 0, f = 0, e = { ctm: [1, 0, 0, 1, 0, 0], font: null, sz: 0, tc: 0, tw: 0, th: 1, tl: 0, ts: 0, color: '#000000', modo: 0 }, tm = [1, 0, 0, 1, 0, 0], lm = tm; const pila = []; let clip = 0; const linea = (x, y) => { lm = mul([1, 0, 0, 1, x, y], lm); tm = lm; };
  lista.fnArray.forEach((fn, i) => {
    const a = lista.argsArray[i]; switch (fn) {
      case O.save: pila.push({ ...e }); break; case O.restore: if (pila.length) e = pila.pop(); break; case O.transform: e.ctm = mul(M(a), e.ctm); break; case O.paintFormXObjectBegin: pila.push({ ...e }); f++; if (a?.[0]) e.ctm = mul(M(a[0]), e.ctm); break; case O.paintFormXObjectEnd: f--; if (pila.length) e = pila.pop(); break;
      case O.beginText: tm = lm = [1, 0, 0, 1, 0, 0]; break; case O.setFont: e.font = a[0]; e.sz = a[1]; break; case O.setCharSpacing: e.tc = a[0]; break; case O.setWordSpacing: e.tw = a[0]; break; case O.setHScale: e.th = a[0] / 100; break; case O.setLeading: e.tl = a[0]; break; case O.setTextRise: e.ts = a[0]; break; case O.setTextRenderingMode: e.modo = a[0]; break; case O.setFillRGBColor: e.color = typeof a[0] === 'string' ? a[0] : '#' + [a[0], a[1], a[2]].map(v => Math.round(v).toString(16).padStart(2, '0')).join(''); break;
      case O.setTextMatrix: tm = lm = M(a[0]?.length === 6 || a[0]?.[0] !== undefined ? a[0] : a); break; case O.moveText: linea(a[0], a[1]); break; case O.setLeadingMoveText: e.tl = -a[1]; linea(a[0], a[1]); break; case O.nextLine: linea(0, -e.tl); break;
      case O.showText: { let w = 0, t = '', hueco = false; const g = []; for (const x of a[0]) { if (typeof x === 'number') { w -= x / 1000 * e.sz * e.th; if (x < -180 && !/\s$/.test(t)) { t += ' '; hueco = true; } continue; } if (!x) continue; const v = (x.width / 1000 * e.sz + e.tc + (x.isSpace ? e.tw : 0)) * e.th; g.push({ u: x.unicode, w: x.width }); w += v; if (!(hueco && x.unicode === ' ')) t += x.unicode; hueco = false; } const m = mul([1, 0, 0, 1, 0, e.ts], mul(tm, e.ctm)); r.push({ k: f ? -1 : k++, t, w, m, font: e.font, sz: e.sz, tc: e.tc, tw: e.tw, th: e.th, color: e.color, modo: e.modo, g, forma: f > 0 }); tm = mul([1, 0, 0, 1, w, 0], tm); break; }
    } void clip;
  }); return r;
}
/** Junta los textos que están en el mismo renglón. */
export function renglones(l) {
  const r = []; for (const t of l) { if (!t.t.trim() && !r.length || t.modo === 3 || t.modo === 7) continue; const [a, b, , , x, y] = t.m, h = Math.hypot(a, b) || 1, esc = Math.hypot(t.m[2], t.m[3]), alto = Math.abs(t.sz * esc), q = { x, y, w: t.w * h, alto, ang: Math.atan2(b, a), ts: [t], t: t.t }; const u = r[r.length - 1]; if (u && Math.abs(u.ang - q.ang) < .01 && u.ts[0].forma === t.forma) { const c = Math.cos(u.ang), s = Math.sin(u.ang), dx = (x - u.x) * c + (y - u.y) * s, dy = -(x - u.x) * s + (y - u.y) * c, hueco = dx - u.w; if (Math.abs(dy) < alto * .25 && hueco > -alto * .6 && hueco < alto * 1.2 && Math.abs(u.alto - alto) < alto * .6) { if (hueco > alto * .16 && !/\s$/.test(u.t) && !/^\s/.test(q.t)) u.t += ' '; u.t += q.t; u.w = Math.max(u.w, dx + q.w); u.ts.push(t); continue; } } r.push(q); }
  return r.filter(q => q.t.trim());
}

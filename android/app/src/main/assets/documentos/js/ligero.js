/* Un PDF pesado casi siempre pesa por sus fotos. Para cambiarlo no hace falta tenerlas en la memoria: aquí se arma el mismo PDF
   con las fotos vacías, se cambia ese, y al final solo se le agrega lo nuevo al archivo de verdad. */
const LAT = new TextDecoder('latin1'), ENC = new TextEncoder(), PESA = 128 * 1024, VENT = 8e6;
const lat = b => LAT.decode(b), no = m => { throw new Error('ligero: ' + m); };
/** El diccionario que empieza en s[i] («<<»), completo. */
function dic(s, i) { let n = 0; for (let k = i; k < s.length - 1; k++) { const c = s[k]; if (c === '(') { let p = 1; while (p && ++k < s.length) { if (s[k] === '\\') k++; else if (s[k] === '(') p++; else if (s[k] === ')') p--; } } else if (c === '<' && s[k + 1] === '<') { n++; k++; } else if (c === '>' && s[k + 1] === '>') { n--; k++; if (!n) return s.slice(i, k + 1); } } return null; }
const num = (d, k) => { const m = new RegExp('/' + k + '\\s+(\\d+)(?!\\s+\\d+\\s+R)').exec(d); return m ? +m[1] : null; }, lista = (d, k) => { const m = new RegExp('/' + k + '\\s*\\[([\\d\\s]*)\\]').exec(d); return m ? m[1].trim().split(/\s+/).map(Number) : null; };
function sinPredictor(u, c) { const f = c + 1, n = Math.floor(u.length / f), r = new Uint8Array(n * c); for (let y = 0; y < n; y++) { const t = u[y * f]; for (let x = 0; x < c; x++) { const v = u[y * f + 1 + x], a = x ? r[y * c + x - 1] : 0, b = y ? r[(y - 1) * c + x] : 0; if (t === 0) r[y * c + x] = v; else if (t === 1) r[y * c + x] = v + a; else if (t === 2) r[y * c + x] = v + b; else if (t === 3) r[y * c + x] = v + ((a + b) >> 1); else { const e = x && y ? r[(y - 1) * c + x - 1] : 0, p = a + b - e, pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - e); r[y * c + x] = v + (pa <= pb && pa <= pc ? a : pb <= pc ? b : e); } } } return r; }

/** Lee el índice del PDF: {objs: Map(número → posición), cortes, ini, flujo, raiz}. */
async function indice(D) {
  const T = D.length, cola = lat(await D.lee(Math.max(0, T - 2048), 2048)), m = [...cola.matchAll(/startxref\s+(\d+)/g)].at(-1); if (!m) no('sin startxref');
  const objs = new Map(), cortes = [T], vistos = new Set(), ini = +m[1]; let flujo = null, raiz = null; const pon = (n, v) => { if (!objs.has(n)) objs.set(n, v); };
  for (const cola2 = [ini]; cola2.length;) {
    const o = cola2.shift(); if (vistos.has(o)) continue; vistos.add(o); if (o >= T || vistos.size > 500) no('índice fuera del archivo'); cortes.push(o); let b = await D.lee(o, 65536), s = lat(b), d;
    if (/^\s*xref/.test(s)) {
      flujo ??= false; let p = /^\s*xref\s*/.exec(s)[0].length; for (;;) {
        while (s.length - p < 64 && o + b.length < T) { b = await D.lee(o, b.length * 2); s = lat(b); }
        const h = /^\s*(\d+)\s+(\d+)[ \t]*\r?\n?/.exec(s.slice(p, p + 64)); if (!h) break; p += h[0].length; const a = +h[1], n = +h[2]; while (b.length < p + n * 20 + 8192 && o + b.length < T) { b = await D.lee(o, Math.max(b.length * 2, p + n * 20 + 16384)); s = lat(b); }
        for (let i = 0; i < n; i++) { const e = /^\s*(\d{1,10}) (\d{1,5}) ([nf])\s*/.exec(s.slice(p, p + 24)); if (!e) no('renglón del índice'); p += 20; if (!/^\d/.test(s.slice(p, p + 1)) && i < n - 1) no('índice con renglones raros'); pon(a + i, e[3] === 'n' && +e[1] ? +e[1] : -1); }
      }
      const t = /^\s*trailer\s*/.exec(s.slice(p, p + 64)); if (!t) no('sin trailer'); d = dic(s, p + t[0].length); if (!d) no('trailer'); const x = num(d, 'XRefStm'); if (x != null) cola2.unshift(x);
    } else {
      const h = /^\s*\d+\s+\d+\s+obj\s*/.exec(s); if (!h) no('índice raro'); flujo ??= true; d = dic(s, h[0].length); if (!d || !/\/XRef\b/.test(d)) no('índice raro'); const q = /^\s*stream\r?\n/.exec(s.slice(h[0].length + d.length, h[0].length + d.length + 40)); if (!q) no('índice sin datos');
      const p = h[0].length + d.length + q[0].length, l = num(d, 'Length'), W = lista(d, 'W'), z = num(d, 'Size'); if (l == null || !W) no('índice sin medidas'); while (b.length < p + l) { if (o + b.length >= T) no('índice cortado'); b = await D.lee(o, p + l); } let u = b.subarray(p, p + l);
      if (/\/Filter/.test(d)) { if (!/\/Filter\s*\[?\s*\/FlateDecode\s*\]?/.test(d)) no('filtro'); u = globalThis.fflate.unzlibSync(u); if ((num(d, 'Predictor') ?? 1) > 1) u = sinPredictor(u, num(d, 'Columns') ?? 1); }
      const I = lista(d, 'Index') || [0, z], f = W[0] + W[1] + W[2]; let k = 0; const v = (i, n, si) => { if (!n) return si; let r = 0; for (let j = 0; j < n; j++) r = r * 256 + u[i + j]; return r; }; for (let i = 0; i < I.length; i += 2) for (let j = 0; j < I[i + 1]; j++, k += f) { if (k + f > u.length) no('índice corto'); const t = v(k, W[0], 1), a = v(k + W[0], W[1], 0); pon(I[i] + j, t === 1 ? a : t === 2 ? null : -1); }
    }
    raiz ??= d; const pr = num(d, 'Prev'); if (pr != null) cola2.push(pr);
  }
  return { objs, cortes, ini, flujo, raiz };
}
/** El mismo PDF con las fotos vacías: {bytes, vacias: Set(número), ini, flujo}. Falla si el archivo trae algo raro, y entonces se usa completo. */
export async function esqueleto(D) {
  const T = D.length, { objs, cortes, ini, flujo, raiz } = await indice(D), l = [...objs].filter(([, p]) => p > 0).map(([n, pos]) => ({ n, pos })).sort((a, b) => a.pos - b.pos), C = [...new Set([...cortes, ...l.map(x => x.pos)])].sort((a, b) => a - b); if (l[0]?.pos >= T || !l.length) no('vacío');
  let c = 0; for (const x of l) { while (C[c] <= x.pos) c++; x.fin = C[c]; } const G = [], P = []; for (const x of l) { if (x.fin - x.pos > PESA) { P.push(x); continue; } const g = G.at(-1); if (g && x.pos - g.fin < 65536 && x.fin - g.ini < VENT) { g.fin = x.fin; g.l.push(x); } else G.push({ ini: x.pos, fin: x.fin, l: [x] }); }
  const vacias = new Set(), cab = (x, s) => { const h = /^\s*(\d+)\s+(\d+)\s+obj/.exec(s); if (!h || +h[1] !== x.n) no('el objeto ' + x.n + ' no está donde dice'); return h[0].length; };
  for (const g of G) { const b = await D.lee(g.ini, g.fin - g.ini); for (const x of g.l) { x.b = b.subarray(x.pos - g.ini, x.fin - g.ini); cab(x, lat(x.b.subarray(0, 40))); } }
  for (let i = 0; i < P.length; i += 8) await Promise.all(P.slice(i, i + 8).map(async x => {
    const s = lat(await D.lee(x.pos, 8192)), k = cab(x, s), a = s.indexOf('<<', k), d = a >= 0 && !s.slice(k, a).trim() ? dic(s, a) : null;
    if (d && /\/Subtype\s*\/Image\b/.test(d) && /^\s*stream/.test(s.slice(a + d.length, a + d.length + 12))) { const v = d.replace(/\/Length\s+\d+(\s+\d+\s+R)?/, '/Length 0'); if (v === d) no('foto sin largo'); const t = new Uint8Array(v.length); for (let j = 0; j < v.length; j++) { const q = v.charCodeAt(j); if (q > 255) no('letras raras'); t[j] = q; } x.b = [ENC.encode(`${/^\s*\d+\s+\d+\s+obj/.exec(s)[0].trim()}\n`), t, ENC.encode('\nstream\n\nendstream\nendobj\n')]; vacias.add(x.n); }
    else x.b = await D.lee(x.pos, x.fin - x.pos);
  }));
  const R = /\/Root\s+\d+\s+\d+\s+R/.exec(raiz)?.[0]; if (!R) no('sin raíz'); const max = Math.max(num(raiz, 'Size') || 0, ...[l.at(-1).n + 1]), inf = /\/Info\s+\d+\s+\d+\s+R/.exec(raiz)?.[0] || '', id = /\/ID\s*\[\s*<[0-9A-Fa-f\s]*>\s*<[0-9A-Fa-f\s]*>\s*\]/.exec(raiz)?.[0] || '';
  const h = await D.lee(0, 8), pz = [ENC.encode(lat(h).replace(/[^%PDF\-.\d]/g, '') + '\n%\u00e2\u00e3\n')]; if (!/^%PDF-\d\.\d/.test(lat(h))) no('encabezado'); for (const x of l) { if (Array.isArray(x.b)) pz.push(...x.b); else pz.push(x.b, ENC.encode('\n')); } pz.push(ENC.encode(`xref\n0 0\ntrailer\n<< /Size ${max} ${R} ${inf} ${id} >>\nstartxref\n0\n%%EOF\n`));
  const r = new Uint8Array(pz.reduce((s, x) => s + x.length, 0)); let p = 0; for (const x of pz) { r.set(x, p); p += x.length; } return { bytes: r, vacias, ini, flujo };
}

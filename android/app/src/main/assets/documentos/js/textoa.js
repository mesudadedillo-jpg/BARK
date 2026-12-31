/* Texto de DrawingML (a:p, a:r): lo usan PowerPoint y las cajas de texto. */
import { hijo, hijos, at, num, quitarHijo, familia, alto, NS } from './xml.js';
import { firma, trozos, jf, jpf, VACIO } from './editor.js';
const pt = v => Math.round(v * 100) / 100 + 'pt', E = (t, c) => { const e = document.createElement(t); if (c) e.className = c; return e; };
const mezcla = (...o) => { const r = {}; for (const x of o) if (x) for (const k in x) if (x[k] !== undefined) r[k] = x[k]; return r; };
const RHIJOS = 'ln noFill solidFill gradFill blipFill pattFill grpFill effectLst effectDag highlight uLnTx uLn uFillTx uFill latin ea cs sym hlinkClick hlinkMouseOver rtl extLst'.split(' ');
const PHIJOS = 'lnSpc spcBef spcAft buClrTx buClr buSzTx buSzPct buSzPts buFontTx buFont buNone buAutoNum buChar buBlip tabLst defRPr extLst'.split(' ');
const pon = (p, n, orden) => { quitarHijo(p, n.localName); const k = orden.indexOf(n.localName); for (const c of hijos(p)) if (orden.indexOf(c.localName) > k) { p.insertBefore(n, c); return n; } p.append(n); return n; };

export class TextoA {
  constructor() { this.nodos = new Map(); this.firmas = new Map(); this.ctx = new Map(); this.sig = 1; }
  reg(n) { const id = String(this.sig++); this.nodos.set(id, n); return id; }
  leerR(r, cx) {
    if (!r) return null; const o = {}, a = n => at(r, n); if (a('sz')) o.sz = num(r, 'sz') / 100; for (const k of ['b', 'i']) if (a(k) != null) o[k] = a(k) === '1' || a(k) === 'true'; if (a('u') != null) o.u = a('u') !== 'none'; if (a('strike') != null) o.s = a('strike') !== 'noStrike'; if (a('baseline') != null) o.va = num(r, 'baseline') > 0 ? 'super' : num(r, 'baseline') < 0 ? 'sub' : null; if (a('spc')) o.esp = num(r, 'spc') / 100; if (a('cap') != null) o.caps = a('cap') === 'all';
    const f = hijo(r, 'solidFill') || hijo(r, 'gradFill') && hijo(hijo(hijo(r, 'gradFill'), 'gsLst'), 'gs'); if (f) { const c = cx.tema.color(f, cx.mapa); if (c) { o.color = c.h; o.alfa = c.a; } } const h = hijo(r, 'highlight'); if (h) o.hl = cx.tema.color(h, cx.mapa)?.h || null; const l = hijo(r, 'latin'); if (l) o.font = cx.tema.fuente(at(l, 'typeface')); if (hijo(r, 'hlinkClick')) { o.u = true; o.color ??= cx.tema.c.hlink; } return o;
  }
  leerP(p, cx) {
    if (!p) return null; const o = {}, a = at(p, 'algn'); if (a) o.jc = { l: 'left', ctr: 'center', r: 'right', just: 'justify', dist: 'justify' }[a]; if (at(p, 'marL') != null) o.izq = num(p, 'marL') / 12700; if (at(p, 'indent') != null) o.pri = num(p, 'indent') / 12700; const E1 = n => { const e = hijo(p, n); if (!e) return undefined; const q = hijo(e, 'spcPct'); return q ? { p: (at(q, 'val') || '').endsWith('%') ? parseFloat(at(q, 'val')) / 100 : num(q, 'val') / 100000 } : { t: num(hijo(e, 'spcPts'), 'val') / 100 }; }; o.linea = E1('lnSpc'); o.antes = E1('spcBef'); o.despues = E1('spcAft');
    if (hijo(p, 'buNone')) o.bu = null; else if (hijo(p, 'buChar')) o.bu = { c: at(hijo(p, 'buChar'), 'char') }; else if (hijo(p, 'buAutoNum')) o.bu = { n: at(hijo(p, 'buAutoNum'), 'type') || 'arabicPeriod', i: num(hijo(p, 'buAutoNum'), 'startAt', 1) }; if (hijo(p, 'buClr')) o.buc = cx.tema.color(hijo(p, 'buClr'), cx.mapa)?.h; if (hijo(p, 'buSzPct')) o.bus = num(hijo(p, 'buSzPct'), 'val') / 100000; if (hijo(p, 'buFont')) o.buf = at(hijo(p, 'buFont'), 'typeface'); return o;
  }
  cssR(o, k = 1) {
    let s = ''; if (o.font) s += `font-family:${familia(o.font)};`; if (o.sz) s += `font-size:${pt(o.sz * k * (o.va ? .66 : 1))};`; else if (o.va) s += 'font-size:66%;'; if (o.b != null) s += `font-weight:${o.b ? 700 : 400};`; if (o.i != null) s += `font-style:${o.i ? 'italic' : 'normal'};`; if (o.color) s += `color:#${o.color}${o.alfa < 1 ? Math.round(o.alfa * 255).toString(16).padStart(2, '0') : ''};`; if (o.u || o.s) s += `text-decoration:${[o.u && 'underline', o.s && 'line-through'].filter(Boolean).join(' ')};`; if (o.hl) s += `background:#${o.hl};`; if (o.va) s += `vertical-align:${o.va};line-height:0;`; if (o.esp) s += `letter-spacing:${pt(o.esp)};`; if (o.caps) s += 'text-transform:uppercase;'; return s;
  }
  /** cx: {tema, mapa, niveles: [listas de lvlNpPr], base, escala, menosLinea} */
  zona(tx, cx) { const z = E('div', 'zona ta'); z.dataset.ctx = this.reg(tx); this.ctx.set(z.dataset.ctx, cx); for (const p of hijos(tx, 'p')) z.append(this.parrafo(p, z)); this.refrescar(z); z._inicial = firma(z); return z; }
  cxDe(e) { return this.ctx.get(e.closest?.('.zona')?.dataset.ctx) || this._cx; }
  parrafo(p, z) {
    const d = E('div', 'p'); d.dataset.p = this.reg(p); this._cx = this.ctx.get(z.dataset.ctx); const viejo = this.cxDe; this.cxDe = () => this._cx;
    for (const e of hijos(p)) {
      if (e.localName === 'r') { const s = E('span'); s.dataset.r = this.reg(e); s.textContent = hijo(e, 't')?.textContent || ''; d.append(s); this.pintarR(s); this.firmas.set(s.dataset.r, firma(s)); } else if (e.localName === 'br') { const b = E('br'); b.dataset.x = this.reg(e); d.append(b); }
      else if (e.localName === 'fld') { const s = E('span'); s.dataset.x = this.reg(e); s.contentEditable = 'false'; s.textContent = /slidenum/.test(at(e, 'type') || '') ? this._cx.numero ?? '‹#›' : hijo(e, 't')?.textContent || ''; s.style.cssText = this.cssR(this.leerR(hijo(e, 'rPr'), this._cx) || {}, this._cx.escala); d.append(s); } else if (e.localName !== 'pPr' && e.localName !== 'endParaRPr') { const s = E('span'); s.dataset.x = this.reg(e); s.contentEditable = 'false'; s.className = 'formula'; s.textContent = e.textContent.trim() || '▢'; d.append(s); }
    } if (!d.textContent && !d.querySelector('[data-x]')) d.replaceChildren(E('br')); this.pintarP(d); this.firmas.set(d.dataset.p, firma(d)); this.cxDe = viejo; return d;
  }
  doc(e) { return this.nodos.get(e.closest?.('.zona')?.dataset.ctx)?.ownerDocument || this._doc; }
  rPrDe(s) { const o = this.nodos.get(s.dataset.r), f = jf(s); let r = hijo(o, 'rPr')?.cloneNode(true); if (!o) r = this.plantilla(s); if (Object.keys(f).length) r = this.aplicarR(r || this.doc(s).createElementNS(NS.a, 'a:rPr'), f); return r; }
  plantilla(s) { const p = s.closest('.p'); let h = s.previousElementSibling; while (h && !h.dataset?.r) h = h.previousElementSibling; const o = this.nodos.get(h?.dataset.r) || this.nodos.get(p?.querySelector('[data-r]')?.dataset.r); if (o) return hijo(o, 'rPr')?.cloneNode(true); const e = hijo(this.nodos.get(p?.dataset.p), 'endParaRPr'); if (!e) return null; const r = e.ownerDocument.createElementNS(NS.a, 'a:rPr'); for (const a of e.attributes) r.setAttribute(a.name, a.value); r.append(...[...e.childNodes].map(c => c.cloneNode(true))); return r; }
  pintarR(s) { const cx = this.cxDe(s); s.style.cssText = this.cssR(this.leerR(this.rPrDe(s), cx) || {}, cx?.escala || 1); }
  pPrDe(d) { const o = this.nodos.get(d.dataset.p), f = jpf(d); let p = hijo(o, 'pPr')?.cloneNode(true) || null; return Object.keys(f).length ? this.aplicarP(p || this.doc(d).createElementNS(NS.a, 'a:pPr'), f) : p; }
  pintarP(d) {
    const cx = this.cxDe(d); if (!cx) return; const x = this.pPrDe(d), n = Math.min(8, num(x, 'lvl')), niv = cx.niveles.map(l => hijo(l, `lvl${n + 1}pPr`) || hijo(l, 'defPPr')).filter(Boolean), r = mezcla({ sz: 18, font: cx.tema.menor }, ...niv.map(e => this.leerR(hijo(e, 'defRPr'), cx)), cx.base), p = mezcla(...niv.map(e => this.leerP(e, cx)), cx.baseP, this.leerP(x, cx)), k = cx.escala || 1; const fin = this.leerR(hijo(this.nodos.get(d.dataset.p), 'endParaRPr'), cx); if (fin?.sz && !d.querySelector('[data-r]')) r.sz = fin.sz;
    const med = (v, def) => v == null ? def : v.p != null ? v.p * r.sz * k * 1.2 : v.t * k, L = p.linea ? (p.linea.p != null ? (alto(r.font) * p.linea.p * (1 - (cx.menosLinea || 0))).toFixed(3) : pt(p.linea.t * k)) : (alto(r.font) * (1 - (cx.menosLinea || 0))).toFixed(3);
    d.style.cssText = this.cssR(r, k) + `text-align:${p.jc || 'left'};margin:0;padding:${pt(med(p.antes, 0))} 0 ${pt(med(p.despues, 0))} 0;margin-left:${pt(p.izq || 0)};text-indent:${pt(p.pri || 0)};line-height:${L};`;
    for (const q of ['num', 'tipo', 'marca']) delete d.dataset[q]; if (p.bu) { d.dataset.num = p.bu.n ? 'n:' + n + ':' + p.bu.n + ':' + p.bu.i : 'v:' + n + ':' + p.bu.c; d.dataset.tipo = p.bu.n ? 'n' : 'v'; d.style.setProperty('--ma', pt(Math.max(0, -(p.pri || 0)))); d.style.setProperty('--mc', p.buc ? '#' + p.buc : 'inherit'); d.style.setProperty('--mt', p.bus ? p.bus * 100 + '%' : 'inherit'); d.dataset.sim = /wingdings|symbol/i.test(p.buf || '') ? 1 : ''; } d.dataset.nivel = n;
  }
  refrescar(z) {
    const c = []; for (const d of z.querySelectorAll('.p')) { const k = d.dataset.num, vacio = !d.textContent.replaceAll(VACIO, '').trim() && !d.querySelector('[data-x]'), n = +d.dataset.nivel || 0; if (!k || vacio) { delete d.dataset.marca; if (!k) c.length = n; continue; } const [t, , a, ini] = k.split(':'); let m;
      if (t === 'n') { c[n] = (c[n] ?? +ini - 1) + 1; c.length = n + 1; const v = c[n], L = String.fromCharCode(96 + ((v - 1) % 26) + 1); m = /^arabic/.test(a) ? v : /^alphaLc/.test(a) ? L : /^alphaUc/.test(a) ? L.toUpperCase() : /^roman/.test(a) ? ['i', 'ii', 'iii', 'iv', 'v', 'vi', 'vii', 'viii', 'ix', 'x', 'xi', 'xii'][v - 1] || v : v; if (/romanUc/.test(a)) m = String(m).toUpperCase(); m = /ParenBoth/.test(a) ? `(${m})` : /ParenR/.test(a) ? m + ')' : /Plain/.test(a) ? m : m + '.'; } else { m = d.dataset.sim ? { '§': '▪', 'Ø': '➢', 'ü': '✓', 'q': '❑', 'v': '❖', '·': '•', 'à': '→' }[a] || '•' : a; c.length = n; } if (d.dataset.marca !== String(m)) d.dataset.marca = m; } z.classList.toggle('vacia', !z.textContent.replaceAll(VACIO, '').trim() && !z.querySelector('[data-x]'));
  }
  escala(e) { return this.cxDe(e)?.escala || 1; }
  nuevoP(p) { if (!p.textContent.replaceAll(VACIO, '').trim()) p.querySelectorAll('[data-x]').forEach(x => x.remove()); }

  // ------------------------------------------------------------ al XML
  aplicarR(r, f) {
    const d = r.ownerDocument, N = n => d.createElementNS(NS.a, 'a:' + n), col = v => { const s = N('solidFill'), c = N('srgbClr'); c.setAttribute('val', v); s.append(c); return s; }; if (f.limpiar) { for (const c of hijos(r)) if (!/^hlink/.test(c.localName)) c.remove(); for (const a of ['b', 'i', 'u', 'strike', 'baseline', 'sz', 'spc', 'cap']) r.removeAttribute(a); }
    for (const k of ['b', 'i']) if (k in f) r.setAttribute(k, f[k] ? '1' : '0'); if ('u' in f) r.setAttribute('u', f.u ? 'sng' : 'none'); if ('s' in f) r.setAttribute('strike', f.s ? 'sngStrike' : 'noStrike'); if (f.sz) r.setAttribute('sz', Math.round(f.sz * 100)); if ('va' in f) r.setAttribute('baseline', f.va === 'super' ? 30000 : f.va === 'sub' ? -25000 : 0);
    if ('color' in f) { for (const c of ['noFill', 'gradFill', 'blipFill', 'pattFill', 'solidFill']) quitarHijo(r, c); if (f.color) pon(r, col(f.color), RHIJOS); } if ('hl' in f) { quitarHijo(r, 'highlight'); if (f.hl) { const h = N('highlight'); h.append(col(f.hl).firstChild); pon(r, h, RHIJOS); } } if (f.font) for (const n of ['latin', 'cs']) { const e = N(n); e.setAttribute('typeface', f.font); pon(r, e, RHIJOS); } return r;
  }
  aplicarP(p, f) {
    const d = p.ownerDocument, N = (n, a = {}) => { const e = d.createElementNS(NS.a, 'a:' + n); for (const k in a) e.setAttribute(k, a[k]); return e; }, esp = (n, h) => { const e = N(n); e.append(h); pon(p, e, PHIJOS); }; if (f.jc) p.setAttribute('algn', { left: 'l', center: 'ctr', right: 'r', justify: 'just' }[f.jc]); if ('nivel' in f) { p.setAttribute('lvl', f.nivel); p.removeAttribute('marL'); p.removeAttribute('indent'); }
    if ('lista' in f) { for (const n of ['buNone', 'buChar', 'buAutoNum', 'buBlip', 'buFont']) quitarHijo(p, n); if (!f.lista) { pon(p, N('buNone'), PHIJOS); p.setAttribute('marL', 0); p.setAttribute('indent', 0); } else { const s = 285750 + 457200 * num(p, 'lvl'); p.setAttribute('marL', s); p.setAttribute('indent', -285750); if (f.lista === 'v') { pon(p, N('buFont', { typeface: 'Arial' }), PHIJOS); pon(p, N('buChar', { char: '•' }), PHIJOS); } else pon(p, N('buAutoNum', { type: 'arabicPeriod' }), PHIJOS); } }
    if ('interl' in f) esp('lnSpc', N('spcPct', { val: Math.round(f.interl * 100000) })); if ('antes' in f) esp('spcBef', N('spcPts', { val: Math.round(f.antes * 100) })); if ('despues' in f) esp('spcAft', N('spcPts', { val: Math.round(f.despues * 100) })); return p;
  }
  ponerLista(rico, t) { rico.parrafo({ lista: t }); }
  nivel(rico, d) { rico.parrafo(p => ({ nivel: Math.max(0, Math.min(8, (+p.dataset.nivel || 0) + d)) })); }
  /** Nuevo txBody con los cambios de la zona; lo que no se tocó va igual. */
  emitir(z) {
    const o = this.nodos.get(z.dataset.ctx), k = o.cloneNode(false), usados = new Set(); this._doc = o.ownerDocument; for (const c of hijos(o)) if (c.localName !== 'p') k.append(c.cloneNode(true));
    for (const e of z.querySelectorAll('.p')) {
      const id = e.dataset.p, s = this.nodos.get(id); if (s && !usados.has(id) && firma(e) === this.firmas.get(id)) { usados.add(id); k.append(s.cloneNode(true)); continue; } if (id) usados.add(id);
      const p = s ? s.cloneNode(false) : o.ownerDocument.createElementNS(NS.a, 'a:p'), pp = this.pPrDe(e); if (pp) p.append(pp); const l = trozos(e); let ult = null;
      for (let i = 0; i < l.length; i++) { const t = l[i]; if ('x' in t) { p.append(this.nodos.get(t.x).cloneNode(true)); continue; } if ('br' in t) { p.append(o.ownerDocument.createElementNS(NS.a, 'a:br')); continue; } if (!('t' in t)) continue; const src = t.span && this.nodos.get(t.span.dataset.r); if (src && !t.span.dataset.f && firma(t.span) === this.firmas.get(t.span.dataset.r)) { p.append(src.cloneNode(true)); ult = src; continue; } const r = src ? src.cloneNode(false) : o.ownerDocument.createElementNS(NS.a, 'a:r'); let q = t.span ? this.rPrDe(t.span) : hijo(ult || this.nodos.get(e.querySelector('[data-r]')?.dataset.r), 'rPr')?.cloneNode(true) || this.plantilla(e); if (q) r.append(q); const x = o.ownerDocument.createElementNS(NS.a, 'a:t'); x.textContent = t.t.replace(/[\x00-\x08\x0B\x0C\x0E-\x1F]/g, ''); r.append(x); p.append(r); ult = r; }
      const f = hijo(s, 'endParaRPr'); if (f) p.append(f.cloneNode(true)); k.append(p);
    } if (!hijo(k, 'p')) k.append(o.ownerDocument.createElementNS(NS.a, 'a:p')); return k;
  }
}

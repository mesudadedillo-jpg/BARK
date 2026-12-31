/* Editor de texto con formato, común a Word, PowerPoint y OpenDocument.
   Cada párrafo y cada trozo en pantalla recuerda de qué pedazo del archivo salió (data-p, data-r, data-x).
   Los cambios de formato se guardan aparte (data-pf, data-f) y al guardar se aplican sobre el original.
   Por eso da igual lo que el navegador haga al partir o juntar párrafos: al final manda esa marca. */
export const VACIO = '\u200B';
export const jf = e => { try { return JSON.parse(e.dataset.f || '{}'); } catch { return {}; } };
export const jpf = e => { try { return JSON.parse(e.dataset.pf || '{}'); } catch { return {}; } };
export const editable = e => e?.closest?.('[contenteditable]')?.getAttribute('contenteditable') === 'true';
export const esP = e => e?.nodeType === 1 && e.classList.contains('p');

/** Huella de lo que importa: si no cambió, se conserva el XML original sin tocarlo. */
export function firma(e) {
  let s = '', texto = false;
  (function v(n) {
    if (n.nodeType === 3) { const t = n.data.replaceAll(VACIO, ''); if (t) { if (!texto) s += '"'; s += t.replace(/["<\\]/g, '\\$&'); texto = true; } return; }
    if (n.nodeType !== 1) return;
    const d = n.dataset, m = 'r' in d || 'x' in d || 'w' in d || 'p' in d || 't' in d || 'tr' in d || 'tc' in d || 'b' in d || 'nr' in d;
    if (n.tagName === 'BR' && !m) { if (n.nextSibling && n.parentNode !== e) { s += '<br>'; texto = false; } return; }
    if ('r' in d && !n.textContent.replaceAll(VACIO, '') && !n.querySelector('[data-x],br')) return; // trozo vacío: no cuenta
    if (m) { texto = false; s += `<${d.p ?? ''}|${d.r ?? ''}|${d.x ?? ''}|${d.w ?? ''}|${d.t ?? ''}|${d.tr ?? ''}|${d.tc ?? ''}|${d.b ?? ''}|${d.f ?? ''}|${d.pf ?? ''}|${'nr' in d ? 1 : ''}>`; }
    if (!('x' in d)) for (const c of n.childNodes) v(c); else for (const k of n.querySelectorAll('[data-caja]')) { s += '['; texto = false; for (const c of k.childNodes) v(c); s += ']'; }
    if (m) { texto = false; s += '>'; }
  })(e);
  return s;
}

/** Recorre un párrafo y entrega trozos: {t, r, f, nr} de texto o {x, f} de objetos, dentro de envolturas {w, h}. */
export function trozos(p) {
  const salida = [];
  (function v(n, lista, r) {
    for (const c of n.childNodes) {
      if (c.nodeType === 3) { const t = c.data.replaceAll(VACIO, ''); if (!t) continue; const u = lista[lista.length - 1]; if (u && u.span === r && 't' in u) u.t += t; else lista.push({ t, span: r, r: r?.dataset.r, f: r?.dataset.f }); continue; }
      if (c.nodeType !== 1) continue;
      const d = c.dataset;
      if ('x' in d) { lista.push({ x: d.x, f: d.f, span: r, r: r?.dataset.r, rf: r?.dataset.f }); continue; }
      if (c.tagName === 'BR') { if (c.nextSibling || (n !== p && n.nextSibling)) lista.push({ br: 1, span: r, r: r?.dataset.r, rf: r?.dataset.f }); continue; }
      if ('w' in d) { const h = []; v(c, h, r); lista.push({ w: d.w, h }); continue; }
      v(c, lista, 'r' in d || 'nr' in d ? c : r);
    }
  })(p, salida, null);
  return salida;
}

export class Rico {
  /** dial: { pintarR(span), pintarP(p), refrescar(zona), nuevoP?(p, anterior) } */
  constructor(dial, alCambiar) {
    this.dial = dial; this.alCambiar = alCambiar || (() => {}); this.zonas = []; this.fotos = new Map(); this.hist = []; this.pos = 0; this.pausa = 0; this.sucias = new Set();
    try { document.execCommand('defaultParagraphSeparator', false, 'div'); } catch { /* no hace falta */ }
  }
  agregar(z) {
    z.contentEditable = 'true'; z.spellcheck = false; z.setAttribute('autocapitalize', 'sentences'); this.zonas.push(z); this.fotos.set(z, this.foto(z));
    z.addEventListener('beforeinput', e => this.antes(e, z)); z.addEventListener('input', e => this.despues(e, z)); z.addEventListener('paste', e => this.pegar(e));
    z.addEventListener('keydown', e => { if ((e.ctrlKey || e.metaKey) && !e.altKey) { const k = e.key.toLowerCase(), a = { b: 'b', i: 'i', u: 'u' }[k]; if (a) { e.preventDefault(); this.alternar(a); } else if (k === 'z') { e.preventDefault(); e.shiftKey ? this.rehacer() : this.deshacer(); } else if (k === 'y') { e.preventDefault(); this.rehacer(); } } });
    z.addEventListener('drop', e => e.preventDefault());
  }
  quitar(z) { this.zonas = this.zonas.filter(x => x !== z); this.fotos.delete(z); this.hist = this.hist.filter(h => h.z !== z); this.pos = Math.min(this.pos, this.hist.length); }
  foto(z) { return [...z.children].map(c => c.outerHTML); }

  // ------------------------------------------------------------ historia
  tocar(z) { this.sucias.add(z); this.alCambiar(); clearTimeout(this.pausa); this.pausa = setTimeout(() => this.anotar(), 450); }
  anotar() {
    clearTimeout(this.pausa);
    for (const z of this.sucias) {
      const a = this.fotos.get(z), b = this.foto(z); if (!a) continue;
      let i = 0; while (i < a.length && i < b.length && a[i] === b[i]) i++;
      let j = 0; while (j < a.length - i && j < b.length - i && a[a.length - 1 - j] === b[b.length - 1 - j]) j++;
      if (i === a.length && i === b.length) continue;
      this.hist.length = this.pos; this.hist.push({ z, i, antes: a.slice(i, a.length - j), despues: b.slice(i, b.length - j) }); if (this.hist.length > 200) this.hist.shift(); this.pos = this.hist.length; this.fotos.set(z, b);
    }
    this.sucias.clear();
  }
  cambiar(h, quita, pone) {
    const m = document.createElement('template'); m.innerHTML = pone.join('');
    for (let k = 0; k < quita.length; k++) h.z.children[h.i]?.remove();
    const nuevos = [...m.content.children]; h.z.insertBefore(m.content, h.z.children[h.i] || null); this.fotos.set(h.z, this.foto(h.z)); this.dial.refrescar(h.z);
    const p = nuevos[0] || h.z.children[Math.max(0, h.i - 1)]; if (p) { p.scrollIntoView?.({ block: 'nearest' }); this.cursor(p, true); } this.alCambiar();
  }
  deshacer() { this.anotar(); if (!this.pos) return false; const h = this.hist[--this.pos]; this.cambiar(h, h.despues, h.antes); return true; }
  rehacer() { this.anotar(); if (this.pos >= this.hist.length) return false; const h = this.hist[this.pos++]; this.cambiar(h, h.antes, h.despues); return true; }
  cursor(n, fin) { try { const r = document.createRange(); r.selectNodeContents(n); r.collapse(!fin); const s = getSelection(); s.removeAllRanges(); s.addRange(r); } catch { /* sin selección */ } }

  // ------------------------------------------------------------ escribir
  parrafoDe(n) { n = n?.nodeType === 3 ? n.parentElement : n; return n?.closest?.('.p'); }
  zonaDe(n) { n = n?.nodeType === 3 ? n.parentElement : n; for (let z = n; z; z = z.parentElement) if (this.zonas.includes(z)) return editable(n) ? z : null; return null; }
  alInicio(p) { const s = getSelection(); if (!s.isCollapsed) return false; const r = document.createRange(); r.selectNodeContents(p); r.setEnd(s.anchorNode, s.anchorOffset); return !r.toString().replaceAll(VACIO, '') && !r.cloneContents().querySelector?.('[data-x]:not([hidden])'); }
  antes(e, z) {
    const s = getSelection(), p = this.parrafoDe(s.anchorNode); if (!p || !e.cancelable) return;
    const vacio = !p.textContent.replaceAll(VACIO, '').trim() && !p.querySelector('[data-x]:not([hidden])');
    if (/^format/.test(e.inputType)) { e.preventDefault(); const k = { formatBold: 'b', formatItalic: 'i', formatUnderline: 'u' }[e.inputType]; if (k) this.alternar(k); return; }
    if (/^history/.test(e.inputType)) { e.preventDefault(); e.inputType === 'historyUndo' ? this.deshacer() : this.rehacer(); return; }
    if (e.inputType === 'insertParagraph' && vacio && p.dataset.marca || e.inputType === 'deleteContentBackward' && p.dataset.marca && this.alInicio(p)) { e.preventDefault(); this.ponerP(p, { lista: null }); this.dial.refrescar(z); this.tocar(z); }
  }
  despues(e, z) {
    this.normalizar(z);
    if (e?.inputType === 'insertParagraph') {
      const p = this.parrafoDe(getSelection().anchorNode), a = p?.previousElementSibling;
      if (p && a) { this.dial.nuevoP?.(p, a); }
    }
    this.dial.refrescar(z); this.tocar(z);
  }
  /** El navegador puede dejar <div> o texto suelto: aquí todo vuelve a ser un párrafo. */
  normalizar(z) {
    for (const c of [z, ...z.querySelectorAll('[data-tc],[data-b],[data-caja]')]) {
      if (!editable(c)) continue;
      let p = null;
      for (const n of [...c.childNodes]) {
        if (n.nodeType === 1 && (n.classList.contains('p') || 't' in n.dataset || 'b' in n.dataset || ('x' in n.dataset && n.classList.contains('bloque')))) { p = null; continue; }
        if (n.nodeType === 3 && !n.data.trim() && !p) { n.remove(); continue; }
        if (n.nodeType === 1 && /^(P|DIV)$/.test(n.tagName) && !('x' in n.dataset)) { if (n.querySelector('.p')) n.replaceWith(...n.childNodes); else { n.classList.add('p'); this.dial.pintarP(n); } p = null; continue; }
        if (!p) { p = document.createElement('div'); p.className = 'p'; c.insertBefore(p, n); this.dial.pintarP(p); } p.appendChild(n);
      }
      if (!c.firstElementChild) { p = document.createElement('div'); p.className = 'p'; p.innerHTML = '<br>'; c.appendChild(p); this.dial.pintarP(p); this.cursor(p); }
    }
  }
  pegar(e) {
    e.preventDefault(); const t = e.clipboardData?.getData('text/plain') || ''; this.escribir(t);
  }
  escribir(t) { t.replace(/\r\n?/g, '\n').split('\n').forEach((l, i) => { if (i) document.execCommand('insertParagraph'); if (l) document.execCommand('insertText', false, l); }); }

  // ------------------------------------------------------------ selección → trozos
  rango() { const s = getSelection(); if (!s || !s.rangeCount) return null; const r = s.getRangeAt(0); return this.zonaDe(r.commonAncestorContainer) ? r : null; }
  /** Convierte la selección en trozos completos, partiendo los que quedan a medias. */
  seleccionados(r) {
    const z = this.zonaDe(r.commonAncestorContainer), textos = [];
    if (r.startContainer === r.endContainer && r.startContainer.nodeType === 3) textos.push(r.startContainer);
    else { const w = document.createTreeWalker(r.commonAncestorContainer.nodeType === 3 ? r.commonAncestorContainer.parentNode : r.commonAncestorContainer, NodeFilter.SHOW_TEXT); while (w.nextNode()) if (r.intersectsNode(w.currentNode)) textos.push(w.currentNode); }
    const a = r.startContainer, ao = r.startOffset, b = r.endContainer, bo = r.endOffset, sal = [];
    for (let n of textos) {
      if (!editable(n.parentElement) || !z.contains(n) || !n.parentElement.closest('.p')) continue;
      let fin = n === b ? bo : n.data.length; const ini = n === a ? ao : 0; if (fin <= ini) continue;
      if (fin < n.data.length) n.splitText(fin); if (ini > 0) n = n.splitText(ini);
      sal.push(this.aislar(n));
    }
    return sal;
  }
  aislar(n) {
    const s = n.parentElement.closest('[data-r],[data-nr]');
    if (!s) { const x = document.createElement('span'); x.dataset.nr = '1'; n.replaceWith(x); x.appendChild(n); return x; }
    let h = n; while (h.parentNode !== s) h = h.parentNode;
    if (h.previousSibling) { const x = s.cloneNode(false); while (s.firstChild !== h) x.appendChild(s.firstChild); s.before(x); }
    if (h.nextSibling) { const x = s.cloneNode(false); while (h.nextSibling) x.appendChild(h.nextSibling); s.after(x); }
    return s;
  }
  /** Aplica formato de letra a lo seleccionado; sin selección, a la palabra o a lo que se escriba enseguida. */
  formato(f) {
    let r = this.rango(); if (!r) return false; const z = this.zonaDe(r.commonAncestorContainer);
    if (r.collapsed) {
      const n = r.startContainer;
      if (n.nodeType === 3) { const t = n.data, o = r.startOffset, L = /[\p{L}\p{N}]/u; if (o > 0 && o < t.length && L.test(t[o - 1]) && L.test(t[o])) { let a = o, b = o; while (a > 0 && L.test(t[a - 1])) a--; while (b < t.length && L.test(t[b])) b++; r = document.createRange(); r.setStart(n, a); r.setEnd(n, b); } }
      if (r.collapsed) {
        const p = this.parrafoDe(n); if (!p) return false;
        const t = document.createTextNode(VACIO); if (n.nodeType === 3) { const q = n.splitText(r.startOffset); q.before(t); } else r.insertNode(t);
        const s = this.aislar(t); this.poner(s, f); const q = document.createRange(); q.setStart(t, 1); q.collapse(true); const g = getSelection(); g.removeAllRanges(); g.addRange(q); this.tocar(z); return true;
      }
    }
    const l = this.seleccionados(r); if (!l.length) return false; for (const s of l) this.poner(s, f);
    const q = document.createRange(); q.setStart(l[0].firstChild, 0); const u = l[l.length - 1].lastChild; q.setEnd(u, u.data?.length ?? 0); const g = getSelection(); g.removeAllRanges(); g.addRange(q); this.tocar(z); return true;
  }
  poner(s, f) { const j = { ...(f.limpiar ? { limpiar: true } : jf(s)), ...f }; s.dataset.f = JSON.stringify(j); this.dial.pintarR(s); }
  estado() {
    const r = this.rango(); if (!r) return null; let n = r.startContainer; if (n.nodeType === 1) n = n.childNodes[r.startOffset] || n; if (!r.collapsed && r.startContainer.nodeType === 3 && r.startOffset === r.startContainer.data.length) { const w = document.createTreeWalker(this.zonaDe(n), NodeFilter.SHOW_TEXT); w.currentNode = r.startContainer; if (w.nextNode()) n = w.currentNode; }
    const e = n.nodeType === 3 ? n.parentElement : n, c = getComputedStyle(e), p = this.parrafoDe(e), pc = p && getComputedStyle(p);
    let deco = ''; for (let x = e; x && x !== p?.parentElement; x = x.parentElement) deco += ' ' + getComputedStyle(x).textDecorationLine;
    const pt = parseFloat(c.fontSize) * .75 / (this.dial.escala?.(e) || 1);
    return { b: parseInt(c.fontWeight) >= 600, i: c.fontStyle === 'italic', u: deco.includes('underline'), s: deco.includes('line-through'), sz: Math.round(pt * 2) / 2, font: c.fontFamily.split(',')[0].replace(/"/g, ''), color: c.color, jc: pc ? (pc.textAlign === 'start' ? 'left' : pc.textAlign) : 'left', lista: p?.dataset.marca ? (p.dataset.tipo || 'v') : null, estilo: p ? this.dial.estiloDe?.(p) : null, p, va: c.verticalAlign };
  }
  alternar(k) { const e = this.estado(); if (e) this.formato({ [k]: !e[k] }); }
  tamano(d) { const e = this.estado(); if (!e) return; const r = this.rango(); if (typeof d === 'number') return this.formato({ sz: d }); if (r.collapsed) return this.formato({ sz: Math.max(1, e.sz + (d === '+' ? 1 : -1)) });
    const z = this.zonaDe(r.commonAncestorContainer), l = this.seleccionados(r); for (const s of l) { const pt = parseFloat(getComputedStyle(s).fontSize) * .75 / (this.dial.escala?.(s) || 1); this.poner(s, { sz: Math.max(1, Math.round(pt * 2) / 2 + (d === '+' ? 1 : -1)) }); } if (l.length) { const q = document.createRange(); q.setStart(l[0].firstChild, 0); const u = l[l.length - 1].lastChild; q.setEnd(u, u.data?.length ?? 0); const g = getSelection(); g.removeAllRanges(); g.addRange(q); } this.tocar(z); }

  // ------------------------------------------------------------ párrafos
  parrafos() { const r = this.rango(); if (!r) return []; const z = this.zonaDe(r.commonAncestorContainer); const l = [...z.querySelectorAll('.p')].filter(p => r.intersectsNode(p) && editable(p) && !p.querySelector('.p')); if (l.length > 1) { const u = l[l.length - 1], q = document.createRange(); q.selectNodeContents(u); if (r.compareBoundaryPoints(Range.END_TO_START, q) >= 0 && r.endOffset === 0 && !u.contains(r.startContainer)) l.pop(); } return l.length ? l : [this.parrafoDe(r.startContainer)].filter(Boolean); }
  ponerP(p, f) { p.dataset.pf = JSON.stringify({ ...jpf(p), ...f }); this.dial.pintarP(p); }
  parrafo(f) { const l = this.parrafos(); if (!l.length) return false; for (const p of l) this.ponerP(p, typeof f === 'function' ? f(p) : f); const z = this.zonaDe(l[0]); this.dial.refrescar(z); this.tocar(z); return true; }

  // ------------------------------------------------------------ buscar
  /** Los párrafos editables como texto corrido, con el nodo de cada pedazo. */
  bloques() { const o = []; for (const z of this.zonas) for (const p of z.querySelectorAll('.p')) { if (!editable(p) || p.querySelector('.p')) continue; const w = document.createTreeWalker(p, NodeFilter.SHOW_TEXT), t = []; let s = ''; while (w.nextNode()) { const x = w.currentNode; if (!editable(x.parentElement)) continue; t.push([x, s.length]); s += x.data; } if (t.length) o.push({ p, s, t }); } return o; }
  rangoDe({ t }, a, b) { const f = (k, fin) => { for (let j = t.length - 1; j >= 0; j--) if (fin ? t[j][1] < k : t[j][1] <= k) return [t[j][0], Math.min(t[j][0].data.length, k - t[j][1])]; return [t[0][0], 0]; }, r = document.createRange(); r.setStart(...f(a)); r.setEnd(...f(b, true)); return r; }
  buscar(q, { mayus = false } = {}) {
    const res = []; if (!q) return res; const n = s => mayus ? s : s.toLocaleLowerCase('es'); q = n(q); for (const b of this.bloques()) { const m = n(b.s); if (m.length !== b.s.length) continue; for (let i = m.indexOf(q); i >= 0; i = m.indexOf(q, i + q.length)) res.push(this.rangoDe(b, i, i + q.length)); } return res;
  }
  /** Para el corrector: cada párrafo con cómo cambiarlo y cómo enseñarlo. */
  trozos() { const E = b => { const d = this.bloques().find(x => x.p === b.p); return d; }; return this.bloques().map(b => ({ t: b.s, cambiar: (a, c, t) => { const d = E(b); if (d) { this.reemplazar(this.rangoDe(d, a, c), t); this.anotar(); } }, ir: (a, c) => { const d = E(b); if (!d) return; const r = this.rangoDe(d, a, c); (r.startContainer.parentElement || b.p).scrollIntoView({ block: 'center' }); CSS.highlights?.set('hallado', new Highlight(r)); } })); }
  reemplazar(r, t) {
    const a = r.startContainer, z = this.zonaDe(a), textos = [];
    if (a === r.endContainer) { a.replaceData(r.startOffset, r.endOffset - r.startOffset, t); this.tocar(z); return; }
    const w = document.createTreeWalker(this.parrafoDe(a), NodeFilter.SHOW_TEXT); while (w.nextNode()) if (r.intersectsNode(w.currentNode)) textos.push(w.currentNode);
    const b = r.endContainer, bo = r.endOffset, ao = r.startOffset; for (const n of textos) { if (n === a) n.replaceData(ao, n.data.length - ao, t); else if (n === b) n.deleteData(0, bo); else if (editable(n.parentElement)) n.data = ''; } this.tocar(z);
  }
  reemplazarTodo(q, t, op) { const l = this.buscar(q, op); for (const r of l.reverse()) this.reemplazar(r, t); this.anotar(); return l.length; }
  texto() { return this.zonas.map(z => [...z.querySelectorAll('.p')].map(p => p.textContent.replaceAll(VACIO, '')).join('\n')).join('\n'); }
  seleccion() { const r = this.rango(); return r ? r.toString().replaceAll(VACIO, '') : ''; }
}

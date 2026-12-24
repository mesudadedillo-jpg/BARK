/* Reparte un documento en hojas reales: tamaño de papel, márgenes, encabezados, pies, notas y número de página.
   Lo mismo que se ve aquí es lo que se imprime y lo que se exporta a PDF. */
const pt = v => v + 'pt', PX = 96 / 72;
const E = (c, s) => { const e = document.createElement('div'); e.className = c; if (s) e.style.cssText = s; return e; };

/** Corta un párrafo en la línea que ya no cabe. Devuelve el resto, o null si conviene pasarlo completo. */
function cortarParrafo(p, limite) {
  if (p.dataset.kl) return null; const w = document.createTreeWalker(p, NodeFilter.SHOW_TEXT), t = []; let n = 0; while (w.nextNode()) { const x = w.currentNode; if (x.data.length && !x.parentElement.closest('[data-x],[hidden]')) { t.push([x, n]); n += x.data.length; } } if (n < 2) return null;
  const r = document.createRange(), pos = k => { let a = 0, b = t.length - 1; while (a < b) { const m = (a + b + 1) >> 1; t[m][1] <= k ? a = m : b = m - 1; } return [t[a][0], k - t[a][1]]; };
  const abajo = k => { const [x, o] = pos(k); r.setStart(x, o); r.setEnd(x, o + 1); const c = r.getClientRects(); return c.length ? c[c.length - 1].bottom : -1; };
  let a = 0, b = n; while (a < b) { const m = (a + b) >> 1; abajo(m) > limite ? b = m : a = m + 1; } if (a >= n || a < 1) return null;
  // viudas y huérfanas: al menos dos líneas de cada lado
  const alto = k => { const [x, o] = pos(k); r.setStart(x, o); r.setEnd(x, o + 1); return r.getBoundingClientRect(); }; const ini = alto(0).bottom, l1 = alto(a - 1).bottom; if (l1 - ini < 3) return null;
  const ult = alto(n - 1).bottom, q = alto(a).bottom; if (ult - q < 3) { let k = a - 1; const y = alto(k).bottom; while (k > 0 && y - alto(k - 1).bottom < 3) k--; if (k < 2 || alto(k - 1).bottom - ini < 3) return null; a = k; }
  const [x, o] = pos(a); r.setStart(x, o); r.setEndAfter(p.lastChild); const f = r.extractContents(), s = p.cloneNode(false); s.append(f); delete s.dataset.marca; s.style.textIndent = 0; s.style.paddingTop = 0; s.style.borderTop = 'none'; if (p.style.textAlign === 'justify') p.style.textAlignLast = 'justify'; p.style.marginBottom = 0; delete s.dataset.nivelt; return s;
}
function cortarFila(tr, limite) {
  const s = tr.cloneNode(false); let algo = false; s.style.height = 'auto';
  for (const td of tr.children) { const c = td.cloneNode(false); let pasa = false; for (const b of [...td.children]) { if (!pasa && b.getBoundingClientRect().bottom <= limite) continue; if (!pasa && b.classList.contains('p')) { const q = cortarParrafo(b, limite); if (q) { c.append(q); pasa = true; continue; } } pasa = true; c.append(b); } if (td.children.length) algo = true; s.append(c); }
  return algo ? s : null;
}
function cortarTabla(t, limite, vacia) {
  const f = [...t.querySelectorAll(':scope>tbody>tr')], cab = []; for (const x of f) if (x.dataset.cab) cab.push(x); else break;
  let i = f.findIndex(x => x.getBoundingClientRect().bottom > limite); if (i < 0) return null; let resto = null; const unida = f[i].querySelector(':scope>td[rowspan]:not([rowspan="1"])') || f.slice(0, i).some((x, k) => [...x.children].some(c => c.rowSpan > i - k));
  const libre = limite - f[i].getBoundingClientRect().top; if (!f[i].dataset.entera && !unida && i >= cab.length && libre > 30 || i <= cab.length && vacia) { const h = f[i].getBoundingClientRect().height; if (h > 60 || vacia) { resto = cortarFila(f[i], limite); if (resto) i++; } }
  if (!resto && i <= cab.length && !vacia) return null; if (!resto && i >= f.length) return null; if (!resto && i <= cab.length) i = Math.min(f.length - 1, cab.length + 1); if (!resto && i < 1) return null;
  const s = t.cloneNode(false), g = t.querySelector(':scope>colgroup'); if (g) s.append(g.cloneNode(true)); const b = document.createElement('tbody'); s.append(b); for (const c of cab) if (i > cab.length) b.append(c.cloneNode(true)); if (resto) b.append(resto);
  // celdas unidas que quedan a medias
  f.slice(0, i).forEach((x, k) => [...x.children].forEach((c, ci) => { if (c.rowSpan > i - k && f[i]) { const d = c.cloneNode(false); d.rowSpan = c.rowSpan - (i - k); c.rowSpan = i - k; f[i].insertBefore(d, f[i].children[ci] || null); } }));
  for (const x of f.slice(i)) b.append(x); return b.children.length ? s : null;
}

/** secciones: [{bloques, w, h, mt, mr, mb, ml, hd, ft, cols, sep, enc(n), pie(n), ini}] ; notas: Map ref → elemento */
export async function paginar(dest, secciones, notas = new Map(), avance) {
  dest.textContent = ''; dest.classList.add('hojas'); let hojas = [], num = 0, reloj = Date.now(); const z = () => dest.getBoundingClientRect().width / (dest.offsetWidth || 1) || 1;
  for (const [si, S] of secciones.entries()) {
    let h, cu, no, limite, vacia = true, primera = true; if (S.ini != null) num = S.ini - 1;
    const nueva = () => {
      num++; h = E('hoja', `width:${pt(S.w)};height:${pt(S.h)};${S.fondo ? 'background:' + S.fondo : ''}`); h.dataset.w = S.w; h.dataset.h = S.h; h.dataset.n = num; const e = S.enc?.(primera, num), p = S.pie?.(primera, num); let arriba = S.mt, abajo = S.mb; dest.append(h);
      if (e) { const c = E('h-enc', `left:${pt(S.ml)};right:${pt(S.mr)};top:${pt(S.hd)}`); c.append(e); h.append(c); arriba = Math.max(arriba, S.hd + c.offsetHeight / PX + 3); }
      if (p) { const c = E('h-pie', `left:${pt(S.ml)};right:${pt(S.mr)};bottom:${pt(S.ft)}`); c.append(p); h.append(c); abajo = Math.max(abajo, S.ft + c.offsetHeight / PX + 3); }
      cu = E('h-cuerpo', `left:${pt(S.ml)};right:${pt(S.mr)};top:${pt(arriba)};height:${pt(Math.max(40, S.h - arriba - abajo))};${S.cols > 1 ? `columns:${S.cols};column-gap:${pt(S.sep)};column-fill:auto;` : ''}`); no = E('h-notas', `left:${pt(S.ml)};right:${pt(S.mr)};bottom:${pt(abajo)}`); h.append(cu, no); hojas.push(h); vacia = true; primera = false; medir();
    };
    const medir = () => { const r = cu.getBoundingClientRect(); limite = Math.min(r.bottom, no.children.length ? no.getBoundingClientRect().top - 4 * z() : Infinity) + .6; };
    const pasa = b => S.cols > 1 ? cu.scrollWidth > cu.clientWidth + 2 : b.getBoundingClientRect().bottom > limite;
    const ponNotas = b => { for (const x of b.querySelectorAll?.('[data-ref]') || []) { const n = notas.get(x.dataset.ref); if (n && !no.querySelector(`[data-nota="${x.dataset.ref}"]`)) no.append(n.cloneNode(true)); } medir(); };
    const quitaNotas = () => { for (const n of [...no.children]) if (!cu.querySelector(`[data-ref="${n.dataset.nota}"]`)) n.remove(); medir(); };
    if (S.sigue && hojas.length && secciones[si - 1].cols === S.cols && secciones[si - 1].w === S.w) { ({ h, cu, no } = secciones[si - 1]._fin); vacia = false; primera = false; medir(); } else nueva();
    const cola = [...S.bloques]; let vueltas = 0;
    while (cola.length) {
      const b = cola.shift(); if (++vueltas > 60000) break; if (Date.now() - reloj > 40) { await new Promise(r => setTimeout(r)); reloj = Date.now(); avance?.(hojas.length); }
      if (b.dataset?.salto && !vacia && !b._ya) nueva(); cu.append(b); S.colocar?.(b, h, cu); if (b.hidden) continue; ponNotas(b);
      const s = b.querySelector?.('.salto[data-salto="page"]'); if (s) { // salto dentro del párrafo: lo que sigue va en otra hoja
        const r = document.createRange(); r.setStartAfter(s); r.setEndAfter(b.lastChild); const f = r.extractContents(), q = b.cloneNode(false); q.append(f); s.remove(); delete q.dataset.marca; const hay = q.textContent.trim() || q.querySelector('img,svg,.salto'); vacia = false; nueva(); if (hay) cola.unshift(q); else if (!cola.length) cu.append(q); continue; }
      if (!pasa(b)) { vacia = false; continue; }
      if (S.cols > 1) { if (vacia) { vacia = false; continue; } b.remove(); quitaNotas(); b._ya = 1; nueva(); cola.unshift(b); continue; }
      let r = null; if (b.classList.contains('p')) r = cortarParrafo(b, limite); else if (b.tagName === 'TABLE') r = cortarTabla(b, limite, vacia); else if (b.classList.contains('grupo') && b.children.length > 1) { cola.unshift(...b.children); b.remove(); continue; }
      if (r) { quitaNotas(); r._ya = 1; nueva(); cola.unshift(r); continue; } if (vacia) { vacia = false; continue; } // no cabe ni en una hoja completa
      b.remove(); const junto = [b]; let u = cu.lastElementChild; while (u?.dataset.kn && cu.children.length > junto.length && junto.length < 4) { if (u === cu.firstElementChild) { junto.splice(1); break; } junto.unshift(u); u = u.previousElementSibling; }
      for (const x of junto) x.remove(); if (!cu.children.length) { cu.append(...junto.slice(0, -1)); junto.splice(0, junto.length - 1); } quitaNotas(); nueva(); for (const x of junto) x._ya = 1; cola.unshift(...junto);
    }
    S._fin = { h, cu, no };
  }
  for (const h of hojas) { for (const c of h.querySelectorAll('[data-campo]')) c.textContent = c.dataset.campo === 'PAGE' ? h.dataset.n : hojas.length; } return hojas;
}

/** Arma las secciones de un Docx ya mostrado y las reparte en hojas. */
export async function paginarDocx(d, dest, avance) {
  const limpio = e => { const c = e.cloneNode(true); for (const x of [c, ...c.querySelectorAll('[contenteditable]')]) x.removeAttribute?.('contenteditable'); c.querySelectorAll('[data-extra]').forEach(x => x.remove()); c.querySelectorAll('.elegido').forEach(x => x.classList.remove('elegido')); return c; };
  const zona = n => d.zonas.find(z => z.parte === n && z.clase !== 'cuerpo' && z.clase !== 'nota')?.el, cuerpo = d.zonas.find(z => z.clase === 'cuerpo').el, notas = new Map();
  for (const z of d.zonas) if (z.clase === 'nota') { const c = limpio(z.el); c.classList.remove('zona'); if (z.el.dataset.nota[0] === 'f') notas.set(z.el.dataset.nota, c); }
  const secs = []; let act = [], k = 0; const cierra = () => { const s = d.secciones[Math.min(k, d.secciones.length - 1)]; const tipo = (pr, n) => s.primera && pr ? 'first' : d.pares && n % 2 === 0 ? 'even' : 'default'; const parte = q => (pr, n) => { const p = s[q][tipo(pr, n)], z = p && zona(p); if (!z || !z.textContent.trim() && !z.querySelector('img,svg,table')) return null; const c = limpio(z); c.className = ''; return c; };
    secs.push({ ...s, ini: s.ini != null ? +s.ini : null, bloques: act, enc: parte('enc'), pie: parte('pie'), sigue: s.tipo === 'continuous' && k > 0,
      colocar(b, h, cu) {
        // Imágenes con el texto alrededor y lugar fijo en la hoja: flotan desde el inicio del párrafo y el texto solo se aparta donde está la imagen.
        for (const x of b.querySelectorAll?.('[data-cuadro]') || []) { const a = JSON.parse(x.dataset.cuadro), p = x.closest('.p') || b, e = h.getBoundingClientRect().width / h.offsetWidth || 1, P = p.getBoundingClientRect(), H = h.getBoundingClientRect(), an = s.w - s.ml - s.mr, X = Math.max(0, Math.min(an - a.w, a.ha ? { left: 0, center: (an - a.w) / 2, right: an - a.w }[a.ha] ?? 0 : (a.h || 0) - (a.hr === 'page' ? s.ml : 0))), pt0 = (P.top - H.top) / e / PX, dy = Math.max(0, (a.v ?? s.mt) + (a.vr === 'margin' ? s.mt : 0) - pt0), der = X + a.w / 2 > an / 2; if (x.previousSibling || x.parentElement !== p) p.prepend(x); x.classList.add('flota'); x.classList.remove('solo'); x.style.display = 'block'; x.style.float = der ? 'right' : 'left'; const L = a.solo ? 0 : der ? 9 : X, R = a.solo ? 0 : der ? Math.max(0, an - X - a.w) : 9; x.style.margin = a.solo ? `${pt(dy)} ${pt(an - X - a.w)} 6pt ${pt(X)}` : `${pt(dy)} ${pt(R)} 6pt ${pt(L)}`; x.style.shapeOutside = `inset(${pt(dy)} 0 0 0)`; }
        for (const x of b.querySelectorAll?.('[data-ancla]') || []) { const a = JSON.parse(x.dataset.ancla), p = x.closest('.p') || b, e = h.getBoundingClientRect().width / h.offsetWidth || 1, H = h.getBoundingClientRect(), C = cu.getBoundingClientRect(), P = p.getBoundingClientRect(), W = s.w, izq = { page: 0, leftMargin: 0, rightMargin: W - s.mr }[a.hr] ?? s.ml, an = { page: W, leftMargin: s.ml, rightMargin: s.mr }[a.hr] ?? W - s.ml - s.mr, arr = { page: 0, topMargin: 0, margin: s.mt, bottomMargin: s.h - s.mb }[a.vr], al = { page: s.h, topMargin: s.mt, bottomMargin: s.mb }[a.vr] ?? s.h - s.mt - s.mb;
        const X = izq + (a.ha ? { left: 0, center: (an - a.w) / 2, right: an - a.w }[a.ha] ?? 0 : a.h || 0), Y = arr == null ? (P.top - H.top) / e / PX + (a.v || 0) : arr + (a.va ? { top: 0, center: (al - a.alto) / 2, bottom: al - a.alto }[a.va] ?? 0 : a.v || 0); const pl = (P.left - H.left) / e / PX, pT = (P.top - H.top) / e / PX; x.style.left = pt(X - pl); x.style.top = pt(Y - pT); void C; } } });  act = []; k++; };
  let kp = 0; for (const b of cuerpo.children) { const c = limpio(b); for (const q of c.classList.contains('p') ? [c, ...c.querySelectorAll('.p')] : c.querySelectorAll('.p')) q.dataset.k = kp++; act.push(c); if (b.dataset.sect || b.querySelector?.('.p[data-sect]')) cierra(); }
  const fin = d.zonas.filter(z => z.clase === 'nota' && z.el.dataset.nota[0] === 'e'); if (fin.length) { const r = E('raya-notas'); act.push(r, ...fin.flatMap(z => [...limpio(z.el).children])); } if (act.length || !secs.length) cierra();
  return paginar(dest, secs, notas, avance).then(h => { d.tabuladores?.(dest); return h; });
}

/** Documentos simples (texto, Markdown, viejos): una sola sección tamaño carta. */
export const paginarSimple = (dest, bloques, o = {}, avance) => paginar(dest, [{ w: 612, h: 792, mt: 60, mr: 60, mb: 60, ml: 60, hd: 30, ft: 30, cols: 1, bloques: bloques.map(b => b.cloneNode(true)), pie: (_, n) => { const e = E('num-pag'); e.dataset.campo = 'PAGE'; e.textContent = n; return e; }, ...o }], new Map(), avance);

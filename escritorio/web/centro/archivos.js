/* Archivos: se eligen uno o varios y aparece todo lo que se les puede hacer. El original no se toca; lo nuevo queda en Documentos › Bark. */
import { $, el, tostada, mensaje, cajon, cerrarCajon, esperar, peso } from './js/ui.js';
import { pedirA, mandar, decir } from './js/puente.js';
import { boton, ico, icono } from './centro.js';
import { OBRAS, GRUPOS, prepara, sirve, extDe, tipoDe } from './obras.js';
const P = $('pagina'), a = (q, d, parte) => pedirA('a:' + q, d, parte), plano = t => t.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();
const DIBUJO = { pdf: 'portada', word: 'documento', excel: 'tabla', csv: 'tabla', ppt: 'presentar', imagen: 'imagen', json: 'campo', texto: 'texto', zip: 'carpeta', audio: 'musica', video: 'audiovideo', otro: 'documento' };
let elegidos = [], hechos = null, vivo = false, pinta = () => {}, hablar = false;
const suma = l => { for (const f of l) if (!elegidos.some(x => x.ruta === f.ruta)) elegidos.push(f); pinta(); };
const di = e => { if (e?.tipo !== 'cancelado') tostada(mensaje(e), 8000, null, true); };
async function elige(exts) { try { const r = await a('elige', { exts }); if (r.lista.length) suma(r.lista); return r.lista; } catch (e) { di(e); return []; } }
async function recibe(files) { const l = [...files]; if (!l.length) return; try { await esperar('Abriendo…', async d => { for (const [i, f] of l.entries()) { if (l.length > 1) d(`Abriendo ${i + 1} de ${l.length}`); suma((await a('soltado', { id: await mandar(f), nombre: f.name })).lista); } }); } catch (e) { di(e); } }

// ------------------------------------------------------------ hacer
/** Lo que hay que preguntar antes. Regresa las opciones o null. */
function pregunta(o, ya = {}) {
  if (!o.op?.length) return Promise.resolve({});
  return new Promise(ok => {
    let r = null; const E = {}, previa = el('div', { clase: 'a-previa' }), campo = c => { const v = ya[c.k] ?? c.v; const e = E[c.k] = c.op ? el('select', {}, ...c.op.map(([k, t]) => { const q = el('option', { value: k }, t); if (String(k) === String(v)) q.selected = true; return q; })) : el('input', { type: c.si ? 'checkbox' : c.clave ? 'password' : c.num ? 'number' : 'text', min: c.num ? c.min : null, placeholder: c.d || '', autocomplete: c.clave ? 'new-password' : 'off', spellcheck: 'false' }); if (c.si) e.checked = !!v; else if (!c.op && v != null && !(c.num && v === 0)) e.value = v; return c.si ? el('label', { clase: 'fila casilla' }, e, el('span', {}, c.t)) : el('label', { clase: 'campo' }, c.t, e); };
    const lee = () => Object.fromEntries(o.op.map(c => [c.k, c.si ? E[c.k].checked : c.num ? E[c.k].value === '' ? c.v : Math.max(c.min ?? 0, +E[c.k].value || 0) : c.clave ? E[c.k].value : E[c.k].value.trim()]));
    const f = el('form', { on: { submit: e => { e.preventDefault(); const x = lee(), falta = o.op.find(c => c.pide && !x[c.k]); if (falta) return E[falta.k].focus(); r = x; cerrarCajon(); } } }, el('p', { clase: 'txt-cajon' }, o.renombra ? 'Cambia el nombre de tus archivos. Después lo puedes deshacer.' : o.max === 0 ? o.d + '.' : 'Tu original no se toca: hago una copia.'), ...o.op.map(campo), o.renombra ? previa : null, el('div', { clase: 'fila fin' }, el('button', { type: 'submit', clase: 'b1' }, o.renombra ? `Renombrar ${elegidos.length}` : o.max === 0 ? 'Buscar' : 'Hacer')));
    if (o.renombra) { let n = 0, t = 0; const ve = async () => { const x = lee(), m = ++n; if (!x.nombre) return previa.replaceChildren(); try { const q = (await a('nombres', { rutas: elegidos.map(y => y.ruta), ...x })).lista; if (m === n) previa.replaceChildren(...q.slice(0, 4).map(([p, z]) => el('p', {}, p, ' → ', el('b', {}, z))), q.length > 4 ? el('p', {}, `y ${q.length - 4} más`) : ''); } catch (e) { if (m === n) previa.replaceChildren(el('p', {}, mensaje(e))); } }; f.addEventListener('input', () => { clearTimeout(t); t = setTimeout(ve, 200); }); setTimeout(ve); }
    cajon(o.t, f, { alCerrar: () => ok(r) }); setTimeout(() => { const e = Object.values(E).find(x => x.type !== 'checkbox' && !x.value) || Object.values(E)[0]; e?.focus(); }, 60);
  });
}
export async function haz(o, ya = null, directo = false) {
  if (!sirve(o, elegidos) || !elegidos.length && o.max !== 0) { if (elegidos.length && !sirve(o, elegidos)) { const l = elegidos.filter(f => sirve({ ...o, min: 1 }, [f])); elegidos = o.max ? l.slice(0, o.max) : []; } if (o.max !== 0 && elegidos.length < (o.min || 1)) { if (o.min > 1) tostada(o.min === 2 && o.max === 2 ? 'Elige los dos archivos.' : 'Elige los archivos que quieras; con Ctrl se marcan varios.', 5000); await elige(o.de === '*' ? [] : extDe(o.de)); } pinta(); if (!sirve(o, elegidos) || !elegidos.length && o.max !== 0) { if (elegidos.length) tostada(o.min > elegidos.length ? `Para eso hacen falta ${o.min} archivos o más.` : 'Ese archivo no sirve para eso.', 5000); return; } }
  if (o.ir) { const [p, d] = o.ir(elegidos); location.hash = p; setTimeout(() => dispatchEvent(new CustomEvent('bark', { detail: { q: 'datos', d } })), 120); return; }
  if (o.editor) { try { await a('editor', { ruta: elegidos[0].ruta, que: o.id }); } catch (e) { di(e); } return; }
  const falta = (o.op || []).some(c => c.pide && !ya?.[c.k]), q = directo && !falta && !o.renombra ? { ...Object.fromEntries((o.op || []).map(c => [c.k, c.v ?? (c.si ? false : '')])), ...ya } : await pregunta(o, ya || {}); if (!q) return;
  const l = [...elegidos]; let corta = false;
  if (o.renombra) { if (l.some(f => f.copia)) return tostada('Esos los arrastraste y aquí solo tengo una copia. Para renombrarlos, tráelos con «Elegir archivos».', 9000, null, true); try { const r = await esperar('Renombrando…', () => a('renombra', { rutas: l.map(f => f.ruta), ...q })); elegidos = r.lista; hechos = { t: 'Renombrados', l: r.lista, deshaz: true }; pinta(); } catch (e) { di(e); } return; }
  try {
    hechos = await esperar(o.t + '…', async d => {
      const dice = t => { if (corta) throw Object.assign(new Error('cancelado'), { tipo: 'cancelado' }); d(t); }; await prepara(); const r = await o.hace(l, q, dice); if (!Array.isArray(r)) return { t: o.t, ...r, o };
      const sale = r.filter(x => x && !x.nada), nada = r.filter(x => x?.nada).map(x => x.nada), L = []; let caja = null; const nuevos = sale.filter(x => !x.hecho); if (nuevos.length > 6) caja = (await a('caja', { nombre: l[0].nombre.replace(/\.[^.]+$/, '') + ' - ' + o.t.toLowerCase() })).ruta;
      for (const [i, x] of sale.entries()) { if (x.hecho) { L.push(x); continue; } if (sale.length > 1) dice(`Guardando ${i + 1} de ${sale.length}`); const g = await a('guarda', { id: await mandar(x.b), nombre: x.n, caja }); x.b = null; L.push({ ...g, dice: x.dice }); }
      return { t: L.length ? 'Listo' : 'No hizo falta', l: L, nada, caja, o };
    }, () => { corta = true; decir('cancelar'); });
  } catch (e) { if (e.clave && o.id !== 'sinclave') { tostada(mensaje(e), 9000, { t: 'Quitársela', f: () => haz(OBRAS.find(x => x.id === 'sinclave')) }, true); } else di(e); hablar = false; return; }
  pinta(); P.scrollTo({ top: 0, behavior: 'smooth' }); if (hablar) { hablar = false; const n = hechos.l?.length; pedirA('c:oir', { texto: hechos.compara ? 'Hay diferencias. Te las dejé en pantalla.' : hechos.igual ? 'Son iguales.' : hechos.hallados ? hechos.hallados.length ? 'Esto es lo que encontré.' : 'No encontré nada.' : hechos.l ? n ? n > 1 ? 'Tus archivos están listos.' : 'Tu archivo está listo.' : 'Ya está.' : 'Te lo dejé en pantalla.' }).catch(() => {}); }
}

// ------------------------------------------------------------ lo que salió
const fila = f => el('div', { clase: 'c-linea a-sale' }, icono(f.carpeta ? 'carpeta' : DIBUJO[tipoDe(f)]), el('button', { type: 'button', clase: 'nombre', on: { click: () => a('abre', { ruta: f.ruta || f.uri }).catch(di) } }, el('b', {}, f.nombre), el('small', {}, [f.dice, f.peso ? peso(f.peso) : ''].filter(Boolean).join(' · '))), f.carpeta ? null : ico('copiar', 'Copiar el archivo, para pegarlo en WhatsApp o un correo', async () => { try { const r = await a('copia', { ruta: f.ruta || f.uri }); tostada(r.bien ? 'Copiado. Pégalo donde quieras con Ctrl + V.' : 'No pude copiarlo.', 4000); } catch (e) { di(e); } }), ico('abrir', 'Ver en su carpeta', () => a('carpeta', { ruta: f.ruta || f.uri }).catch(di)));
const tabla = T => el('div', { clase: 'a-tabla' }, el('table', {}, el('thead', {}, el('tr', {}, ...T[0].map(c => el('th', {}, String(c))))), el('tbody', {}, ...T.slice(1).map(r => el('tr', {}, ...r.map(c => el('td', { clase: typeof c === 'number' ? 'num' : '' }, typeof c === 'number' ? c.toLocaleString('es-MX') : String(c))))))));
/** Renglón por renglón primero, y dentro de los que cambiaron, palabra por palabra. */
async function diferencias(x, y) {
  const { diferencias: pal } = await import('./js/dif.js'), A = x.split('\n'), B = y.split('\n'); let i0 = 0, a1 = A.length, b1 = B.length; while (i0 < a1 && i0 < b1 && A[i0] === B[i0]) i0++; while (a1 > i0 && b1 > i0 && A[a1 - 1] === B[b1 - 1]) { a1--; b1--; }
  const n = a1 - i0, m = b1 - i0, L = [...A.slice(0, i0).map(t => ['=', t])]; if (n * m > 9e6) L.push(...A.slice(i0, a1).map(t => ['-', t]), ...B.slice(i0, b1).map(t => ['+', t])); else { const W = m + 1, T = new Uint16Array((n + 1) * W); for (let i = n - 1; i >= 0; i--) for (let j = m - 1; j >= 0; j--) T[i * W + j] = A[i0 + i] === B[i0 + j] ? T[(i + 1) * W + j + 1] + 1 : Math.max(T[(i + 1) * W + j], T[i * W + j + 1]); let i = 0, j = 0; while (i < n || j < m) if (i < n && j < m && A[i0 + i] === B[i0 + j]) { L.push(['=', A[i0 + i++]]); j++; } else if (i < n && (j >= m || T[(i + 1) * W + j] >= T[i * W + j + 1])) L.push(['-', A[i0 + i++]]); else L.push(['+', B[i0 + j++]]); }
  L.push(...A.slice(a1).map(t => ['=', t])); const H = []; for (let i = 0; i < L.length;) { if (L[i][0] === '=') { let j = i; while (j < L.length && L[j][0] === '=') j++; H.push({ q: '=', l: L.slice(i, j).map(z => z[1]) }); i = j; } else { const q = [], s = []; while (i < L.length && L[i][0] !== '=') { (L[i][0] === '-' ? q : s).push(L[i][1]); i++; } H.push({ q: '*', d: pal(q.join('\n'), s.join('\n')) }); } } return H;
}
async function veCambios([na, nb, x, y]) {
  const H = await diferencias(x, y), n = H.filter(h => h.q === '*').length, c = el('div', { clase: 'a-dif dicho' }); H.forEach((h, k) => { if (h.q === '*') return c.append(el('p', {}, ...h.d.map(([q, t]) => q === '-' ? el('del', {}, t) : q === '+' ? el('ins', {}, t) : t))); const l = h.l, v = t => c.append(el('p', { clase: 'igual' }, t)); if (l.length < 5) return l.forEach(v); if (k) l.slice(0, 2).forEach(v); const en = l.slice(k ? 2 : 0, k < H.length - 1 ? -2 : undefined), b = el('button', { type: 'button', clase: 'chip', on: { click: () => b.replaceWith(...en.map(t => el('p', { clase: 'igual' }, t))) } }, `${en.length} renglones iguales`); c.append(b); if (k < H.length - 1) l.slice(-2).forEach(v); });
  return [el('p', {}, `${n} ${n === 1 ? 'parte distinta' : 'partes distintas'}. `, el('del', {}, `solo en ${na}`), ' ', el('ins', {}, `solo en ${nb}`)), c];
}
let leyendo = 0;
async function leeVoz(t, z) { const yo = ++leyendo, l = t.replace(/\r/g, '').split(/\n{2,}|(?<=[.!?])\s+(?=[A-ZÁÉÍÓÚÑ¿¡])/).reduce((s, x) => { const u = s.at(-1); if (u && (u + ' ' + x).length < 500) s[s.length - 1] = u + ' ' + x; else s.push(...(x.match(/[\s\S]{1,1100}(?:\s|$)|[\s\S]{1,1100}/g) || [])); return s; }, []).filter(x => /[\p{L}\p{N}]/u.test(x)), ps = l.map(x => el('p', {}, x)); z.replaceChildren(...ps); for (const [i, x] of l.entries()) { if (yo !== leyendo || !vivo) return; ps[i].classList.add('act'); ps[i].scrollIntoView({ block: 'nearest', behavior: 'smooth' }); try { const r = await pedirA('leer', { texto: x }); if (!r.bien) return; } catch (e) { return di(e); } finally { ps[i].classList.remove('act'); } } }
const calla = () => { leyendo++; decir('callar'); };
async function salida(z) {
  const h = hechos; z.replaceChildren(); if (!h) return; const c = [];
  if (h.dice) c.push(el('p', { clase: 'dicho' }, h.dice)); for (const t of h.nada || []) c.push(el('p', {}, t));
  if (h.l?.length) { c.push(...h.l.slice(0, 40).map(fila)); if (h.l.length > 40) c.push(el('p', {}, `y ${h.l.length - 40} más en la misma carpeta.`)); c.push(el('p', { clase: 'a-lugar' }, h.deshaz ? 'Tus archivos siguen en su lugar.' : `Guardado en ${h.caja ? 'su propia carpeta, en ' : ''}Documentos › Bark.`)); }
  if (h.tabla) c.push(tabla(h.tabla)); if (h.hallados?.length) c.push(...h.hallados.map(f => el('div', { clase: 'c-linea a-sale' }, icono(DIBUJO[tipoDe(f)]), el('button', { type: 'button', clase: 'nombre', on: { click: () => a('abre', { ruta: f.ruta }).catch(di) } }, el('b', {}, f.nombre), el('small', {}, f.trozo), el('small', {}, f.carpeta)), ico('abrir', 'Ver en su carpeta', () => a('carpeta', { ruta: f.ruta }).catch(di)))));
  if (h.compara) c.push(...await veCambios(h.compara));
  const pie = []; if (h.texto != null) { const t = el('textarea', { clase: 'a-texto', 'aria-label': h.titulo, spellcheck: 'false' }); t.value = h.texto; c.push(t); pie.push(boton('Copiar', () => { decir('copiar', { texto: t.value }); tostada('Texto copiado.'); }, 'b1'), boton('Guardar como texto', async () => { try { const g = await a('guarda', { id: await mandar(new TextEncoder().encode(t.value)), nombre: h.n }); tostada(`Guardé «${g.nombre}» en ${g.lugar}.`, 6000, { t: 'Abrir', f: () => a('abre', { ruta: g.ruta }) }); } catch (e) { di(e); } }), boton('Leer en voz alta', () => { hechos = { t: 'Leyendo', lee: t.value }; pinta(); })); }
  if (h.lee != null) { const v = el('div', { clase: 'a-lee dicho' }); c.push(v); pie.push(boton('Detener', () => { calla(); hechos = null; pinta(); })); leeVoz(h.lee, v); }
  if (h.l?.length && !h.deshaz && !h.l[0].carpeta) pie.push(boton('Hacerles algo más', () => { elegidos = h.l.map(f => ({ ruta: f.ruta || f.uri, nombre: f.nombre, ext: f.ext, peso: f.peso })); hechos = null; pinta(); }));
  if (h.deshaz) pie.push(boton('Regresar los nombres de antes', async () => { try { elegidos = (await a('deshaz')).lista; hechos = null; tostada('Quedaron con su nombre de antes.'); pinta(); } catch (e) { di(e); } }));
  if (h.tabla) pie.push(boton('Guardar la tabla', async () => { const s = '\uFEFF' + h.tabla.map(r => r.map(v => /[",\n]/.test(v) ? `"${String(v).replace(/"/g, '""')}"` : v).join(',')).join('\r\n'); try { const g = await a('guarda', { id: await mandar(new TextEncoder().encode(s)), nombre: h.t + '.csv' }); tostada(`Guardé «${g.nombre}» en ${g.lugar}.`, 6000, { t: 'Abrir', f: () => a('abre', { ruta: g.ruta }) }); } catch (e) { di(e); } }));
  if (hechos !== h) return; z.replaceChildren(el('section', { clase: 'c-caja a-hecho', role: 'status' }, el('div', { clase: 'a-cab' }, el('b', {}, h.t), ico('no', 'Quitar', () => { if (h.lee != null) calla(); hechos = null; pinta(); })), ...c, pie.length ? el('div', { clase: 'a-pie' }, ...pie) : null));
}

// ------------------------------------------------------------ la página
export function archivos() {
  vivo = true; document.title = 'Bark: Archivos'; const caja = el('section', { clase: 'c-caja a-caja' }), zs = el('div'), zo = el('div'), busca = el('input', { type: 'search', placeholder: '¿Qué quieres hacer? Unir, contraseña, a Word…', 'aria-label': 'Buscar una herramienta', autocomplete: 'off', on: { input: () => obras(), keydown: e => { if (e.key === 'Enter') zo.querySelector('.c-pieza')?.click(); } } }); let todas = false;
  P.replaceChildren(el('h1', {}, 'Archivos'), el('p', {}, 'Elige uno o varios y te enseño todo lo que se les puede hacer. Tus originales no se tocan.'), caja, zs, busca, zo);
  P.ondragover = e => { if (location.hash === '#archivos') { e.preventDefault(); caja.classList.add('encima'); } }; P.ondragleave = e => { if (!P.contains(e.relatedTarget)) caja.classList.remove('encima'); }; P.ondrop = e => { caja.classList.remove('encima'); if (location.hash === '#archivos') { e.preventDefault(); recibe(e.dataTransfer.files); } };
  function lista() {
    const n = elegidos.length; caja.classList.toggle('con', !!n); if (!n) return caja.replaceChildren(icono('carpeta'), el('p', {}, 'Arrastra aquí tus archivos'), boton('Elegir archivos', () => elige(), 'b1'));
    const mueve = (i, k) => { const [f] = elegidos.splice(i, 1); elegidos.splice(i + k, 0, f); pinta(); }; caja.replaceChildren(el('div', { clase: 'a-lista' }, ...elegidos.slice(0, 60).map((f, i) => el('div', { clase: 'a-f' }, icono(DIBUJO[tipoDe(f)]), el('span', { title: f.nombre }, el('b', {}, f.nombre), el('small', {}, peso(f.peso || 0))), i ? ico('sube', 'Antes', () => mueve(i, -1)) : null, ico('no', 'Quitar de la lista', () => { elegidos.splice(i, 1); pinta(); }))), n > 60 ? el('small', {}, `y ${n - 60} más`) : null), el('div', { clase: 'a-pie' }, boton('Agregar más', () => elige()), boton('Empezar de nuevo', () => { elegidos = []; hechos = null; pinta(); })));
  }
  function obras() {
    const q = plano(busca.value.trim()).split(/\s+/).filter(Boolean), l = OBRAS.filter(o => { const t = plano(`${o.t} ${o.d} ${o.alias || ''} ${GRUPOS.find(g => g[0] === o.g)[1]}`); return q.every(x => t.includes(x)); }), si = l.filter(o => sirve(o, elegidos)), ve = elegidos.length && !todas && si.length ? si : l;
    zo.replaceChildren(...GRUPOS.flatMap(([g, t]) => { const x = ve.filter(o => o.g === g); return x.length ? [el('h2', {}, t), el('div', { clase: 'c-rejilla' }, ...x.map(o => el('button', { type: 'button', clase: 'c-pieza' + (elegidos.length && !sirve(o, elegidos) ? ' no' : ''), data: { o: o.id }, on: { click: () => haz(o) } }, icono(o.i), el('span', {}, el('b', {}, o.t), el('small', {}, o.d)))))] : []; }), ...(l.length ? [] : [el('p', { clase: 'c-nada' }, 'No tengo nada con ese nombre. Prueba con otra palabra, o dímelo en la ventana de Bark.')]), ...(elegidos.length && si.length < l.length && si.length ? [el('p', {}, boton(todas ? 'Solo lo que sirve para estos' : `Ver las ${l.length}`, () => { todas = !todas; obras(); }))] : []));
  }
  pinta = () => { if (!vivo) return; lista(); obras(); salida(zs); }; pinta();
  return () => { vivo = false; if (hechos?.lee != null) { calla(); hechos = null; } P.ondragover = P.ondragleave = P.ondrop = null; };
}
/** Lo que llega de la voz o del clic derecho: {rutas, obra, op, busca, habla}. */
addEventListener('bark', async ({ detail: { q, d } }) => {
  if (q !== 'datos' || !location.hash.startsWith('#archivos')) return; if (d.deshaz) { try { elegidos = (await a('deshaz')).lista; hechos = null; tostada('Quedaron con su nombre de antes.'); pinta(); } catch (e) { di(e); } return; } if (d.rutas?.length) { try { elegidos = (await a('fichas', { rutas: d.rutas })).lista; } catch (e) { elegidos = []; di(e); } hechos = null; pinta(); }
  const o = OBRAS.find(x => x.id === d.obra); if (!o) return; if (!d.rutas?.length) { elegidos = []; hechos = null; } hablar = !!d.habla; haz(o, d.op || null, true);
});

/* Audio a texto, subtítulos y fotos. Todo se hace en esta PC y siempre en una copia. */
import { $, el, tostada, mensaje, preguntar, cajon, cerrarCajon, peso } from './js/ui.js';
import { pedirA, mandar } from './js/puente.js';
import { boton, ico, icono, pide } from './centro.js';
const P = $('pagina'), m = async (q, d, parte) => { try { return await pedirA('m:' + q, d, parte); } catch (e) { if (e.tipo !== 'cancelado') tostada(mensaje(e), 7000); return null; } };
const reloj = ms => { const s = Math.floor(ms / 1000), h = Math.floor(s / 3600), z = n => String(n).padStart(2, '0'); return h ? `${h}:${z(Math.floor(s / 60) % 60)}:${z(s % 60)}` : `${Math.floor(s / 60)}:${z(s % 60)}`; };
const MODELOS = { clasico: 'Clásico', caja: 'Con fondo', amarillo: 'Amarillo', grande: 'Grande', resaltado: 'Palabra por palabra', terminal: 'Terminal' };
const COLORES = [['', 'Transparente'], ['#FFFFFF', 'Blanco'], ['#000000', 'Negro'], ['difuminado', 'Difuminado'], ['#1E88E5', 'Azul'], ['#0D2B52', 'Azul marino'], ['#43A047', 'Verde'], ['#E53935', 'Rojo'], ['#FDD835', 'Amarillo'], ['#F48FB1', 'Rosa'], ['#9E9E9E', 'Gris']];
const ir = h => { if (location.hash === '#' + h) medios(); else location.hash = h; };
let oye = null, sigue = null, turno = 0;
const limpio = () => { if (oye) removeEventListener('bark', oye); oye = null; cancelAnimationFrame(sigue); };
const atiende = f => { limpio(); oye = e => f(e.detail.q, e.detail.d); addEventListener('bark', oye); };
addEventListener('hashchange', () => { if (!location.hash.startsWith('#medios')) { turno++; limpio(); } });

addEventListener('bark', ({ detail: { q, d } }) => { if (q === 'datos' && location.hash.startsWith('#medios')) datos(d); });
// Los formatos que Windows no conoce (como algunos .ogg y .opus de WhatsApp) los abre esta página.
addEventListener('bark', async ({ detail: { q, d } }) => {
  if (q !== 'm_pcm') return;
  try {
    const b = await new OfflineAudioContext(1, 1, 16000).decodeAudioData(await (await fetch(d.u)).arrayBuffer()), n = b.length, c = b.numberOfChannels, x = new Int16Array(n);
    for (let k = 0; k < c; k++) { const y = b.getChannelData(k); for (let i = 0; i < n; i++) x[i] += Math.max(-1, Math.min(1, y[i])) * 32767 / c; }
    await pedirA('m:pcm', { n: d.n, id: await mandar(x.buffer) });
  } catch (e) { console.log('pcm', e); pedirA('m:pcm', { n: d.n, falla: true }).catch(() => {}); }
});

export async function medios() {
  const yo = ++turno; limpio(); document.querySelectorAll('#pagina audio,#pagina video').forEach(x => x.pause()); const [, k, sub] = location.hash.split('/');
  if (k === 'fotos') return fotos();
  if (k) { const p = await m('ver', { id: k, sub: sub === 'subtitulos' }); if (yo !== turno) return; if (p) return p.sub && sub !== 'texto' ? subtitulos(p) : transcripcion(p); }
  return inicio();
}
const cabeza = (t, ...x) => el('div', { clase: 'm-cab' }, ico('izqf', 'Regresar', () => ir('medios')), t instanceof Node ? t : el('h1', {}, t), ...x);
const barra = () => el('div', { clase: 'barra-a' }, el('i'));
/** Sin el oído no hay cómo pasar voz a texto: se baja aquí, una vez. */
function bajarOido(listo) {
  const t = el('small', {}, 'Son 100 MB y solo se baja una vez. Después funciona sin internet.'), c = el('section', { clase: 'c-caja d-prop' }, el('b', {}, 'Me falta el oído en español'), el('p', {}, t), boton('Bajarlo', async b => { b.textContent = 'Bajando…'; const r = await m('oido', {}, x => { t.textContent = x; }); b.textContent = 'Bajarlo'; if (r) { tostada('Listo, ya puedo oír.'); c.remove(); listo?.(); } }, 'b1')); return c;
}

// Donde esté la persona, se entera de que ya quedó el audio de su video.
addEventListener('bark', ({ detail: { q, d } }) => { if (q === 'm_fin' && d.tipo === 'sacar') setTimeout(() => d.falla ? d.falla !== 'Cancelado.' && tostada(d.falla, 7000) : guardado(d.r), 60); });

// ------------------------------------------------------------ la entrada
async function inicio() {
  const yo = turno, r = await m('inicio'); if (!r || yo !== turno) return; document.title = 'Bark: Audio, video y fotos';
  const curso = el('div'), L = el('div'), elige = async (que, sub) => { const x = await m('elige', { que }); if (x?.rutas.length) lanza(x.rutas, sub); };
  const lanza = async (rutas, sub) => { const p = await m('oye', { rutas, sub }); if (p) ir('medios/' + p.id + (sub ? '/subtitulos' : '')); };
  const soltar = async l => {
    const f = [...l]; if (!f.length) return; tostada('Un momento, estoy abriendo el archivo…', 60000); const rutas = [];
    for (const x of f) { try { const y = await pedirA('m:soltado', { id: await mandar(x), nombre: x.name }); rutas.push(...y.rutas); } catch (e) { return tostada(mensaje(e), 7000); } }
    tostada('Listo.', 500); if (f.every(x => x.type.startsWith('image/'))) { elegidas = rutas; return ir('medios/fotos'); }
    if (f[0].type.startsWith('video/')) { const k = await preguntar('¿Qué hago con el video?', '', [{ t: 'Pasarlo a texto' }, { t: 'Ponerle subtítulos', p: 1 }]); if (k < 0) return; return lanza(rutas, k === 1); } lanza(rutas, false);
  };
  P.ondragover = e => { if (location.hash === '#medios') e.preventDefault(); }; P.ondrop = e => { if (location.hash === '#medios') { e.preventDefault(); soltar(e.dataTransfer.files); } };
  const graba = async () => { if (!localStorage.barkGraba && await preguntar('Antes de grabar', 'Pide permiso a las personas antes de grabarlas. La grabación se queda en tu PC.', [{ t: 'No' }, { t: 'Entendido, grabar', p: 1 }]) !== 1) return; localStorage.barkGraba = 1; if (await m('graba')) { grabando = 0; pinta(); } };
  let grabando = r.graba, trabajo = r.trabajo, nivel = el('i'), va = el('b'), queda = el('small'), lleva = barra();
  function pinta() {
    curso.replaceChildren(...[grabando != null && el('section', { clase: 'c-caja m-graba' }, va, el('div', { clase: 'm-nivel' }, nivel), boton('Terminar y pasar a texto', async () => { const p = await m('para'); grabando = null; if (p?.id) ir('medios/' + p.id); }, 'b1')),
      trabajo && el('section', { clase: 'c-caja' }, el('b', {}, { oir: 'Pasando a texto: ', quemar: 'Poniendo subtítulos: ', fotos: 'Trabajando en ', sacar: 'Sacando el audio de ' }[trabajo.tipo] + trabajo.titulo), lleva, el('div', { clase: 'e-fila' }, queda, trabajo.id ? boton('Ver', () => ir('medios/' + trabajo.id)) : trabajo.tipo === 'fotos' ? boton('Ver', () => ir('medios/fotos')) : null, boton('Cancelar', () => m('cancela', { n: trabajo.n }))))].filter(Boolean)); avance();
  }
  function avance() { va.textContent = 'Grabando ' + reloj((grabando || 0) * 1000); if (trabajo) { lleva.firstChild.style.width = trabajo.avance + '%'; queda.textContent = `${trabajo.avance} %. ${trabajo.falta}${trabajo.espera > 0 ? ` ${trabajo.espera} en espera.` : ''}`; } }
  const fila = p => el('div', { clase: 'c-linea' }, icono(p.video ? 'video' : 'musica'), el('button', { type: 'button', clase: 'nombre', on: { click: () => ir('medios/' + p.id) } }, el('b', {}, p.titulo), el('small', {}, [p.video ? p.sub ? 'Subtítulos' : 'Video' : 'Audio', p.dura ? reloj(p.dura) : '', p.listo ? p.cuantas ? p.cuantas.toLocaleString('es-MX') + ' palabras' : 'sin voz' : p.falla || (p.hecho ? `va al ${Math.round(p.hecho * 100 / p.dura)} %` : 'sin empezar')].filter(Boolean).join(' · '))),
    ico('borrar', 'Borrar ' + p.titulo, async () => { if (await preguntar(`¿Borro «${p.titulo}» de Bark?`, p.propio ? 'También se borra la grabación.' : 'Tu archivo original se queda.', [{ t: 'No' }, { t: 'Borrar', p: 1 }]) === 1) { await m('borra', { id: p.id }); inicio(); } }));
  const tarjeta = (i, t, d, ...b) => el('section', { clase: 'c-caja m-tar' }, icono(i), el('b', {}, t), el('small', {}, d), el('div', { clase: 'e-fila' }, ...b));
  P.replaceChildren(el('h1', {}, 'Audio, video y fotos'), el('p', {}, 'Todo se hace en tu PC. Tus archivos originales no se tocan.'), curso, r.oido ? '' : bajarOido(inicio),
    el('div', { clase: 'm-tres' }, tarjeta('mic', 'Audio a texto', 'Clases, juntas y notas de voz, en español', boton('Elegir audio', () => elige('audio', false), 'b1'), boton('Grabar', graba)), tarjeta('video', 'Subtítulos', 'Los escribo, los corriges y te hago el video con ellos', boton('Elegir video', () => elige('video', true), 'b1'), boton('Solo sacar el audio', () => datos({ elige: 'video', saca: true }))), tarjeta('imagen', 'Fotos', 'Quitar el fondo, bajar el peso o cambiar el formato', boton('Elegir fotos', async () => { const x = await m('elige', { que: 'foto' }); if (x?.rutas.length) { elegidas = x.rutas; ir('medios/fotos'); } }, 'b1'))),
    el('p', { clase: 'c-nada' }, 'También puedes arrastrar aquí el archivo.'), L);
  if (r.lista.length) L.append(el('h2', {}, 'Lo que ya hice'), el('div', { clase: 'c-caja' }, ...r.lista.map(fila))); pinta();
  atiende((q, d) => { if (q === 'm_avance') { const otro = trabajo?.n !== d.n; trabajo = d; otro ? pinta() : avance(); } else if (q === 'm_nivel') { const otro = grabando == null; grabando = d.s; nivel.style.width = d.nivel * 100 + '%'; otro ? pinta() : avance(); } else if (q === 'm_fin') { if (d.falla && d.falla !== 'Cancelado.') tostada(d.falla, 7000); inicio(); } });
}
/** Lo que se pidió con palabras: «transcribe el último audio», «quítale el fondo a la última foto». */
async function datos(d) {
  if (d.elige) { const x = await m('elige', { que: d.elige }); if (!x?.rutas.length) return; d.rutas = x.rutas; }
  if (d.graba) return m('graba');
  if (!d.rutas?.length) return; if (d.saca) { if (await m('saca', { rutas: d.rutas })) tostada('Voy con el audio…'); return; } if (d.foto) { elegidas = d.rutas; pedido = d.foto; return ir('medios/fotos'); } const p = await m('oye', { rutas: d.rutas, sub: !!d.sub }); if (p) ir('medios/' + p.id + (d.sub ? '/subtitulos' : ''));
}

// ------------------------------------------------------------ guardar
const guardado = r => { if (r) tostada(`Guardado en ${r.lugar}: ${r.nombre}`, 9000, { t: 'Abrir', f: () => pide('abrir', { reciente: r.uri }) }); };
const guardar = p => cajon('¿Cómo lo guardo?', [el('div', { clase: 'lista' }, ...[['word', 'Word'], ['txt', 'Texto'], ['minutos', 'Texto con los minutos'], ['srt', 'Subtítulos (SRT)'], ['vtt', 'Subtítulos para páginas web (VTT)'], ...(p.propio ? [['audio', 'La grabación']] : p.video ? [['saca', 'Solo el audio del video (M4A)']] : [])].map(([k, t]) => el('button', { type: 'button', on: { click: async () => { cerrarCajon(); if (k === 'saca') { if (await m('saca', { id: p.id })) tostada('Voy con el audio…'); } else guardado(await m('guarda', { id: p.id, como: k })); } } }, t)))]);
const titulo = p => { const t = el('input', { type: 'text', clase: 'm-tit', value: p.titulo, 'aria-label': 'Nombre', maxLength: 80 }); t.addEventListener('change', async () => { const r = await m('fija', { id: p.id, titulo: t.value }); if (r) { p.titulo = t.value = r.titulo; } }); t.addEventListener('keydown', e => { if (e.key === 'Enter') t.blur(); }); return t; };
/** Avance, cancelar, seguir o lo que falló: igual para el texto y los subtítulos. */
function marcha(p, otra) {
  const t = el('span'), b = barra(), c = el('div', { clase: 'm-marcha' }); let va = p.trabaja;
  const pinta = () => {
    if (va) { t.textContent = va.tipo === 'quemar' ? `Haciendo el video: ${va.avance} %. ${va.falta || 'Puedes cerrar la ventana, yo sigo.'}` : va.dice?.trim() || (p.hecho ? `Voy en ${reloj(p.hecho)} de ${reloj(p.dura)}. ${va.falta || 'Puedes cerrar la ventana, yo sigo.'}` : 'Preparando el audio…'); b.firstChild.style.width = va.avance + '%'; if (!b.isConnected) c.replaceChildren(t, b, boton('Cancelar', () => m('cancela', { n: va.n }))); }
    else if (!p.listo) { c.replaceChildren(el('span', {}, p.falla || (p.hecho ? `Me quedé en ${reloj(p.hecho)} de ${reloj(p.dura)}.` : 'Todavía no lo he oído.')), boton(p.hecho ? 'Seguir donde me quedé' : 'Empezar', async () => { const r = await m('inicio'); if (r && !r.oido) return c.append(bajarOido(() => m('oye', { id: p.id }))); const x = await m('oye', { id: p.id }); if (x?.falla) { p.falla = x.falla; pinta(); } }, 'b1')); }
    else c.replaceChildren(...(p.falla ? [el('span', {}, p.falla)] : []));
  };
  pinta(); return { c, mueve(q, d) { if (q === 'm_avance' && d.id === p.id) { const nueva = !va; va = d; if (nueva) c.replaceChildren(); pinta(); } else if (q === 'm_oido' && d.id === p.id) { p.hecho = d.hecho; p.dura = d.dura; } else if (q === 'm_fin' && d.id === p.id) { va = null; if (d.falla && d.falla !== 'Cancelado.' && d.tipo !== 'oir') tostada(d.falla, 8000); otra(d); } }, get va() { return va; } };
}

// ------------------------------------------------------------ el texto
function transcripcion(p) {
  document.title = 'Bark: ' + p.titulo; let l = p.parrafos, suena = -1; const caja = el('div', { clase: 'm-texto' }), M = marcha(p, medios);
  const a = p.u ? el(p.video ? 'video' : 'audio', { controls: true, src: p.u, preload: 'metadata' }) : null, sonar = ms => { if (!a) return tostada('Ya no encuentro el audio original, pero el texto sigue aquí.'); a.currentTime = ms / 1000; a.play().catch(() => {}); };
  const fija = async () => { const r = await m('fija', { id: p.id, parrafos: l }); if (r) l = r.parrafos; };
  function pinta() {
    caja.replaceChildren(...l.map((b, i) => { const t = el('div', { clase: 'm-par', role: 'textbox', 'aria-label': 'Párrafo ' + (i + 1), contentEditable: p.listo ? 'plaintext-only' : 'false', spellcheck: true }, b.t);
      t.addEventListener('blur', () => { const x = t.innerText.replace(/\s+/g, ' ').trim(); if (x === b.t) return; if (x) l[i] = { ...b, t: x }; else l.splice(i, 1); fija().then(pinta); });
      t.addEventListener('keydown', e => { if (e.key === 'Enter') { e.preventDefault(); t.blur(); } else if (e.key === 'Backspace' && i && getSelection().isCollapsed && getSelection().focusOffset === 0 && t.contains(getSelection().focusNode)) { e.preventDefault(); const x = t.innerText.replace(/\s+/g, ' ').trim(), z = l[i - 1]; l.splice(i - 1, 2, { a: z.a, z: b.z, t: `${z.t} ${x}`, p: x === b.t && z.p.length && b.p.length ? [...z.p, ...b.p] : [] }); b.t = x; fija().then(pinta); } });
      return el('div', { clase: 'm-fila' }, el('button', { type: 'button', 'aria-label': 'Oír desde ' + reloj(b.a), on: { click: () => sonar(b.a) } }, reloj(b.a)), t); }), ...(l.length || !p.listo ? [] : [el('p', { clase: 'c-nada' }, 'No oí a nadie hablando ahí.')])); suena = -1;
  }
  a?.addEventListener('timeupdate', () => { const ms = a.currentTime * 1000 + 50; let i = -1; l.forEach((b, k) => { if (b.a <= ms) i = k; }); if (i !== suena) { caja.children[suena]?.classList.remove('va'); suena = i; const f = caja.children[i]; f?.classList.add('va'); if (!a.paused) f?.scrollIntoView({ block: 'nearest', behavior: 'smooth' }); } });
  P.replaceChildren(cabeza(titulo(p)), M.c, a || '', p.listo && l.length ? el('div', { clase: 'e-fila' }, boton('Guardar', () => guardar(p), 'b1'), boton('Copiar', () => navigator.clipboard.writeText(l.map(b => b.t).join('\n\n')).then(() => tostada('Copiado.'))), p.video ? boton('Subtítulos', () => ir(`medios/${p.id}/subtitulos`)) : null) : '', caja, p.listo && l.length ? el('p', { clase: 'c-nada' }, 'Toca un párrafo para corregirlo, o su minuto para oírlo. Los nombres propios son lo que más se me escapa.') : ''); pinta();
  atiende((q, d) => { M.mueve(q, d); if (q === 'm_oido' && d.id === p.id) { const abajo = P.scrollHeight - P.scrollTop - P.clientHeight < 80; l = d.parrafos; pinta(); if (abajo) P.scrollTop = P.scrollHeight; } });
}

// ------------------------------------------------------------ dibujar las letras
const palabrasDe = b => { const w = b.t.split(/\s+/).filter(Boolean); if (b.p?.length === w.length) return w.map((t, i) => [t, b.p[i]]); const total = w.reduce((s, x) => s + x.length + 2, 0); let a = 0; return w.map(t => { const x = [t, b.a + (b.z - b.a) * a / total]; a += t.length + 2; return x; }); };
/** Igual en la vista previa y en el video final. Regresa [arriba, abajo] de lo que dibujó. */
export function pintar(c, w, h, e, b, ms) {
  const k = e.modelo, corto = k === 'grande' || k === 'resaltado', tam = Math.min(w * .058, h * .062) * (corto ? 1.5 : k === 'terminal' ? .85 : 1) * e.tamano / 100;
  c.font = k === 'terminal' ? `700 ${tam}px Consolas,monospace` : corto ? `900 ${tam}px "Segoe UI Black","Segoe UI",sans-serif` : `600 ${tam}px "Segoe UI Semibold","Segoe UI",sans-serif`; c.textAlign = 'left'; c.lineJoin = 'round'; c.textBaseline = 'alphabetic';
  const W = palabrasDe(b), actual = k === 'resaltado' ? Math.max(0, W.findLastIndex(x => x[1] <= ms)) : -1, mide = t => c.measureText(t).width, ancho = w * .88, esp = mide(' '), filas = [];
  for (const linea of (corto ? b.t.toUpperCase() : b.t).split('\n')) { const t = linea.split(' ').filter(Boolean); if (!t.length) continue; const total = mide(t.join(' ')), n = Math.max(1, Math.ceil(total / ancho)), meta = n === 1 ? ancho : Math.min(ancho, total / n * 1.12); let a = []; for (const x of t) { if (a.length && mide([...a, x].join(' ')) > meta) { filas.push(a); a = []; } a.push(x); } filas.push(a); }
  const alto = tam * 1.24, bloque = alto * filas.length, mg = h * .03; let y = Math.min(Math.max(mg + (h - 2 * mg - bloque) * e.altura / 100, mg), Math.max(mg, h - mg - bloque)), n = 0; const arriba = y;
  for (const f of filas) {
    const natural = f.reduce((s, x) => s + mide(x), 0) + esp * (f.length - 1), q = Math.min(1, w * .96 / natural); c.save(); c.translate(w / 2, y + alto * .78); c.scale(q, q); let x = -natural / 2;
    if (k === 'caja' || k === 'terminal') { c.fillStyle = k === 'caja' ? '#000000c8' : '#031018e0'; const r = tam * .28; c.beginPath(); c.roundRect(x - r, -alto * .8, natural + 2 * r, alto * 1.02, r * .6); c.fill(); }
    for (const z of f) { if (k !== 'caja' && k !== 'terminal') { c.lineWidth = tam * (corto ? .2 : .15); c.strokeStyle = '#000000f0'; c.strokeText(z, x, 0); } c.fillStyle = k === 'amarillo' ? '#ffe14d' : k === 'terminal' ? '#7fd8ff' : k === 'resaltado' && n === actual ? '#2ff3ff' : '#fff'; c.fillText(z, x, 0); x += mide(z) + esp; n++; }
    c.restore(); y += alto;
  }
  return [arriba - tam * .5, y + tam * .4];
}

// ------------------------------------------------------------ subtítulos
function subtitulos(p) {
  document.title = 'Bark: ' + p.titulo; let l = p.letreros, e = p.estilo, actual = -1, listo = p.hecho_video; const M = marcha(p, d => { if (d.tipo === 'quemar' && d.r) { listo = d.r.uri; tostada(`Listo: ${d.r.nombre}, en ${d.r.lugar}.`, 7000); acciones(); } else medios(); });
  const v = el('video', { src: p.u || null, preload: 'auto', playsInline: true, 'aria-label': 'Video', on: { click: () => (v.paused ? v.play() : v.pause()) } }), cv = el('canvas'), marco = el('div', { clase: 'm-video' }, v, cv), L = el('div', { clase: 'm-letreros' }), A = el('div', { clase: 'e-fila' }), S = el('div', { clase: 'c-caja m-estilo' }), linea = el('input', { type: 'range', min: 0, max: 1000, value: 0, 'aria-label': 'Avance del video' }), donde = el('span'), toca = ico('tocar', 'Reproducir', () => (v.paused ? v.play() : v.pause()));
  linea.addEventListener('input', () => { if (v.duration) v.currentTime = v.duration * linea.value / 1000; }); for (const [q, i, n] of [['play', 'pausa', 'Pausar'], ['pause', 'tocar', 'Reproducir']]) v.addEventListener(q, () => { toca.replaceChildren(icono(i)); toca.title = n; toca.setAttribute('aria-label', n); });
  const cual = ms => l.findIndex(b => ms >= b.a && ms < b.z); let visto = '';
  function dibuja() {
    const r = v.getBoundingClientRect(), vw = v.videoWidth || 16, vh = v.videoHeight || 9, k = Math.min(r.width / vw, r.height / vh), w = Math.round(vw * k), h = Math.round(vh * k), ms = v.currentTime * 1000, i = cual(ms), q = devicePixelRatio || 1;
    const clave = [i, w, h, e.modelo, e.altura, e.tamano, l[i]?.t, e.modelo === 'resaltado' ? palabrasDe(l[i] || { t: '', a: 0, z: 0 }).findLastIndex(x => x[1] <= ms) : 0].join();
    if (clave !== visto) { visto = clave; cv.width = w * q; cv.height = h * q; cv.style.cssText = `width:${w}px;height:${h}px;left:${(r.width - w) / 2}px;top:${(r.height - h) / 2}px`; if (i >= 0) pintar(cv.getContext('2d'), cv.width, cv.height, e, l[i], ms); }
    if (i !== actual) { L.children[actual]?.classList.remove('va'); actual = i; const f = L.children[i]; f?.classList.add('va'); if (!v.paused) f?.scrollIntoView({ block: 'nearest' }); }
    if (v.duration) { if (document.activeElement !== linea || !v.paused) linea.value = v.currentTime / v.duration * 1000; const d = `${reloj(ms)} de ${reloj(v.duration * 1000)}`; if (donde.textContent !== d) donde.textContent = d; }
    if (cv.isConnected) sigue = requestAnimationFrame(dibuja);
  }
  const ve = (b, d = 1) => { v.currentTime = (b.a + d) / 1000; }, fija = async (d = {}) => { const r = await m('fija', { id: p.id, letreros: l, ...d }); if (r) { l = r.letreros; e = r.estilo; listo = ''; pinta(); acciones(); } };
  const cambia = (i, d) => { const b = l[i] = { ...l[i], ...d }; if (d.t !== undefined || d.a !== undefined) b.p = []; b.a = Math.max(0, b.a); b.z = Math.max(b.a + 200, b.z); if (l[i - 1]?.z > b.a) l[i - 1] = { ...l[i - 1], z: Math.max(l[i - 1].a + 100, b.a) }; if (l[i + 1] && l[i + 1].a < b.z) l[i + 1] = { ...l[i + 1], a: Math.min(l[i + 1].z - 100, b.z), p: [] }; };
  function pinta() {
    visto = ''; actual = -1; L.replaceChildren(...l.map((b, i) => { const t = el('textarea', { rows: 1, value: b.t, 'aria-label': 'Subtítulo ' + (i + 1), spellcheck: true }); t.addEventListener('keydown', ev => { if (ev.key === 'Enter') { ev.preventDefault(); t.blur(); } });
      t.addEventListener('focus', () => { v.pause(); if (cual(v.currentTime * 1000) !== i) ve(b); }); t.addEventListener('change', () => { const x = t.value.trim(); if (x) cambia(i, { t: x }); else l.splice(i, 1); fija(); });
      return el('div', { clase: 'm-letrero' }, el('button', { type: 'button', on: { click: () => { ve(b); v.play(); } }, 'aria-label': 'Ver desde ' + reloj(b.a) }, reloj(b.a)), t, ico('ajustes', 'Tiempo, partir o quitar', () => mas(i))); }), ...(l.length ? [] : [el('p', { clase: 'c-nada' }, p.listo ? 'No oí a nadie hablando. Puedes escribir los subtítulos tú.' : 'Aquí van a salir.')]));
  }
  function mas(i) {
    const b = l[i], T = el('b', { clase: 'm-t' }), di = () => { const x = l[i], s = n => `${reloj(n)},${Math.floor(n % 1000 / 100)}`; T.textContent = `${s(x.a)}  a  ${s(x.z)}`; }; di(); v.pause(); ve(b); const mueve = (t, d) => boton(t, () => { cambia(i, d(l[i])); di(); ve(l[i]); visto = ''; });
    cajon('Subtítulo', [el('p', {}, b.t), T, el('div', { clase: 'e-fila' }, mueve('Entra antes', x => ({ a: x.a - 200 })), mueve('Entra después', x => ({ a: x.a + 200 })), mueve('Sale antes', x => ({ z: x.z - 200 })), mueve('Sale después', x => ({ z: x.z + 200 }))),
      el('div', { clase: 'e-fila' }, boton('Partir en dos', () => { const w = palabrasDe(l[i]); if (w.length < 2) return tostada('Tiene una sola palabra.'); const k = w.length >> 1, c = Math.round(w[k][1]), x = l[i]; l.splice(i, 1, { a: x.a, z: c, t: w.slice(0, k).map(y => y[0]).join(' '), p: w.slice(0, k).map(y => Math.round(y[1])) }, { a: c, z: x.z, t: w.slice(k).map(y => y[0]).join(' '), p: w.slice(k).map(y => Math.round(y[1])) }); cerrarCajon(); }), l[i + 1] ? boton('Unir con el que sigue', () => { const x = l[i], y = l[i + 1]; l.splice(i, 2, { a: x.a, z: y.z, t: x.t + ' ' + y.t, p: x.p?.length && y.p?.length ? [...x.p, ...y.p] : [] }); cerrarCajon(); }) : null, boton('Quitar', () => { l.splice(i, 1); cerrarCajon(); }))], { alCerrar: () => fija() });
  }
  const agrega = () => { v.pause(); const a = Math.round(v.currentTime * 1000), sig = l.find(b => b.a > a); if (cual(a) >= 0) return tostada('Ahí ya hay uno. Mueve el video a un momento sin letras.'); l.push({ a, z: Math.min(a + 2000, sig?.a ?? a + 2000), t: 'Escribe aquí', p: [] }); l.sort((x, y) => x.a - y.a); const i = l.findIndex(b => b.a === a); fija().then(() => { const t = L.children[i]?.querySelector('textarea'); t?.focus(); t?.select(); }); };
  function estilo() {
    const barra = (t, k, a, z) => { const r = el('input', { type: 'range', min: a, max: z, value: e[k], 'aria-label': t }); r.addEventListener('input', () => { e = { ...e, [k]: +r.value }; visto = ''; }); r.addEventListener('change', () => fija({ estilo: e, letreros: undefined })); return el('label', { clase: 'campo' }, t, r); };
    S.replaceChildren(el('div', { clase: 'd-sonidos' }, ...Object.entries(MODELOS).map(([k, t]) => el('button', { type: 'button', clase: e.modelo === k ? 'act' : '', on: { click: async () => { await fija({ estilo: { ...e, modelo: k } }); estilo(); } } }, t))), el('div', { clase: 'd-tres' }, barra('Tamaño', 'tamano', 60, 160), barra('Altura', 'altura', 0, 100)));
  }
  async function hacer() {
    v.pause(); const w = v.videoWidth, h = v.videoHeight; if (!w) return tostada('No pude abrir la imagen de ese video.'); if (!l.length) return tostada('Todavía no hay subtítulos.'); const c = new OffscreenCanvas(w, h), x = c.getContext('2d', { willReadFrequently: true }), capas = [], partes = []; let de = 0;
    for (const b of l) { const t = e.modelo === 'resaltado' ? palabrasDe(b).map(y => Math.round(y[1])) : [b.a]; for (let k = 0; k < t.length; k++) {
      const a = k ? t[k] : b.a, z = t[k + 1] ?? b.z; if (z <= a) continue; x.clearRect(0, 0, w, h); let [y0, y1] = pintar(x, w, h, e, b, a); y0 = Math.max(0, Math.floor(y0)); y1 = Math.min(h, Math.ceil(y1)); const f = new OffscreenCanvas(w, Math.max(1, y1 - y0)); f.getContext('2d').drawImage(c, 0, -y0); const g = await f.convertToBlob(); capas.push({ a, z, x: 0, y: y0, de, n: g.size }); partes.push(g); de += g.size; } }
    try { await m('quema', { id: p.id, ancho: w, alto: h, archivo: await mandar(new Blob(partes)), capas }); } catch (err) { tostada(mensaje(err), 6000); }
  }
  function acciones() {
    A.replaceChildren(...(p.listo ? [boton(listo ? 'Hacerlo otra vez' : 'Hacer el video', hacer, listo ? 'b2' : 'b1'), listo ? boton('Ver el video', () => pide('abrir', { reciente: listo }), 'b1') : null, listo ? boton('Mostrar en su carpeta', () => m('carpeta', { ruta: listo })) : null, boton('Agregar uno', agrega), boton('Guardar aparte', () => guardar(p)), boton('Ver el texto', () => ir(`medios/${p.id}/texto`))] : []).filter(Boolean));
  }
  v.addEventListener('loadedmetadata', async () => { if (l[0] && !v.currentTime) ve(l[0]); const parado = v.videoHeight > v.videoWidth; marco.classList.toggle('parado', parado); if (parado !== p.parado) { p.parado = parado; const r = await m('fija', { id: p.id, parado }); if (r) { l = r.letreros; pinta(); if (l[0]) ve(l[0]); } } });
  P.replaceChildren(cabeza(titulo(p)), M.c, el('div', { clase: 'm-dos' }, el('div', {}, ...(p.u ? [marco, el('div', { clase: 'm-control' }, toca, linea, donde)] : [el('p', { clase: 'c-nada' }, 'Ya no encuentro ese video. ¿Lo moviste?')]), A, p.listo ? S : ''), L)); estilo(); pinta(); acciones();
  atiende((q, d) => { M.mueve(q, d); if (q === 'm_oido' && d.id === p.id) L.replaceChildren(...d.parrafos.map(b => el('p', {}, b.t))); }); if (p.u) dibuja();
}

// ------------------------------------------------------------ fotos
let elegidas = [], pedido = null;
async function fotos() {
  document.title = 'Bark: Fotos'; const yo = turno, r = elegidas.length ? await m('fichas', { rutas: elegidas }) : { l: [] }; if (yo !== turno) return; let l = r?.l || [], x = { que: 'fondo', fondo: '', otra: '', tope: 0, formato: 'JPG', lado: 0, sin_lugar: false, ...pedido }, fin = null, n = ''; const auto = !!pedido; pedido = null;
  const O = el('div', { clase: 'c-caja' }), G = el('div', { clase: 'm-fotos' }), B = el('div', { clase: 'e-fila' }), va = barra(); va.hidden = true;
  const chips = (l2, k, f) => el('div', { clase: 'd-sonidos' }, ...l2.map(([v, t]) => el('button', { type: 'button', clase: x[k] === v && !(k === 'fondo' && x.otra) ? 'act' : '', on: { click: () => { x[k] = v; if (k === 'fondo') x.otra = ''; f?.(); opciones(); } } }, k === 'fondo' && v.startsWith('#') ? el('i', { estilo: `background:${v}`, clase: 'm-color' }) : null, t)));
  function opciones() {
    O.replaceChildren(chips([['fondo', 'Quitar o cambiar el fondo'], ['peso', 'Bajar el peso'], ['formato', 'Cambiar el formato']], 'que'),
      ...(x.que === 'fondo' ? [chips(COLORES, 'fondo'), boton(x.otra ? 'Otra foto detrás: ' + x.otra.split(/[\\/]/).pop() : 'Poner otra foto detrás…', async () => { const y = await m('elige', { que: 'foto' }); if (y?.rutas.length) { x.otra = y.rutas[0]; opciones(); } })]
        : x.que === 'peso' ? [chips([[0, 'Lo que casi no se note'], [2e6, 'Menos de 2 MB'], [1e6, 'Menos de 1 MB'], [5e5, 'Menos de 500 KB'], [2e5, 'Menos de 200 KB'], [1e5, 'Menos de 100 KB']], 'tope')]
          : [chips([['JPG', 'JPG'], ['PNG', 'PNG'], ['WEBP', 'WebP']], 'formato'), chips([[0, 'Mismo tamaño'], [1920, '1920 puntos'], [1080, '1080 puntos'], [512, '512 puntos']], 'lado')]),
      el('label', { clase: 'c-linea' }, el('input', { type: 'checkbox', clase: 'l-marca', checked: x.sin_lugar, on: { change: ev => { x.sin_lugar = ev.target.checked; } } }), el('span', {}, 'Quitar la ubicación de la foto')));
  }
  function pinta() {
    G.replaceChildren(...(fin || l).map(f => el('figure', {}, f.falla ? el('div', { clase: 'm-no' }, f.falla) : el('img', { src: f.u, alt: f.nombre, loading: 'lazy' }), el('figcaption', {}, el('b', {}, f.nombre || f.de), el('small', {}, f.falla ? '' : fin ? `De ${peso(f.antes)} a ${peso(f.peso)}. ${f.nota || ''}` : peso(f.peso))), fin && !f.falla ? el('div', { clase: 'e-fila' }, boton('Abrir', () => pide('abrir', { reciente: f.uri })), boton('Carpeta', () => m('carpeta', { ruta: f.uri }))) : null)), ...(l.length ? [] : [el('p', { clase: 'c-nada' }, 'Elige una o varias fotos.')]));
    B.replaceChildren(...[l.length && !n ? boton(l.length > 1 ? `Hacerlo en las ${l.length}` : 'Hacerlo', hacer, 'b1') : null, n ? boton('Cancelar', () => m('cancela', { n })) : boton('Elegir otras', async () => { const y = await m('elige', { que: 'foto' }); if (y?.rutas.length) { elegidas = y.rutas; fotos(); } }), fin && !n ? boton('Ver las originales', () => { fin = null; pinta(); }) : null].filter(Boolean));
  }
  async function hacer() { fin = null; va.hidden = false; va.firstChild.style.width = '0'; const y = await m('fotos', { rutas: l.map(f => f.ruta), pedido: x.que === 'fondo' ? { fondo: x.otra ? '' : x.fondo, otra: x.otra, sin_lugar: x.sin_lugar } : x.que === 'peso' ? { bajar: true, tope: x.tope, sin_lugar: x.sin_lugar } : { formato: x.formato, lado: x.lado, sin_lugar: x.sin_lugar } }); if (y) { n = y.n; pinta(); } else va.hidden = true; }
  P.replaceChildren(cabeza('Fotos'), O, B, va, G); opciones(); pinta();
  atiende((q, d) => { if (q === 'm_avance' && d.n === n) va.firstChild.style.width = d.avance + '%'; else if (q === 'm_fin' && d.tipo === 'fotos') { n = ''; va.hidden = true; if (d.falla) tostada(d.falla, 6000); else { fin = d.r; const b = fin.filter(f => !f.falla).length; if (b) tostada(`Listo. ${b === 1 ? 'Quedó' : 'Quedaron'} en Documentos › Bark.`, 6000); } pinta(); } });
  if (auto && l.length) hacer();
}

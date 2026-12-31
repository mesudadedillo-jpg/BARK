/* Las ventanas de Bark que no son el editor. Cada página es una función que pinta #pagina. */
import { $, el, icono as icoBase, tostada, mensaje, preguntar, esperar, peso } from './js/ui.js';
import { pedirA, decir, escuchar } from './js/puente.js';
import { encima } from './encima.js';
import { limpieza } from './limpieza.js';
const EXTRA = { escoba: 'M20 3l-8 8.500M8.500 10l6 4.500L10.500 21H3.500l2-7zM7 16.500V21M10 17.500l-.500 3.500', enviar: 'M4 12l16-8-6 16-3-7zM11 13l9-9', traducir: 'M3 5h10M8 3v2M11 5c-1 5-4 8-8 10M5 8c1 3 4 6 7 7M12 21l4.500-11L21 21M13.500 17.500h6', enlace: 'M10 14a4 4 0 005.700 0l3-3a4 4 0 00-5.700-5.700l-1 1M14 10a4 4 0 00-5.700 0l-3 3A4 4 0 0011 18.700l1-1', telefono: 'M5 4h4l2 5-2.500 1.500a11 11 0 005 5L15 13l5 2v4a2 2 0 01-2 2A16 16 0 013 6a2 2 0 012-2z', correo: 'M3 6h18v12H3zM3 7l9 6 9-6', seleccion: 'M4 8V4h4M16 4h4v4M20 16v4h-4M8 20H4v-4M8 12h8', encima: 'M3 5h18v14H3zM11 11h7v5h-7z', otra: 'M20 11A8 8 0 105.500 17.500M20 4v7h-7', qr: 'M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h2v2h-2zM18 14h2v2h-2zM14 18h2v2h-2zM18 18h2v2h-2z', cerrar: 'M6 6l12 12M18 6L6 18', tarjetas: 'M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z', mezclar: 'M3 7h4l10 10h4M3 17h4l3-3M14 10l3-3h4M18 4l3 3-3 3M18 14l3 3-3 3', repetir: 'M17 2l4 4-4 4M3 11V9a3 3 0 013-3h15M7 22l-4-4 4-4M21 13v2a3 3 0 01-3 3H3', uno: 'M17 2l4 4-4 4M3 11V9a3 3 0 013-3h15M7 22l-4-4 4-4M21 13v2a3 3 0 01-3 3H3M11 10l1.5-1v6', musica: 'M9 18V5l11-2v13M9 18a3 3 0 11-6 0 3 3 0 016 0zM20 16a3 3 0 11-6 0 3 3 0 016 0z', crear: 'M6 3h9l4 4v14H6zM14 3v5h5M12.500 11v6M9.500 14h6', anterior: 'M19 5v14L8 12zM5 5v14', siguiente: 'M5 5v14l11-7zM19 5v14' };
const icono = n => { if (!EXTRA[n]) return icoBase(n); const s = icoBase('no'); s.firstChild.setAttribute('d', EXTRA[n]); return s; };
const P = $('pagina'), quien = () => location.hash.slice(1).split('/')[0] || 'inicio', tiempo = s => `${Math.floor(s / 60)}:${String(Math.floor(s % 60)).padStart(2, '0')}`;
const MENU = [['inicio', 'Herramientas', 'tarjetas'], ['limpieza', 'Limpieza', 'escoba'], ['respuestas', 'Respuestas', 'notas'], ['voz', 'Voz', 'voz'], ['actualizaciones', 'Actualizaciones', 'reloj'], ['guia', 'Cómo se usa', 'ayuda']];
let sale = null, version = '';
const falla = e => tostada(mensaje(e), 6000);
const pide = async (q, d, parte) => { try { return await pedirA('c:' + q, d, parte); } catch (e) { falla(e); return null; } };
const abre = d => pide('abrir', d);
const boton = (t, f, c = 'b2') => el('button', { type: 'button', clase: c, on: { click: async e => { const b = e.currentTarget; b.disabled = true; try { await f(b); } finally { b.disabled = false; } } } }, t);
const ico = (i, t, f) => el('button', { type: 'button', clase: 'ico', 'aria-label': t, title: t, on: { click: f } }, icono(i));
const pieza = (i, t, d, f) => el('button', { type: 'button', clase: 'c-pieza', on: { click: f } }, icono(i), el('span', {}, el('b', {}, t), el('small', {}, d)));
const llave = (v, f, t) => el('input', { type: 'checkbox', role: 'switch', clase: 'llave', 'aria-label': t, checked: !!v, on: { change: e => f(e.target.checked, e.target) } });
const linea = (t, d, ...x) => el('div', { clase: 'c-linea' }, el('span', {}, el('b', {}, t), d ? el('small', {}, d) : null), ...x);
const oir = t => pide('oir', { texto: t });

export { pide, boton, ico, pieza, llave, linea, icono };
const PAGINAS = {
  encima, limpieza,
  async inicio() {
    P.replaceChildren(el('h1', {}, 'Herramientas'), el('p', {}, 'Todo funciona en tu PC, sin internet, salvo buscar canciones y bajar versiones.'));
    const r = await pide('inicio') || { atento: {}, recientes: [] }; version = r.version; menu();
    if (r.dijo) tostada(r.dijo.texto, 6000);
    P.append(el('div', { clase: 'c-rejilla' },
      pieza('portada', 'Editor de archivos', 'Word, Excel, PDF, imágenes, código, ZIP…', () => abre({ que: 'inicio' })),
      pieza('musica', 'Spotify', 'Pausa, cambia y pon canciones', () => abre({ pagina: 'spotify' })),
      pieza('crear', 'Crear un documento', 'Con portada y formato', () => abre({ que: 'crear' })),
      pieza('escanear', 'Imagen a PDF', 'Recorta, aplana y mejora tus fotos', () => abre({ que: 'fotos' })),
      pieza('encima', 'Bark encima', 'Lee, corrige y copia en cualquier programa. Ctrl + Alt + B', () => abre({ pagina: 'encima' })),
      pieza('escoba', 'Limpieza', 'Qué ocupa tu disco y qué frena tu PC', () => abre({ pagina: 'limpieza' })),
      pieza('voz', 'Bark', 'La ventana principal, para platicar', () => pide('bark')),
      r.pendiente ? pieza('reloj', 'Versión nueva lista', 'Se instala al reiniciar', () => { location.hash = 'actualizaciones'; }) : null));
    P.append(el('h2', {}, 'Siempre atento'), el('div', { clase: 'c-caja' },
      linea('Escuchar cuando digo «Bark»', r.atento.activo ? 'Encendido. Se apaga con clic derecho en su pastilla.' : 'Apagado', llave(r.atento.activo, async (v, c) => { c.disabled = true; const x = await pide('atento', { encender: v }); c.disabled = false; if (x) { c.checked = x.activo; tostada(x.dice, 5000); } }, 'Siempre atento')),
      linea('Encenderlo al prender la PC', 'Aparece en el Administrador de tareas, en Arranque', llave(r.atento.arranque, async (v, c) => { const x = await pide('atento', { arranque: v }); if (x) { c.checked = x.arranque; tostada(x.dice, 5000); } }, 'Encenderlo al prender la PC')),
      linea('«Abrir con Bark» en el clic derecho', 'Se suma a tus programas de siempre, no los cambia', llave(r.atento.explorador, async (v, c) => { const x = await pide('atento', { explorador: v }); if (x) { c.checked = x.explorador; tostada(x.dice, 6000); } }, 'Abrir con Bark en el clic derecho'))));
    if (r.recientes.length) P.append(el('h2', {}, 'Archivos recientes'), el('div', { clase: 'c-caja' }, ...r.recientes.map(x => el('div', { clase: 'c-linea' }, el('button', { type: 'button', clase: 'nombre', on: { click: () => abre({ reciente: x.uri }) } }, el('b', {}, x.nombre), el('small', {}, x.carpeta))))));
    const ia = await pide('ia'); if (ia) P.append(el('h2', {}, 'IA para textos'), el('div', { clase: 'c-caja' }, linea(ia.lista ? ia.local ? 'La de tu PC' : ia.nombre : 'Todavía no hay una', ia.lista ? ia.local ? `${ia.modelo}. Nada sale de tu PC.` : 'Antes de mandarle un texto te pregunto.' : 'El editor, el corrector y las sugerencias funcionan sin IA. Para mejorar o resumir textos instala Ollama, o pon tu clave de Gemini en los ajustes de Bark.')));
  },

  async spotify() {
    document.body.classList.add('sola', 'musica'); document.title = 'Bark: Spotify';
    let s = null, lleva = 0, visto = 0, mueve = false, tengo = '', vivo = true, nada = 0;
    const fondo = el('div', { clase: 'sp-fondo' }), tapa = el('div', { clase: 'sp-tapa' }, icono('musica')), t = el('h1', {}, 'Spotify'), a = el('p', { clase: 'quien' }, 'Conectando…'), barra = el('input', { type: 'range', min: '0', max: '100', step: '1', 'aria-label': 'Adelantar', on: { input: () => { mueve = true; va.textContent = tiempo(+barra.value); }, change: () => { mueve = false; lleva = +barra.value; visto = performance.now(); manda('ir', lleva); } } }), va = el('span', {}, '0:00'), fin = el('span', {}, '0:00');
    barra.value = 0;
    const manda = async (orden, valor) => { const r = await pide('orden', { orden, valor }); if (r && !r.bien) tostada('Abre Spotify y pon algo; desde ahí lo manejo.', 4000); setTimeout(mira, 350); };
    const b = (i, l, f, c = '') => el('button', { type: 'button', clase: c, 'aria-label': l, title: l, on: { click: f } }, icono(i)), play = b('tocar', 'Reproducir', () => manda('pausa'), 'gra'), mez = b('mezclar', 'Aleatorio', () => manda('mezclar', !s?.mezclar)), rep = b('repetir', 'Repetir', () => manda('repetir', { None: 'List', List: 'Track', Track: 'None' }[s?.repetir || 'None']));
    const q = el('input', { type: 'search', placeholder: 'Busca una canción o artista', 'aria-label': 'Buscar', autocomplete: 'off' }), L = el('div', {});
    P.replaceChildren(el('section', { clase: 'sp' }, el('div', { clase: 'sp-clip' }, fondo), tapa, t, a, el('div', { clase: 'sp-t' }, va, barra, fin), el('div', { clase: 'sp-b' }, mez, b('anterior', 'Anterior', () => manda('anterior')), play, b('siguiente', 'Siguiente', () => manda('siguiente')), rep), el('div', { clase: 'sp-v' }, boton('Vol −', () => manda('bajar')), boton('Silencio', () => manda('silenciar')), boton('Vol +', () => manda('subir')), boton('Favoritas', () => pide('spotify_abrir', { que: 'favoritas' })), boton('Abrir app', () => pide('spotify_abrir')))), el('section', { clase: 'sp-l' }, q, L));
    const pinta = () => { if (!vivo) return; if (s && !mueve) { const x = Math.min(s.duracion || 1e9, lleva + (s.reproduciendo ? (performance.now() - visto) / 1000 : 0)); barra.value = x; va.textContent = tiempo(x); } };
    async function mira() {
      if (!vivo || document.hidden) return; let r; try { r = await pedirA('c:spotify', { tengo }); } catch { return; } s = r.suena; play.replaceChildren(icono(s?.reproduciendo ? 'pausa' : 'tocar')); play.setAttribute('aria-label', s?.reproduciendo ? 'Pausar' : 'Reproducir'); barra.disabled = !s?.duracion; mez.classList.toggle('on', !!s?.mezclar); rep.classList.toggle('on', !!s && s.repetir !== 'None'); rep.replaceChildren(icono(s?.repetir === 'Track' ? 'uno' : 'repetir')); rep.title = { Track: 'Repitiendo esta canción', List: 'Repitiendo la lista' }[s?.repetir] || 'Repetir';
      if (!s) { t.textContent = 'Nada sonando'; a.textContent = !r.disponible ? 'Los controles solo funcionan en Windows.' : r.instalado ? 'Busca una canción aquí abajo y la pongo.' : 'No encontré la app de Spotify en esta PC.'; if (tengo) { tengo = ''; tapa.style.backgroundImage = fondo.style.backgroundImage = ''; tapa.replaceChildren(icono('musica')); } nada++; return; }
      lleva = s.posicion; visto = performance.now(); barra.max = Math.ceil(s.duracion || 100); fin.textContent = tiempo(s.duracion || 0); t.textContent = s.titulo; t.title = s.titulo; a.textContent = s.artista; pinta();
      if (s.clave !== tengo && 'portada' in s) { if (s.portada) tengo = s.clave; tapa.style.backgroundImage = fondo.style.backgroundImage = s.portada ? `url("${s.portada}")` : ''; tapa.replaceChildren(s.portada ? null : icono('musica')); }
    }
    const cancion = c => el('button', { type: 'button', clase: 'can', on: { click: async e => { const x = e.currentTarget; if (x.disabled) return; x.disabled = true; tostada(`Poniendo «${c.titulo}»…`, 9000); const r = await pide('poner', c); x.disabled = false; if (r) tostada(r.dice, 5000); mira(); } } }, el('i', c.imagen ? { estilo: `background-image:url("${c.imagen}")` } : {}, c.imagen ? null : icono('musica')), el('span', {}, el('b', {}, c.titulo), el('small', {}, c.artista)), c.segundos ? el('em', {}, tiempo(c.segundos)) : null);
    const previas = async () => { const r = await pide('puestas'); if (r && !q.value.trim()) L.replaceChildren(...(r.lista.length ? [el('h2', {}, 'Las que pusiste'), ...r.lista.map(cancion)] : [])); };
    let reloj = 0, n = 0; q.addEventListener('input', () => { clearTimeout(reloj); const x = q.value.trim(), m = ++n; if (!x) return previas(); reloj = setTimeout(async () => { const r = await pide('buscar', { q: x }); if (m !== n || !r) return; L.replaceChildren(...(r.lista.length ? r.lista.map(cancion) : [el('p', { clase: 'c-nada' }, 'No encontré esa canción.')])); }, 420); });
    const tecla = e => { if (e.target === q) return; const o = { Space: ['pausa'], ArrowRight: ['siguiente'], ArrowLeft: ['anterior'], ArrowUp: ['subir'], ArrowDown: ['bajar'] }[e.code]; if (o && !(e.code === 'Space' && e.target.tagName === 'BUTTON') && e.target !== barra) { e.preventDefault(); manda(...o); } };
    addEventListener('keydown', tecla); const r1 = setInterval(mira, 1000), r2 = setInterval(pinta, 250); sale = () => { vivo = false; clearInterval(r1); clearInterval(r2); removeEventListener('keydown', tecla); document.body.classList.remove('sola', 'musica'); }; mira(); previas();
  },

  async respuestas() {
    const r = await pide('respuestas') || { mias: [], temas: [] }, cu = el('input', { type: 'text', placeholder: 'buenas noches jefe', maxlength: '200' }), di = el('textarea', { placeholder: 'Descansa, Joshua. Mañana seguimos.', maxlength: '800' }), pr = el('input', { type: 'text', placeholder: 'Escribe algo y mira qué contesto', maxlength: '200' }), sal = el('p', { clase: 'c-nada dicho', hidden: true });
    P.replaceChildren(el('h1', {}, 'Respuestas hechas'), el('p', {}, `${r.temas.reduce((n, t) => n + t.di.length, 0)} respuestas y ${(r.grabadas || 0).toLocaleString('es-MX')} grabaciones con la voz de Bark. Contestan al instante, sin internet ni IA.`),
      el('form', { clase: 'c-caja', on: { submit: async e => { e.preventDefault(); const x = await pide('contesta', { texto: pr.value }); if (!x) return; sal.hidden = false; sal.textContent = x.dice || (x.orden ? 'Eso es una orden: la hago, no la contesto.' : 'Eso no lo tengo escrito. Ahí uso la IA, o puedes enseñarme aquí abajo.'); if (x.dice) oir(x.dice); } } }, el('label', { clase: 'campo' }, 'Prueba', pr), el('button', { clase: 'b2' }, 'Contestar'), sal),
      el('h2', {}, 'Enséñame una'), el('form', { clase: 'c-caja', on: { submit: async e => { e.preventDefault(); const x = await pide('ensenar', { cuando: cu.value, di: di.value }); if (x) { tostada(`Cuando me digas «${x.cuando[0]}» contesto eso.`); PAGINAS.respuestas(); } } } }, el('label', { clase: 'campo' }, 'Cuando te diga (separa varias con |)', cu), el('label', { clase: 'campo' }, 'Contesta (un renglón por respuesta; las voy cambiando)', di), el('button', { clase: 'b1' }, 'Guardar')));
    if (r.mias.length) P.append(el('h2', {}, 'Las tuyas'), el('div', { clase: 'c-caja' }, ...r.mias.map(x => linea(x.di.join(' / '), '«' + x.cuando.join('», «') + '»', ico('voz', 'Oír', () => oir(x.di[0])), ico('borrar', 'Olvidar', async () => { if (await preguntar('¿Olvido esta respuesta?', x.di[0], [{ t: 'Olvidarla', p: 1 }, 'Dejarla']) === 0 && await pide('olvidar', { id: x.id })) PAGINAS.respuestas(); })))));
    const L = el('div', { clase: 'c-caja' }), f = el('input', { type: 'search', placeholder: 'Buscar entre las de fábrica', 'aria-label': 'Buscar', on: { input: () => ve() } }), ve = () => { const b = f.value.trim().toLowerCase(), l = r.temas.filter(t => !b || t.cuando.some(x => x.includes(b)) || t.di.some(x => x.toLowerCase().includes(b))); L.replaceChildren(...l.map(t => el('details', {}, el('summary', {}, el('b', {}, t.cuando[0]), el('small', {}, t.cuando.slice(1).join(', '))), ...t.di.map(x => el('p', {}, ico('voz', 'Oír', () => oir(x)), el('span', {}, x))))), l.length ? null : el('p', { clase: 'c-nada' }, 'Ninguna dice eso.')); };
    P.append(el('h2', {}, 'De fábrica'), f, el('div', { estilo: 'height:10px' }), L); ve();
  },

  async voz() {
    const r = await pide('voz'); if (!r) return; const m3 = r.elegida === 'M3' && r.motor === 'supertonic';
    P.replaceChildren(el('h1', {}, 'Voz'), el('p', {}, 'La voz de siempre es la M3: es la misma del teléfono y la de las grabaciones.'),
      el('div', { clase: 'c-caja' }, linea('Usar las frases grabadas', `${r.grabadas.toLocaleString('es-MX')} grabaciones. Suenan al instante, aunque la PC esté ocupada.` + (m3 || !r.alguna ? '' : ' Solo se usan con la voz M3.'), llave(r.usa, async v => { await pide('voz_pon', { grabadas: v }); }, 'Usar las frases grabadas')),
        linea('Voz para todo lo demás', r.instalada ? 'Instalada. Trabaja sin internet.' : 'Falta bajarla. Mientras, Bark solo dice en voz alta lo que ya está grabado.', r.instalada ? null : boton('Bajarla', async () => { if (await pide('voz_baja')) tostada('Sigue los pasos en la ventana negra y luego abre Bark otra vez.', 8000); }, 'b1'))),
      el('h2', {}, 'Elegir voz'), el('div', { clase: 'c-caja' }, ...r.voces.map(v => linea(v.id + (v.id === 'M3' ? ' (la de Bark)' : ''), v.d, r.instalada ? boton('Oír', async () => { await pide('voz_pon', { voz: v.id }); await oir('Hola, soy Bark. Así sueno con esta voz.'); await pide('voz_pon', { voz: r.elegida }); }) : null, v.id === r.elegida && r.motor === 'supertonic' ? el('span', { estilo: 'flex:none;color:var(--acento);min-width:74px;text-align:center' }, 'En uso') : boton('Usar', async () => { if (await pide('voz_pon', { voz: v.id })) PAGINAS.voz(); }, 'b1')))));
    if (r.nube !== 'local') P.append(el('p', { clase: 'c-nada' }, 'En la ventana principal puedes elegir también la voz de Gemini; esa usa internet.'));
    sale = () => decir('c:callar');
  },

  async actualizaciones() {
    const r = await pide('version') || {}, z = el('div', { clase: 'c-caja' }); version = r.actual; menu();
    P.replaceChildren(el('h1', {}, 'Actualizaciones'), el('p', {}, r.actual ? `Tienes la versión ${r.actual}.` : 'Esta copia no trae número de versión.'), z);
    const listo = v => z.replaceChildren(el('b', {}, `La versión ${v} está lista`), el('p', {}, 'Se instala al reiniciar. Tu memoria, tus ajustes y tus archivos no se tocan.'), boton('Reiniciar ahora', async () => { if (await pide('reiniciar')) z.replaceChildren(el('p', {}, 'Cerrando para instalar. Esta ventana se vuelve a abrir sola; puedes cerrar esta.')); }, 'b1'));
    const revisa = async () => { z.replaceChildren(el('p', {}, 'Revisando…')); let n; try { n = await pedirA('c:revisar'); } catch (e) { z.replaceChildren(el('p', {}, mensaje(e)), boton('Revisar otra vez', revisa)); return; }
      if (!n.hay) { z.replaceChildren(el('b', {}, 'Ya tienes la última versión'), el('p', {}, ''), boton('Revisar otra vez', revisa)); return; } if (n.lista) return listo(n.nueva);
      z.replaceChildren(el('b', {}, `Hay una versión nueva: ${n.nueva}`), el('ul', { clase: 'nov' }, ...n.novedades.map(x => el('li', {}, x))), el('p', {}, n.git ? 'Tu carpeta usa git: la traigo con git.' : `Bajo solo lo que cambió: ${peso(n.peso)}.`), boton('Bajarla', baja, 'b1')); };
    const baja = async () => { const i = el('i'), t = el('p', {}, 'Bajando…'); z.replaceChildren(t, el('div', { clase: 'barra-a' }, i)); let x; try { x = await pedirA('c:bajar', {}, p => { const [a, b] = JSON.parse(p); i.style.width = Math.round(a / b * 100) + '%'; t.textContent = `Bajando… ${peso(a)} de ${peso(b)}`; }); } catch (e) { z.replaceChildren(el('p', {}, mensaje(e)), boton('Intentar otra vez', baja, 'b1')); return; } if (x.git) z.replaceChildren(el('b', {}, x.ya ? 'Ya tienes la última versión' : `Quedó la versión ${x.version}`), el('p', {}, x.ya ? '' : 'Cierra Bark y vuelve a abrirlo.')); else if (x.ya) revisa(); else listo(x.version); };
    if (r.novedades?.length) P.append(el('h2', {}, 'Qué trae la tuya'), el('div', { clase: 'c-caja' }, el('ul', { clase: 'nov', estilo: 'margin:0' }, ...r.novedades.map(x => el('li', {}, x)))));
    if (r.pendiente) listo(r.pendiente); else await revisa();
  },

  guia() {
    const k = (...t) => el('span', { estilo: 'flex:none;display:flex;gap:4px' }, ...t.map(x => el('kbd', {}, x)));
    P.replaceChildren(el('h1', {}, 'Cómo se usa'), el('p', {}, 'Puedes decirlo con la voz, escribirlo en la ventana de Bark o usar los botones.'),
      el('h2', {}, 'Dile a Bark'), el('div', { clase: 'c-caja' }, ...[['«Abre el editor»', 'Abre el editor de archivos'], ['«Abre el PDF tarea»', 'Lo busca en tus carpetas y lo abre en el editor'], ['«Hazme un Word sobre los volcanes»', 'Crea el documento con portada'], ['«Imagen a PDF»', 'Junta tus fotos, las recorta y las deja como escaneadas'], ['«Ventana de Spotify»', 'Para manejar la música'], ['«Pon Hasta la raíz de Natalia Lafourcade»', 'La busca en Spotify y la pone'], ['«Ponte encima»', 'Sale sobre el programa que estés usando'], ['«Lee el código QR de la pantalla»', 'Dice a dónde lleva antes de abrirlo'], ['«Libera espacio»', 'Enseña qué ocupa tu disco y tú eliges qué se va'], ['«¿Por qué está lenta mi compu?»', 'Revisa qué la frena'], ['«Cuando te diga ya llegué responde bienvenido a casa»', 'Le enseña una respuesta'], ['«Actualízate»', 'Revisa si hay versión nueva']].map(([t, d]) => linea(t, d))),
      el('h2', {}, 'Bark encima de cualquier programa'), el('div', { clase: 'c-caja' }, linea('Llamarlo desde donde estés', 'Con Bark abierto o en modo siempre atento', k('Ctrl', 'Alt', 'B')), linea('Corregir o mejorar un texto', 'Selecciónalo, llámalo y toca Corregir faltas. Te enseña el cambio y lo pone por ti.'), linea('Leer, copiar, resumir o traducir', 'La página, el documento o el chat que tengas enfrente'), linea('Esconderlo', 'Lo que vio se borra', k('Esc'))),
      el('h2', {}, 'En el editor'), el('div', { clase: 'c-caja' }, linea('Cambiar entre ver y editar', 'Todo se abre sin barras; el lápiz las trae', k('Ctrl', 'E')), linea('Pantalla completa', '', k('F11')), linea('Pedirle algo a Bark', 'Corregir, mejorar, resumir, borrar una página…', k('Ctrl', 'J')), linea('Aceptar lo que sugiere', 'El texto gris que sale al escribir', k('Tab')), linea('Completar la frase', 'Con la IA que tengas conectada', k('Ctrl', 'Espacio')), linea('Revisar ortografía', 'En español y en inglés', k('F7')), linea('Abrir otro archivo', 'También puedes arrastrarlo a la ventana', k('Ctrl', 'O')), linea('Guardar', 'Queda como copia en Documentos › Bark; el original no se toca si no lo pides', k('Ctrl', 'S')), linea('Regresar como estaba', '', k('Ctrl', 'Z'))),
      el('h2', {}, 'En Spotify'), el('div', { clase: 'c-caja' }, linea('Pausar o seguir', '', k('Espacio')), linea('Siguiente y anterior', '', k('→', '←')), linea('Volumen', '', k('↑', '↓'))),
      el('h2', {}, 'Lo que no está en la PC'), el('div', { clase: 'c-caja' }, linea('Reproductor propio, linterna, vibración y no molestar', 'Son del teléfono. Aquí la música va por Spotify.'), linea('Revisar apps sospechosas', 'En Windows eso lo hace Seguridad de Windows.')));
  },
};
function menu() { $('menu').replaceChildren(el('div', { clase: 'c-marca' }, el('img', { src: 'bark.svg', alt: '' }), 'BARK'), ...MENU.map(([k, t, i]) => el('button', { type: 'button', clase: k === quien() ? 'act' : '', title: t, on: { click: () => { location.hash = k; } } }, icono(i), el('span', {}, t))), el('div', { clase: 'pie-menu' }, version ? 'Versión ' + version : '')); }
async function va() { sale?.(); sale = null; const k = PAGINAS[quien()] ? quien() : 'inicio'; document.title = 'Bark'; menu(); P.scrollTop = 0; try { await PAGINAS[k](); } catch (e) { console.error(e); P.replaceChildren(el('p', { clase: 'c-nada' }, mensaje(e))); } }
addEventListener('hashchange', va); $('velo').addEventListener('click', async () => (await import('./js/ui.js')).cerrarCajon()); addEventListener('keydown', async e => { if (e.key === 'Escape') (await import('./js/ui.js')).cerrarCajon(); });
escuchar((q, d) => { dispatchEvent(new CustomEvent('bark', { detail: { q, d } })); if (q === 'dice') tostada(d.texto, 6000); }, c => { $('caido').hidden = !c; });
window.barkCentro = { quien }; va();

/* La ventana principal de Bark: el núcleo, la conversación y lo que pasa en tu PC. */
import { $, el, tostada, mensaje, preguntar } from './js/ui.js';
import { pedirA } from './js/puente.js';
import { Orbe } from './orbe.js';
import { pide, boton, ico, llave, linea, icono } from './centro.js';
const P = () => $('pagina'), falla = e => tostada(mensaje(e), 6000);
export const b = async (q, d) => { try { return await pedirA('b:' + q, d); } catch (e) { falla(e); return null; } };
let S = null, pinta = {}, orbe = null;
/** ¿Esta ventana es la principal? Solo ella tiene la voz y el chat. */
export const principal = async () => S || (location.hash.startsWith('#bark') || window.barkEs ? (window.barkEs = true, S = await b('todo')) : null);
const hora = s => `${Math.floor(s / 60)}:${String(Math.floor(s % 60)).padStart(2, '0')}`, dia = f => f.toLocaleDateString('es-MX', { weekday: 'long', day: 'numeric', month: 'long' });

// ---------------------------------------------------------------- avisos de la PC
const LLEGA = {
  estado(d) { Object.assign(S, d); pinta.estado?.(); }, voz(d) { S.voz = d; pinta.estado?.(); pinta.voz?.(); }, nivel(d) { orbe?.nivel(d.n); }, ocupado(d) { S.ocupado = d.si; pinta.ocupado?.(); },
  subtitulos(d) { S.sub = d; pinta.sub?.(); }, fluye(d) { S.sub = { ...S.sub, bark: d.texto.slice(-900) }; pinta.sub?.(); pinta.fluye?.(d.texto); }, linea(d) { S.registro.push(d); if (S.registro.length > 400) S.registro.splice(0, 100); pinta.linea?.(d); }, limpio() { S.registro = []; pinta.todo?.(); },
  sistema(d) { S.sistema = d; pinta.sistema?.(); }, medio(d) { S.medio = d; S.visto = performance.now(); pinta.medio?.(); }, clima(d) { S.clima = d.datos; pinta.clima?.(); }, opciones(d) { S.opciones = d; pinta.opciones?.(); }, claves(d) { pinta.claves?.(d.lista); },
  dice(d) { tostada(d.texto, 6000); },
  async pregunta(d) { const r = await preguntar(d.titulo, d.texto, [{ t: 'No' }, { t: 'Sí, permitir', p: 1 }]); b('responde', { id: d.id, si: r === 1 }); },
};
addEventListener('bark', e => { const { q, d } = e.detail; if (S && q.startsWith('b:')) LLEGA[q.slice(2)]?.(d); });
export const oyeClaves = f => { pinta.claves = f; };
const suelta = () => { pinta = {}; orbe?.fuera(); orbe = null; };

// ---------------------------------------------------------------- piezas
const carta = (c, ...x) => el('section', { clase: 'k ' + c }, ...x), redondo = (i, t, f, c = '') => el('button', { type: 'button', clase: 'rd ' + c, title: t, 'aria-label': t, on: { click: f } }, icono(i));
const saludo = () => { const h = new Date().getHours(); return (h < 5 ? 'Buenas noches' : h < 12 ? 'Buenos días' : h < 19 ? 'Buenas tardes' : 'Buenas noches') + (S.nombre ? ', ' + S.nombre : ''); };
const SUGIERE = ['¿Qué puedes hacer?', 'Organiza mi día', '¿Qué clima hará mañana?', 'Diagnostica el equipo'];
const FUERA = [['portada', 'Editor de archivos', () => pide('abrir', { que: 'inicio' })], ['escanear', 'Imagen a PDF', () => pide('abrir', { que: 'fotos' })], ['encima', 'Bark encima', () => pide('abrir', { pagina: 'encima' })], ['crear', 'Crear documento', () => pide('abrir', { que: 'crear' })], ['musica', 'Spotify', () => pide('abrir', { pagina: 'spotify' })]];

function reloj() {
  const h = el('b'), s = el('i'), f = el('p'), i = el('span', { clase: 'k-ic' }), t = el('strong'), d = el('span', { clase: 'k-des' }), lugar = el('button', { type: 'button', clase: 'k-lugar', title: 'Cambiar la ciudad', on: { click: cambiaCiudad } }), dias = el('div', { clase: 'k-dias' });
  const tic = () => { const a = new Date(); h.textContent = a.toLocaleTimeString('es-MX', { hour: 'numeric', minute: '2-digit', hour12: true }).replace(/\s*[ap]\.?\s?m\.?/i, ''); s.textContent = a.getHours() < 12 ? 'a. m.' : 'p. m.'; f.textContent = dia(a); };
  tic(); const r = setInterval(tic, 1000);
  pinta.clima = () => { const c = S.clima; z.classList.toggle('sin', !c); if (!c) return; i.replaceChildren(icono(c.icono)); t.textContent = Math.round(c.temperatura) + '°'; d.textContent = c.descripcion[0].toUpperCase() + c.descripcion.slice(1); lugar.textContent = c.ciudad; dias.replaceChildren(...c.dias.map(x => el('span', { title: `Lluvia ${x.lluvia} %` }, el('small', {}, x.nombre), el('b', {}, Math.round(x.maxima) + '°'), el('small', {}, Math.round(x.minima) + '°')))); };
  const z = el('div', { clase: 'k-clima' }, el('div', { clase: 'k-hoy' }, i, t, el('span', {}, d, lugar)), dias), k = carta('k-reloj', el('div', { clase: 'k-hora' }, h, s), f, z); k.sale = () => clearInterval(r); pinta.clima(); return k;
}
async function cambiaCiudad() { const { pedir } = await import('./js/ui.js'); const r = await pedir('Ciudad del clima', [{ k: 'c', t: 'Ciudad o municipio', v: S.clima?.ciudad || '' }], 'Usar esta'); if (r?.c?.trim()) { const x = await b('ciudad', { ciudad: r.c }); if (x) tostada('Listo, ya es tu ciudad.'); } }

function musica() {
  const tapa = el('div', { clase: 'k-tapa' }, icono('musica')), t = el('b'), a = el('small'), va = el('i'), n = el('span'), play = redondo('tocar', 'Reproducir', () => b('medio', { orden: 'reproducir' }), 'gra');
  const mas = redondo('otra', 'Tamaño del reproductor', async () => { const r = await b('medio', { orden: 'opciones' }); if (!r?.lista.length) return tostada('No hay música ni video sonando.'); const { cajon, lista, cerrarCajon } = await import('./js/ui.js'); cajon('El reproductor', lista(r.lista.map(x => ({ t: x.t, f: async () => { cerrarCajon(); const y = await b('medio', { orden: 'ventana', valor: x.id }); if (y?.dice) tostada(y.dice); } })))); });
  const k = carta('k-musica', el('div', { clase: 'k-pista' }, tapa, el('div', {}, t, a)), el('div', { clase: 'k-barra' }, va), el('div', { clase: 'k-mandos' }, redondo('silencio', 'Bajar volumen', () => b('medio', { orden: 'bajar' })), redondo('anterior', 'Anterior', () => b('medio', { orden: 'anterior' })), play, redondo('siguiente', 'Siguiente', () => b('medio', { orden: 'siguiente' })), redondo('voz', 'Subir volumen', () => b('medio', { orden: 'subir' }))));
  let antes = null;
  pinta.medio = () => { const m = S.medio || {}; k.classList.toggle('nada', !m.hay); t.textContent = m.hay ? m.titulo || 'Sin título' : 'Nada sonando'; a.textContent = m.hay ? [m.artista, m.app].filter(Boolean).join(' · ') : 'Pon música o un video y lo manejas desde aquí'; play.replaceChildren(icono(m.suena ? 'pausa' : 'tocar')); play.title = m.suena ? 'Pausar' : 'Reproducir'; if (m.portada !== antes) { antes = m.portada; const u = m.portada ? `url("${m.portada}")` : ''; tapa.style.backgroundImage = u; tapa.classList.toggle('con', !!u); } avanza(); };
  const avanza = () => { const m = S.medio; if (!m?.hay || !m.duracion) { va.style.width = 0; return; } const p = m.posicion + (m.suena ? (performance.now() - (S.visto || performance.now())) / 1000 : 0); va.style.width = Math.min(100, p / m.duracion * 100) + '%'; };
  const r = setInterval(avanza, 1000); k.sale = () => clearInterval(r); k.querySelector('.k-pista').append(mas); pinta.medio(); return k;
}

function equipo() {
  const N = 'http://www.w3.org/2000/svg', anillo = (n, c = '') => { const v = el('span', { clase: 'n-anillo' }, '–'), d = el('div', { clase: 'k-anillo ' + c }, v, el('small', {}, n)); d.pon = (p, t, mal) => { v.style.setProperty('--p', Math.max(0, p) / 100); v.textContent = t; d.classList.toggle('ojo', mal === 1); d.classList.toggle('falta', mal === 2); }; return d; };
  const c = anillo('Procesador'), m = anillo('Memoria'), e = anillo('Batería', 'bat'), g = document.createElementNS(N, 'svg'); g.setAttribute('class', 'k-grafica'); g.setAttribute('viewBox', '0 0 300 44'); g.setAttribute('preserveAspectRatio', 'none');
  g.innerHTML = '<defs><linearGradient id="gk" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#00cfff" stop-opacity=".45"/><stop offset="1" stop-color="#00cfff" stop-opacity="0"/></linearGradient></defs><path fill="url(#gk)" stroke="none"/><path fill="none" stroke="#00cfff" stroke-width="1.6" vector-effect="non-scaling-stroke"/>';
  pinta.sistema = () => { const s = S.sistema; if (!s) return; c.pon(s.cpu, Math.round(s.cpu) + '%', s.cpu > 92 ? 1 : 0); m.pon(s.ram, Math.round(s.ram) + '%', s.ram > 92 ? 1 : 0); m.title = `${s.ram_usada.toFixed(1)} de ${s.ram_total.toFixed(0)} GB`; if (s.bateria == null) e.pon(100, 'AC'); else e.pon(s.bateria, s.bateria + '%', s.bateria <= 15 && !s.corriente ? 2 : 0); e.classList.toggle('carga', !!s.corriente); const h = s.historia, p = h.map((v, i) => `${(300 - (h.length - 1 - i) * 300 / 59).toFixed(1)} ${(42 - v * .4).toFixed(1)}`); if (p.length > 1) { g.children[2].setAttribute('d', `M0 42L${p[0].split(' ')[0]} 42L` + p.join('L')); g.children[1].setAttribute('d', `M0 44L0 42L${p[0].split(' ')[0]} 42L${p.join('L')}L300 44Z`); } };
  const k = carta('k-equipo', el('div', { clase: 'k-tres' }, c, m, e), g); pinta.sistema(); return k;
}

function mente() {
  const x = el('div', { clase: 'k-lineas' });
  pinta.opciones = () => { const o = S.opciones; x.replaceChildren(...[['nucleo', 'Pienso con', o.cerebro], ['voz', 'Hablo con', o.voz], ['microfono', 'Te oigo por', o.microfono.replace('Automático (recomendado)', 'El micrófono que mejor te oiga')]].map(([i, t, v]) => el('button', { type: 'button', on: { click: () => { location.hash = 'ajustes'; } } }, icono(i), el('span', {}, el('small', {}, t), el('b', {}, v)))), el('div', { clase: 'k-ll' }, el('span', {}, el('b', {}, 'Siempre atento'), el('small', {}, 'Espero a oír «Bark»')), llave(o.si.siempre_atento, v => pon('siempre_atento', v), 'Siempre atento'))); };
  pinta.opciones(); return carta('k-mente', x);
}
export async function pon(que, valor) { const r = await b('pon', { que, valor }); if (r?.opciones) { S.opciones = r.opciones; pinta.opciones?.(); } if (r?.dice) tostada(r.dice, 5000); return r; }

// ---------------------------------------------------------------- conversación
const burbuja = d => d.de === 'sistema' ? el('p', { clase: 'h-nota' }, d.texto) : el('div', { clase: 'h-m ' + (d.de === 'usuario' ? 'tu' : 'bk') }, el('div', { clase: 'h-t' }, d.texto.replace(/\*\*(.+?)\*\*/g, '$1')), el('small', {}, `${d.autor} · ${d.hora}`, ' ', el('button', { type: 'button', title: 'Copiar', 'aria-label': 'Copiar', on: { click: () => { navigator.clipboard.writeText(d.texto).then(() => tostada('Copiado.'), () => tostada('No pude copiarlo.')); } } }, icono('copiar'))));

export async function bark() {
  if (!await principal()) { P().replaceChildren(el('p', { clase: 'c-nada' }, 'Abre Bark para platicar.')); return; }
  document.body.classList.add('principal');
  const c = el('canvas', { clase: 'orbe-c', 'aria-hidden': 'true' }), toca = el('button', { type: 'button', clase: 'orbe-b', on: { click: () => b('orbe') } }, c), et = el('b'), pi = el('small'), chip = el('div', { clase: 'chip-e', role: 'status' }, el('i'), et), sal = el('h1', { clase: 'saludo' }, saludo()), sub = el('p', { clase: 'pista' }), subT = el('p', { clase: 'sub-tu' }), subB = el('p', { clase: 'sub-bk' });
  const hilo = el('div', { clase: 'hilo', role: 'log', 'aria-label': 'Conversación', tabindex: '0' }), sug = el('div', { clase: 'sugiere' }, ...SUGIERE.map(t => el('button', { type: 'button', on: { click: () => manda(t) } }, t)));
  const t = el('textarea', { rows: '1', placeholder: 'Escríbele a Bark', 'aria-label': 'Mensaje', on: { input: crece, keydown: e => { if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) { e.preventDefault(); manda(t.value); } } } }), mic = redondo('microfono', 'Hablar', () => b('voz'), 'mic'), env = redondo('enviar', 'Enviar', () => manda(t.value), 'env'), pie = el('div', { clase: 'escribe' }, mic, t, env);
  const live = el('div', { clase: 'live-b' }, boton('Pausar la voz', () => b('voz')), boton('Interrumpir', () => b('interrumpe')), boton('Salir', () => enLive(false), 'b1'));
  const lado = el('aside', { clase: 'lado' }, reloj(), musica(), equipo(), mente()), rapidos = el('div', { clase: 'rapidos' }, ...FUERA.map(([i, n, f]) => el('button', { type: 'button', on: { click: f } }, icono(i), el('span', {}, n))));
  const centro = el('section', { clase: 'centro' }, el('header', { clase: 'c-arriba' }, chip, el('span'), ico('nucleo', 'Modo voz: solo el núcleo (F11)', () => enLive(true)), ico('borrar', 'Limpiar la conversación', () => b('hace', { que: 'limpiar' })), ico('ajustes', 'Ajustes', () => { location.hash = 'ajustes'; })), el('div', { clase: 'escena' }, toca, sal, sub, subT, subB, live), hilo, sug, rapidos, pie);
  P().replaceChildren(centro, lado);
  function crece() { t.style.height = 'auto'; t.style.height = Math.min(150, t.scrollHeight) + 'px'; env.disabled = !t.value.trim() || S.ocupado; }
  async function manda(x) { x = x.trim(); if (!x || S.ocupado) return; t.value = ''; crece(); await b('manda', { texto: x }); t.focus(); }
  const abajo = () => { hilo.scrollTop = hilo.scrollHeight; }, conChat = () => centro.classList.toggle('con-chat', S.registro.some(x => x.de === 'usuario'));
  pinta.todo = () => { viva = null; hilo.replaceChildren(...S.registro.map(burbuja)); conChat(); abajo(); };
  // lo que Bark va contestando se ve escribirse; al terminar lo releva la burbuja de verdad
  let viva = null; const pegado = () => hilo.scrollHeight - hilo.scrollTop - hilo.clientHeight < 120;
  pinta.fluye = texto => { const pega = pegado(); if (!viva) { viva = el('div', { clase: 'h-m bk fluye', 'aria-hidden': 'true' }, el('div', { clase: 'h-t' })); hilo.append(viva); } viva.firstChild.textContent = texto.replace(/\*\*/g, ''); if (pega) abajo(); };
  pinta.linea = d => { const pega = pegado(); viva?.remove(); viva = null; hilo.append(burbuja(d)); conChat(); if (pega || d.de === 'usuario') abajo(); };
  pinta.estado = () => { chip.dataset.e = S.estado.replace(' ', '-'); document.body.dataset.estado = S.estado === 'pensando' ? 'pensando' : 'reposo'; et.textContent = S.estado === 'en espera' ? S.voz.activa ? 'Te escucho si dices «Bark»' : 'Listo' : S.etiqueta; sub.textContent = S.estado === 'en espera' && !S.voz.activa ? 'Escríbeme o toca el núcleo para hablar' : S.pista; orbe?.estado(S.estado); mic.classList.toggle('on', S.voz.activa); mic.disabled = S.voz.espera; mic.title = S.voz.activa ? 'Dejar de escuchar' : 'Hablar'; toca.setAttribute('aria-label', S.estado === 'hablando' ? 'Interrumpir a Bark' : 'Hablar con Bark'); };
  pinta.ocupado = () => { centro.classList.toggle('piensa', S.ocupado); crece(); if (S.ocupado) abajo(); };
  pinta.sub = () => { subT.textContent = S.sub?.usuario || ''; subB.textContent = S.sub?.bark || ''; };
  const enLive = si => { document.body.classList.toggle('live', si); if (si) b('voz', { activa: true }); else t.focus(); orbe?.mide(); };
  const teclas = e => { if (e.key === 'F11') { e.preventDefault(); enLive(!document.body.classList.contains('live')); } else if (e.ctrlKey && e.key.toLowerCase() === 'k') { e.preventDefault(); t.focus(); } else if (e.key === 'Escape' && $('cajon').hidden) { if (S.estado === 'hablando') b('interrumpe'); else if (document.body.classList.contains('live')) enLive(false); } };
  addEventListener('keydown', teclas);
  orbe = new Orbe(c); pinta.todo(); pinta.estado(); pinta.ocupado(); pinta.sub(); t.focus();
  return () => { removeEventListener('keydown', teclas); for (const k of lado.children) k.sale?.(); suelta(); document.body.classList.remove('principal', 'live'); delete document.body.dataset.estado; };
}

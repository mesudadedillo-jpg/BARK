/* Tocar, barra, tiempo y velocidad de un audio o un video, con las piezas de Bark en lugar de las del navegador. */
import { el, icono } from './ui.js';
import { desliza, llena } from './desliza.js';
export const reloj = ms => { const s = Math.floor(ms / 1000), h = Math.floor(s / 3600), z = n => String(n).padStart(2, '0'); return h ? `${h}:${z(Math.floor(s / 60) % 60)}:${z(s % 60)}` : `${Math.floor(s / 60)}:${z(s % 60)}`; };
const RITMOS = [1, 1.25, 1.5, 2];
/** `completa`: con doble clic el video se ve en toda la pantalla. `ritmo`: con botón de velocidad. */
export function mandos(v, { completa = true, ritmo = true } = {}) {
  const video = v.tagName === 'VIDEO', linea = desliza(el('input', { type: 'range', min: 0, max: 1000, value: 0, 'aria-label': 'Avance del ' + (video ? 'video' : 'audio') })), donde = el('span', {}, '0:00');
  const alterna = () => (v.paused ? v.play().catch(() => {}) : v.pause()), toca = el('button', { type: 'button', clase: 'ico', title: 'Reproducir', 'aria-label': 'Reproducir', on: { click: alterna } }, icono('tocar'));
  const r = ritmo && el('button', { type: 'button', clase: 'chip', title: 'Velocidad', 'aria-label': 'Velocidad 1×', on: { click: () => { v.playbackRate = RITMOS[(RITMOS.indexOf(v.playbackRate) + 1) % RITMOS.length]; } } }, '1×');
  const mueve = () => {
    if (!isFinite(v.duration) || !v.duration) return; if (document.activeElement !== linea || !v.paused) { linea.value = v.currentTime / v.duration * 1000; llena(linea); }
    const d = `${reloj(v.currentTime * 1000)} de ${reloj(v.duration * 1000)}`; if (donde.textContent !== d) donde.textContent = d;
  };
  linea.addEventListener('input', () => { if (v.duration) v.currentTime = v.duration * linea.value / 1000; });
  for (const [q, i, n] of [['play', 'pausa', 'Pausar'], ['pause', 'tocar', 'Reproducir']]) v.addEventListener(q, () => { toca.replaceChildren(icono(i)); toca.title = n; toca.setAttribute('aria-label', n); });
  for (const q of ['loadedmetadata', 'durationchange', 'timeupdate', 'seeked']) v.addEventListener(q, mueve);
  if (r) v.addEventListener('ratechange', () => { r.textContent = v.playbackRate + '×'; r.setAttribute('aria-label', `Velocidad ${v.playbackRate}×`); });
  if (video) { v.addEventListener('click', alterna); if (completa) v.addEventListener('dblclick', () => (document.fullscreenElement ? document.exitFullscreen() : v.requestFullscreen()).catch(() => {})); }
  return el('div', { clase: 'm-control' }, toca, linea, donde, r || null);
}

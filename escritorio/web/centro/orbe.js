/*
 * Reemplazo directo de escritorio/web/centro/orbe.js: misma clase Orbe, mismos métodos (nivel, estado, mide, fuera).
 * Copia junto a él CoreRenderer.js, CoreAnimation.js, VoiceAnalyzer.js y CoreController.js. bark.js no cambia.
 */
import './CoreRenderer.js';
import './CoreAnimation.js';
import './VoiceAnalyzer.js';
import './CoreController.js';

const BC = globalThis.BarkCore;
const ESTADO = { 'en espera': 'idle', escuchando: 'idle', pensando: 'thinking', hablando: 'speaking', suspendido: 'idle' };
/** audio_vivo.py publica decibeles (-52 a -12 → 0 a 1). Aquí vuelven a volumen y pasan por la curva del núcleo. */
const curva = (n) => n <= 0 ? 0 : Math.pow(Math.min(1, Math.max(0, (10 ** ((n * 40 - 52) / 20) - 0.005) / 0.179)), 1.1);

/** ¿Dibuja la tarjeta gráfica o el procesador? Sin tarjeta, en reposo se dibuja más espaciado para no gastar de más. */
function conTarjeta() { try { const g = document.createElement('canvas').getContext('webgl'), x = g?.getExtension('WEBGL_debug_renderer_info'), n = g ? g.getParameter(x ? x.UNMASKED_RENDERER_WEBGL : g.RENDERER) : ''; g?.getExtension('WEBGL_lose_context')?.loseContext(); return !!g && !/swiftshader|basic render|software|llvmpipe/i.test(n); } catch { return true; } }

export class Orbe {
  constructor(c) { this.nucleo = new BC.CoreController(c, { transparente: true, reposoFps: conTarjeta() ? 30 : 18, maxPixeles: 1100 }); window.barkNucleo = this.nucleo; }
  nivel(n) { this.nucleo.recibir({ level: curva(n) }); }
  estado(e) { this.nucleo.setState(ESTADO[e] || 'idle'); this.nucleo.escuchar(e === 'escuchando'); this.nucleo.lienzo.style.opacity = e === 'suspendido' ? 0.45 : 1; }
  mide() { /* se mide solo */ }
  fuera() { this.nucleo.destruir(); }
}

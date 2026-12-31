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

export class Orbe {
  constructor(c) { this.nucleo = new BC.CoreController(c, { transparente: true, reposoFps: 30, maxPixeles: 1100 }); window.barkNucleo = this.nucleo; }
  nivel(n) { this.nucleo.recibir({ level: curva(n) }); }
  estado(e) { this.nucleo.setState(ESTADO[e] || 'idle'); this.nucleo.escuchar(e === 'escuchando'); this.nucleo.lienzo.style.opacity = e === 'suspendido' ? 0.45 : 1; }
  mide() { /* se mide solo */ }
  fuera() { this.nucleo.destruir(); }
}

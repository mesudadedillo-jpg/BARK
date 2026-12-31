/*
 * VoiceAnalyzer.js: escucha la voz de Bark y la convierte en números de 0 a 1.
 *
 * Tres fuentes, en este orden de preferencia:
 *  1. Audio real por Web Audio API: un <audio>, un nodo, un archivo o la salida de otro módulo pasan por un AnalyserNode.
 *  2. Niveles que manda Python (cuando la voz suena fuera del navegador, como en Bark para PC).
 *  3. Simulación, solo si está hablando y no llega nada de lo anterior. `fuente` siempre dice cuál se está usando.
 *
 * El volumen NO dice qué palabra suena. Lo que sí se mide además del volumen son tres bandas: grave (cuerpo de la voz),
 * medio (vocales) y agudo (s, f, ch). Si tu motor de voz entrega los tiempos de cada palabra, dáselos a marcas().
 */
(function (g) {
  'use strict';
  const BC = g.BarkCore = g.BarkCore || {};
  const CERO = () => ({ nivel: 0, grave: 0, medio: 0, agudo: 0 });
  const tope = (x) => x < 0 ? 0 : x > 1 ? 1 : x;

  /** Volumen eficaz (RMS) de un bloque. Acepta el formato de getFloatTimeDomainData y el de getByteTimeDomainData. */
  function rms(datos) {
    const bytes = datos instanceof Uint8Array; let s = 0;
    for (let i = 0; i < datos.length; i++) { const x = bytes ? (datos[i] - 128) / 128 : datos[i]; s += x * x; }
    return Math.sqrt(s / (datos.length || 1));
  }

  class VoiceAnalyzer {
    constructor(op = {}) {
      this.op = { fft: 1024, silencio: 0.005, referencia: 0.20, minima: 0.06, sube: 0.012, baja: 0.045, vigencia: 0.35, ...op };
      this.ctx = op.contexto || null; this.analizador = null; this.nodo = null; this.conectados = new WeakMap();
      this.fuente = 'ninguna'; this.reloj = 0; this.tope = this.op.referencia; this.suave = CERO(); this.externo = null; this.simulado = null; this.cola = []; this.listaMarcas = [];
      this.alTerminar = null;
    }

    /* ---------------------------------------------------------------- 1. audio real */
    /** Los navegadores solo dejan encender el audio desde un toque: llama a esto dentro del clic. */
    async encender() {
      if (!this.ctx) this.ctx = new (g.AudioContext || g.webkitAudioContext)();
      if (!this.analizador) {
        const a = this.analizador = this.ctx.createAnalyser(); a.fftSize = this.op.fft; a.smoothingTimeConstant = 0.35; a.minDecibels = -85; a.maxDecibels = -22;
        this.bloque = a.getFloatTimeDomainData ? new Float32Array(a.fftSize) : new Uint8Array(a.fftSize); this.espectro = new Uint8Array(a.frequencyBinCount);
      }
      if (this.ctx.state !== 'running') await Promise.race([this.ctx.resume(), new Promise((r) => setTimeout(r, 500))]);
      if (this.ctx.state !== 'running') throw new Error('El navegador pide un toque antes de sonar');
      return this.ctx;
    }
    /** Conecta un nodo de Web Audio. Con sonar=false solo se mide, sin mandarlo a las bocinas. */
    conectarNodo(nodo, sonar = true) {
      this.nodo && this.nodo !== nodo && this.desconectar();
      this.nodo = nodo; nodo.connect(this.analizador); if (sonar) nodo.connect(this.ctx.destination);
      this.fuente = 'audio'; this._limpia();
    }
    /** Un <audio> o <video> de la página. */
    async conectarElemento(el, sonar = true) {
      await this.encender();
      let n = this.conectados.get(el); if (!n) this.conectados.set(el, n = this.ctx.createMediaElementSource(el));   // solo se puede crear una vez por elemento
      this.conectarNodo(n, sonar); this.elemento = el; this.inicio = this.ctx.currentTime;
      el.onended = () => { if (this.nodo === n) this._termino(); };
    }
    /** Reproduce un archivo ya descargado (ArrayBuffer de MP3, WAV, OGG…) y lo analiza mientras suena. */
    async reproducir(datos, vigente = () => true) {
      await this.encender();
      const b = await this.ctx.decodeAudioData(datos.slice(0)); if (!vigente()) return 0;      // lo callaron mientras se preparaba
      const n = this.ctx.createBufferSource(); n.buffer = b;
      this.conectarNodo(n); this.inicio = this.ctx.currentTime;
      n.onended = () => { if (this.nodo === n) this._termino(); };
      n.start(); return b.duration;
    }
    desconectar() {
      const n = this.nodo; this.nodo = null; if (this.elemento) { this.elemento.pause(); this.elemento = null; } if (n) { try { n.onended = null; n.stop && n.stop(); } catch { /* ya había parado */ } try { n.disconnect(); } catch { /* nada conectado */ } }
      this.fuente = 'ninguna'; this.externo = null; this.simulado = null; this.listaMarcas = []; this._limpia();
    }
    _limpia() { this.cola = []; this.tope = this.op.referencia; }
    _termino() { const f = this.alTerminar; this.desconectar(); f && f(); }

    /* ---------------------------------------------------------------- 2. niveles que manda otro programa */
    /** nivel de 0 a 1 (ya medido fuera). Las bandas son opcionales. */
    recibir(nivel, bandas) {
      const [grave = nivel, medio = nivel, agudo = 0] = bandas || [];
      this.externo = { nivel: tope(+nivel || 0), grave: tope(+grave || 0), medio: tope(+medio || 0), agudo: tope(+agudo || 0), cuando: this.reloj };
      if (this.fuente !== 'audio') this.fuente = 'niveles';
    }

    /* ---------------------------------------------------------------- 3. simulación */
    /** Sílabas al azar con pausas de frase: parecido a hablar, pero sin pretender que es audio. */
    simular() { this.fuente = 'simulada'; this.simulado = { resta: 0, dura: 0.15, pico: 0, silabas: 5 + Math.random() * 8 | 0, agudo: 0 }; }
    _simula(dt) {
      const s = this.simulado; s.resta -= dt;
      if (s.resta <= 0) {
        if (s.silabas-- <= 0) { s.silabas = 4 + Math.random() * 10 | 0; s.dura = 0.25 + Math.random() * 0.35; s.pico = 0; } else { s.dura = 0.10 + Math.random() * 0.14; s.pico = 0.45 + Math.random() * 0.55; }
        s.resta = s.dura; s.agudo = Math.random() < 0.3 ? Math.random() : 0;
      }
      const x = 1 - s.resta / s.dura, forma = Math.pow(Math.sin(Math.PI * Math.pow(x, 0.7)), 0.8) || 0, n = s.pico * (0.25 + 0.75 * forma);
      return { nivel: n, grave: n, medio: n * 0.8, agudo: s.agudo * (1 - x) * (s.pico ? 1 : 0) };
    }

    /* ---------------------------------------------------------------- tiempos de palabras (opcional) */
    /** marcas([{t: 0.12, d: 0.30, fuerza: 1}, …]) en segundos desde que empezó el audio. Refuerza el arranque de cada palabra. */
    marcas(lista) { this.listaMarcas = (lista || []).map((m) => ({ t: +m.t, d: +m.d || 0.2, fuerza: m.fuerza ?? 1 })).filter((m) => m.t >= 0).sort((a, b) => a.t - b.t); this.inicioMarcas = this._ahora(); }
    _ahora() { return this.fuente === 'audio' && this.ctx ? this.ctx.currentTime - (this.inicio || 0) : this.reloj; }
    _acento() {
      if (!this.listaMarcas.length) return 0;
      const t = this.fuente === 'audio' ? this._ahora() - this._retraso() : this.reloj - this.inicioMarcas; let a = 0;
      for (const m of this.listaMarcas) { if (m.t > t) break; const x = (t - m.t) / Math.min(0.18, m.d); if (x < 1) a = Math.max(a, (1 - x) * m.fuerza); }
      return a;
    }

    /* ---------------------------------------------------------------- lectura por cuadro */
    /** Lo que tarda el sonido en salir por la bocina (con audífonos Bluetooth puede pasar de 150 ms). */
    _retraso() { const c = this.ctx; return c ? Math.min(0.5, c.outputLatency || c.baseLatency || 0) : 0; }
    _mide() {
      const a = this.analizador, c = this.ctx;
      if (a.getFloatTimeDomainData) a.getFloatTimeDomainData(this.bloque); else a.getByteTimeDomainData(this.bloque);
      a.getByteFrequencyData(this.espectro);
      const hz = c.sampleRate / a.fftSize, banda = (d, h) => { let s = 0, n = 0; for (let i = Math.max(1, d / hz | 0); i <= h / hz && i < this.espectro.length; i++) { s += this.espectro[i]; n++; } return n ? s / n / 255 : 0; };
      return { ...this.normaliza(rms(this.bloque)), grave: banda(90, 420), medio: banda(420, 2600), agudo: tope(banda(4200, 9500) * 1.7) };
    }
    /** RMS a 0…1. La referencia se acomoda sola a lo más fuerte de los últimos segundos: una voz grabada bajito también mueve el núcleo. */
    normaliza(r) {
      const { silencio, minima } = this.op;
      this.tope = r > this.tope ? r : Math.max(minima, this.tope * 0.9985);
      return { nivel: Math.pow(tope((r - silencio) / (this.tope * 0.92 - silencio)), 1.1) };
    }

    /** Llamar una vez por cuadro. @returns {nivel, grave, medio, agudo} ya suavizados */
    leer(dt, hablando) {
      this.reloj += dt; let x = CERO();
      if (hablando) {
        if (this.fuente === 'audio' && this.analizador) {
          // El analizador va adelante de la bocina: se guarda lo medido y se usa cuando de verdad se oye.
          const t = this.ctx.currentTime, r = this._retraso(); this.cola.push([t, this._mide()]);
          while (this.cola.length > 1 && this.cola[1][0] <= t - r) this.cola.shift();
          x = this.cola[0][0] <= t - r + 0.001 ? this.cola[0][1] : x;
        } else if (this.fuente === 'niveles') { if (this.externo && this.reloj - this.externo.cuando < this.op.vigencia) x = this.externo; } else if (this.simulado) x = this._simula(dt);
        const a = this._acento(); if (a) x = { ...x, nivel: tope(x.nivel * (1 + 0.25 * a) + 0.06 * a) };
      }
      const s = this.suave, { sube, baja } = this.op;
      for (const k in s) s[k] = x[k] + (s[k] - x[k]) * Math.exp(-dt / (x[k] > s[k] ? sube : baja));
      return s;
    }
  }
  BC.VoiceAnalyzer = VoiceAnalyzer; BC.rms = rms;
  if (typeof module !== 'undefined') module.exports = BC;
})(typeof globalThis !== 'undefined' ? globalThis : window);

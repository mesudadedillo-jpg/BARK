/*
 * CoreController.js: junta las piezas. Lleva los tres estados, el ciclo de dibujo y la conexión con Python.
 *
 *   const nucleo = BarkCore.montar(document.querySelector('canvas'));
 *   setState('thinking');                 // función global, para cualquier módulo
 *   nucleo.hablar(datosDelAudio);         // reproduce, reacciona y al terminar regresa solo a 'idle'
 *   nucleo.conectar('ws://127.0.0.1:8765');
 */
(function (g) {
  'use strict';
  const BC = g.BarkCore = g.BarkCore || {};
  const SIN_NIVEL = 0.45;   // segundos hablando sin recibir audio antes de usar la simulación

  class CoreController extends EventTarget {
    constructor(lienzo, op = {}) {
      super();
      this.op = op; this.lienzo = lienzo;
      this.renderer = new BC.CoreRenderer(lienzo, op);
      const pide = g.matchMedia && g.matchMedia('(prefers-reduced-motion: reduce)');
      this.animacion = new BC.CoreAnimation({ calma: op.calma ?? !!(pide && pide.matches), pistas: this.renderer.G.pistas.length });
      pide && pide.addEventListener && op.calma === undefined && pide.addEventListener('change', (e) => { this.animacion.calma = e.matches; });
      this.voz = new BC.VoiceAnalyzer(op.voz);
      this.voz.alTerminar = () => this.setState('idle');
      this.estado = 'idle'; this.fps = 0; this.ms = 0; this._cuadros = []; this._lentos = 0; this.calidad = 1; this._desde = 0;
      this._cuadro = this._cuadro.bind(this);
      if (lienzo.style) lienzo.style.objectFit = 'contain';           // si le toca un hueco que no es cuadrado, se centra sin deformarse
      this._observar(); this.reanudar();
    }

    /* ---------------------------------------------------------------- estados */
    /** 'idle' | 'thinking' | 'speaking'. Devuelve false si no conoce el estado. */
    setState(estado) {
      if (!BC.ESTADOS.includes(estado)) { console.warn('[BARK] Estado desconocido:', estado); return false; }
      if (estado !== 'speaking') this._turno = (this._turno || 0) + 1;       // cancela un audio que se estuviera preparando
      if (estado !== 'idle') this.escuchar(false);
      if (estado === this.estado) return true;
      const antes = this.estado; this.estado = estado; this.animacion.fijar(estado); this._desde = this.voz.reloj;
      if (antes === 'speaking') this.voz.desconectar();
      this.dispatchEvent(Object.assign(new Event('estado'), { estado, antes }));
      return true;
    }
    /** Habla con audio real. datos: ArrayBuffer, <audio> o nodo de Web Audio. Sin datos, simula la voz. */
    async hablar(datos) {
      const turno = this._turno = (this._turno || 0) + 1;
      this.voz.desconectar();
      if (!datos) { this.setState('speaking'); this.voz.simular(); return; }
      try {
        if (datos instanceof ArrayBuffer) await this.voz.reproducir(datos, () => turno === this._turno);
        else if (typeof datos.play === 'function') { await this.voz.conectarElemento(datos); await datos.play(); } else { await this.voz.encender(); this.voz.conectarNodo(datos); }
      } catch (error) { console.warn('[BARK] No pude usar ese audio; sigo con la simulación.', error); if (turno === this._turno) { this.setState('speaking'); this.voz.simular(); } return; }
      if (turno === this._turno) this.setState('speaking');
    }
    callar() { this.setState('idle'); }
    /** Sigue en 'idle' (cyan), pero el núcleo se mueve un poco con la voz de la persona. Los niveles llegan por recibir({level}). */
    escuchar(si) { this.escuchando = !!si; this.animacion.escucha = si ? 0.6 : 0; }

    /* ---------------------------------------------------------------- mensajes de Python */
    /**
     * {"state": "idle" | "thinking" | "speaking"}
     * {"level": 0.62, "bands": [0.7, 0.5, 0.1]}      intensidad de la voz que suena fuera del navegador
     * {"listening": true}                            Bark está oyendo a la persona (sigue en cyan)
     * {"marks": [{"t": 0.0, "d": 0.31}, …]}          tiempos de cada palabra, si el motor de voz los da
     */
    recibir(mensaje) {
      let m = mensaje; if (typeof m === 'string') { try { m = JSON.parse(m); } catch { return false; } }
      if (!m || typeof m !== 'object') return false;
      let sirvio = false;
      if (m.state !== undefined) sirvio = this.setState(m.state);
      if (typeof m.listening === 'boolean') { if (m.listening) this.setState('idle'); this.escuchar(m.listening); sirvio = true; }
      if (typeof m.level === 'number' && isFinite(m.level) && (this.estado === 'speaking' || this.escuchando)) { this.voz.recibir(m.level, Array.isArray(m.bands) ? m.bands : null); sirvio = true; }
      if (Array.isArray(m.marks)) { this.voz.marcas(m.marks); sirvio = true; }
      return sirvio;
    }
    /** Se conecta y, si se cae, vuelve a intentar solo (de 0.5 a 8 segundos). Sin conexión, el núcleo queda en reposo. */
    conectar(url = 'ws://127.0.0.1:8765') {
      this.desconectar(); this._url = url; let espera = 500;
      const abre = () => {
        if (this._url !== url) return;
        let ws; try { ws = this._ws = new g.WebSocket(url); } catch (error) { console.warn('[BARK] No se puede abrir', url, error); return; }
        ws.onopen = () => { espera = 500; this._avisaConexion(true); };
        ws.onmessage = (e) => this.recibir(e.data);
        ws.onclose = () => { if (this._ws !== ws) return; this._avisaConexion(false); if (this.voz.fuente !== 'audio') this.setState('idle'); this._reintento = setTimeout(abre, espera); espera = Math.min(8000, espera * 2); };
      };
      abre();
    }
    desconectar() { clearTimeout(this._reintento); this._url = null; const w = this._ws; this._ws = null; w && w.close(); if (this.conectado) this._avisaConexion(false); }
    _avisaConexion(si) { this.conectado = si; this.dispatchEvent(Object.assign(new Event('conexion'), { conectado: si })); }

    /* ---------------------------------------------------------------- tamaño: siempre en pixeles reales */
    _observar() {
      const mide = (lado) => { this._lado = lado; clearTimeout(this._espera); const ya = () => this.renderer.medir(this._lado * this.calidad); this.renderer.lado ? (this._espera = setTimeout(ya, 90)) : ya(); };
      const a_mano = () => { const r = this.lienzo.getBoundingClientRect(); return Math.min(r.width, r.height) * (g.devicePixelRatio || 1); };
      this.renderer.preparar && mide(a_mano());
      if (!g.ResizeObserver) { g.addEventListener && g.addEventListener('resize', () => mide(a_mano())); return; }
      this._ro = new ResizeObserver(([e]) => { const p = e.devicePixelContentBoxSize && e.devicePixelContentBoxSize[0]; mide(p ? Math.min(p.inlineSize, p.blockSize) : a_mano()); });
      try { this._ro.observe(this.lienzo, { box: 'device-pixel-content-box' }); } catch { this._ro.observe(this.lienzo); }
    }

    /* ---------------------------------------------------------------- ciclo */
    reanudar() { if (!this._id) { this._antes = 0; this._id = g.requestAnimationFrame(this._cuadro); } }
    pausar() { g.cancelAnimationFrame(this._id); this._id = 0; }
    destruir() { this.pausar(); this.desconectar(); this.voz.desconectar(); this._ro && this._ro.disconnect(); clearTimeout(this._espera); }

    _cuadro(ahora) {
      this._id = g.requestAnimationFrame(this._cuadro);
      const dt = this._antes ? (ahora - this._antes) / 1000 : 1 / 60, lento = this.op.reposoFps;
      // Opcional, para cuidar la batería: en reposo casi nada se mueve y 30 cuadros se ven igual.
      if (lento && this.estado === 'idle' && this.animacion.v.paleta.idle > 0.99 && !this.renderer.cola.length && dt < 1 / lento - 0.004) return;
      this._antes = ahora;
      const hablando = this.estado === 'speaking', ini = g.performance.now();
      if (hablando && this.voz.fuente === 'ninguna' && this.voz.reloj - this._desde > SIN_NIVEL) this.voz.simular();
      this.renderer.dibujar(this.animacion.avanzar(dt, this.voz.leer(Math.min(dt, 0.1), hablando || this.escuchando)));
      this._vigila(dt, g.performance.now() - ini);
    }
    /** Mide la fluidez y, si el equipo no alcanza, quita primero adornos y solo al final un poco de resolución. */
    _vigila(dt, ms) {
      if (dt > 0.25 || this.renderer.cola.length) { this._cuadros.length = 0; return; }     // regresó de otra pestaña o se están preparando capas
      const l = this._cuadros; l.push(dt); this.ms += (ms - this.ms) * 0.05;
      let s = 0; for (const x of l) s += x; if (s < 1) return;
      this.fps = l.length / s; l.length = 0;
      this.dispatchEvent(Object.assign(new Event('fluidez'), { fps: this.fps, ms: this.ms }));
      this._lentos = this.fps < Math.min(42, (this.estado === 'idle' && this.op.reposoFps || 60) * 0.7) ? this._lentos + 1 : 0;
      if (this._lentos < 3 || this.op.calidadFija) return;
      this._lentos = 0;
      if (!this.renderer.ahorro) this.renderer.ahorro = true; else if (this.calidad > 0.7) { this.calidad = Math.max(0.7, this.calidad - 0.15); this.renderer.medir(this._lado * this.calidad); }
    }
  }

  BC.CoreController = CoreController;
  /** Pone el núcleo en un canvas y deja setState() disponible para los demás módulos. */
  BC.montar = (lienzo, op) => { const n = new CoreController(lienzo, op); BC.nucleo = n; g.setState = (e) => n.setState(e); return n; };
  /** Dibuja el logo quieto en un canvas chico (encabezado, ícono, favicon). */
  BC.logo = (lienzo, op = {}) => {
    const r = new BC.CoreRenderer(lienzo, op), a = new BC.CoreAnimation({ calma: true }), v = a.avanzar(0, { nivel: 0, agudo: 0 }); v.escala.nucleo = 0.25;
    if (op.estado) for (const x of BC.ESTADOS) v.paleta[x] = +(x === op.estado);
    r.medir(op.lado || lienzo.getBoundingClientRect().width * (g.devicePixelRatio || 1)); r.preparar(true); r.dibujar(v); return r;
  };
  if (typeof module !== 'undefined') module.exports = BC;
})(typeof globalThis !== 'undefined' ? globalThis : window);

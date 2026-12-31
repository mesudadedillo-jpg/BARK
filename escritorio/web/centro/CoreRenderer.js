/*
 * CoreRenderer.js: el dibujo del núcleo de BARK. Solo dibuja; no sabe de estados ni de audio.
 *
 * Cómo está hecho para que sea nítido y ligero a la vez:
 *  - Toda la geometría se describe una vez, en un círculo de radio 1, como trazos vectoriales ("M…C…A…Z").
 *    El mismo texto sirve para Canvas (Path2D), para un SVG y para un VectorDrawable de Android.
 *  - Cada pieza (anillos, hélices, circuitos) se dibuja una sola vez en su propia capa, al tamaño exacto en pixeles
 *    de la pantalla y con su resplandor (shadowBlur). En cada cuadro las capas solo se giran, escalan y suman.
 *    shadowBlur es lo más caro de Canvas: así nunca se calcula mientras el logo se mueve.
 *  - Hay una versión de cada capa por paleta. Mezclarlas sumando luz da un cambio de color continuo, sin saltos.
 */
(function (g) {
  'use strict';
  const BC = g.BarkCore = g.BarkCore || {};
  const TAU = Math.PI * 2, LADOS = 5, SECTOR = TAU / LADOS, grados = Math.PI / 180;

  /* ------------------------------------------------------------------ lo que se puede cambiar sin tocar el dibujo */
  BC.PALETAS = {
    idle:     { principal: [0, 207, 255],  segundo: [38, 116, 255], hondo: [9, 38, 98],  claro: [214, 248, 255] },
    thinking: { principal: [160, 32, 240], segundo: [98, 72, 255],  hondo: [40, 16, 104], claro: [236, 216, 255] },
    speaking: { principal: [0, 207, 255],  segundo: [38, 116, 255], hondo: [9, 38, 98],  claro: [214, 248, 255] },   // habla en su azul: lo distingue el movimiento
  };
  BC.GEOMETRIA = {
    margen: 0.84,                                   // qué parte del lienzo ocupa el logo; el resto es para el resplandor
    helice: { r0: 0.335, r1: 0.735, giro: 62, curva: 1.25, raiz: 0.034, vientre: 0.066, punta: 0.016 },
    nucleo: { reposo: 0.128, maximo: 0.225, camara: 0.245 },
    collar: { dentro: 0.262, fuera: 0.306 },
    circuitos: { dentro: 0.752, fuera: 0.858 },
    aro: { dentro: 0.876, fuera: 0.928 },
    marcas: { r: 0.948, cuantas: 100 },
    borde: 0.992,
  };

  /* ------------------------------------------------------------------ geometría */
  const f = (n) => +n.toFixed(4);
  const polar = (r, a) => [Math.sin(a) * r, -Math.cos(a) * r];      // a = 0 apunta hacia arriba y crece como el reloj
  const M = (p) => `M${f(p[0])},${f(p[1])}`, L = (p) => `L${f(p[0])},${f(p[1])}`;
  const A = (r, p, largo, sentido) => `A${f(r)},${f(r)} 0 ${largo ? 1 : 0} ${sentido ? 1 : 0} ${f(p[0])},${f(p[1])}`;
  const arco = (r, a0, a1) => M(polar(r, a0)) + A(r, polar(r, a1), Math.abs(a1 - a0) > Math.PI, a1 > a0);
  const circulo = (r, x = 0, y = 0) => `M${f(x + r)},${f(y)}A${f(r)},${f(r)} 0 1 1 ${f(x - r)},${f(y)}A${f(r)},${f(r)} 0 1 1 ${f(x + r)},${f(y)}Z`;
  const gajo = (r0, r1, a0, a1) => M(polar(r1, a0)) + A(r1, polar(r1, a1), a1 - a0 > Math.PI, true) + L(polar(r0, a1)) + A(r0, polar(r0, a0), a1 - a0 > Math.PI, false) + 'Z';
  /** Curva suave que pasa por todos los puntos (Catmull-Rom convertida a Bézier). */
  function curva(p) {
    let d = '';
    for (let i = 0; i < p.length - 1; i++) {
      const a = p[i - 1] || p[i], b = p[i], c = p[i + 1], e = p[i + 2] || c;
      d += `C${f(b[0] + (c[0] - a[0]) / 6)},${f(b[1] + (c[1] - a[1]) / 6)} ${f(c[0] - (e[0] - b[0]) / 6)},${f(c[1] - (e[1] - b[1]) / 6)} ${f(c[0])},${f(c[1])}`;
    }
    return d;
  }

  /** Un punto de la hélice: s va de la raíz (0) a la punta (1); lado va de -1 (filo de salida) a 1 (filo de ataque). */
  function enHelice(s, lado) {
    const h = BC.GEOMETRIA.helice;
    const centro = (t) => polar(h.r0 + (h.r1 - h.r0) * t, h.giro * grados * Math.pow(Math.max(0, t), h.curva));
    const p = centro(s), a = centro(Math.max(0, s - 0.01)), b = centro(s + 0.01), l = Math.hypot(b[0] - a[0], b[1] - a[1]);
    const ancho = h.raiz + (h.punta - h.raiz) * s + h.vientre * Math.pow(Math.sin(Math.PI * Math.pow(Math.min(1, Math.max(0, s)), 0.86)), 1.15);
    return [p[0] + (b[1] - a[1]) / l * ancho * lado, p[1] - (b[0] - a[0]) / l * ancho * lado];
  }
  const filo = (s0, s1, lado, n = 9) => Array.from({ length: n }, (_, i) => enHelice(s0 + (s1 - s0) * i / (n - 1), lado));
  /** Una placa de la hélice, con los cortes en diagonal. */
  function placa(s0, s1, sesgo0, sesgo1) {
    const ida = filo(s0 + sesgo0, s1 + sesgo1, 1), vuelta = filo(s1 - sesgo1, s0 - sesgo0, -1);
    return M(ida[0]) + curva(ida) + L(vuelta[0]) + curva(vuelta) + 'Z';
  }

  /** Pistas de circuito de un sector, en polares: [radio, grados]. Se repiten cinco veces. */
  function pistas() {
    const c = BC.GEOMETRIA.circuitos, e = (t) => c.dentro + (c.fuera - c.dentro) * t, h = BC.GEOMETRIA.helice;
    const l = [
      [[e(0), 3], [e(0.36), 3], [e(0.52), 6], [e(0.52), 17], [e(0.72), 20], [e(1), 20]],
      [[e(0), 8.5], [e(0.18), 8.5], [e(0.30), 11], [e(0.30), 26], [e(0.52), 29.5], [e(0.52), 41]],
      [[e(0.78), 2], [e(0.78), 13], [e(1), 16]],
      [[e(1), 26], [e(0.78), 29], [e(0.78), 47], [e(0.60), 50], [e(0.60), 58]],
      [[e(0), 33], [e(0.16), 33], [e(0.28), 36], [e(0.28), 52], [e(0.14), 55], [e(0), 55]],
      [[e(0), 61], [e(0.34), 61], [e(0.5), 64.5], [e(1), 64.5]],
    ].map((p) => ({ p, zona: 'fuera' }));
    // Dos pistas largas que suben entre hélice y hélice, con su misma curva: llevan la luz del núcleo a la orilla.
    for (const [des, hasta, brinco] of [[33, 1, 5], [41, 0.80, -5]]) {
      const p = [], n = 12;
      for (let i = 0; i <= n; i++) {
        const s = 0.03 + (hasta - 0.03) * i / n, salto = brinco * Math.min(1, Math.max(0, (s - 0.42) / 0.08));
        p.push([h.r0 + (h.r1 - h.r0) * s, des + salto + h.giro * Math.pow(s, h.curva)]);
      }
      l.push({ p, zona: 'entre' });
    }
    return l.map(({ p, zona }) => {
      let d = M(polar(p[0][0], p[0][1] * grados)); const puntos = [polar(p[0][0], p[0][1] * grados)];
      for (let i = 1; i < p.length; i++) {
        const [r, a] = p[i], [ra, aa] = p[i - 1], q = polar(r, a * grados);
        if (Math.abs(r - ra) < 1e-6) {
          d += A(r, q, false, a > aa);
          const pasos = Math.ceil(Math.abs(a - aa) / 3); for (let k = 1; k <= pasos; k++) puntos.push(polar(r, (aa + (a - aa) * k / pasos) * grados));
        } else { d += L(q); puntos.push(q); }
      }
      const largos = [0]; for (let i = 1; i < puntos.length; i++) largos.push(largos[i - 1] + Math.hypot(puntos[i][0] - puntos[i - 1][0], puntos[i][1] - puntos[i - 1][1]));
      return { d, zona, puntos, largos, largo: largos[largos.length - 1], ini: puntos[0], fin: puntos[puntos.length - 1] };
    });
  }

  function construir() {
    const G = BC.GEOMETRIA, h = G.helice, media = SECTOR / 2, hueco = 3.2 * grados;
    const cortes = [[0.0, 0.30, 0, 0.022], [0.335, 0.665, 0.022, 0.022], [0.70, 1, 0.022, 0.0]];
    const raiz = enHelice(0.13, 0);
    const marcas = { chicas: '', grandes: '' };
    for (let i = 0; i < G.marcas.cuantas; i++) {
      const a = i * TAU / G.marcas.cuantas, grande = i % 10 === 0, r = G.marcas.r;
      marcas[grande ? 'grandes' : 'chicas'] += M(polar(r, a)) + L(polar(r + (grande ? 0.021 : 0.010), a));
    }
    return {
      placas: cortes.map((c) => placa(...c)),
      silueta: placa(0, 1, 0, 0),
      filoVivo: M(enHelice(0.02, 1)) + curva(filo(0.02, 0.985, 1, 12)),
      filoTenue: M(enHelice(0.06, -1)) + curva(filo(0.06, 0.96, -1, 12)),
      nervio: M(enHelice(0.24, 0.12)) + curva(filo(0.24, 0.90, 0.12, 8)),
      costilla: M(enHelice(0.40, -0.42)) + curva(filo(0.40, 0.62, -0.42, 5)),
      juntas: [0.3175, 0.6825].map((s) => M(enHelice(s + 0.022, 0.86)) + L(enHelice(s - 0.022, -0.86))),
      puntosNervio: [0.24, 0.50, 0.90].map((s) => enHelice(s, 0.12)),
      rejillas: [0.76, 0.80, 0.84].map((s) => M(enHelice(s + 0.012, -0.16)) + L(enHelice(s - 0.012, -0.72))),
      raiz,
      pistas: pistas(),
      aro: gajo(G.aro.dentro, G.aro.fuera, -media + hueco, media - hueco),
      ranura: arco((G.aro.dentro + G.aro.fuera) / 2, -media + hueco * 3.1, media - hueco * 3.1),
      ranuraCorta: arco(G.aro.fuera - 0.010, -7 * grados, 7 * grados),
      pernos: [-media + hueco * 2, media - hueco * 2].map((a) => polar((G.aro.dentro + G.aro.fuera) / 2, a)),
      conector: gajo(G.aro.dentro + 0.012, G.aro.fuera - 0.012, media - hueco * 0.62, media + hueco * 0.62),
      marcas,
      borde: circulo(G.borde),
      corchetes: arco(G.borde, -11 * grados, 11 * grados),
      cejas: arco(G.borde + 0.017, -4.5 * grados, 4.5 * grados),
      collar: circulo(G.collar.fuera) + circulo(G.collar.dentro),
      muescas: gajo(G.collar.dentro + 0.010, G.collar.fuera - 0.010, -10 * grados, 10 * grados),
      guiaDentro: circulo(G.circuitos.dentro - 0.006),
    };
  }

  /* ------------------------------------------------------------------ colores */
  const rgba = (c, a = 1) => `rgba(${Math.round(c[0])},${Math.round(c[1])},${Math.round(c[2])},${a < 0 ? 0 : a > 1 ? 1 : +a.toFixed(4)})`;
  const mezcla = (a, b, t) => [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t];
  const NOMBRES = ['idle', 'thinking', 'speaking'];

  class CoreRenderer {
    /**
     * @param {HTMLCanvasElement} lienzo
     * @param {object} [op] transparente: sin fondo negro · detalle: 'auto' | 'completo' | 'medio' | 'icono' ·
     *   maxPixeles: tope del lado del lienzo · crearLienzo: (ancho, alto) => canvas · Trazo: clase Path2D
     */
    constructor(lienzo, op = {}) {
      this.lienzo = lienzo; this.op = { detalle: 'auto', maxPixeles: 1500, ...op };
      this.c = lienzo.getContext('2d', { alpha: !!op.transparente });
      this.crear = op.crearLienzo || ((w, h) => { const c = document.createElement('canvas'); c.width = w; c.height = h; return c; });
      this.Trazo = op.Trazo || g.Path2D;
      this.capas = null; this.cola = []; this.lado = 0; this.ahorro = false;
      this._geometria();
    }

    /** Vuelve a calcular la geometría (llámalo si cambias BarkCore.GEOMETRIA o BarkCore.PALETAS en vivo). */
    _geometria() {
      const G = this.G = construir(), t = (d) => new this.Trazo(d);
      this.T = {
        placas: G.placas.map(t), silueta: t(G.silueta), filoVivo: t(G.filoVivo), filoTenue: t(G.filoTenue), nervio: t(G.nervio), costilla: t(G.costilla),
        juntas: G.juntas.map(t), rejillas: G.rejillas.map(t), pistas: G.pistas.map((p) => t(p.d)), aro: t(G.aro), ranura: t(G.ranura), ranuraCorta: t(G.ranuraCorta), conector: t(G.conector),
        chicas: t(G.marcas.chicas), grandes: t(G.marcas.grandes), borde: t(G.borde), corchetes: t(G.corchetes), cejas: t(G.cejas), collar: t(G.collar), muescas: t(G.muescas), guia: t(G.guiaDentro),
      };
    }
    rehacer() { this._geometria(); const l = this.lado; this.lado = 0; this.medir(l); }

    /** Tamaño en pixeles reales de la pantalla (css × devicePixelRatio). El lienzo siempre es cuadrado: nunca se deforma. */
    medir(lado) {
      lado = Math.max(16, Math.min(this.op.maxPixeles, Math.round(lado)));
      if (lado === this.lado) return;
      this.lado = lado; this.lienzo.width = lado; this.lienzo.height = lado;
      this.R = lado / 2 * BC.GEOMETRIA.margen;
      const d = this.op.detalle;
      this.detalle = d !== 'auto' ? d : lado < 110 ? 'icono' : lado < 260 ? 'medio' : 'completo';
      if (this.detalle === 'icono') this.R = lado / 2 * 0.95;
      this._encolar();
    }

    /** Deja las capas en fila: se preparan de a una por cuadro para no congelar la pantalla. */
    _encolar() {
      const viejas = this.capas, nuevas = {}, cola = [];
      const pon = (clave, r, pinta, orden) => cola.push({ orden, haz: () => { nuevas[clave] = this._capa(r, pinta); } });
      if (this.detalle === 'icono') NOMBRES.forEach((n, i) => pon('icono_' + n, 1.04, (c, u) => this._icono(c, u, BC.PALETAS[n]), i));
      else {
        pon('metal_helices', 0.78, (c, u) => this._metalHelices(c, u), 0);
        pon('metal_aro', 0.96, (c, u) => this._metalAro(c, u), 1);
        pon('metal_collar', 0.34, (c, u) => this._metalCollar(c, u), 2);
        NOMBRES.forEach((n, i) => {
          const p = BC.PALETAS[n], o = 3 + i * 10;
          pon('helices_' + n, 0.86, (c, u) => this._luzHelices(c, u, p), o);
          pon('circuitos_' + n, 0.90, (c, u) => this._luzCircuitos(c, u, p), o + 1);
          pon('aro_' + n, 1.02, (c, u) => this._luzAro(c, u, p), o + 2);
          pon('borde_' + n, 1.12, (c, u) => this._luzBorde(c, u, p), o + 3);
          pon('marcas_' + n, 1.02, (c, u) => this._luzMarcas(c, u, p), o + 4);
          pon('collar_' + n, 0.38, (c, u) => this._luzCollar(c, u, p), o + 5);
        });
      }
      // Mientras tanto se siguen usando las capas anteriores, estiradas, para que cambiar de tamaño no parpadee.
      this.capas = viejas && viejas.detalle === this.detalle ? viejas : nuevas;
      nuevas.detalle = this.detalle; this._nuevas = nuevas;
      this.cola = cola.sort((a, b) => a.orden - b.orden);
    }
    /** Prepara la siguiente capa. Devuelve true mientras falten. */
    preparar(todas) {
      do { const t = this.cola.shift(); if (!t) break; t.haz(); } while (todas && this.cola.length);
      if (!this.cola.length && this._nuevas) { this.capas = this._nuevas; this._nuevas = null; }
      return this.cola.length > 0;
    }

    _capa(r, pinta) {
      const u = this.R, lado = Math.ceil(r * u) * 2 + 2, l = this.crear(lado, lado), c = l.getContext('2d');
      c.translate(lado / 2, lado / 2); c.scale(u, u); c.lineCap = 'round'; c.lineJoin = 'round';
      pinta(c, u);
      return { l, r: lado / 2 / u };
    }
    _cinco(c, pinta) { for (let k = 0; k < LADOS; k++) { c.save(); c.rotate(k * SECTOR); pinta(k); c.restore(); } }
    /** Grosor en unidades del logo, con un mínimo en pixeles para que una línea fina no se deshaga en pantallas chicas. */
    _g(u, grosor, minimo = 1) { return Math.max(grosor, minimo / u); }
    /** Línea de neón: resplandor ancho, color, y un hilo claro al centro. */
    _neon(c, u, t, col, claro, grosor, brillo = 1, halo = 0.05) {
      const gr = this._g(u, grosor);
      c.save();
      c.shadowColor = rgba(col, 0.9 * brillo); c.shadowBlur = halo * u; c.strokeStyle = rgba(col, brillo); c.lineWidth = gr; c.stroke(t);
      c.shadowBlur = halo * u * 0.35; c.stroke(t);
      c.shadowBlur = 0; c.strokeStyle = rgba(mezcla(col, claro, 0.75), 0.85 * brillo); c.lineWidth = Math.max(gr * 0.42, 0.7 / u); c.stroke(t);
      c.restore();
    }

    /* ---------- metal: no cambia con el color ---------- */
    _metalHelices(c, u) {
      const T = this.T, completo = this.detalle === 'completo';
      this._cinco(c, () => {
        c.save(); c.shadowColor = 'rgba(0,0,0,.9)'; c.shadowBlur = 0.03 * u; c.fillStyle = '#04070d'; c.fill(T.silueta); c.restore();
        T.placas.forEach((t, i) => {
          const s = [0.15, 0.5, 0.82][i], a = enHelice(s, 1), b = enHelice(s, -1), d = c.createLinearGradient(a[0], a[1], b[0], b[1]);
          d.addColorStop(0, '#46566f'); d.addColorStop(0.10, '#222d40'); d.addColorStop(0.44, '#121a28'); d.addColorStop(0.50, '#0b111c'); d.addColorStop(0.86, '#0e1623'); d.addColorStop(1, '#26324a');
          c.fillStyle = d; c.fill(t); c.strokeStyle = 'rgba(120,146,184,.34)'; c.lineWidth = this._g(u, 0.0022, 0.8); c.stroke(t);
        });
        if (completo) { c.strokeStyle = '#02040a'; c.lineWidth = this._g(u, 0.007); T.rejillas.forEach((t) => c.stroke(t)); }
        // Perno de la raíz: donde la hélice se une al collar.
        const [x, y] = this.G.raiz, d = c.createRadialGradient(x - 0.008, y - 0.010, 0.002, x, y, 0.032);
        d.addColorStop(0, '#61728f'); d.addColorStop(0.5, '#1c2638'); d.addColorStop(1, '#080d16');
        c.fillStyle = d; c.beginPath(); c.arc(x, y, 0.029, 0, TAU); c.fill(); c.strokeStyle = 'rgba(140,166,204,.45)'; c.lineWidth = this._g(u, 0.002, 0.8); c.stroke();
        c.fillStyle = '#03060c'; c.beginPath(); c.arc(x, y, 0.014, 0, TAU); c.fill();
      });
    }
    _metalAro(c, u) {
      const T = this.T, G = BC.GEOMETRIA.aro, d = c.createRadialGradient(0, 0, G.dentro, 0, 0, G.fuera);
      d.addColorStop(0, '#26324a'); d.addColorStop(0.14, '#131b2a'); d.addColorStop(0.5, '#090e18'); d.addColorStop(0.84, '#172133'); d.addColorStop(1, '#43536e');
      this._cinco(c, () => {
        c.fillStyle = d; c.fill(T.aro); c.strokeStyle = 'rgba(120,146,184,.30)'; c.lineWidth = this._g(u, 0.002, 0.8); c.stroke(T.aro);
        c.fillStyle = '#0d1422'; c.fill(T.conector); c.stroke(T.conector);
        this.G.pernos.forEach(([x, y]) => { c.fillStyle = '#35445e'; c.beginPath(); c.arc(x, y, 0.0085, 0, TAU); c.fill(); c.fillStyle = '#05080f'; c.beginPath(); c.arc(x, y, 0.0042, 0, TAU); c.fill(); });
      });
    }
    _metalCollar(c, u) {
      const G = BC.GEOMETRIA.collar, d = c.createRadialGradient(0, 0, G.dentro, 0, 0, G.fuera);
      d.addColorStop(0, '#05080f'); d.addColorStop(0.2, '#1a2437'); d.addColorStop(0.6, '#0b111c'); d.addColorStop(1, '#3c4b66');
      c.fillStyle = '#020409'; c.beginPath(); c.arc(0, 0, G.dentro + 0.004, 0, TAU); c.fill();
      c.fillStyle = d; c.fill(this.T.collar, 'evenodd'); c.strokeStyle = 'rgba(120,146,184,.35)'; c.lineWidth = this._g(u, 0.002, 0.8); c.stroke(this.T.collar);
      this._cinco(c, () => { c.fillStyle = '#04070d'; c.fill(this.T.muescas); });
    }

    /* ---------- luz: una versión por paleta ---------- */
    _luzHelices(c, u, p) {
      const T = this.T, completo = this.detalle === 'completo';
      this._cinco(c, () => {
        this._neon(c, u, T.filoVivo, p.principal, p.claro, 0.0088, 1, 0.055);
        c.strokeStyle = rgba(p.segundo, 0.55); c.lineWidth = this._g(u, 0.0034); c.stroke(T.filoTenue);
        T.juntas.forEach((t) => this._neon(c, u, t, p.principal, p.claro, 0.0052, 0.8, 0.035));
        if (completo) {
          c.strokeStyle = rgba(p.principal, 0.62); c.lineWidth = this._g(u, 0.0030); c.stroke(T.nervio);
          c.strokeStyle = rgba(p.segundo, 0.55); c.stroke(T.costilla);
          this.G.puntosNervio.forEach(([x, y]) => { c.save(); c.shadowColor = rgba(p.principal, 1); c.shadowBlur = 0.02 * u; c.fillStyle = rgba(p.claro, 0.9); c.beginPath(); c.arc(x, y, 0.0062, 0, TAU); c.fill(); c.restore(); });
        }
        const [x, y] = this.G.raiz; c.save(); c.shadowColor = rgba(p.principal, 1); c.shadowBlur = 0.03 * u; c.strokeStyle = rgba(p.principal, 0.95); c.lineWidth = this._g(u, 0.005); c.beginPath(); c.arc(x, y, 0.0175, 0, TAU); c.stroke(); c.restore();
      });
    }
    _luzCircuitos(c, u, p) {
      const completo = this.detalle === 'completo';
      this._cinco(c, () => {
        this.G.pistas.forEach((q, i) => {
          if (!completo && q.zona === 'fuera' && i % 2) return;
          c.save(); c.shadowColor = rgba(p.principal, 0.8); c.shadowBlur = 0.016 * u; c.strokeStyle = rgba(mezcla(p.segundo, p.principal, i % 3 === 0 ? 0.85 : 0.35), 0.78); c.lineWidth = this._g(u, 0.0036); c.stroke(this.T.pistas[i]); c.restore();
          for (const [k, [x, y]] of [q.ini, q.fin].entries()) {
            c.fillStyle = '#02040a'; c.beginPath(); c.arc(x, y, 0.0088, 0, TAU); c.fill();
            c.strokeStyle = rgba(p.principal, 0.95); c.lineWidth = this._g(u, 0.0034); c.stroke();
            if (k) { c.fillStyle = rgba(p.claro, 0.9); c.beginPath(); c.arc(x, y, 0.0034, 0, TAU); c.fill(); }
          }
        });
      });
      c.strokeStyle = rgba(p.segundo, 0.42); c.lineWidth = this._g(u, 0.0028); c.stroke(this.T.guia);
    }
    _luzAro(c, u, p) {
      const T = this.T;
      this._cinco(c, () => {
        this._neon(c, u, T.ranura, p.principal, p.claro, 0.0066, 0.95, 0.045);
        c.strokeStyle = rgba(p.claro, 0.75); c.lineWidth = this._g(u, 0.0030); c.stroke(T.ranuraCorta);
        c.save(); c.shadowColor = rgba(p.principal, 1); c.shadowBlur = 0.04 * u; c.fillStyle = rgba(p.principal, 0.85); c.fill(T.conector); c.restore();
      });
    }
    _luzBorde(c, u, p) {
      c.strokeStyle = rgba(p.segundo, 0.55); c.lineWidth = this._g(u, 0.0030); c.stroke(this.T.borde);
      this._cinco(c, () => { this._neon(c, u, this.T.corchetes, p.principal, p.claro, 0.0095, 0.95, 0.05); c.strokeStyle = rgba(p.principal, 0.8); c.lineWidth = this._g(u, 0.0036); c.stroke(this.T.cejas); });
    }
    _luzMarcas(c, u, p) {
      c.lineCap = 'butt';
      if (this.detalle === 'completo') { c.strokeStyle = rgba(p.segundo, 0.62); c.lineWidth = this._g(u, 0.0030); c.stroke(this.T.chicas); }
      c.strokeStyle = rgba(p.principal, 0.95); c.lineWidth = this._g(u, 0.0048); c.stroke(this.T.grandes);
    }
    _luzCollar(c, u, p) {
      const G = BC.GEOMETRIA.collar;
      this._cinco(c, () => { c.save(); c.shadowColor = rgba(p.principal, 1); c.shadowBlur = 0.03 * u; c.fillStyle = rgba(p.principal, 0.72); c.fill(this.T.muescas); c.restore(); });
      c.save(); c.shadowColor = rgba(p.principal, 1); c.shadowBlur = 0.035 * u; c.strokeStyle = rgba(p.principal, 0.9); c.lineWidth = this._g(u, 0.0048); c.beginPath(); c.arc(0, 0, G.dentro, 0, TAU); c.stroke(); c.restore();
    }
    /** El logo en chico: mismas cinco hélices y núcleo, sin detalles que a ese tamaño solo ensucian. */
    _icono(c, u, p) {
      c.fillStyle = '#000'; c.strokeStyle = rgba(p.principal, 1); c.lineWidth = 0.085; c.beginPath(); c.arc(0, 0, 0.945, 0, TAU); c.fill(); c.stroke();
      const d = c.createRadialGradient(0, 0, 0.3, 0, 0, 0.85); d.addColorStop(0, rgba(mezcla(p.principal, p.claro, 0.25))); d.addColorStop(1, rgba(mezcla(p.principal, p.segundo, 0.45)));
      this._cinco(c, () => { c.save(); c.scale(1.08, 1.08); c.fillStyle = d; c.strokeStyle = d; c.lineWidth = 0.062; c.fill(this.T.silueta); c.stroke(this.T.silueta); c.restore(); });
    }

    /* ------------------------------------------------------------------ un cuadro */
    /**
     * @param {object} v lo que calcula CoreAnimation:
     *   paleta {idle, thinking, speaking} que suman 1 · giro {borde, marcas, aro, helices, collar, iris} en radianes ·
     *   escala {nucleo 0…1, collar, helices, aro, borde} · brillo {nucleo, halo, circuitos, helices, aro} · pulsos [{pista, sector, t, fuerza}] · ondas [{r, a}]
     */
    dibujar(v) {
      const c = this.c, n = this.lado, m = n / 2, u = this.R;
      if (!n) return;
      if (this.cola.length) this.preparar();
      const k = this.capas, P = BC.PALETAS, w = v.paleta;
      const col = (q) => { const r = [0, 0, 0]; for (const x of NOMBRES) for (let i = 0; i < 3; i++) r[i] += P[x][q][i] * w[x]; return r; };
      const principal = col('principal'), segundo = col('segundo'), claro = col('claro'), hondo = col('hondo');
      c.setTransform(1, 0, 0, 1, 0, 0); c.globalAlpha = 1; c.globalCompositeOperation = 'source-over';
      if (this.op.transparente) c.clearRect(0, 0, n, n); else { c.fillStyle = '#000'; c.fillRect(0, 0, n, n); }

      const pega = (capa, giro, escala, alfa) => {
        if (!capa || alfa <= 0.003) return;
        const s = u * escala, cs = Math.cos(giro) * s, sn = Math.sin(giro) * s;
        c.setTransform(cs, sn, -sn, cs, m, m); c.globalAlpha = Math.min(1, alfa); c.drawImage(capa.l, -capa.r, -capa.r, capa.r * 2, capa.r * 2);
      };
      const metal = (cual, giro, escala) => { c.globalCompositeOperation = 'source-over'; pega(k['metal_' + cual], giro, escala, 1); };
      /** Suma la luz de cada paleta según su peso. Un brillo mayor a 1 se logra sumando la capa otra vez. */
      const luz = (cual, giro, escala, brillo) => {
        c.globalCompositeOperation = 'lighter';
        for (const x of NOMBRES) { let b = w[x] * brillo; const capa = k[cual + '_' + x]; pega(capa, giro, escala, b); if (b > 1 && !this.ahorro) pega(capa, giro, escala, b - 1); }
      };
      const G = BC.GEOMETRIA, gi = v.giro, e = v.escala, b = v.brillo, rn = G.nucleo.reposo + (G.nucleo.maximo - G.nucleo.reposo) * e.nucleo;

      if (this.detalle === 'icono') {
        luz('icono', gi.helices, 1, 0.9 + 0.1 * b.helices);
        c.setTransform(u, 0, 0, u, m, m); c.globalCompositeOperation = 'source-over'; c.globalAlpha = 1;
        c.fillStyle = rgba(claro); c.beginPath(); c.arc(0, 0, 0.20 + 0.10 * e.nucleo, 0, TAU); c.fill();
        return;
      }

      // Aire luminoso detrás de todo. Llega a cero antes de la orilla del lienzo: el fondo sigue siendo negro puro.
      c.setTransform(u, 0, 0, u, m, m); c.globalCompositeOperation = 'lighter'; c.globalAlpha = 1;
      const orilla = 1 / G.margen, aire = c.createRadialGradient(0, 0, 0.05, 0, 0, orilla * 0.985);
      aire.addColorStop(0, rgba(mezcla(hondo, principal, 0.4), 0.55 * b.halo)); aire.addColorStop(0.35, rgba(hondo, 0.42 * b.halo)); aire.addColorStop(0.7, rgba(hondo, 0.16 * b.halo)); aire.addColorStop(1, rgba(hondo, 0));
      c.fillStyle = aire; c.beginPath(); c.arc(0, 0, orilla * 0.985, 0, TAU); c.fill();

      metal('aro', gi.aro, e.aro); metal('helices', gi.helices, e.helices);
      luz('borde', gi.borde, e.borde, b.aro); luz('marcas', gi.marcas, e.borde, b.aro * 0.9); luz('aro', gi.aro, e.aro, b.aro);
      luz('circuitos', gi.helices, e.helices, b.circuitos); luz('helices', gi.helices, e.helices, b.helices);

      // Pulsos que corren por las pistas.
      if (v.pulsos.length) {
        c.globalCompositeOperation = 'lighter'; c.lineCap = 'round';
        for (const q of v.pulsos) {
          const pista = this.G.pistas[q.pista]; if (!pista) continue;
          const s = u * e.helices, a = gi.helices + q.sector * SECTOR, cs = Math.cos(a) * s, sn = Math.sin(a) * s;
          c.setTransform(cs, sn, -sn, cs, m, m);
          const cabeza = q.t * (pista.largo + 0.12), tramos = this.ahorro ? 2 : 5, paso = 0.12 / tramos;
          for (let i = 0; i < tramos; i++) {
            const b0 = this._en(pista, cabeza - paso * (i + 1)), b1 = this._en(pista, cabeza - paso * i); if (b0 === b1) continue;
            c.globalAlpha = q.fuerza * (1 - i / tramos) * 0.95; c.strokeStyle = rgba(i ? principal : claro); c.lineWidth = Math.max(0.0085 - i * 0.0009, 1.2 / u);
            c.beginPath(); c.moveTo(b0[0], b0[1]); c.lineTo(b1[0], b1[1]); c.stroke();
          }
          if (cabeza < pista.largo) {
            const [x, y] = this._en(pista, cabeza), d = c.createRadialGradient(x, y, 0, x, y, 0.034); d.addColorStop(0, rgba(claro, 0.9)); d.addColorStop(0.3, rgba(principal, 0.5)); d.addColorStop(1, rgba(principal, 0));
            c.globalAlpha = q.fuerza; c.fillStyle = d; c.beginPath(); c.arc(x, y, 0.034, 0, TAU); c.fill();
          }
        }
      }

      metal('collar', gi.collar, e.collar); luz('collar', gi.collar, e.collar, b.collar);
      this._nucleo(c, u, m, v, rn, { principal, segundo, claro, hondo });

      // Ondas de voz: salen del núcleo cuando empieza una sílaba fuerte.
      c.setTransform(u, 0, 0, u, m, m); c.globalCompositeOperation = 'lighter'; c.globalAlpha = 1;
      for (const o of v.ondas) { c.strokeStyle = rgba(principal, o.a); c.lineWidth = 0.012 + 0.03 * o.r; c.beginPath(); c.arc(0, 0, o.r, 0, TAU); c.stroke(); c.strokeStyle = rgba(claro, o.a * 0.8); c.lineWidth = this._g(u, 0.003); c.stroke(); }
    }

    _nucleo(c, u, m, v, rn, p) {
      const K = BC.GEOMETRIA.nucleo, camara = K.camara * v.escala.collar, b = v.brillo.nucleo, giro = v.giro.iris;
      c.setTransform(u, 0, 0, u, m, m); c.globalAlpha = 1;
      // Cámara oscura con las cinco hojas del iris, que se abren junto con el núcleo.
      c.globalCompositeOperation = 'source-over'; c.fillStyle = '#010206'; c.beginPath(); c.arc(0, 0, camara, 0, TAU); c.fill();
      c.globalCompositeOperation = 'lighter';
      const luzCamara = c.createRadialGradient(0, 0, rn * 0.8, 0, 0, camara); luzCamara.addColorStop(0, rgba(p.principal, Math.min(0.85, 0.42 * b))); luzCamara.addColorStop(1, rgba(p.hondo, 0.35 * b));
      c.fillStyle = luzCamara; c.beginPath(); c.arc(0, 0, camara, 0, TAU); c.fill();
      const abre = rn * 1.08, hoja = Math.sqrt(Math.max(0, camara * camara - abre * abre * 0.6545));   // 0.6545 = cos²(36°)
      c.strokeStyle = rgba(p.segundo, 0.9); c.lineWidth = this._g(u, 0.0044); c.beginPath();
      for (let i = 0; i < LADOS; i++) {
        const a = giro + i * SECTOR, [x, y] = polar(abre, a), medio = a + SECTOR / 2, dx = Math.cos(medio), dy = Math.sin(medio), corre = abre * Math.sin(SECTOR / 2);
        if (hoja + corre > 0.004) { c.moveTo(x, y); const [cx, cy] = polar(abre * Math.cos(SECTOR / 2), medio); c.lineTo(cx + dx * hoja, cy + dy * hoja); }
      }
      c.stroke();
      // El núcleo: un pentágono encendido desde adentro, con un filo claro y un segundo pentágono que gira al revés.
      const luz = c.createRadialGradient(0, 0, 0, 0, 0, rn * 1.08), q = Math.min(1.25, b);
      luz.addColorStop(0, rgba(mezcla(p.claro, [255, 255, 255], Math.min(1, b * 0.8)))); luz.addColorStop(0.14 + 0.10 * q, rgba(p.claro)); luz.addColorStop(0.34 + 0.16 * q, rgba(p.principal)); luz.addColorStop(0.80, rgba(mezcla(p.principal, p.hondo, 0.55))); luz.addColorStop(1, rgba(mezcla(p.principal, p.hondo, 0.35)));
      c.globalCompositeOperation = 'source-over'; this._penta(c, rn, giro); c.fillStyle = '#02040a'; c.fill(); c.fillStyle = luz; c.fill();
      c.globalAlpha = Math.min(1, 0.55 + 0.4 * b); c.strokeStyle = rgba(mezcla(p.principal, p.claro, 0.7)); c.lineWidth = this._g(u, 0.0064); c.stroke();
      this._penta(c, rn * 0.70, -giro * 0.6); c.globalAlpha = 0.5; c.strokeStyle = rgba(p.claro); c.lineWidth = this._g(u, 0.0026, 0.8); c.stroke(); c.globalAlpha = 1;
      // Resplandor que se derrama fuera del núcleo.
      c.globalCompositeOperation = 'lighter';
      const rh = rn * 2.5 + 0.10, halo = c.createRadialGradient(0, 0, 0, 0, 0, rh); halo.addColorStop(0, rgba(p.principal, 0)); halo.addColorStop(Math.min(0.6, rn * 0.75 / rh), rgba(p.principal, 0)); halo.addColorStop(Math.min(0.7, rn * 1.05 / rh), rgba(p.principal, Math.min(0.8, 0.40 * v.brillo.halo))); halo.addColorStop(0.78, rgba(p.principal, Math.min(0.3, 0.09 * v.brillo.halo))); halo.addColorStop(1, rgba(p.principal, 0));
      c.fillStyle = halo; c.beginPath(); c.arc(0, 0, rh, 0, TAU); c.fill();
    }
    /** Pentágono con las esquinas redondeadas. */
    _penta(c, r, giro) {
      const v = []; for (let i = 0; i < LADOS; i++) v.push(polar(r * 1.10, giro + i * SECTOR));
      c.beginPath(); c.moveTo((v[4][0] + v[0][0]) / 2, (v[4][1] + v[0][1]) / 2);
      for (let i = 0; i < LADOS; i++) { const q = v[(i + 1) % LADOS]; c.arcTo(v[i][0], v[i][1], (v[i][0] + q[0]) / 2, (v[i][1] + q[1]) / 2, r * 0.34); }
      c.closePath();
    }
    _en(pista, d) {
      const l = pista.largos, p = pista.puntos; if (d <= 0) return p[0]; if (d >= pista.largo) return p[p.length - 1];
      let i = 1; while (l[i] < d) i++; const t = (d - l[i - 1]) / (l[i] - l[i - 1] || 1);
      return [p[i - 1][0] + (p[i][0] - p[i - 1][0]) * t, p[i - 1][1] + (p[i][1] - p[i - 1][1]) * t];
    }
  }

  BC.CoreRenderer = CoreRenderer;
  BC.geometria = construir;
  BC.ESTADOS = NOMBRES;
  if (typeof module !== 'undefined') module.exports = BC;
})(typeof globalThis !== 'undefined' ? globalThis : window);

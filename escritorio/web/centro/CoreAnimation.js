/*
 * CoreAnimation.js: el movimiento. Recibe el estado y la intensidad de la voz, y devuelve qué dibujar en este cuadro.
 *
 * Todo depende del tiempo transcurrido (dt), no de cuántos cuadros hubo: se ve igual a 30, 60 o 120 por segundo.
 * Nada salta: cada valor persigue a su meta con una suavidad propia. Los anillos de afuera la persiguen más despacio
 * que el núcleo, así que la voz se siente como una onda que sale del centro y no como una vibración.
 */
(function (g) {
  'use strict';
  const BC = g.BarkCore = g.BarkCore || {};
  const TAU = Math.PI * 2;

  /** Velocidades en vueltas por minuto (negativo: al revés) y brillos de cada estado. */
  BC.MOVIMIENTO = {
    idle:     { giro: { borde: 0.35, marcas: -0.22, aro: 0.16, helices: 0.20, collar: -0.5, iris: 0.4 }, brillo: { nucleo: 0.80, halo: 0.62, circuitos: 0.52, helices: 0.88, aro: 0.80, collar: 0.80 } },
    thinking: { giro: { borde: 2.60, marcas: -1.8, aro: 0.90, helices: 1.10, collar: -4.5, iris: 5.0 }, brillo: { nucleo: 1.12, halo: 1.05, circuitos: 0.95, helices: 1.10, aro: 1.05, collar: 1.20 } },
    speaking: { giro: { borde: 0.90, marcas: -0.7, aro: 0.35, helices: 0.45, collar: -1.2, iris: 1.2 }, brillo: { nucleo: 0.92, halo: 0.75, circuitos: 0.72, helices: 0.95, aro: 0.88, collar: 0.95 } },
  };
  /** Cuánto crece cada pieza con la voz a tope, y en cuántos segundos la alcanza al subir y al bajar. */
  BC.VOZ = {
    nucleo:  { crece: 1.00, sube: 0.042, baja: 0.080 },
    collar:  { crece: 0.075, sube: 0.060, baja: 0.130 },
    helices: { crece: 0.030, sube: 0.075, baja: 0.220 },
    aro:     { crece: 0.034, sube: 0.110, baja: 0.280 },
    borde:   { crece: 0.050, sube: 0.150, baja: 0.340 },
  };
  BC.TRANSICION_VOZ = 0.14;  // al hablar, el azul entra casi con la primera sílaba, también en respuestas cortas
  BC.TRANSICION = 0.42;      // segundos: a los 0.42 lleva dos tercios del cambio de color; a los 1.3 ya terminó

  const hacia = (x, meta, dt, tau) => meta + (x - meta) * Math.exp(-dt / tau);
  const PIEZAS = ['borde', 'marcas', 'aro', 'helices', 'collar', 'iris'], BRILLOS = ['nucleo', 'halo', 'circuitos', 'helices', 'aro', 'collar'];

  class CoreAnimation {
    constructor(op = {}) {
      this.estado = 'idle'; this.calma = !!op.calma;             // calma: giros lentos y sin ondas, si el sistema pide menos animaciones. La voz se sigue viendo
      this.pistas = op.pistas || 8; this.azar = op.azar || Math.random;
      this.escucha = 0;                // de 0 a 1: cuánto se mueve en 'idle' con la voz de quien le habla a Bark
      this.t = 0; this.golpe = 0; this.antes = 0; this.ultimaOnda = -1; this.proximo = 0; this.agudo = 0;
      this.voz = { nucleo: 0, collar: 0, helices: 0, aro: 0, borde: 0 };
      // Variación lenta de la luz: tres ritmos que nunca coinciden, para que no se note un ciclo.
      this.fases = [0, 1, 2].map(() => this.azar() * TAU);
      const m = BC.MOVIMIENTO.idle;
      this.v = {
        paleta: { idle: 1, thinking: 0, speaking: 0 }, giro: { borde: 0, marcas: 0, aro: 0, helices: 0, collar: 0, iris: 0 }, escala: { nucleo: 0, collar: 1, helices: 1, aro: 1, borde: 1 },
        brillo: { ...m.brillo }, pulsos: [], ondas: [],
      };
      this.vel = { ...m.giro };
    }

    fijar(estado) { this.estado = estado; }

    /** @param voz {nivel, grave, medio, agudo} de 0 a 1 · @returns el cuadro para CoreRenderer.dibujar() */
    avanzar(dt, voz) {
      const real = Math.min(1, Math.max(0, dt)); dt = Math.min(0.1, real); this.t += dt;   // el color sí usa el tiempo real: en un equipo lento no se queda morado de más
      const v = this.v, e = this.estado, m = BC.MOVIMIENTO[e], hablando = e === 'speaking', T = hablando ? BC.TRANSICION_VOZ : BC.TRANSICION;

      // Color: los tres pesos siempre suman 1, así que la luz total no baja a la mitad del cambio.
      let suma = 0; for (const x of BC.ESTADOS) suma += v.paleta[x] = hacia(v.paleta[x], x === e ? 1 : 0, real, T);
      for (const x of BC.ESTADOS) { v.paleta[x] /= suma; if (v.paleta[x] < 0.002) v.paleta[x] = 0; }

      // Giro: cambia la velocidad y nunca el ángulo, por eso acelerar o frenar no da tirones.
      for (const x of PIEZAS) { this.vel[x] = hacia(this.vel[x], m.giro[x] * (this.calma ? 0.4 : 1), dt, 0.7); v.giro[x] = (v.giro[x] + this.vel[x] / 60 * TAU * dt) % TAU; }

      // La voz. Si no está hablando, la meta es cero y todo regresa suave a su lugar.
      const nivel = hablando ? voz.nivel : e === 'idle' ? voz.nivel * this.escucha : 0;
      for (const x in this.voz) { const q = BC.VOZ[x]; this.voz[x] = hacia(this.voz[x], nivel, dt, nivel > this.voz[x] ? q.sube : q.baja); }
      const z = this.voz, tope = this.calma ? 0.5 : 1;
      this.agudo = hacia(this.agudo, hablando ? voz.agudo : 0, dt, voz.agudo > this.agudo ? 0.02 : 0.09);

      // Respiración en reposo y al pensar: chiquita, y no periódica.
      const [f0, f1, f2] = this.fases, t = this.t;
      const lenta = (Math.sin(t * 0.9 + f0) + 0.6 * Math.sin(t * 0.53 + f1)) / 1.6, viva = (Math.sin(t * 5.3 + f0) + 0.8 * Math.sin(t * 8.9 + f1) + 0.6 * Math.sin(t * 3.1 + f2)) / 2.4;
      const respira = v.paleta.idle * (0.035 + 0.035 * lenta) + v.paleta.thinking * (0.20 + 0.055 * viva) + v.paleta.speaking * 0.05;
      v.escala.nucleo = Math.min(1, respira * tope + z.nucleo * BC.VOZ.nucleo.crece * 0.95);
      for (const x of ['collar', 'helices', 'aro', 'borde']) v.escala[x] = 1 + z[x] * BC.VOZ[x].crece * tope;

      for (const x of BRILLOS) this['b_' + x] = hacia(this['b_' + x] ?? v.brillo[x], m.brillo[x], dt, 0.35);
      v.brillo.nucleo = this.b_nucleo + 0.05 * v.paleta.thinking * viva + 0.40 * z.collar;       // la luz sigue a la voz un poco más suave que el tamaño: sin destellos
      v.brillo.halo = this.b_halo + 0.06 * v.paleta.thinking * viva + 1.05 * z.collar;
      v.brillo.circuitos = this.b_circuitos + 0.45 * z.collar + 0.75 * this.agudo;
      v.brillo.helices = this.b_helices + 0.55 * z.helices;
      v.brillo.aro = this.b_aro + 0.60 * z.aro;
      v.brillo.collar = this.b_collar + 0.70 * z.collar;

      this._pulsos(dt, nivel); this._ondas(dt, nivel, hablando);
      return v;
    }

    /** Luces que corren por los circuitos: de vez en cuando en reposo, seguidas al pensar, y con las sílabas al hablar. */
    _pulsos(dt, nivel) {
      const l = this.v.pulsos;
      for (let i = l.length - 1; i >= 0; i--) { l[i].t += dt * l[i].vel; if (l[i].t >= 1) l.splice(i, 1); }
      this.proximo -= dt * (this.calma ? 0.4 : 1);
      const e = this.estado, tope = e === 'thinking' ? 22 : e === 'speaking' ? 16 : 3;
      if (this.proximo > 0 || l.length >= tope || (e === 'speaking' && nivel < 0.12)) return;
      const cada = e === 'thinking' ? 0.075 : e === 'speaking' ? 0.13 : 1.5;
      this.proximo = cada * (0.5 + this.azar());
      // Las dos últimas pistas son las largas que nacen junto al núcleo.
      const larga = this.azar() < (e === 'idle' ? 0.7 : 0.45), pista = larga ? this.pistas - 1 - (this.azar() * 2 | 0) : this.azar() * (this.pistas - 2) | 0;
      l.push({ pista, sector: this.azar() * 5 | 0, t: 0, vel: (e === 'idle' ? 0.45 : e === 'thinking' ? 1.15 : 1.4) * (0.8 + 0.5 * this.azar()), fuerza: e === 'idle' ? 0.55 : e === 'thinking' ? 1 : 0.55 + 0.45 * nivel });
    }

    /** Una onda por cada arranque de sílaba: se detecta cuando la voz sube de golpe, no cada cierto tiempo. */
    _ondas(dt, nivel, hablando) {
      const l = this.v.ondas;
      for (let i = l.length - 1; i >= 0; i--) { const o = l[i]; o.edad += dt / 0.85; if (o.edad >= 1) { l.splice(i, 1); continue; } o.r = 0.25 + 0.74 * (1 - Math.pow(1 - o.edad, 1.8)); o.a = o.fuerza * Math.pow(1 - o.edad, 1.6) * Math.min(1, o.edad * 8); }
      this.golpe = hacia(this.golpe, nivel, dt, 0.16);
      if (hablando && !this.calma && nivel > 0.45 && nivel - this.golpe > 0.24 && this.t - this.ultimaOnda > 0.26 && l.length < 3) { this.ultimaOnda = this.t; l.push({ edad: 0, r: 0.25, a: 0, fuerza: 0.10 + 0.22 * nivel }); }
    }
  }
  BC.CoreAnimation = CoreAnimation;
  if (typeof module !== 'undefined') module.exports = BC;
})(typeof globalThis !== 'undefined' ? globalThis : window);

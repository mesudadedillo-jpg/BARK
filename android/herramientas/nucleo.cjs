// Saca del logo animado (CoreRenderer.js) las formas que dibuja la app: node herramientas/nucleo.cjs ruta/CoreRenderer.js app/src/main/assets/nucleo.json
const fs = require('fs'), path = require('path'); const [, , de, a] = process.argv;
require(path.resolve(de)); const BC = globalThis.BarkCore, r = new BC.CoreRenderer({ getContext: () => ({}) }, { Trazo: class { } }), G = r.G, f = n => +n.toFixed(4);
const H = BC.GEOMETRIA.helice, polar = (r, a) => [Math.sin(a) * r, -Math.cos(a) * r], centro = t => polar(H.r0 + (H.r1 - H.r0) * t, H.giro * Math.PI / 180 * Math.pow(Math.max(0, t), H.curva));
const orilla = (s, lado) => { const p = centro(s), a = centro(Math.max(0, s - 0.01)), b = centro(s + 0.01), l = Math.hypot(b[0] - a[0], b[1] - a[1]), w = (H.raiz + (H.punta - H.raiz) * s + H.vientre * Math.pow(Math.sin(Math.PI * Math.pow(s, 0.86)), 1.15)) * lado; return [p[0] + (b[1] - a[1]) / l * w, p[1] - (b[0] - a[0]) / l * w].map(f); };
const sal = {}; for (const k of ['placas', 'silueta', 'filoVivo', 'filoTenue', 'nervio', 'costilla', 'juntas', 'rejillas', 'aro', 'ranura', 'ranuraCorta', 'conector', 'collar', 'muescas', 'corchetes', 'cejas']) sal[k] = G[k];
sal.chicas = G.marcas.chicas; sal.grandes = G.marcas.grandes; sal.guia = G.guiaDentro; sal.borde = G.borde; for (const k of ['puntosNervio', 'pernos']) sal[k] = G[k].map(p => p.map(f)); sal.raiz = G.raiz.map(f);
sal.brillos = [0.15, 0.5, 0.82].map(s => [...orilla(s, 1), ...orilla(s, -1)]); // de dónde a dónde va el metal de cada placa
sal.pistas = G.pistas.map(p => ({ d: p.d, zona: p.zona, puntos: p.puntos.flat().map(f), largos: p.largos.map(f) }));
fs.writeFileSync(a, JSON.stringify(sal)); console.log(Object.keys(sal).length, 'formas,', fs.statSync(a).size, 'bytes');

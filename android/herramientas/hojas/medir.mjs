// Cuántas hojas recorta bien js/recorte.js: las cuatro esquinas a menos de 2 % de su lugar.  node medir.mjs carpeta
import fs from 'fs';
import { buscarHoja } from '../../app/src/main/assets/documentos/js/recorte.js';
const d = process.argv[2], L = JSON.parse(fs.readFileSync(d + '/lista.json')), c = v => Math.min(1, Math.max(0, v)); let bien = 0, enganos = 0, ms = 0;
for (const x of L) {
  const f = { data: fs.readFileSync(`${d}/${x.n}.rgba`), width: x.w, height: x.h }, t = performance.now(), r = buscarHoja(f); ms += performance.now() - t; let e = 1e9;
  for (let g = 0; g < 4; g++) e = Math.min(e, Math.max(...r.p.map(([a, b], i) => Math.hypot(a - c(x.q[(i + g) % 4][0]), b - c(x.q[(i + g) % 4][1])))));
  if (e < .02) bien++; else { if (r.seguro) enganos++; console.log(x.n.padEnd(40), (e * 100).toFixed(1) + '%', r.seguro ? 'SIN AVISAR' : 'avisa'); }
}
console.log(`${bien} de ${L.length} bien, ${enganos} mal sin avisar, ${Math.round(ms / L.length)} ms por foto`);

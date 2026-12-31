/* Comparar dos textos y arreglar las faltas de uno, sin el editor. Lo usan el editor y la ventana de Bark encima. */
import { corrector } from './revisor.js';
/** Corrige lo que es seguro y cuenta lo que hay que preguntar: {t, n, dudas}. */
export async function arreglar(texto) { const c = await corrector(); let n = 0, dudas = 0; const t = texto.split('\n').map(l => { let r = l; for (const f of [...c.revisar(l)].reverse()) { const op = f.op; if (!op.length) { dudas++; continue; } if (f.tipo === 'palabra' && op.length > 1 && !(op[0].normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase() === f.mal.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase()) && f.mal.length < 5) { dudas++; continue; } r = r.slice(0, f.a) + op[0] + r.slice(f.b); n++; } return r; }).join('\n'); return { t, n, dudas }; }
/** [[desde, hasta, texto nuevo]] a nivel de palabra. */
export function cambios(a, b) { const o = []; let i = 0; for (const [q, t] of diferencias(a, b)) { if (q === '=') i += t.length; else if (q === '-') { const u = o.at(-1); if (u && u[1] === i) u[1] = i + t.length; else o.push([i, i + t.length, '']); i += t.length; } else { const u = o.at(-1); if (u && u[1] === i) u[2] += t; else o.push([i, i, t]); } } return o; }
/** [['='|'-'|'+', texto]] */
export function diferencias(a, b) {
  const p = s => s.match(/\s+|[\p{L}\p{N}]+|[^\s\p{L}\p{N}]/gu) || [], A = p(a), B = p(b), n = A.length, m = B.length; if (n * m > 4e6) return [['-', a], ['+', b]];
  const T = new Uint32Array((n + 1) * (m + 1)), W = m + 1; for (let i = n - 1; i >= 0; i--) for (let j = m - 1; j >= 0; j--) T[i * W + j] = A[i] === B[j] ? T[(i + 1) * W + j + 1] + 1 : Math.max(T[(i + 1) * W + j], T[i * W + j + 1]);
  const o = [], pon = (q, t) => { if (o.at(-1)?.[0] === q) o.at(-1)[1] += t; else o.push([q, t]); }; let i = 0, j = 0; while (i < n && j < m) if (A[i] === B[j]) { pon('=', A[i++]); j++; } else if (T[(i + 1) * W + j] >= T[i * W + j + 1]) pon('-', A[i++]); else pon('+', B[j++]); while (i < n) pon('-', A[i++]); while (j < m) pon('+', B[j++]); return o;
}

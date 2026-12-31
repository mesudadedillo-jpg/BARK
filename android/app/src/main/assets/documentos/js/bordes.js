/* Las esquinas para arrastrar pueden quedar junto a la orilla del teléfono, donde Android entiende «atrás».
   Aquí se le avisa qué pedacitos son de una esquina, para que ahí el dedo mueva la esquina. */
import { decir } from './puente.js';
let pide = 0, antes = '';
function mide() { pide = 0; const l = []; for (const a of document.querySelectorAll('.asa,.asa-g')) { const r = a.getBoundingClientRect(); if (r.width && r.bottom > 0 && r.top < innerHeight && (r.left < 40 || r.right > innerWidth - 40)) l.push([r.left < 40 ? 0 : r.left - 6, r.top - 4, r.right > innerWidth - 40 ? innerWidth : r.right + 6, r.bottom + 4].map(Math.round)); } const t = JSON.stringify(l.slice(0, 8)); if (t !== antes) { antes = t; decir('bordes', { l: l.slice(0, 8) }); } }
const toca = () => { pide ||= requestAnimationFrame(mide); };
new MutationObserver(() => { if (antes.length > 2 || document.querySelector('.asa,.asa-g')) toca(); }).observe(document.body, { childList: true, subtree: true, attributes: true, attributeFilter: ['style', 'class', 'hidden'] }); addEventListener('scroll', () => { if (antes.length > 2 || document.querySelector('.asa,.asa-g')) toca(); }, true);

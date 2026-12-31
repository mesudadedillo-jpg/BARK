/* La barra para arrastrar de la guía (n-desliza): una línea fina que se llena hasta donde va el mando. */
/** Pinta la parte llena. Hay que llamarla cuando el valor cambia desde el código; al arrastrar se llama sola. */
export const llena = r => { r.style.setProperty('--p', (+r.max > +r.min ? (r.value - r.min) / (r.max - r.min) * 100 : 0) + '%'); return r; };
export const desliza = r => { r.classList.add('n-desliza'); r.addEventListener('input', () => llena(r)); return llena(r); };

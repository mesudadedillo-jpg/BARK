/* Los WebView anteriores a Chrome 128 miden lo que está dentro de una hoja reducida (zoom de CSS) en las medidas de la hoja y no en las de la pantalla.
   Aquí se emparejan con los nuevos: así arrastrar, recortar y acomodar hojas sale igual en todos los teléfonos. */
if (!('currentCSSZoom' in Element.prototype)) {
  const zoom = n => { let k = 1; for (let e = n?.nodeType === 1 ? n : n?.parentElement; e; e = e.parentElement) { const z = e.style?.zoom; if (z) k *= parseFloat(z) || 1; } return k; }, por = (r, k) => new DOMRect(r.left * k, r.top * k, r.width * k, r.height * k);
  for (const [C, de] of [[Element, x => x], [Range, r => r.startContainer]]) { const uno = C.prototype.getBoundingClientRect, todos = C.prototype.getClientRects; C.prototype.getBoundingClientRect = function () { const r = uno.call(this), k = zoom(de(this)); return k === 1 ? r : por(r, k); }; C.prototype.getClientRects = function () { const l = todos.call(this), k = zoom(de(this)); return k === 1 ? l : [...l].map(r => por(r, k)); }; }
}

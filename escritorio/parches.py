"""Cambios chicos a las piezas compartidas con Android, para que en la PC digan y hagan lo que toca.

Se aplican al servir la página: los archivos de android/ no se tocan. tests/test_editor_web.py revisa que cada uno
siga encontrando su texto, así que si Android cambia esa línea la prueba avisa en vez de fallar en silencio.
"""

from __future__ import annotations

PARCHES: dict[str, list[tuple[str, str]]] = {
    "index.html": [
        ('<html lang="es-MX">', '<html lang="es-MX" translate="no">'),  # Edge ofrecía traducir los documentos
        ('<link rel="stylesheet" href="estilo.css">', '<link rel="stylesheet" href="estilo.css"><link rel="stylesheet" href="escritorio.css"><link rel="stylesheet" href="tema.css"><link rel="stylesheet" href="estilo/variables.css"><link rel="stylesheet" href="estilo/piezas.css"><link rel="stylesheet" href="estilo/placas.css"><meta name="theme-color" content="#000000"><link rel="icon" href="bark.svg?v=2">'),
        ("<title>Bark: documentos</title>", "<title>Bark</title><meta name=\"google\" content=\"notranslate\">"),
        ('<header id="cab">', '<div id="caido" hidden>Bark se cerró. Vuelve a abrir el editor; tu trabajo quedó respaldado.</div>\n<header id="cab">'),
        ('<button id="b-mas" class="ic" aria-label="Más opciones" hidden></button>', '<button id="b-mas" class="ic" aria-label="Más opciones" hidden></button>\n  <button id="b-ver" class="ic" aria-label="Ver sin barras" hidden></button>\n  <button id="b-lado" class="ic" aria-label="Pedirle a Bark"></button>'),
        ('<nav id="modos" hidden></nav>', '<nav id="modos" hidden></nav>\n<nav id="pestanas-c" role="tablist" hidden></nav>\n<div id="cinta" hidden></div>'),
        ('<div id="velo" hidden></div>', '<aside id="lado" hidden aria-label="Bark"></aside>\n<footer id="estado-pc" hidden></footer>\n<div id="flota" hidden></div>\n<div id="suelta" hidden><b>Suéltalo para abrirlo</b></div>\n<div id="velo" hidden></div>'),
        ('<script type="module" src="js/app.js"></script>', '<script type="module" src="js/app.js"></script>\n<script type="module" src="js/escritorio.js"></script>'),
    ],
    "js/app.js": [
        # La IA de la propia PC no manda nada fuera: no hace falta preguntar.
        ("if (await preguntar(`¿Mandar el documento a ${i.nombre}?`", "if (!i.local && await preguntar(`¿Mandar el documento a ${i.nombre}?`"),
        ("const M = 90000,", "const M = i.local ? 24000 : 90000,"),
        ("Sale de tu teléfono solo esta vez.", "Sale de tu PC solo esta vez."),
        ("Para resumir o preguntar uso Gemini u otra IA con tu clave. Lo demás funciona sin ella.", "Para resumir o preguntar uso Ollama, que trabaja sin internet en tu PC, o Gemini con tu clave. Lo demás funciona sin IA."),
        ("tostada('Elige los demás: mantén presionado uno y toca los otros.', 4000)", "tostada('Elige los demás con Ctrl y clic.', 4000)"),
        ("'También puedes tocar un archivo en WhatsApp, Drive o tu gestor y elegir Bark en «Abrir con».'", "'Arrastra aquí un archivo, o dale clic derecho en el Explorador y elige Abrir con › Bark.'"),
        ("'Foto a PDF derecho'", "'Con la cámara'"),
        ("g('imagen', 'Fotos a PDF', 'Desde tu galería',", "g('imagen', 'Imagen a PDF', 'Recorta, aplana y mejora',"),
        ("...(v.tipo === 'pptx' ? [el('button', { clase: 'pres'", "...(v.presentar ? [el('button', { clase: 'pres'"),
        # Sin tope de tamaño: un texto enorme se abre por partes y se junta al guardar.
        ("{ if (bytes.length > 4e6) throw new Error(`Es un texto muy grande (${peso(bytes.length)}). Aquí abro hasta 4 MB.`); v = new VTexto(bytes, this, ext); }", "v = new (bytes.length > 8e6 ? window.BarkPartes : window.BarkTexto || VTexto)(bytes, this, ext);"),
        ("bytes.length > 3e7 ? null : bytes", "bytes.length > 2e9 ? null : bytes"),
        # El respaldo de un archivo grande tarda más: se hace, pero no cada doce segundos.
        ("|| this.guardando) return; try { const b = await this.vista.bytes(); if (b.length > 40e6 || !this.sucio) return;", "|| this.guardando) return; if (this.doc.tam > 40e6 && performance.now() - (this._ub ?? -1e9) < 9e4) { clearTimeout(this.tb); this.tb = setTimeout(() => this.borrador(), 3e4); return; } this._ub = performance.now(); try { const b = await this.vista.bytes(); if (!this.sucio) return;"),
        # Lo que no es documento (código, imágenes, audio, zip…) lo abre la parte de escritorio.
        ("const b = d.bytes || await leerArchivo(d.id); let ext = detectar(b, (d.ext || '').toLowerCase()), bytes = b",
         "const b = d.bytes || (d.medio ? new Uint8Array() : await leerArchivo(d.id)); const otra = await window.barkOtra?.(b, d); if (otra) { this.limpia(); this.vista = otra.vista; this.doc = otra.doc; decir('documento', { hay: true }); this.cabeza(); await this.modo('editar'); return; } let ext = detectar(b, (d.ext || '').toLowerCase()), bytes = b"),
    ],
    "js/revisor.js": [
        ("if (await preguntar(`¿Mandar el texto a ${ia.nombre}?`", "if (!ia.local && await preguntar(`¿Mandar el texto a ${ia.nombre}?`"),
        ("k + x[2].length > 14000", "k + x[2].length > (ia.local ? 5000 : 14000)"),
        ("sale de tu teléfono el texto", "sale de tu PC el texto"),
        ("if (orto.idioma(p?.textContent || '') === 'en') return;", ""),
        # Con teclado se escribe más rápido que en el teléfono: si se espera, la palabra ya es otra.
        ("setTimeout(() => this.alEscribir(e))", "this.alEscribir(e)"),
        ("const b = orto.automatica(m[1]);", "const b = orto.idioma(p?.textContent || '') === 'en' ? window.barkIngles?.(m[1], orto) : orto.automatica(m[1]);"),
    ],
    # En una pantalla grande la diapositiva cabe completa y un PDF no se abre gigante.
    "js/zoom.js": [("const k = Math.min(1.6, (this.c.clientWidth - margen) / ancho);",
                    "const q = this.c.className === 'mesa' && this.d.querySelector('.dia'), k = Math.min(q ? 4 : document.body.classList.contains('viendo') ? 1.35 : 1.2, (this.c.clientWidth - margen) / ancho, q ? (this.c.clientHeight - 14) / (parseFloat(q.style.height) * 4 / 3) : 9);")],
    # Al mirar un archivo no se cambia nada: el aviso es para cuando ya se está editando.
    "js/imprimir.js": [("if (!localStorage.getItem('pista-hoja'))", "if (!document.body.classList.contains('viendo') && !localStorage.getItem('pista-hoja'))")],
    # Los íconos de la guía de estilo, en lugar de los del teléfono.
    "js/ui.js": [("export function icono(n) {", "import { ICONOS } from './iconos.js';\nObject.assign(T, ICONOS);\nexport function icono(n) {"),
                 # Los avisos de falla llevan el corte rojo: son los que dicen lo que explicó `mensaje`.
                 ("let rt; export function tostada(t, ms = 3200, accion) { const e = $('tostada');", "let rt, fallo; export function tostada(t, ms = 3200, accion, mal = t === fallo) { const e = $('tostada'); e.classList.toggle('falla', !!mal);"),
                 ("export const mensaje = e => { const m = e?.message || String(e); return ", "export const mensaje = e => { const m = e?.message || String(e); return fallo = ")],
    "js/ortografia.js": [
        # El idioma se puede fijar a mano; en automático se decide por párrafo.
        ("idioma(t) { let a = 0, b = 0;", "idioma(t) { if (this.fijo) return this.fijo; let a = 0, b = 0;"),
        ("if (idioma === 'es') for (const [e, c, por] of REGLAS)", "for (const [e, c, por] of idioma === 'es' ? [...REGLAS, ...(window.BARK_REGLAS_ES || [])] : window.BARK_REGLAS_EN || [])"),
    ],
    # La IA de la propia PC no manda nada fuera.
    "js/estudio.js": [("if (await preguntar(`¿Mandar tus apuntes a ${ia.nombre}?`", "if (!ia.local && await preguntar(`¿Mandar tus apuntes a ${ia.nombre}?`")],
    # Las letras que vienen como imagen: párrafo y palabras de cada renglón, texto invisible de escáner y parches propios.
    "js/ocr.js": [("lineas: l.map(({ parr, ...x }) => x)", "lineas: l.map(({ parr, ...x }) => x), hondo: 1"),
                  ("base: x.baseline ?", "pal: (x.words || []).map(w => ({ t: w.text, x: w.bbox.x0, y: w.bbox.y0, w: w.bbox.x1 - w.bbox.x0, h: w.bbox.y1 - w.bbox.y0, c: w.confidence })), base: x.baseline ?")],
    # Sin tope: ZIP de más de 4 GB (ZIP64) y todo lo que quepa en la memoria de la PC.
    "js/dibujo.js": [
        ("case 'cloud': case 'cloudCallout': { let s = ''; for (const [x, y, q] of [[.05, .3, .42], [.2, .05, .4], [.45, .02, .38], [.6, .2, .4], [.5, .5, .4], [.2, .5, .45]]) s += elipse(w * q, h * q * 1.2, w * x, h * y); return s; }",
         "case 'cloud': case 'cloudCallout': { let s = `M${w * .0903} ${h * .3326}`; for (const [a, b, g, x, y] of [[.1563, .2127, 0, .3242, .1204], [.1234, .1682, 0, .5198, .0794], [.1010, .1376, 0, .6906, .0574], [.1124, .1527, 0, .8870, .1291], [.1234, .1684, 0, .9680, .3579], [.1568, .2134, 0, .8658, .6991], [.1339, .1821, 0, .6610, .8522], [.1563, .2133, 0, .3815, .9089], [.1787, .2441, 0, .1344, .8211], [.1009, .1370, 0, .0489, .5914], [.1006, .1376, 0, .0894, .3358]]) s += `A${w * a} ${h * b} 0 ${g} 1 ${w * x} ${h * y}`; s += 'Z'; if (n === 'cloudCallout') { const X = w * (.5 + a('adj1', -.20833)), Y = h * (.5 + a('adj2', .625)), dx = X - w / 2, dy = Y - h / 2, L = Math.hypot(dx, dy) || 1, b = Math.min(.94, Math.hypot(w * .45 * dx / L, h * .45 * dy / L) / L); let t = 1, u = 0; for (const r of [m * .0278, m * .0556, m * .0833]) { if (u) t -= (u + r) * 1.12 / L; if (u && t - r / L < b) break; s += elipse(2 * r, 2 * r, w / 2 + dx * t - r, h / 2 + dy * t - r); u = r; } } return s; }"),
    ],
    "js/pptx.js": [
        ("grafica(this.pq.xml(q), w, h, c.tema, c.mapa)", "grafica(this.pq.xml(q), w, h, c.tema, c.mapa, 18)"),
    ],
    "js/v_hoja.js": [
        ("d.textContent = w > 20 ? '####' : ''; else d.textContent = t;", "d.textContent = w > 20 ? '####' : ''; else { d.textContent = t; if (typeof v === 'number' && t) { const pt = +(/font-size:([\\d.]+)pt/.exec(css) || [0, 11])[1], z = pt * (unidad === 'pt' ? 1 : PX), n = (t.match(/\\d/g) || []).length, sobra = (n * .507 + (t.length - n) * .33) * z - w + (unidad === 'pt' ? 4 : 6); if (sobra > 0) d.style.letterSpacing = (-sobra / t.length).toFixed(2) + unidad; } }"),
    ],
    "js/zip.js": [
        ("const locales = [], centro = []; let pos = 0;", "const locales = [], centro = [], iguales = []; let pos = 0;"),
        ("locales.push(l, comp); centro.push(c);", "if (!e.datos && comp.length > 65536) iguales.push([pos + l.length, comp.byteOffset, comp.length, comp.buffer]); locales.push(l, comp); centro.push(c);"),
        ("for (const x of [...locales, ...centro, fin]) { r.set(x, p); p += x.length; }", "for (const x of [...locales, ...centro, fin]) { r.set(x, p); p += x.length; } r.iguales = iguales;"),
        ("const LIMITE = 700e6;", "const LIMITE = Infinity;"),
        ("const n = d.getUint16(f + 10, true); let p = d.getUint32(f + 16, true), total = 0;", "let n = d.getUint16(f + 10, true), p = d.getUint32(f + 16, true), total = 0;"),
        ("if (n === 0xFFFF || p === 0xFFFFFFFF) throw new Error('El archivo es demasiado grande para abrirlo aquí.');", "if (n === 0xFFFF || p === 0xFFFFFFFF) { const q = f >= 20 && d.getUint32(f - 20, true) === 0x07064b50 ? Number(d.getBigUint64(f - 12, true)) : -1; if (q < 0 || q + 56 > u.length || d.getUint32(q, true) !== 0x06064b50) throw new Error('El archivo está dañado: su índice está cortado. No lo modifiqué.'); n = Number(d.getBigUint64(q + 32, true)); p = Number(d.getBigUint64(q + 48, true)); }"),
        ("const banderas = d.getUint16(p + 8, true)", "let banderas = d.getUint16(p + 8, true)"),
        ("const ln = d.getUint16(p + 28, true)", "let ln = d.getUint16(p + 28, true)"),
        ("if (banderas & 1) throw", "if (tc === 0xFFFFFFFF || tam === 0xFFFFFFFF || pos === 0xFFFFFFFF) { let x = p - lc - le; const z = x + le; while (x + 4 <= z) { const t = d.getUint16(x, true), m = d.getUint16(x + 2, true); if (t === 1) { let y = x + 4; const lee = () => { const v = Number(d.getBigUint64(y, true)); y += 8; return v; }; if (tam === 0xFFFFFFFF) tam = lee(); if (tc === 0xFFFFFFFF) tc = lee(); if (pos === 0xFFFFFFFF) pos = lee(); break; } x += 4 + m; } }\n      if (banderas & 1) throw"),
        ("const c = new Uint8Array(46 + nb.length), g = dv(c);", "const lejos = pos >= 0xFFFFFFFF, c = new Uint8Array(46 + nb.length + (lejos ? 12 : 0)), g = dv(c); if (lejos) { const k = 46 + nb.length; g.setUint16(30, 12, true); g.setUint16(k, 1, true); g.setUint16(k + 2, 8, true); g.setBigUint64(k + 4, BigInt(pos), true); }"),
        ("g.setUint32(42, pos, true)", "g.setUint32(42, lejos ? 0xFFFFFFFF : pos, true)"),
        ("d.setUint16(8, centro.length, true); d.setUint16(10, centro.length, true); d.setUint32(12, tc, true); d.setUint32(16, pos, true);", "const enorme = pos >= 0xFFFFFFFF || centro.length >= 0xFFFF; d.setUint16(8, enorme ? 0xFFFF : centro.length, true); d.setUint16(10, enorme ? 0xFFFF : centro.length, true); d.setUint32(12, tc, true); d.setUint32(16, enorme ? 0xFFFFFFFF : pos, true); if (enorme) { const z = new Uint8Array(76), q = dv(z), N = BigInt; q.setUint32(0, 0x06064b50, true); q.setBigUint64(4, 44n, true); q.setUint16(12, 45, true); q.setUint16(14, 45, true); q.setBigUint64(24, N(centro.length), true); q.setBigUint64(32, N(centro.length), true); q.setBigUint64(40, N(tc), true); q.setBigUint64(48, N(pos), true); q.setUint32(56, 0x07064b50, true); q.setBigUint64(64, N(pos + tc), true); q.setUint32(72, 1, true); centro.push(z); }"),
        ("const r = new Uint8Array(pos + tc + 22); let p = 0;", "const r = new Uint8Array(pos + tc + 22 + (enorme ? 76 : 0)); let p = 0;"),
    ],
    "js/pdf.js": [
        ("if (t > 150e6 ||", "if (t > 1e9 ||"),
        ("b.z = Math.max(...b.ks.map(k => R.T[k]?.z ?? 0));", "b.z = Math.max(...b.ks.map(k => R.T[k]?.z ?? 0)); b.oculta = b.ks.length > 0 && b.ks.every(k => R.T[k]?.tr === 3);"),
        ("m: q.ctm, z: q.z, clip: q.clip })", "m: q.ctm, z: q.z, clip: q.clip, ...window.barkFoto4?.(xo, q, F) })"),
        ("const im = x.ext === 'png' ? await d.embedPng(x.bytes) : await d.embedJpg(x.bytes); p.drawImage(im,", "const im = x.ext === 'png' ? await d.embedPng(x.bytes) : await d.embedJpg(x.bytes); if (x.tapa) { await im.embed(); d.context.lookup(im.ref)?.dict?.set(L().PDFName.of('BkTapa'), L().PDFBool.True); } p.drawImage(im,"),
        ("TJ\\nET\\nQ\\n`); px += w; a = b;", "TJ\\nET\\nQ\\n`); if (x.estilos[s].u) S.push(`q\\n${u.est}\\n${[co, se, -se, co, x.x + px * co - py * se, x.y + px * se + py * co].map(num).join(' ')} cm\\n0 ${num(-u.tam * .14)} ${num(w)} ${num(u.tam * .055)} re f\\nQ\\n`); px += w; a = b;"),
    ],
    "js/toca_pdf.js": [("otra: s.otra, sz: s.sz, color: s.color }))", "otra: s.otra, sz: s.sz, color: s.color, u: s.u }))"),
                       ("figs: /[^\\s]/.test(t) &&", "figs: op.figs ? op.figs : /[^\\s]/.test(t) &&")],
}

#: Palabras de teléfono que la persona leería en pantalla.
PALABRAS = [("este teléfono", "esta PC"), ("tu teléfono", "tu PC"), ("del teléfono", "de tu PC"), ("el teléfono", "la PC"), ("De tu galería", "De tu PC"),
            ("Elegir de la galería", "Elegir de la PC"), ("t: 'Galería'", "t: 'Elegir'"), ("En tu galería o navegador mantén presionada la imagen y toca «Copiar».", "En tu navegador da clic derecho en la imagen y elige «Copiar imagen»."),
            ("Pasa el dedo sobre", "Arrastra sobre"), ("con el dedo", "con el mouse")]


def aplicar(nombre: str, texto: str) -> str:
    for viejo, nuevo in PARCHES.get(nombre, ()):
        texto = texto.replace(viejo, nuevo)
    if nombre.endswith(".js"):
        for viejo, nuevo in PALABRAS:
            texto = texto.replace(viejo, nuevo)
    return texto

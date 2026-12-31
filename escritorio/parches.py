"""Cambios chicos a las piezas compartidas con Android, para que en la PC digan y hagan lo que toca.

Se aplican al servir la página: los archivos de android/ no se tocan. tests/test_editor_web.py revisa que cada uno
siga encontrando su texto, así que si Android cambia esa línea la prueba avisa en vez de fallar en silencio.
"""

from __future__ import annotations

PARCHES: dict[str, list[tuple[str, str]]] = {
    "index.html": [
        ('<html lang="es-MX">', '<html lang="es-MX" translate="no">'),  # Edge ofrecía traducir los documentos
        ('<link rel="stylesheet" href="estilo.css">', '<link rel="stylesheet" href="estilo.css"><link rel="stylesheet" href="escritorio.css"><link rel="stylesheet" href="tema.css"><meta name="theme-color" content="#05070D"><link rel="icon" href="bark.svg">'),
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
        ("v = new VTexto(bytes, this, ext);", "v = new (window.BarkTexto || VTexto)(bytes, this, ext);"),
        ("if (bytes.length > 4e6) throw new Error(`Es un texto muy grande (${peso(bytes.length)}). Aquí abro hasta 4 MB.`)", "if (bytes.length > 25e6) throw new Error(`Es un texto muy grande (${peso(bytes.length)}). Aquí abro hasta 25 MB.`)"),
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
    "js/ui.js": [("export function icono(n) {", "Object.assign(T, { puntero: 'M12 15a3 3 0 100-6 3 3 0 000 6zM12 3v2M12 19v2M3 12h2M19 12h2', goma: 'M8 20h12M5 15l9-10 6 6-8 9H9zM10 10l6 6', cuadricula: 'M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z', sube: 'M12 19V5M6 11l6-6 6 6', baja: 'M12 5v14M6 13l6 6 6-6', filtro: 'M12 3l2.4 6.6L21 12l-6.6 2.4L12 21l-2.4-6.6L3 12l6.6-2.4z', ojo: 'M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12zM12 15a3 3 0 100-6 3 3 0 000 6z', lapiz: 'M4 20l1-4L16 5l3 3L8 19zM14 7l3 3', pantalla: 'M4 9V4h5M15 4h5v5M20 15v5h-5M9 20H4v-5', acercar: 'M11 18a7 7 0 100-14 7 7 0 000 14zM20 20l-4-4M8 11h6M11 8v6', alejar: 'M11 18a7 7 0 100-14 7 7 0 000 14zM20 20l-4-4M8 11h6' });\nexport function icono(n) {")],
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
    "js/pdf.js": [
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

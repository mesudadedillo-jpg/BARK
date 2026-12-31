"""Cambios chicos a las piezas compartidas con Android, para que en la PC digan y hagan lo que toca.

Se aplican al servir la página: los archivos de android/ no se tocan. tests/test_editor_web.py revisa que cada uno
siga encontrando su texto, así que si Android cambia esa línea la prueba avisa en vez de fallar en silencio.
"""

from __future__ import annotations

PARCHES: dict[str, list[tuple[str, str]]] = {
    "js/app.js": [
        # La IA de la propia PC no manda nada fuera: no hace falta preguntar.
        ("if (await preguntar(`¿Mandar el documento a ${i.nombre}?`", "if (!i.local && await preguntar(`¿Mandar el documento a ${i.nombre}?`"),
        ("const M = 90000,", "const M = i.local ? 24000 : 90000,"),
        ("Sale de tu teléfono solo esta vez.", "Sale de tu PC solo esta vez."),
        ("Para resumir o preguntar uso Gemini u otra IA con tu clave. Lo demás funciona sin ella.", "Para resumir o preguntar uso Ollama, que trabaja sin internet en tu PC, o Gemini con tu clave. Lo demás funciona sin IA."),
        ("tostada('Elige los demás: mantén presionado uno y toca los otros.', 4000)", "tostada('Elige los demás con Ctrl y clic.', 4000)"),
        ("'También puedes tocar un archivo en WhatsApp, Drive o tu gestor y elegir Bark en «Abrir con».'", "'Arrastra aquí un archivo, o dale clic derecho en el Explorador y elige Abrir con › Bark.'"),
        ("'Foto a PDF derecho'", "'Foto o cámara a PDF'"),
        ("'Desde tu galería'", "'Elige varias'"),
        # Lo que no es documento (código, imágenes, audio, zip…) lo abre la parte de escritorio.
        ("const b = d.bytes || await leerArchivo(d.id); let ext = detectar(b, (d.ext || '').toLowerCase()), bytes = b",
         "const b = d.bytes || (d.medio ? new Uint8Array() : await leerArchivo(d.id)); const otra = await window.barkOtra?.(b, d); if (otra) { this.limpia(); this.vista = otra.vista; this.doc = otra.doc; decir('documento', { hay: true }); this.cabeza(); await this.modo('editar'); return; } let ext = detectar(b, (d.ext || '').toLowerCase()), bytes = b"),
    ],
    "js/revisor.js": [
        ("if (await preguntar(`¿Mandar el texto a ${ia.nombre}?`", "if (!ia.local && await preguntar(`¿Mandar el texto a ${ia.nombre}?`"),
        ("k + x[2].length > 14000", "k + x[2].length > (ia.local ? 5000 : 14000)"),
        ("sale de tu teléfono el texto", "sale de tu PC el texto"),
        ("if (orto.idioma(p?.textContent || '') === 'en') return;", "if (orto.idioma(p?.textContent || '') === 'en') return window.barkIngles?.(this, n, m, orto);"),
    ],
    "js/ortografia.js": [
        # El idioma se puede fijar a mano; en automático se decide por párrafo.
        ("idioma(t) { let a = 0, b = 0;", "idioma(t) { if (this.fijo) return this.fijo; let a = 0, b = 0;"),
    ],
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

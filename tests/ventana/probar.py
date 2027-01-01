"""Prueba el escritorio de Bark de verdad: levanta el servidor y usa las páginas con Edge, como lo haría una persona.

    python tests/ventana/probar.py [salida]

No la corre unittest: necesita `playwright` y un navegador instalado. La usa .github/workflows/pc.yml en Windows.
"""

from __future__ import annotations

import math
import os
import re
import shutil
import sys
import tempfile
import time
import traceback
from pathlib import Path

RAIZ = Path(__file__).resolve().parents[2]
SALIDA = Path(sys.argv[1] if len(sys.argv) > 1 else "salida").resolve()
SALIDA.mkdir(parents=True, exist_ok=True)
CASA = Path(tempfile.mkdtemp(prefix="bark_prueba_"))
os.environ.update(BARK_SIN_VENTANA="1", BARK_DATOS_ESCRITORIO=str(CASA / "datos"), BARK_DOCUMENTOS=str(CASA / "Documentos"))
sys.path.insert(0, str(RAIZ))
os.chdir(CASA)

from playwright.sync_api import sync_playwright  # noqa: E402

from escritorio import centro, dialogos, ia_texto  # noqa: E402
from escritorio.__main__ import crear  # noqa: E402
from escritorio.servidor import direccion_media  # noqa: E402
from nucleo import actualizador, spotify  # noqa: E402

MUESTRAS = CASA / "muestras"
shutil.copytree(RAIZ / "android/app/src/androidTest/assets/documentos", MUESTRAS)
ELIGE: list[str] = []
dialogos.elegir = lambda mimes=None, varios=False, propio=None: list(ELIGE)
dialogos.guardar_como = lambda nombre, carpeta="": str(CASA / "Documentos" / nombre)
COPIADOS: list[str] = []
dialogos.copiar_archivo = lambda ruta: COPIADOS.append(ruta) or True


CORTADAS = """(() => { const mal = [], papel = '.dia,.escrito,.pag,.hoja,.rejilla,.v-hoja,.v-codigo,.sp-clip,.muestras i,.port-v';
  for (const e of document.querySelectorAll('body *')) {
    const n = [...e.childNodes].filter(x => x.nodeType === 3 && x.data.trim()); if (!n.length || e.closest(papel) || !e.checkVisibility({ opacityProperty: true, visibilityProperty: true })) continue;
    const q = document.createRange(); q.selectNodeContents(e); const r = q.getBoundingClientRect(); if (!r.width) continue; const quien = (e.className?.baseVal ?? e.className ?? '') || e.tagName, t = e.textContent.trim().slice(0, 40);
    for (let a = e, k = 0; a && a !== document.body && k < 4; a = a.parentElement, k++) { const s = getComputedStyle(a), b = a.getBoundingClientRect(); if (/auto|scroll/.test(s.overflowX + s.overflowY)) break;
      if (s.textOverflow === 'ellipsis') break; const corta = s.overflowX === 'hidden' || s.overflowX === 'clip', caja = a.matches('button,.chip,.k,.c-pieza,.e-carta,.b1,.b2');
      if ((corta || caja) && (r.right > b.right + 1.5 || r.left < b.left - 1.5 || r.bottom > b.bottom + 2.5 || r.top < b.top - 2.5)) { mal.push(quien + ': ' + t); break; } }
  } return mal; })()"""


class Editor:
    def __init__(self, navegador, servidor):
        self.s = servidor
        self.ctx = navegador.new_context(viewport={"width": 1320, "height": 860}, locale="es-MX")
        self.p = self.ctx.new_page()
        self.errores: list[str] = []
        self.p.on("pageerror", lambda e: self.errores.append(str(e.stack or e)[:700]))
        self.p.on("console", lambda m: self.errores.append(m.text[:500]) if m.type == "error" and not re.search(r"ERR_|Image too small|Line cannot be recognized", m.text) else None)
        self.v = servidor.ventana()
        self.v.avisar("inicio")
        self.p.goto(servidor.direccion(self.v))
        self.espera("window.barkPc && document.querySelector('.tarjetas')", timeout=20000)

    def espera(self, codigo, arg=None, timeout=15000):
        """Como wait_for_function, que aquí no sirve porque las páginas no permiten eval."""
        fin = time.monotonic() + timeout / 1000
        while time.monotonic() < fin:
            try:
                if self.p.evaluate(codigo, arg):
                    return
            except Exception as error:
                if "null" not in str(error) and "undefined" not in str(error):
                    raise
            self.p.wait_for_timeout(80)
        raise AssertionError(f"no pasó en {timeout / 1000:.0f} s: {codigo[:160]}")

    def js(self, codigo, arg=None):
        return self.p.evaluate(codigo, arg)

    def foto(self, nombre):
        self.p.wait_for_timeout(350)
        if not nombre.startswith("MAL"):
            self.cortadas(nombre)
        self.p.screenshot(path=str(SALIDA / f"{nombre}.png"))

    def con_zoom(self, nombre, ancho=1093, alto=560, escala=1.25):
        """La misma ventana en una laptop de 1366 × 768 al 125 %, y qué letras quedaron cortadas o se salen."""
        c = self.ctx.new_cdp_session(self.p)
        c.send("Emulation.setDeviceMetricsOverride", {"width": ancho, "height": alto, "deviceScaleFactor": escala, "mobile": False})
        self.p.wait_for_timeout(700)
        (SALIDA / f"{nombre}-zoom.png").write_bytes(__import__("base64").b64decode(c.send("Page.captureScreenshot", {"format": "png"})["data"]))
        self.cortadas(nombre + "-zoom")
        c.send("Emulation.clearDeviceMetricsOverride")
        c.detach()
        v = self.p.viewport_size  # al soltarla queda el tamaño de la ventana real
        self.p.set_viewport_size({**v, "width": v["width"] + 1})
        self.p.set_viewport_size(v)
        self.p.wait_for_timeout(600)

    def cortadas(self, nombre):
        l = self.p.evaluate(CORTADAS)
        if l:
            print("   CORTADAS", nombre, l[:12], flush=True)
        return l

    def abre(self, nombre, editar=True):
        ELIGE[:] = [str(MUESTRAS / nombre)]
        self.js("window.barkPc.app.sucio = false; document.querySelector('#aviso').hidden = true")
        self.p.keyboard.press("Control+o")
        self.espera("n => window.barkPc.app.doc?.nombre?.startsWith(n) && document.querySelector('#espera').hidden", arg=Path(nombre).stem, timeout=40000)
        self.p.wait_for_timeout(500)
        if editar:  # todo se abre primero en vista completa
            self.p.locator("#lapiz").click()
            self.espera("!document.body.classList.contains('viendo') && document.querySelector('#espera').hidden")
            self.p.wait_for_timeout(250)

    def tostada(self):
        return self.js("document.querySelector('#tostada').hidden ? '' : document.querySelector('#tostada').textContent")

    def cierra(self):
        self.js("if (window.barkPc) window.barkPc.app.sucio = false")
        self.ctx.close()


PRUEBAS = []


def prueba(f):
    PRUEBAS.append(f)
    return f


def igual(a, b):
    assert a == b, f"{a!r} != {b!r}"


@prueba
def inicio(e):
    e.foto("01-inicio")
    e.con_zoom("01-inicio")
    assert e.js("document.querySelectorAll('.tarjeta').length") >= 6
    assert not e.js("/tel[eé]fono|galer[ií]a|\\bdedo\\b/i.test(document.body.innerText)"), "queda texto de teléfono"


@prueba
def word_escribir_y_guardar(e):
    e.abre("base.docx")
    e.foto("02-word")
    e.con_zoom("02-word")
    e.js("import(new URL('js/revisor.js', location.href)).then(m => m.corrector()).then(() => 1)")
    p = e.p.locator(".escrito .cuerpo .p").first
    p.click()
    e.p.keyboard.press("End")
    e.p.keyboard.type(" tambien escribo aqui.")
    e.p.wait_for_timeout(700)
    texto = p.inner_text()
    assert "también escribo aquí." in texto or "también escribo aqui." in texto, texto
    e.p.keyboard.press("Shift+Home")
    e.p.keyboard.press("Control+b")
    e.p.wait_for_timeout(500)
    e.foto("03-word-seleccion")
    assert e.js("!document.querySelector('#flota').hidden"), "no salió la barra de selección"
    e.p.keyboard.press("Control+s")
    e.p.get_by_text("Guardar una copia").click()
    e.espera("window.barkPc.app.doc.guardado")
    ruta = Path(e.js("window.barkPc.app.doc.copia"))
    import docx
    todo = "\n".join(q.text for q in docx.Document(str(ruta)).paragraphs)
    assert "también" in todo
    igual(ruta.parent.name, "Bark")


@prueba
def vista_completa_y_lapiz(e):
    barras = "['#cab', '#cinta', '#pie', '#pestanas-c', '#estado-pc'].some(s => document.querySelector(s).getClientRects().length)"
    for archivo in ("base.docx", "base.pptx", "base.xlsx", "tres.pdf", "foto.jpg", "ejemplo.py"):
        if archivo == "ejemplo.py":
            (MUESTRAS / archivo).write_text("def hola():\n    return 42\n", encoding="utf-8")
        e.abre(archivo, editar=False)
        assert e.js("document.body.classList.contains('viendo')") and not e.js(barras), archivo
        assert e.js("document.querySelector('#vista').getBoundingClientRect().height") >= 859, archivo
        e.foto("40-ver-" + archivo.split(".")[1])
        antes = e.js("(async () => await window.barkPc.app.vista.texto())()")
        e.p.mouse.click(500, 400)
        e.p.keyboard.type("no debe entrar")
        e.p.wait_for_timeout(200)
        igual(e.js("(async () => await window.barkPc.app.vista.texto())()"), antes)
        assert not e.js("window.barkPc.app.sucio"), archivo
        if archivo == "base.pptx":
            va = e.js("window.barkPc.app.vista.i")  # la barra espaciadora también pasa de diapositiva
            e.p.keyboard.press("ArrowLeft")
            igual(e.js("window.barkPc.app.vista.i"), va - 1)
        e.p.locator("#lapiz").click()
        e.espera("!document.body.classList.contains('viendo') && document.querySelector('#espera').hidden")
        assert e.js(barras), archivo
        e.p.keyboard.press("Control+e")
        e.espera("document.body.classList.contains('viendo') && document.querySelector('#espera').hidden")
        assert not e.js(barras), archivo
    e.p.wait_for_timeout(3000)
    e.p.mouse.move(600, 300)
    e.p.mouse.move(620, 310)
    assert not e.js("document.querySelector('#mira-cab').classList.contains('ve')"), "la barra tapa lo que se lee"
    e.p.mouse.move(620, 20)
    e.p.locator("#mira-cab button").first.click()
    e.espera("document.querySelector('.tarjetas')")
    e.js("window.barkPc.app.abrirNuevo(new Uint8Array(), 'txt', 'nueva')")
    e.p.wait_for_selector(".v-codigo textarea")
    assert e.js(barras), "un archivo nuevo se abre listo para escribir"


@prueba
def cinta_y_paneles(e):
    e.abre("base.docx")
    e.p.locator(".escrito .cuerpo .p").first.click()
    for k in ("archivo", "insertar", "revisar", "bark"):
        e.p.locator("#pestanas-c button", has_text={"archivo": "Archivo", "insertar": "Insertar", "revisar": "Revisar", "bark": "Bark"}[k]).click()
        e.foto(f"04-cinta-{k}")
        assert e.p.locator("#cinta .hb").count() > 2
    e.p.locator("#pestanas-c button", has_text="Inicio").click()
    e.p.locator("#barra .hb", has_text="Color").click()
    e.foto("05-panel-color")
    caja, boton = e.p.locator("#panel").bounding_box(), e.p.locator("#barra .hb", has_text="Color").bounding_box()
    assert abs(caja["x"] - boton["x"]) < 400 and caja["y"] >= boton["y"], (caja, boton)
    e.p.mouse.click(600, 700)
    e.p.locator("#pestanas-c button", has_text="Insertar").click()
    antes = e.js("document.querySelectorAll('.escrito table').length")
    e.p.locator(".escrito .cuerpo .p").first.click()
    e.p.locator("#cinta .hb", has_text="Tabla").click()
    e.p.locator("#cajon button", has_text="Insertar").click()
    e.p.wait_for_timeout(300)
    igual(e.js("document.querySelectorAll('.escrito table').length"), antes + 1)
    e.p.keyboard.press("Control+z")


@prueba
def faltas_en_espanol(e):
    e.abre("faltas.docx")
    e.espera("CSS.highlights.get('falta')?.size > 0", timeout=20000)
    e.foto("06-faltas")
    e.p.keyboard.press("F7")
    e.p.wait_for_selector("#panel .revisor .rv-op")
    e.foto("07-ortografia")
    e.p.keyboard.press("Escape")
    e.p.keyboard.press("Control+j")
    e.p.locator(".as-chips button", has_text="Corregir faltas").click()
    e.p.wait_for_selector(".propone .b1", timeout=20000)
    e.foto("08-corregir-todo")
    e.p.locator(".propone .b1").click()
    e.p.wait_for_timeout(1500)
    e.foto("08b-corregido")
    e.espera("(CSS.highlights.get('falta')?.size || 0) < 4", timeout=5000)


@prueba
def ingles(e):
    e.js("window.barkPc.app.abrirNuevo(new Uint8Array(), 'txt', 'english')")
    e.p.wait_for_selector(".v-codigo textarea")
    e.p.locator(".v-codigo textarea").click()
    e.p.wait_for_timeout(1500)
    e.p.keyboard.type("This is the first line that I have written for you. ")
    e.p.keyboard.type("I will recieve teh book. She dont know it. He could of wriiten more. ")
    e.p.wait_for_timeout(900)
    t = e.js("window.barkPc.app.vista.a.value")
    assert "receive the book" in t and "don't know" in t, t
    e.foto("09-ingles")
    malas = e.js("[...document.querySelectorAll('.x-falta')].map(x => x.textContent)")
    assert any("wriiten" in m for m in malas) and any("could of" in m for m in malas), malas


@prueba
def sugerido_sin_ia(e):
    e.js("window.barkPc.app.abrirNuevo(new Uint8Array(), 'txt', 'sugerido')")
    e.p.wait_for_selector(".v-codigo textarea")
    e.p.locator(".v-codigo textarea").click()
    e.p.keyboard.type("El proyecto avanza, por lo ta")
    e.p.wait_for_selector(".fantasma", timeout=5000)
    e.foto("10-sugerido")
    e.p.keyboard.press("Tab")
    igual(e.js("window.barkPc.app.vista.a.value"), "El proyecto avanza, por lo tanto")
    e.abre("base.docx")
    e.p.locator(".escrito .cuerpo .p").first.click()
    e.p.keyboard.press("Control+End")
    e.p.keyboard.type(" La investig")
    e.p.wait_for_selector(".fan-caja", timeout=5000)
    e.foto("11-sugerido-word")
    e.p.keyboard.press("Tab")
    assert "La investigación" in e.p.locator(".escrito .cuerpo").inner_text()


@prueba
def ia_con_vista_previa(e):
    guardado = ia_texto.datos, ia_texto.trabajar
    ia_texto.datos = lambda: {"lista": True, "local": True, "nombre": "la IA de tu PC", "modelo": "prueba", "pdf": False, "otra": None}
    ia_texto.trabajar = lambda accion, texto, extra="", antes="", parte=None, cancelado=None: (parte("Pen"), parte("sando"), " y sigue así." if accion == "completar" else texto.replace("Este", "Aquel", 1) + " Mejorado.")[2]
    try:
        e.abre("base.docx")
        p = e.p.locator(".escrito .cuerpo .p").first
        p.click()
        antes = p.inner_text()
        e.p.keyboard.press("Control+j")
        e.p.locator(".as-pide textarea").fill("mejora este párrafo")
        e.p.keyboard.press("Enter")
        e.p.wait_for_selector(".propone .b1")
        e.foto("12-asistente")
        e.con_zoom("12-asistente")
        igual(p.inner_text(), antes)
        e.p.locator(".propone .b1").click()
        assert "Mejorado." in p.inner_text(), p.inner_text()
        e.p.locator(".as-pide textarea").fill("cambia base por origen")
        e.p.keyboard.press("Enter")
        e.p.wait_for_timeout(700)
        e.p.locator(".escrito .cuerpo .p").first.click()
        e.p.keyboard.press("End")
        e.p.keyboard.press("Control+Space")
        e.p.wait_for_selector(".fan-caja", timeout=6000)
        e.p.keyboard.press("Tab")
        assert "sigue así." in p.inner_text(), p.inner_text()
    finally:
        ia_texto.datos, ia_texto.trabajar = guardado


@prueba
def externa_pregunta_antes(e):
    guardado, llamadas = (ia_texto.datos, ia_texto.trabajar), []
    ia_texto.datos = lambda: {"lista": True, "local": False, "nombre": "Gemini", "modelo": "", "pdf": True, "otra": None}
    ia_texto.trabajar = lambda *a, **k: llamadas.append(a) or "x"
    try:
        e.abre("notas.txt")
        e.p.keyboard.press("Control+j")
        e.p.locator(".as-chips button", has_text="Mejorar").click()
        e.p.wait_for_selector("#cajon:not([hidden])")
        e.foto("13-pregunta-antes")
        assert "Sale de tu PC" in e.p.locator("#cajon").inner_text()
        e.p.locator("#cajon .fila button", has_text="No").first.click()
        e.p.wait_for_timeout(400)
        igual(llamadas, [])
    finally:
        ia_texto.datos, ia_texto.trabajar = guardado


@prueba
def excel(e):
    e.abre("base.xlsx")
    e.foto("14-excel")
    e.con_zoom("14-excel")
    e.js("window.barkPc.app.pideme('pon 25 en la celda b2')")
    e.p.wait_for_timeout(500)
    b = e.js("(async () => { const v = window.barkPc.app.vista; return v.x.mostrar(v.h, 2, 2); })()")
    assert "25" in b, b


@prueba
def powerpoint(e):
    e.abre("base.pptx")
    e.foto("15-powerpoint")
    e.con_zoom("15-powerpoint")
    n = e.js("window.barkPc.app.vista.p.dias.length")
    e.p.locator("#pestanas-c button", has_text="Insertar").click()
    e.p.locator("#cinta .hb", has_text="Duplicar").click()
    igual(e.js("window.barkPc.app.vista.p.dias.length"), n + 1)
    e.p.keyboard.press("F5")
    e.p.wait_for_selector("#pantalla:not([hidden])")
    e.p.keyboard.press("Escape")


@prueba
def pdf(e):
    e.abre("tres.pdf")
    e.p.wait_for_timeout(1200)
    e.foto("17-pdf")
    e.con_zoom("17-pdf")
    n = e.js("window.barkPc.app.vista.p.n")
    e.js("window.barkPc.app.pideme('borra la página 2')")
    e.espera("n => window.barkPc.app.vista.p.n === n - 1", arg=n, timeout=20000)
    e.p.locator("#pestanas-c button", has_text="PDF").click()
    e.foto("18-pdf-cinta")


@prueba
def exportar_a_pdf(e):
    e.abre("base.docx")
    e.js("window.barkPc.app.convertir('pdf')")
    e.espera("document.querySelector('#tostada:not([hidden])')?.textContent.includes('.pdf')", timeout=100000)
    r = Path(CASA / "Documentos/Bark/base.pdf")
    from PyPDF2 import PdfReader
    pdf_ = PdfReader(str(r))
    t = pdf_.pages[0].extract_text()
    assert len(t) > 40, repr(t)
    shutil.copyfile(r, SALIDA / "exportado.pdf")
    e.js("window.barkPc.app.modo('hojas')")
    e.p.wait_for_selector(".hoja")
    e.foto("19-hoja")


@prueba
def codigo(e):
    ruta = MUESTRAS / "ejemplo.py"
    ruta.write_text('import os\n\n\ndef saludo(nombre):\n    """Saluda."""\n    # un comentario\n    if nombre:\n        return f"Hola {nombre}"\n    return 42\n', encoding="utf-8")
    e.abre("ejemplo.py")
    e.foto("20-codigo")
    assert e.p.locator(".x-pal").count() > 3
    e.p.keyboard.press("Control+End")
    e.p.keyboard.type("for x in range(3):\nprint(x)")
    assert "for x in range(3):\n    print(x)" in e.js("window.barkPc.app.vista.a.value")
    a = e.js("(() => { const v = window.barkPc.app.vista, a = v.a; return [a.scrollHeight, v.pre.scrollHeight, getComputedStyle(a).fontFamily === getComputedStyle(v.pre).fontFamily]; })()")
    assert abs(a[0] - max(a[1], a[0])) < 3 and a[2], a
    datos = MUESTRAS / "datos.json"
    datos.write_text('{"a":1,"b":[1,2]}', encoding="utf-8")
    e.abre("datos.json")
    e.p.locator("#barra .hb", has_text="Ordenar").click()
    assert '"a": 1' in e.js("window.barkPc.app.vista.a.value")


@prueba
def texto_grande(e):
    (MUESTRAS / "grande.log").write_text("\n".join(f"{i} renglón de prueba número {i} con algo de texto" for i in range(60000)), encoding="utf-8")
    t = time.monotonic()
    e.abre("grande.log")
    print("   registro de 60 mil renglones:", round(time.monotonic() - t, 1), "s")
    e.foto("21-registro-grande")


@prueba
def imagen(e):
    e.abre("foto.jpg")
    e.foto("22-imagen")
    w, h = e.js("(() => { const c = window.barkPc.app.vista.c; return [c.width, c.height]; })()")
    e.p.locator("#barra .hb", has_text="Girar").click()
    igual(e.js("(() => { const c = window.barkPc.app.vista.c; return [c.width, c.height]; })()"), [h, w])
    e.p.keyboard.press("Control+z")
    igual(e.js("(() => { const c = window.barkPc.app.vista.c; return [c.width, c.height]; })()"), [w, h])
    e.js("window.barkPc.app.vista.lee_texto()")
    e.p.wait_for_timeout(300)
    e.espera("document.querySelector('#espera').hidden", timeout=60000)
    e.foto("23-texto-de-imagen")


@prueba
def filtros_de_una_imagen(e):
    e.abre("hoja_torcida.jpg")
    claro = "(() => { const c = window.barkPc.app.vista.c, d = c.getContext('2d').getImageData(c.width * .6 | 0, c.height * .7 | 0, 30, 30).data; let s = 0; for (let i = 0; i < d.length; i += 4) s += d[i]; return s / (d.length / 4); })()"
    antes = e.js(claro)
    e.p.locator("#barra .hb", has_text="Filtros").click()
    e.p.locator("#panel .chip", has_text="Fondo blanco").click()
    e.espera(f"{claro} > 240", timeout=8000)
    e.foto("50-filtros-imagen")
    e.p.locator("#panel .b1").click()
    assert e.js(claro) > 240, e.js(claro)
    e.p.keyboard.press("Control+z")
    igual(round(e.js(claro)), round(antes))


@prueba
def imagen_a_pdf(e):
    H = "window.barkPc.app.esc"
    e.p.locator(".tarjeta", has_text="Imagen a PDF").click()
    e.espera("document.querySelector('.ip-vacio')")
    e.foto("51-imagen-a-pdf-inicio")
    ELIGE[:] = [str(MUESTRAS / "hoja_torcida.jpg"), str(MUESTRAS / "foto.jpg"), str(MUESTRAS / "hoja_torcida.jpg")]
    e.p.locator(".ip-vacio .b1").click()
    e.espera("document.querySelectorAll('.ip-mini img').length === 3 && document.querySelector('#espera').hidden", timeout=30000)
    # la hoja se encuentra sola: sus cuatro esquinas quedan a menos de 1 % de las verdaderas
    bien = [[210 / 1500, 260 / 2000], [1290 / 1500, 190 / 2000], [1390 / 1500, 1690 / 2000], [130 / 1500, 1780 / 2000]]
    q = e.js(H + ".p[0].q")
    for a, b in zip(q, bien):
        assert abs(a[0] - b[0]) < .01 and abs(a[1] - b[1]) < .01, (q, bien)
    igual(e.js(H + ".p[0].como"), "auto")
    e.espera("document.querySelectorAll('.ip-fil img').length === 8")
    e.p.wait_for_timeout(600)
    e.foto("52-imagen-a-pdf")
    e.con_zoom("52-imagen-a-pdf")
    # a mano
    e.p.locator(".ip-lado .chip", has_text="A mano").click()
    asa = e.p.locator(".ip-asa").nth(2)
    c = asa.bounding_box()
    x, y = c["x"] + c["width"] / 2, c["y"] + c["height"] / 2
    e.p.mouse.move(x, y)
    e.p.mouse.down()
    e.p.mouse.move(x - 40, y - 60, steps=6)
    e.foto("53-recorte-a-mano")
    e.p.mouse.up()
    e.p.locator(".ip-mandos .b1").click()
    e.espera(H + ".p[0].como === 'mano'")
    assert e.js(H + ".p[0].q[2][1]") < bien[2][1] - .02
    e.p.locator(".ip-lado .chip", has_text="Automático").click()
    e.espera(H + ".p[0].como === 'auto'")
    # filtro para todas
    e.p.locator(".ip-fil button", has_text="Blanco y negro").click()
    e.p.wait_for_timeout(900)
    e.foto("54-blanco-y-negro")
    e.p.locator(".ip-lado .chip", has_text="Usar en todas").click()
    e.espera(H + ".p.every(p => p.filtro === 'bn') && document.querySelector('#espera').hidden", timeout=20000)
    # cambiar el orden arrastrando: la foto pasa al principio
    e.p.locator(".ip-mini").nth(1).drag_to(e.p.locator(".ip-mini").nth(0), target_position={"x": 40, "y": 6})
    igual(e.js(H + ".p.map(p => p.nombre)"), ["foto", "hoja_torcida", "hoja_torcida"])
    e.p.locator(".ip-mini").nth(2).click()
    e.p.locator(".ip-pie [aria-label='Quitar esta hoja']").click()
    igual(e.js(H + ".p.length"), 2)
    e.p.locator(".ip-fil button", has_text="Fondo blanco").click()
    e.p.locator(".ip-marca input").check()
    e.p.locator(".ip-hacer input").fill("Recibo de prueba")
    e.p.locator(".ip-hacer .b1").click()
    e.espera("window.barkPc.app.vista?.tipo === 'pdf' && document.querySelector('#espera').hidden", timeout=60000)
    e.p.wait_for_timeout(1500)
    e.espera("document.querySelector('#espera').hidden", timeout=90000)
    e.foto("55-pdf-hecho")
    igual(e.js("[window.barkPc.app.vista.p.n, window.barkPc.app.esc, document.body.classList.contains('viendo')]"), [2, None, True])
    t = e.p.evaluate("async () => window.barkPc.app.vista.texto()").lower()
    assert "recibo" in t and "4821" in t, t
    e.p.keyboard.press("Control+s")
    e.p.wait_for_timeout(500)
    if e.js("!document.querySelector('#cajon').hidden"):
        e.p.locator("#cajon .lista button").first.click()
    e.espera("!window.barkPc.app.sucio", timeout=15000)
    assert e.js("document.querySelector('.mc-g').hidden")


@prueba
def zip_datos_y_audio(e):
    import wave
    import zipfile
    with zipfile.ZipFile(MUESTRAS / "varios.zip", "w") as z:
        z.write(MUESTRAS / "notas.txt", "carpeta/notas.txt")
        z.writestr("hola.py", "print('hola')\n")
    e.abre("varios.zip")
    e.foto("24-zip")
    e.p.locator("#barra .hb", has_text="Extraer todo").click()
    e.espera("document.querySelector('#tostada:not([hidden])')?.textContent.includes('Saqué')")
    assert (CASA / "Documentos/Bark/varios/carpeta/notas.txt").is_file()
    e.p.locator(".lista button", has_text="hola.py").click()
    e.espera("window.barkPc.app.doc.nombre === 'hola.py'")
    (MUESTRAS / "raro.dat").write_bytes(bytes(range(256)) * 40)
    e.abre("raro.dat")
    e.foto("25-datos")
    with wave.open(str(MUESTRAS / "tono.wav"), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(8000)
        w.writeframes(b"\0\0" * 16000)
    e.abre("tono.wav")
    e.espera("document.querySelector('audio')?.duration > 1.9 && document.querySelector('.m-control span').textContent === '0:00 de 0:02'")
    e.p.locator(".m-control").get_by_role("button", name="Reproducir").click()
    e.espera("parseFloat(document.querySelector('.m-control input').style.getPropertyValue('--p')) > 20")
    e.foto("26-audio")


@prueba
def viejos_y_danados(e):
    for f in ("base.doc", "base.odt", "base.rtf", "base.xls", "leeme.md", "datos.csv"):
        e.abre(f)
        assert e.js("!!window.barkPc.app.vista"), f
    e.foto("27-csv")
    ELIGE[:] = [str(MUESTRAS / "roto.docx")]
    e.js("window.barkPc.app.sucio = false; window.barkPc.app.escoger()")
    e.espera("document.querySelector('#tostada:not([hidden])')?.textContent.includes('No lo modifiqué')", timeout=20000)
    e.errores.clear()


@prueba
def original_con_respaldo(e):
    ruta = MUESTRAS / "mio.txt"
    ruta.write_text("uno\n", encoding="utf-8")
    e.abre("mio.txt")
    e.p.keyboard.press("Control+End")
    e.p.keyboard.type("dos")
    e.p.keyboard.press("Control+s")
    e.p.get_by_text("Cambiar el original").click()
    e.p.get_by_text("Sí, cambiarlo").click()
    e.espera("window.barkPc.app.doc.guardado")
    assert "dos" in ruta.read_text(encoding="utf-8")
    e.p.wait_for_timeout(200)
    igual(len(e.s.archivos.versiones(str(ruta))), 1)


@prueba
def seguridad(e):
    import requests
    s = requests.Session()
    s.trust_env = False
    base = f"http://127.0.0.1:{e.s.puerto}"
    igual(s.get(f"{base}/otra/ed/index.html").status_code, 404)
    igual(s.get(f"{base}/{e.s.clave}/ed/index.html", headers={"Host": "malo.com"}).status_code, 404)
    igual(s.post(f"{base}/{e.s.clave}/pedir", json={"que": "inicio"}, headers={"Origin": "https://malo.com"}).status_code, 404)
    igual(s.get(f"{base}/{e.s.clave}/ed/../../../config/config.py").status_code in (400, 404), True)
    igual(s.get(f"{base}/{e.s.clave}/ed/_m?ruta=C:/Windows/win.ini").status_code, 403)
    assert "Ese archivo no lo abriste" in e.js("fetch('../pedir', {method:'POST', body: JSON.stringify({que:'reciente', datos:{uri:'C:/Windows/win.ini'}})}).then(r => r.text())")
    igual(e.js("fetch('https://example.com').then(() => 'salió', () => 'no')"), "no")
    e.errores.clear()


def principal() -> int:
    solo = os.environ.get("SOLO", "").split()
    parte, de = (int(x) for x in os.environ.get("PARTE", "0/1").split("/"))  # para repartirlas entre varias máquinas
    van = [f for f in PRUEBAS if not solo or f.__name__ in solo][parte::de]
    s = crear()
    s.arrancar()
    fallas = 0
    with sync_playwright() as pw:
        nav = pw.chromium.launch(channel=os.environ.get("CANAL", "msedge"))
        for f in van:
            t = time.monotonic()
            e = None
            try:
                e = Editor(nav, s)
                f(e)
                assert not e.errores, "\n".join(e.errores)
                print(f"bien  {f.__name__} ({time.monotonic() - t:.1f} s)", flush=True)
            except Exception:
                fallas += 1
                print(f"MAL   {f.__name__}\n{traceback.format_exc(limit=4)[-1800:]}", flush=True)
                if e:
                    print("   tostada:", e.tostada() if not e.p.is_closed() else "", "\n   errores:", "\n   ".join(e.errores[:6]), flush=True)
                    e.p = getattr(e, "otra", e.p)
                    e.foto(f"MAL-{f.__name__}")
            finally:
                if e:
                    e.cierra()
        nav.close()
    s.cerrar()
    print(f"{len(van) - fallas} de {len(van)} bien")
    return 1 if fallas else 0


class Centro(Editor):
    """Las demás ventanas: mismo servidor, otra página."""

    def __init__(self, base, pagina):
        self.s, self.ctx = base.s, base.ctx
        self.p = base.otra = self.ctx.new_page()
        self.errores = base.errores
        self.p.on("pageerror", lambda e: self.errores.append(str(e.stack or e)[:700]))
        self.p.on("console", lambda m: self.errores.append(m.text[:500]) if m.type == "error" and not re.search(r"ERR_|Image too small|Line cannot be recognized", m.text) else None)
        ancho, alto = centro.PAGINAS[pagina]
        self.p.set_viewport_size({"width": ancho, "height": alto - 30})
        self.p.goto(self.s.direccion(self.s.ventana("centro/index.html#" + pagina)))
        self.espera("document.querySelector('#pagina h1')")


@prueba
def centro_herramientas(e):
    c = Centro(e, "inicio")
    c.espera("document.querySelectorAll('.c-pieza').length >= 5 && document.querySelectorAll('.c-caja').length >= 2")
    c.foto("30-herramientas")
    c.p.locator("#menu button", has_text="Voz").click()
    c.espera("document.querySelectorAll('.c-linea').length > 8")
    c.foto("31-voz")
    c.p.locator("#menu button", has_text="Cómo se usa").click()
    c.espera("document.querySelectorAll('kbd').length > 6")
    c.foto("32-guia")


def otro_programa(texto):
    """Un programa de Windows de verdad, con [texto] seleccionado. → (proceso, hwnd, archivo donde queda lo que tenga)"""
    import subprocess
    base = CASA / f"programa{time.monotonic_ns()}"
    base.with_suffix(".txt").write_text(texto, encoding="utf-8")
    p = subprocess.Popen(["powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", str(RAIZ / "tests/ventana/programa.ps1"), str(base.with_suffix(".txt")), str(RAIZ / "tests/muestras/qr_pagina.png"), str(base)])
    aviso = Path(f"{base}.hwnd")
    for _ in range(300):
        if aviso.is_file() and aviso.read_text():
            break
        time.sleep(.1)
    time.sleep(.6)
    return p, int(aviso.read_text()), base


@prueba
def bark_encima(e):
    from nucleo import mirada
    malo = "Hola maestro, le escribo por que no pude entregar la tarea ayer. Nesesito un dia mas porfavor."
    p, hwnd, sale = otro_programa(malo)
    try:
        m = mirada.mirar(hwnd)
        assert m.seleccion == malo, f"selección: {m}"
        e.s.encima.aparecer(hwnd)
        c = Centro.__new__(Centro)
        c.s, c.ctx, c.errores = e.s, e.ctx, e.errores
        c.p = e.ctx.new_page()
        c.p.on("pageerror", lambda x: e.errores.append(str(x.stack or x)[:700]))
        c.p.set_viewport_size({"width": 426, "height": 600})
        c.p.goto(e.s.direccion(e.s.encima.v))
        c.p.get_by_text("Seleccionaste 17 palabras").wait_for()
        c.p.get_by_role("button", name="Leer el código QR").wait_for()
        c.foto("38-encima")
        mic = c.p.locator(".e-pie .ico").first
        mic.evaluate("x => x.classList.add('oye')")
        mic.hover()
        c.foto("38b-microfono")
        assert "rgb(0, 207, 255), rgb(0, 207, 255)" in mic.evaluate("x => getComputedStyle(x).backgroundImage"), "el micrófono abierto no se ve"
        mic.evaluate("x => x.classList.remove('oye')")
        c.p.get_by_role("button", name="Corregir faltas").click()
        c.p.get_by_role("button", name="Reemplazar").wait_for(timeout=30000)
        c.foto("39-encima-corrige")
        c.p.get_by_role("button", name="Reemplazar").click()
        for _ in range(60):
            if sale.is_file():
                break
            time.sleep(.1)
        nuevo = sale.read_text(encoding="utf-8")
        assert "escribo porque no pude" in nuevo and "Necesito un día más por favor" in nuevo, nuevo
        # otra vez, ahora con órdenes escritas
        e.s.encima.aparecer(hwnd)
        campo = c.p.get_by_placeholder("Escribe qué necesitas")
        campo.fill("lee el código QR de la pantalla")
        campo.press("Enter")
        c.p.get_by_text("upt.edu.mx", exact=True).wait_for()
        campo.fill("copia el texto de la pantalla")
        campo.press("Enter")
        c.p.locator(".e-renglones button", has_text="Hola maestro").wait_for()
        assert "Necesito un día más" in (mirada._portapapeles() or ""), repr(mirada._portapapeles())
        campo.fill("presiona el botón guardar")
        campo.press("Enter")
        c.p.get_by_role("button", name="Sí, tócalo").click()
        c.p.get_by_text("Listo.", exact=True).wait_for()
        time.sleep(.3)
        assert Path(f"{sale}.boton").is_file(), "no se oprimió el botón"
        c.foto("40-encima-ordenes")
        escondio = []
        e.s.encima.esconder = lambda: escondio.append(1)
        campo.press("Escape")
        time.sleep(.6)
        assert escondio, "Esc no la escondió"
    finally:
        p.kill()


@prueba
def limpieza(e):
    """Con una casa de mentira: marcar, confirmar y que de verdad termine en la Papelera."""
    import random
    from nucleo import limpieza as L
    casa = CASA / "casa"
    for n in ("Descargas", "Documentos", "Imágenes"):
        (casa / n).mkdir(parents=True)
    dato = random.Random(4).randbytes(60_000)
    (casa / "Documentos/Reporte de estadía.pdf").write_bytes(dato)
    (casa / "Descargas/Reporte de estadía (1).pdf").write_bytes(dato)
    (casa / "Descargas/instalador_zoom.exe").write_bytes(dato[:50_000])
    (casa / "Descargas/pelicula.mkv.crdownload").write_bytes(b"0" * 40_000)
    shutil.copy(MUESTRAS / "foto.jpg", casa / "Imágenes/Captura de pantalla 2025-03-02.jpg")
    shutil.copy(MUESTRAS / "foto.jpg", casa / "Imágenes/Vacaciones.jpg")
    os.environ["BARK_CASA_PRUEBA"] = str(casa)
    vieja = Path(tempfile.gettempdir()) / "bark_sobra_vieja.tmp"
    vieja.write_bytes(dato)
    os.utime(vieja, (time.time() - 5 * 86400,) * 2)
    import subprocess
    subprocess.run(["powershell", "-NoProfile", "-Command", f"(Get-Item '{vieja}').CreationTime=(Get-Date).AddDays(-5)"], check=True)
    try:
        c = Centro(e, "limpieza")
        c.espera("document.querySelectorAll('.c-pieza').length >= 6 && document.querySelectorAll('.l-medidas .c-caja').length >= 3 && document.querySelectorAll('.l-marca').length >= 2", timeout=60000)
        c.foto("41-limpieza")
        c.p.locator(".c-pieza", has_text="Archivos repetidos").click()
        c.p.get_by_text("Reporte de estadía (1).pdf").wait_for()
        assert c.js("document.querySelectorAll('.l-marca:checked').length") == 2 and c.js("[...document.querySelectorAll('.l-marca:checked')].some(x => /\\(1\\)/.test(x.getAttribute('aria-label')))")
        c.foto("42-repetidos")
        c.p.get_by_role("button", name="Mandar a la Papelera").click()
        assert (casa / "Descargas/Reporte de estadía (1).pdf").exists(), "borró sin confirmar"
        c.foto("43-confirmar")
        antes = L.papelera()[0]
        c.p.get_by_role("button", name="Mandarlos").click()
        c.espera("/en la Papelera/.test(document.querySelector('#tostada').textContent)", timeout=30000)
        assert not (casa / "Descargas/Reporte de estadía (1).pdf").exists() and (casa / "Documentos/Reporte de estadía.pdf").exists()
        igual(L.papelera()[0], antes + 2)
        c.p.get_by_role("button", name="Regresar").click()
        c.p.locator(".c-pieza", has_text="Instaladores y descargas").click()
        c.p.get_by_text("pelicula.mkv.crdownload").wait_for()
        igual(c.js("document.querySelectorAll('.l-marca:checked').length"), 0)
        c.p.get_by_role("button", name="Regresar").click()
        c.p.get_by_role("button", name=re.compile("^Borrar ")).click(timeout=60000)
        assert vieja.exists()
        c.p.get_by_role("button", name="Borrar", exact=True).click()
        c.espera("/Liberé/.test(document.querySelector('#tostada').textContent)", timeout=30000)
        assert not vieja.exists()
        c.p.get_by_role("button", name="Elegir", exact=True).click()
        c.espera("document.querySelector('.llave') || /Ninguno/.test(document.body.innerText)", timeout=40000)
        c.foto("44-arranque")
    finally:
        os.environ.pop("BARK_CASA_PRUEBA", None)
        vieja.unlink(missing_ok=True)


@prueba
def tu_dia(e):
    """Escribir lo que quiero hacer, acomodarlo, moverlo y tacharlo; una alarma; una nota que se guarda sola."""
    from datetime import date, timedelta
    from conectores.productividad import agregar_pendiente
    from nucleo import dia as D
    os.environ["BARK_SIN_TAREAS"] = "1"
    agregar_pendiente("Entregar la tarea de cálculo")
    c = Centro(e, "dia")
    c.espera("document.querySelectorAll('.d-tira button').length >= 9 && document.querySelector('.d-pend .c-linea')")
    c.foto("70-dia-vacio")
    m = date.today() + timedelta(days=1)
    if m.weekday() == 0:
        c.p.get_by_role("button", name="Semana siguiente").click()
        c.p.wait_for_timeout(400)
    c.p.locator(".d-tira > button:not(.ico)").nth(m.weekday()).click()
    c.espera("/Mañana/.test(document.querySelector('.d-dos h2').textContent)")
    c.p.get_by_role("button", name="Nuevo evento").click()
    c.p.get_by_label("Qué es").fill("Clase de estructura de datos")
    c.p.get_by_label("Hora").fill("10:00")
    c.p.locator("#cajon").get_by_role("button", name="Guardar").click()
    c.espera("document.querySelectorAll('.d-cosa.evento').length === 1")
    campo = c.p.get_by_label("Qué quieres hacer")
    campo.fill("Gimnasio una hora, comer a las 2 y terminar el reporte dos horas")
    campo.press("Enter")
    c.espera("document.querySelectorAll('.d-prop .d-hora').length === 3")
    igual(c.js("[...document.querySelectorAll('.d-prop .d-hora')].map(x => x.value)"), ["08:00", "11:15", "14:00"])
    c.foto("71-dia-propuesta")
    c.p.locator(".d-prop").get_by_role("button", name="Guardar").click()
    c.espera("document.querySelectorAll('.d-cosa').length === 4 && !document.querySelector('.d-prop')")
    c.p.get_by_label("Hecho: Gimnasio").click()
    c.espera("document.querySelectorAll('.d-cosa.hecha').length === 1")
    c.foto("72-dia")
    c.p.locator(".d-cosa", has_text="Comer").locator(".nombre").click()
    c.p.get_by_label("Hora").fill("15:30")
    c.p.locator("#cajon").get_by_role("button", name="Guardar").click()
    c.espera("[...document.querySelectorAll('.d-cosa')].some(x => /3:30.*Comer/.test(x.textContent))")
    igual(next(p["desde"] for p in D.PASOS.leer() if p["texto"] == "Comer"), 930)
    c.p.locator(".d-pesta button", has_text="Mes").click()
    c.espera("document.querySelectorAll('.d-mes button').length === 42 && document.querySelector('.d-mes .evento')")
    igual(c.js("Math.round((document.querySelector('.d-mes .evento').closest('button').getBoundingClientRect().left - document.querySelector('.d-mes button').getBoundingClientRect().left) / document.querySelector('.d-mes button').offsetWidth)"), m.weekday())
    c.foto("73-mes")
    c.con_zoom("73-mes")
    c.p.locator(".d-pesta button", has_text="Alarmas").click()
    c.p.get_by_role("button", name="Nueva alarma").click()
    c.p.locator("#cajon input[type=time]").fill("06:30")
    for d in ("lunes", "martes", "miércoles", "jueves", "viernes"):
        c.p.get_by_role("button", name=d, exact=True).click()
    c.p.get_by_label("Nombre").fill("Escuela")
    c.p.locator(".d-sonidos button", has_text="Campana").click()
    c.espera("document.querySelector('.d-sonidos .act')?.textContent === 'Campana'")
    c.foto("74-alarma-nueva")
    c.p.locator("#cajon").get_by_role("button", name="Guardar").click()
    c.espera("document.querySelectorAll('.d-alarma').length === 1 && /De lunes a viernes/.test(document.querySelector('.d-alarma').textContent)")
    a = D.ALARMAS.leer()[0]
    igual((a["minuto"], a["dias"], a["sonido"], a["activa"]), (390, 31, "bark:campana", True))
    c.foto("75-alarmas")
    c.con_zoom("75-alarmas")
    c.p.locator(".d-pesta button", has_text="Notas").click()
    c.p.get_by_role("button", name="Nueva", exact=True).click()
    c.p.get_by_label("Título").fill("Súper")
    c.p.get_by_label("Nota", exact=True).fill("Leche\nPan\nHuevos")
    c.espera("document.querySelectorAll('.d-notas button').length === 1 && /Súper/.test(document.querySelector('.d-notas').textContent)")
    c.foto("76-notas")
    c.con_zoom("76-notas")
    c.p.get_by_role("button", name="Borrar", exact=True).click()
    c.p.get_by_role("button", name="Borrarla").click()
    c.espera("!document.querySelector('.d-notas button')")


def _asset(nombre, como):
    f = CASA / como
    if not f.exists():
        shutil.copy(RAIZ / "android/app/src/androidTest/assets" / nombre, f)
    return f


def _errores(bien, oido):
    """Palabras mal de cada cien."""
    import unicodedata
    plano = lambda t: re.sub(r"[^a-z0-9 ]+", " ", "".join(c for c in unicodedata.normalize("NFD", t.lower()) if not unicodedata.combining(c))).split()
    a, b = plano(bien), plano(oido)
    d = list(range(len(b) + 1))
    for i, x in enumerate(a, 1):
        q = [i]
        for j, y in enumerate(b, 1):
            q.append(min(d[j] + 1, q[j - 1] + 1, d[j - 1] + (x != y)))
        d = q
    return d[-1] * 100 / len(a)


def _con_oido(c):
    """Baja el oído la primera vez, con el botón que vería la persona."""
    from nucleo import transcriptor
    c.espera("document.querySelectorAll('.m-tar').length === 3")
    if not transcriptor.disponible():
        c.foto("80-medios-sin-oido")
        c.p.get_by_role("button", name="Bajarlo").click()
        c.espera("!document.querySelector('.d-prop')", timeout=240000)
        assert transcriptor.disponible()


@prueba
def audio_a_texto(e):
    """Una clase en .ogg (que Windows solo no abre) se pasa a texto, se corrige y se guarda en Word."""
    ELIGE[:] = [str(_asset("m_clase.ogg", "Clase de árboles.ogg"))]
    c = Centro(e, "medios")
    _con_oido(c)
    c.p.get_by_role("button", name="Elegir audio").click()
    c.espera("document.querySelectorAll('.m-fila').length > 0", timeout=90000)
    c.foto("81-oyendo")
    t = time.monotonic()
    c.espera("document.querySelector('.m-par')?.contentEditable === 'plaintext-only'", timeout=240000)
    texto = c.js("[...document.querySelectorAll('.m-par')].map(x => x.innerText).join(' ')")
    mal = _errores((RAIZ / "tests/muestras/clase.txt").read_text(encoding="utf-8"), texto)
    print(f"CLASE {mal:.1f} % mal en {time.monotonic() - t:.0f} s: {texto[:300]}", flush=True)
    assert mal < 8, f"{mal:.1f} % mal"
    n = c.js("document.querySelectorAll('.m-par').length")
    assert 2 <= n <= 12, n
    p = c.p.locator(".m-par").first
    p.fill("Buenos días a todos.")
    p.press("Enter")
    c.p.wait_for_timeout(500)
    a = c.p.locator(".m-control")
    a.get_by_role("slider").fill("400")
    c.espera("Math.abs(document.querySelector('audio').currentTime / document.querySelector('audio').duration - .4) < .02")
    a.get_by_role("button", name="Velocidad 1×").click()
    igual(c.js("document.querySelector('audio').playbackRate"), 1.25)
    a.get_by_role("button", name="Reproducir").click()
    a.get_by_role("button", name="Pausar").click()
    a.get_by_role("button", name="Reproducir").wait_for()
    c.foto("82-transcripcion")
    c.con_zoom("82-transcripcion")
    from escritorio.medios import Proyecto
    igual(Proyecto.todos()[0].parrafos()[0]["t"], "Buenos días a todos.")
    c.p.get_by_role("button", name="Guardar").click()
    c.p.get_by_role("button", name="Word", exact=True).click()
    c.espera("/Guardado en/.test(document.querySelector('#tostada').textContent)")
    import docx
    igual(docx.Document(next((CASA / "Documentos").rglob("Clase de árboles.docx"))).paragraphs[1].text, "Buenos días a todos.")
    ELIGE[:] = [str(_asset("v_mudo.mp4", "Mudo.mp4"))]
    c.p.get_by_role("button", name="Regresar").click()
    c.p.get_by_role("button", name="Elegir audio").click()
    c.p.get_by_text("Ese video no tiene sonido.").first.wait_for(timeout=30000)
    # Un aviso de falla lleva el corte rojo; el siguiente aviso normal ya no.
    c.js("(async () => { const u = await import(new URL('js/ui.js', location.href)); window.AVISA = u; u.tostada(u.mensaje(new Error('No encontré ese archivo.')), 9000); })()")
    assert c.js("document.querySelector('#tostada').classList.contains('falla')")
    c.p.wait_for_timeout(300)
    c.foto("81b-falla")
    c.js("window.AVISA.tostada('Listo.')")
    assert not c.js("document.querySelector('#tostada').classList.contains('falla')")


@prueba
def subtitulos_de_un_video(e):
    """Un video de teléfono, grabado de lado: se oye, se corrige una línea y sale un MP4 igual con las letras puestas."""
    from escritorio.medios import Proyecto
    ELIGE[:] = [str(_asset("m_video.mp4", "Junta del cliente.mp4"))]
    c = Centro(e, "medios")
    _con_oido(c)
    c.p.get_by_role("button", name="Elegir video").click()
    c.espera("document.querySelectorAll('.m-letrero').length >= 4 && document.querySelector('.m-video.parado')", timeout=240000)
    c.espera("(() => { const c = document.querySelector('.m-video canvas'); return c.width > 50 && c.getContext('2d').getImageData(0, Math.floor(c.height * .6), c.width, Math.floor(c.height * .4)).data.some(x => x > 200); })()")
    c.p.wait_for_timeout(700)
    c.foto("83-subtitulos")
    x = c.p.locator(".m-letrero textarea").nth(1)
    x.fill("Esta línea la corregí yo")
    x.press("Tab")
    c.p.wait_for_timeout(500)
    igual(next(p for p in Proyecto.todos() if p.d["sub"]).d["letreros"][1]["t"], "Esta línea la corregí yo")
    for estilo in ("Palabra por palabra", "Con fondo"):
        c.p.locator(".m-estilo button", has_text=estilo).click()
        c.espera("n => document.querySelector('.m-estilo .act').textContent === n", arg=estilo)
        c.p.wait_for_timeout(500)
        t = time.monotonic()
        c.js("document.querySelector('#tostada').replaceChildren()")
        c.p.get_by_role("button", name=re.compile("Hacer el video|Hacerlo otra vez")).click()
        c.espera("/^Listo: /.test(document.querySelector('#tostada').textContent)", timeout=120000)
        p = next(p for p in Proyecto.todos() if p.d["sub"])
        hecho = p.d["hecho_video"]
        r = c.js("""async ([a, b, l]) => {
          const cuadro = async (u, ms) => { const v = document.createElement('video'); v.muted = true; v.src = u; await new Promise((s, n) => { v.onloadeddata = s; v.onerror = () => n(new Error('no abre ' + u)); }); await new Promise(s => { v.onseeked = s; v.currentTime = ms / 1000; }); const c = new OffscreenCanvas(270, 480), x = c.getContext('2d'); x.drawImage(v, 0, 0, 270, 480); return { d: x.getImageData(0, 0, 270, 480).data, w: v.videoWidth, h: v.videoHeight, t: v.duration, s: v.webkitAudioDecodedByteCount }; };
          const z = l[Math.floor(l.length / 2)], ms = (z.a + z.z) / 2, o = await cuadro(a, ms), n = await cuadro(b, ms), dif = (y0, y1) => { let s = 0, k = 0; for (let i = y0 * 270 * 4; i < y1 * 270 * 4; i += 12) { s += Math.abs(o.d[i] - n.d[i]); k++; } return s / k; };
          return { arriba: dif(10, 240), abajo: dif(340, 440), o: [o.w, o.h, o.t], n: [n.w, n.h, n.t] }; }""", [direccion_media(p.d["ruta"]), direccion_media(hecho), p.d["letreros"]])
        print(f"VIDEO {estilo}: {r} en {time.monotonic() - t:.1f} s, {os.path.getsize(p.d['ruta'])} → {os.path.getsize(hecho)} bytes", flush=True)
        igual(r["o"][:2], r["n"][:2])
        assert abs(r["o"][2] - r["n"][2]) < 0.25 and r["arriba"] < 9 and r["abajo"] > r["arriba"] + 5, r
    c.js("""async u => { const v = document.querySelector('.m-video video'); document.querySelector('.m-video canvas').remove(); v.src = u; await new Promise(s => v.onloadeddata = s); v.currentTime = 6; await new Promise(s => v.onseeked = s); }""", direccion_media(hecho))
    c.foto("84-video-hecho")
    c.p.get_by_role("button", name="Guardar aparte").click()
    c.p.get_by_role("button", name="Solo el audio del video (M4A)").click()
    c.espera("/Guardado en .*Junta del cliente.m4a/.test(document.querySelector('#tostada').textContent)", timeout=30000)


@prueba
def fotos_sin_fondo(e):
    ELIGE[:] = [str(_asset("m_persona.jpg", "Persona.jpg")), str(_asset("m_gato.jpg", "Gato.jpg"))]
    c = Centro(e, "medios")
    c.p.get_by_role("button", name="Elegir fotos").click()
    c.espera("document.querySelectorAll('.m-fotos img').length === 2")
    c.p.get_by_role("button", name="Hacerlo en las 2").click()
    c.espera("document.querySelectorAll('.m-fotos figure .e-fila').length === 2", timeout=60000)
    c.foto("85-sin-fondo")
    from PIL import Image
    f = next((CASA / "Documentos").rglob("Persona sin fondo.png"))
    igual(Image.open(f).getpixel((500, 60))[3], 0)
    c.p.get_by_role("button", name="Bajar el peso").click()
    c.p.get_by_role("button", name="Menos de 100 KB").click()
    c.p.get_by_role("button", name="Hacerlo en las 2").click()
    c.espera("[...document.querySelectorAll('.m-fotos small')].every(x => /De .* a /.test(x.textContent)) && !document.querySelector('.m-fotos img[src*=\"sin%20fondo\"]')", timeout=60000)
    c.foto("86-peso")
    assert all(x.stat().st_size <= 100_000 for x in (CASA / "Documentos").rglob("* ligera.jpg"))


@prueba
def letras_de_una_imagen(e):
    from PIL import Image, ImageDraw, ImageFont
    from nucleo import letras
    i = Image.new("RGB", (900, 200), "white")
    ImageDraw.Draw(i).text((30, 60), "Entrega del proyecto: viernes 9 de enero", fill="black", font=ImageFont.truetype("arial.ttf", 40))
    t = time.monotonic()
    try:
        r = letras.leer(i)
    except letras.SinLector as error:
        print("   sin lector en esta máquina:", error)
        return
    print(f"   leyó en {time.monotonic() - t:.1f} s: {r!r}")
    assert "viernes 9 de enero" in r, r


@prueba
def centro_respuestas(e):
    c = Centro(e, "respuestas")
    c.espera("document.querySelectorAll('details').length > 50")
    c.p.get_by_placeholder("buenas noches jefe").fill("ya llegué | ya vine")
    c.p.get_by_placeholder("Descansa, Joshua").fill("Bienvenido a casa.")
    c.p.get_by_role("button", name="Guardar").click()
    c.p.get_by_text("Las tuyas").wait_for()
    c.p.get_by_placeholder("Escribe algo y mira").fill("ya vine")
    c.p.get_by_role("button", name="Contestar").click()
    c.espera("document.querySelector('.dicho').textContent === 'Bienvenido a casa.'")
    c.foto("33-respuestas")
    c.p.get_by_role("button", name="Olvidar").click()
    c.p.get_by_role("button", name="Olvidarla").click()
    c.espera("!document.body.innerText.includes('Las tuyas')")


@prueba
def ventana_spotify(e):
    class Falso:
        disponible = True
        estado = {"titulo": "Hasta la Raíz", "artista": "Natalia Lafourcade", "album": "Hasta la Raíz", "reproduciendo": True, "posicion": 42.0, "duracion": 221.0,
                  "actualizado": 0.0, "mezclar": False, "repetir": "None", "portada": str(MUESTRAS / "foto.jpg")}
        hechas: list = []

        def iniciar(self): pass
        def cerrar(self): pass
        def ordenar(self, orden, valor=""):
            self.hechas.append((orden, valor))
            if orden == "pausa":
                Falso.estado = {**Falso.estado, "reproduciendo": not Falso.estado["reproduciendo"]}
            return True
        portada = spotify.Control.portada

    antes = spotify.Control, spotify.buscar, spotify.poner, spotify.instalado
    spotify.Control, spotify.instalado = Falso, lambda: True
    spotify.buscar = lambda q, **_: [{"titulo": "Tú sí sabes quererme", "artista": "Natalia Lafourcade", "album": "", "segundos": 199, "imagen": ""}, {"titulo": "Nunca es suficiente", "artista": "Natalia Lafourcade", "album": "", "segundos": 230, "imagen": ""}]
    spotify.poner = lambda t, a="", c=None: f"Sonando en Spotify: {t}, de {a}."
    try:
        c = Centro(e, "spotify")
        c.espera("document.querySelector('h1').textContent === 'Hasta la Raíz'")
        c.foto("34-spotify")
        c.p.get_by_role("button", name="Pausar").click()
        c.espera("document.querySelector('.gra').getAttribute('aria-label') === 'Reproducir'")
        c.p.get_by_role("button", name="Siguiente").click()
        c.p.get_by_role("button", name="Aleatorio").click()
        c.p.wait_for_timeout(500)
        assert ("pausa", "") in Falso.hechas and ("siguiente", "") in Falso.hechas and ("mezclar", "1") in Falso.hechas, Falso.hechas
        c.p.get_by_placeholder("Busca una canción").fill("natalia")
        c.p.locator(".can", has_text="Nunca es suficiente").click()
        c.espera("document.querySelector('#tostada').textContent.includes('Sonando en Spotify')")
        c.foto("35-spotify-buscar")
    finally:
        spotify.Control, spotify.buscar, spotify.poner, spotify.instalado = antes


TINTA = "(() => { const c = document.querySelector('.pz-tinta'), d = c.getContext('2d').getImageData(0, 0, c.width, c.height).data; let n = 0; for (let i = 3; i < d.length; i += 4) n += d[i] > 0; return n; })()"


@prueba
def presentar(e):
    for nombre in ("base.pptx", "ocho.pdf"):
        ext = nombre.split(".")[1]
        e.abre(nombre, editar=False)
        assert e.p.locator("#mira-cab button[aria-label^=Presentar]").count() == 1
        e.p.keyboard.press("F5")
        e.p.wait_for_selector(".pz-hoja > *")
        e.p.wait_for_timeout(900)
        e.foto(f"70-presentar-{ext}")
        caja = e.p.locator(".pz-caja").bounding_box()
        alto, ancho = e.js("innerHeight"), e.js("innerWidth")
        assert abs(caja["height"] - alto) < 2 or abs(caja["width"] - ancho) < 2, caja
        visto = e.js("[...document.querySelectorAll('body *')].filter(x => !x.closest('#pantalla') && x.checkVisibility({ visibilityProperty: true, opacityProperty: true }) && x.getClientRects().length && getComputedStyle(x).pointerEvents !== 'none').map(x => x.id || x.className).slice(0, 5)")
        encima = e.js("(() => { const r = []; for (const [x, y] of [[5, 5], [innerWidth - 5, 5], [5, innerHeight - 5], [innerWidth - 5, innerHeight - 5], [innerWidth / 2, 20]]) r.push(!!document.elementFromPoint(x, y).closest('#pantalla')); return r; })()")
        assert all(encima), (visto, encima)
        donde = "(() => { const h = document.querySelector('.pz-hoja').lastElementChild; return h.textContent + '|' + (h.toDataURL ? h.toDataURL().length : ''); })()"
        una = e.js(donde)
        e.p.keyboard.press("ArrowRight")
        e.p.wait_for_timeout(900)
        dos = e.js(donde)
        assert una != dos, "la flecha no avanzó"
        e.p.keyboard.press("ArrowLeft")
        e.p.wait_for_timeout(700)
        igual(e.js(donde), una)
        e.p.mouse.click(500, 400)
        e.p.wait_for_timeout(700)
        igual(e.js(donde), dos)
        e.p.mouse.click(520, 380, button="right")
        e.p.wait_for_selector(".pz-menu")
        e.foto(f"71-menu-{ext}")
        e.p.locator(".pz-menu button", has_text="Pluma").click()
        e.p.mouse.move(400, 300); e.p.mouse.down(); e.p.mouse.move(600, 340, steps=12); e.p.mouse.move(520, 480, steps=12); e.p.mouse.up()
        tinta = e.js(TINTA)
        assert tinta > 300, tinta
        igual(e.js(donde), dos)
        e.p.keyboard.press("m")
        e.p.mouse.move(400, 420); e.p.mouse.down(); e.p.mouse.move(800, 422, steps=10); e.p.mouse.up()
        assert e.js(TINTA) > tinta
        e.p.mouse.click(700, 300, button="right")
        e.p.wait_for_selector(".pz-col")
        e.foto(f"72-tinta-{ext}")
        e.p.mouse.click(60, 60)
        con = e.js(TINTA)
        e.p.keyboard.press("PageDown")
        e.p.wait_for_timeout(500)
        igual(e.js(TINTA), 0)
        e.p.keyboard.press("PageUp")
        e.p.wait_for_timeout(500)
        igual(e.js(TINTA), con)
        e.p.keyboard.press("e")
        e.p.mouse.move(380, 260); e.p.mouse.down(); e.p.mouse.move(640, 500, steps=30); e.p.mouse.up()
        assert e.js(TINTA) < con, "el borrador no borró"
        e.p.keyboard.press("l")
        e.p.mouse.move(700, 300); e.p.mouse.move(820, 360, steps=8)
        e.p.screenshot(path=str(SALIDA / f"73-puntero-{ext}.png"))
        e.p.keyboard.press("g")
        e.p.wait_for_selector(".pz-todas canvas, .pz-todas .dia")
        e.p.wait_for_timeout(700)
        e.foto(f"74-todas-{ext}")
        e.p.keyboard.press("End")
        e.p.wait_for_timeout(500)
        e.p.keyboard.press("ArrowRight")
        assert "Fin" in e.p.locator(".pz-tela").inner_text()
        e.p.keyboard.press("Escape")
        e.espera("document.querySelector('#pantalla').hidden && !document.body.classList.contains('presentando')")
        assert not e.js("window.barkPc.app.sucio") and not e.js("window.barkPc.app.vista.cambiado?.() || false"), "presentar cambió el archivo"


class Principal:
    """La ventana de Bark de verdad, con su hilo de Tk, vista por Edge en una pantalla con escala de 150 %."""

    con_zoom, cortadas = Editor.con_zoom, Editor.cortadas

    def __init__(self, e, escala=1.5, ancho=1360, alto=860):
        import threading
        from interfaz import principal, ui
        from interfaz.principal import pantalla, permisos
        self.dichas, self.ui, self.antes = [], ui, (ui.procesar_mensaje, ui.hablar)
        ui.procesar_mensaje = self.contesta
        ui.hablar = lambda t, *a, **k: self.dichas.append(t)
        permisos.guardar_preferencia("nombre", "Joshua")
        listo = threading.Event()

        def corre():
            pantalla.nitido()
            self.b = principal.crear(mostrar=False)
            listo.set()
            self.b.ejecutar()
            self.b.s.soltar()
            self.b.s.cerrar()
            self.b.termino = True
        threading.Thread(target=corre, daemon=True).start()
        assert listo.wait(40), "no arrancó"
        self.ctx = e.ctx.browser.new_context(viewport={"width": ancho, "height": alto}, device_scale_factor=escala, locale="es-MX")
        self.p, self.errores = self.ctx.new_page(), []
        self.p.on("pageerror", lambda x: self.errores.append(str(x.stack or x)[:700]))
        self.p.on("console", lambda m: self.errores.append(m.text[:500]) if m.type in ("error", "warning") and "GPU stall" not in m.text else None)
        self.p.goto(self.b.s.direccion(self.b.v))
        self.p.wait_for_selector(".escribe textarea")

    espera, js, foto = Editor.espera, Editor.js, Editor.foto

    def contesta(self, t, *a, **k):
        if "borra" in t:
            return "Borrado." if self.b._pedir_permiso("Borrar 3 archivos temporales") else "No borré nada."
        time.sleep(0.4)
        return f"Me dijiste: {t}.\nEsto lo **pensé** en tu PC."

    def cierra(self):
        self.ui.procesar_mensaje, self.ui.hablar = self.antes
        self.ctx.close()


MIDE_NUCLEO = """() => new Promise(f => { const n = window.barkNucleo, d = [], ini = performance.now(), v = e => d.push([Math.round(e.fps), +e.ms.toFixed(1)]); n.addEventListener('fluidez', v); setTimeout(() => { n.removeEventListener('fluidez', v); f({ cuadros_y_ms: d, lado: n.lienzo.width, ahorro: n.renderer.ahorro, calidad: n.calidad }); }, 3300); void ini; })"""


@prueba
def ventana_principal(e):
    from nucleo import mirada
    c = Principal(e)
    clima = {"ciudad": "Tulancingo", "region": "Hidalgo", "temperatura": 17.4, "sensacion": 16, "humedad": 52, "viento": 9, "descripcion": "parcialmente nublado", "icono": "solnube",
             "dias": [{"nombre": n, "maxima": a, "minima": b, "lluvia": 10, "icono": "sol"} for n, a, b in (("Hoy", 21, 7), ("Mañana", 22, 8), ("Pasado", 19, 6))]}
    pon, c.b._mostrar_clima = c.b._mostrar_clima, lambda d: None  # el de verdad llegaría después y taparía el de la prueba
    c.p.wait_for_timeout(4500)
    c.b.raiz.after(0, lambda: pon(clima))
    c.espera("document.querySelector('.k-lugar').textContent === 'Tulancingo' && document.querySelector('.k-ic svg')")
    c.foto("50-principal")
    c.b._medio = lambda: {"hay": True, "titulo": "Hasta la Raíz", "artista": "Natalia Lafourcade", "app": "Spotify", "suena": True, "duracion": 221.0, "posicion": 42.0, "portada": c.b._portada(str(MUESTRAS / "foto.jpg"))}
    c.espera("document.querySelector('.k-tapa.con')")
    c.p.wait_for_timeout(700)
    c.foto("50b-con-musica")
    c.con_zoom("50-principal")
    lienzo = c.js("(() => { const c = document.querySelector('.orbe-c'), r = c.getBoundingClientRect(); return [c.width / Math.min(r.width, r.height), devicePixelRatio]; })()")
    assert lienzo[0] > lienzo[1] * .64, f"el núcleo sale borroso: {lienzo}"
    nav = e.ctx.browser.new_browser_cdp_session()
    gasto = lambda: sum(x["cpuTime"] for x in nav.send("SystemInfo.getProcessInfo")["processInfo"])
    antes, t = gasto(), time.monotonic()
    print("   núcleo en reposo:", c.js(MIDE_NUCLEO), flush=True)
    print(f"   procesador en reposo, sin tarjeta gráfica: {(gasto() - antes) / (time.monotonic() - t) * 100:.0f} % de un núcleo de {os.cpu_count()}", flush=True)
    c.p.locator(".escribe textarea").fill("hola, ¿cómo vas?")
    c.p.keyboard.press("Enter")
    c.espera("document.querySelectorAll('.h-m.bk').length > 1")
    c.p.wait_for_timeout(600)
    c.foto("51-principal-chat")
    c.con_zoom("51-principal-chat")
    assert "**" not in c.p.locator(".hilo").inner_text() and c.dichas, c.p.locator(".hilo").inner_text()
    c.p.locator(".escribe textarea").fill("borra lo que sobra")
    c.p.keyboard.press("Enter")
    c.p.locator("#cajon button", has_text="Sí, permitir").wait_for()
    c.foto("52-principal-permiso")
    c.p.locator("#cajon button", has_text="No").last.click()
    c.espera("document.querySelector('.hilo').textContent.includes('No borré nada.')")
    c.p.locator("#menu button", has_text="Ajustes").click()
    c.p.wait_for_selector(".a-clave")
    c.foto("53-ajustes")
    c.con_zoom("53-ajustes")
    antes = c.b.leer_respuestas.get()
    c.p.get_by_role("switch", name="Leer mis respuestas en voz alta").click()
    c.espera("!document.querySelector('#tostada').hidden")
    assert c.b.leer_respuestas.get() != antes and c.b.lectura_activa != antes
    igual(c.js("[...document.querySelectorAll('input[type=range]:not(.n-desliza)')].length"), 0)
    assert not c.js("[...document.querySelectorAll('.a-clave input')].some(x => x.value)"), "una clave llegó a la página"
    for pagina, espera in (("inicio", ".c-pieza"), ("memoria", ".d-pesta"), ("conectores", ".x-l"), ("dia", ".d-tira"), ("medios", ".m-tres"), ("limpieza", ".c-caja")):
        c.js("k => { location.hash = k; }", pagina)
        c.p.wait_for_selector(espera, timeout=20000)
        c.foto(f"54-{pagina}")
        c.con_zoom(f"54-{pagina}")
        igual(c.p.title(), "Bark")
    c.js("location.hash = 'bark'")
    c.p.wait_for_selector(".h-m.bk")
    c.b._alternar_voz = lambda: None
    c.p.keyboard.press("F11")
    c.b.raiz.after(0, lambda: (c.b._cambiar_estado("hablando"), c.b.orbe.fijar_subtitulos("¿Qué tengo mañana?", "Mañana tienes clase a las 8 y entregas la práctica de Estructura de Datos.")))
    c.espera("document.querySelector('.sub-bk').textContent.includes('Mañana')")
    c.b._nivel_objetivo = lambda: .5 + .45 * math.sin(time.monotonic() * 9)
    c.p.wait_for_timeout(1500)
    print("   núcleo hablando:", c.js(MIDE_NUCLEO), flush=True)
    c.foto("55-modo-voz")
    igual(c.b._estado()["etiqueta"], "Hablando")
    c.b.raiz.after(0, lambda: c.b._cambiar_estado("pensando"))
    c.p.wait_for_timeout(1600)
    c.foto("55b-pensando")
    c.js("""window.AZUL = []; const l = window.barkNucleo, ve = l.setState.bind(l); l.setState = e => { ve(e); if (e !== 'speaking') return; const t = performance.now(), p = l.animacion.v.paleta;
      (function mira() { window.AZUL.push([Math.round(performance.now() - t), +p.thinking.toFixed(2)]); if (performance.now() - t < 1500) requestAnimationFrame(mira); })(); }; void 0""")  # sin el final, la prueba llamaría a esa función con un estado vacío
    c.b.raiz.after(0, lambda: c.b._cambiar_estado("hablando"))
    c.p.wait_for_timeout(1900)
    azul = c.js("window.AZUL.find(x => x[1] < .1)?.[0] ?? null")
    print(f"   al hablar deja el morado en {azul} ms", flush=True)
    assert azul is not None and azul < 700, c.js("window.AZUL")
    igual(c.errores, [])
    fin = time.monotonic()
    c.cierra()
    while not getattr(c.b, "termino", False) and time.monotonic() - fin < 25:
        time.sleep(.2)
    assert getattr(c.b, "termino", False), "cerrar la ventana no cerró a Bark"


@prueba
def centro_actualizaciones(e):
    antes = actualizador.revisar, actualizador.bajar
    actualizador.revisar = lambda base=None: {"actual": "1.0.0", "nueva": "1.0.1", "hay": True, "novedades": ["Corrige la ventana de Spotify."], "fecha": "", "peso": 340_000, "cuantos": 4, "lista": False, "git": False}
    actualizador.bajar = lambda avance, base=None: (avance(170_000, 340_000), {"version": "1.0.1", "ya": False})[1]
    try:
        c = Centro(e, "actualizaciones")
        c.p.get_by_role("button", name="Bajarla").wait_for()
        c.foto("36-actualizaciones")
        c.p.get_by_role("button", name="Bajarla").click()
        c.p.get_by_role("button", name="Reiniciar ahora").wait_for()
        c.foto("37-lista-para-instalar")
    finally:
        actualizador.revisar, actualizador.bajar = antes


PARRAFO = ["El presente contrato se celebra entre la empresa y el cliente, quienes acuerdan lo", "siguiente: la empresa entregará el proyecto en la fecha pactada y el cliente pagará el", "monto total al recibirlo. Cualquier cambio se hará por escrito y con la firma de los dos."]


def _hoja_foto(con_dibujo=True):
    """Una hoja «escaneada»: letras conocidas pintadas como imagen, con papel que no es blanco puro y un poco borrosas."""
    from PIL import Image, ImageDraw, ImageFilter, ImageFont
    k, letras = 3, RAIZ / "android/app/src/main/assets/documentos/fuentes"
    im = Image.new("RGB", (612 * k, 792 * k), "#F7F4EC" if con_dibujo else "white")
    d = ImageDraw.Draw(im)
    def t(x, y, texto, letra, sz, color="#1a1a1a", a="la"):
        d.text((x * k, y * k), texto, font=ImageFont.truetype(str(letras / f"{letra}.ttf"), int(sz * k)), fill=color, anchor=a)
    t(306, 60, "Contrato de servicios", "LiberationSans-Bold", 22, "#1F3A8A", "ma")
    for i, r in enumerate(PARRAFO):
        t(72, 110 + i * 17, r, "LiberationSerif-Regular", 12)
    for i, r in enumerate(["Segundo párrafo con letra distinta para revisar que cada uno conserve la suya. También", "lleva acentos: canción, año, camión y corazón."]):
        t(72, 180 + i * 16, r, "Carlito-Regular", 12)
    t(72, 230, "1. Primer punto de la lista", "LiberationSans-Regular", 11)
    t(72, 247, "2. Segundo punto de la lista", "LiberationSans-Regular", 11)
    t(540, 280, "Tulancingo, Hidalgo", "LiberationSans-Regular", 11, a="ra")
    if con_dibujo:
        d.rectangle([72 * k, 320 * k, 300 * k, 420 * k], fill="#0F766E")
        t(186, 350, "AVISO IMPORTANTE", "LiberationSans-Bold", 16, "#FFFFFF", "ma")
        t(186, 380, "Entrega el viernes", "LiberationSans-Regular", 12, "#FFFFFF", "ma")
    return im.filter(ImageFilter.GaussianBlur(.7))


@prueba
def diapositivas_fieles(e):
    """Degradados, tablas, gráficas, formas, giros y recortes: se ven y se presentan como en PowerPoint (las capturas se revisan a ojo)."""
    shutil.copy(RAIZ / "tests/muestras/fieles/diapositivas.pptx", MUESTRAS)
    e.abre("diapositivas.pptx", editar=False)
    e.p.keyboard.press("F5")
    e.p.wait_for_selector(".pz-hoja > *")
    for i in range(6):
        e.p.wait_for_timeout(500)
        e.foto(f"95-fiel-{i + 1}")
        assert not e.p.locator(".pz-hoja .sin-imagen").count()
        e.p.keyboard.press("ArrowRight")


def _ruido(mb):
    """Una foto que no se puede comprimir, de más o menos esos MB."""
    import numpy as np
    from io import BytesIO
    from PIL import Image
    lado = int((mb * 1_000_000 / 1.06) ** .5)
    b = BytesIO()
    Image.fromarray(np.random.default_rng(int(mb * 10) + len(_ruido.hechas)).integers(0, 255, (lado, lado, 3), dtype="uint8")).save(b, "JPEG", quality=70)
    _ruido.hechas.append(b.getvalue())
    return b.getvalue()


_ruido.hechas = []


def _pptx_grande(ruta, fotos):
    """base.pptx con una diapositiva más por cada foto, armada a mano para que pese de verdad."""
    import zipfile
    with zipfile.ZipFile(MUESTRAS / "base.pptx") as z, zipfile.ZipFile(ruta, "w", zipfile.ZIP_DEFLATED) as s:
        p = {n: z.read(n) for n in z.namelist()}
        tipos, pres, rels = (p[n].decode() for n in ("[Content_Types].xml", "ppt/presentation.xml", "ppt/_rels/presentation.xml.rels"))
        molde, mrels = p["ppt/slides/slide2.xml"].decode(), p["ppt/slides/_rels/slide2.xml.rels"].decode()
        R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        for i, f in enumerate(fotos):
            n = 100 + i
            pic = f'<p:pic xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="{R}"><p:nvPicPr><p:cNvPr id="{n}" name="F{n}"/><p:cNvPicPr/><p:nvPr/></p:nvPicPr><p:blipFill><a:blip r:embed="rId{n}"/><a:stretch><a:fillRect/></a:stretch></p:blipFill><p:spPr><a:xfrm><a:off x="5400000" y="3000000"/><a:ext cx="3000000" cy="3000000"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr></p:pic>'
            s.writestr(f"ppt/slides/slide{n}.xml", molde.replace("</p:spTree>", pic + "</p:spTree>"))
            s.writestr(f"ppt/slides/_rels/slide{n}.xml.rels", mrels.replace("</Relationships>", f'<Relationship Id="rId{n}" Type="{R}/image" Target="../media/g{n}.jpg"/></Relationships>'))
            s.writestr(zipfile.ZipInfo(f"ppt/media/g{n}.jpg"), f, zipfile.ZIP_STORED)
            tipos = tipos.replace("</Types>", f'<Override PartName="/ppt/slides/slide{n}.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/></Types>')
            rels = rels.replace("</Relationships>", f'<Relationship Id="rId{n}" Type="{R}/slide" Target="slides/slide{n}.xml"/></Relationships>')
            pres = pres.replace("</p:sldIdLst>", f'<p:sldId id="{5000 + n}" r:id="rId{n}"/></p:sldIdLst>')
        if 'Extension="jpg"' not in tipos:
            tipos = tipos.replace("<Default ", '<Default Extension="jpg" ContentType="image/jpeg"/><Default ', 1)
        p.update({"[Content_Types].xml": tipos.encode(), "ppt/presentation.xml": pres.encode(), "ppt/_rels/presentation.xml.rels": rels.encode()})
        for n, d in p.items():
            s.writestr(n, d)


def _abre_grande(e, ruta, listo):
    """Abre y mide: cuánto tarda en verse y cuánto llegó a quedarse sin responder la página."""
    mb = ruta.stat().st_size / 1e6
    e.js("(() => { window._traba = 0; let a = performance.now(); clearInterval(window._reloj); window._reloj = setInterval(() => { const b = performance.now(); window._traba = Math.max(window._traba, b - a - 50); a = b; }, 50); })()")
    t = time.monotonic()
    e.abre(ruta.name, editar=False)
    e.espera(listo, timeout=90000)
    seg = time.monotonic() - t - .5
    print(f"   {ruta.name}: {mb:.0f} MB, abrió en {seg:.1f} s; lo más que se trabó: {e.js('window._traba') / 1000:.1f} s", flush=True)
    return seg


@prueba
def presentacion_enorme(e):
    """Más grande que el tope de 150 MB que había: abre, se presenta, se edita, se guarda y no se daña."""
    import hashlib
    import zipfile
    ruta = MUESTRAS / "enorme.pptx"
    foto = [_ruido(9) for _ in range(4)]
    _pptx_grande(ruta, [f + bytes([i]) for i in range(int(os.environ.get("GRANDES", "10"))) for f in foto])  # distintas entre sí
    antes = hashlib.sha256(ruta.read_bytes()).hexdigest()
    assert ruta.stat().st_size > 150e6, ruta.stat().st_size
    seg = _abre_grande(e, ruta, "document.querySelector('.dia .fig')")
    assert seg < 40, seg
    e.p.keyboard.press("F5")
    e.p.wait_for_selector(".pz-hoja > *")
    t = time.monotonic()
    for _ in range(9):
        e.p.keyboard.press("ArrowRight")
        e.p.wait_for_timeout(250)
    e.espera("[...document.querySelectorAll('.pz-hoja img')].every(i => i.complete && i.naturalWidth)", timeout=20000)
    print(f"   nueve diapositivas en {time.monotonic() - t:.1f} s", flush=True)
    e.foto("91-enorme-presenta")
    e.p.keyboard.press("Escape")
    e.espera("document.querySelector('#pantalla').hidden")
    e.p.locator("#lapiz").click()
    e.espera("!document.body.classList.contains('viendo')")
    z = e.p.locator(".dia .zona .p").first
    z.click()
    z.click()
    e.p.keyboard.press("End")
    e.p.keyboard.type(" EDITADO")
    e.p.wait_for_timeout(600)
    e.foto("92-enorme-edita")
    print("   juntar y mandar (ms):", e.js("""async () => { const v = window.barkPc.app.vista, a = performance.now(), b = await v.bytes(), c = performance.now(); await (await import(new URL('js/puente.js', location.href))).mandar(b); return [c - a, performance.now() - c].map(Math.round); }"""), flush=True)
    t = time.monotonic()
    fin = _guarda(e)
    print(f"   guardó en {time.monotonic() - t:.1f} s", flush=True)
    igual(hashlib.sha256(ruta.read_bytes()).hexdigest(), antes)  # el original, intacto
    with zipfile.ZipFile(ruta) as a, zipfile.ZipFile(fin) as b:
        igual(b.testzip(), None)
        igual(sorted(a.namelist()), sorted(b.namelist()))
        assert all(a.getinfo(n).CRC == b.getinfo(n).CRC for n in a.namelist() if "/media/" in n)
        assert any("EDITADO" in b.read(n).decode("utf-8", "replace") for n in b.namelist() if n.startswith("ppt/slides/slide"))
    # Lo que se escribe después de guardar tampoco se pierde, y el cursor sigue donde estaba.
    e.p.keyboard.type(" OTRAVEZ")
    e.p.wait_for_timeout(600)
    e.p.keyboard.press("Control+s")
    e.p.wait_for_timeout(1500)
    e.espera("!window.barkPc.app.sucio", timeout=30000)
    with zipfile.ZipFile(e.js("window.barkPc.app.doc.copia || window.barkPc.app.doc.uri")) as b:
        assert any("OTRAVEZ" in b.read(n).decode("utf-8", "replace") for n in b.namelist() if n.startswith("ppt/slides/slide"))


@prueba
def otros_enormes(e):
    """PDF, Word y texto de más de 150 MB."""
    import docx
    from io import BytesIO
    from docx.shared import Pt
    from PIL import Image
    fotos = [_ruido(9) for _ in range(4)]
    hojas = [Image.open(BytesIO(f)) for f in fotos]
    (hojas[0]).save(MUESTRAS / "enorme.pdf", save_all=True, append_images=[hojas[i % 4] for i in range(1, 40)], resolution=300, quality=70)
    seg = _abre_grande(e, MUESTRAS / "enorme.pdf", "document.querySelector('.pag')?._k")
    assert seg < 60, seg
    e.p.keyboard.press("F5")
    e.p.wait_for_selector(".pz-hoja canvas")
    e.p.keyboard.press("ArrowRight")
    e.p.wait_for_timeout(1500)
    e.p.keyboard.press("Escape")
    d = docx.Document()
    d.add_paragraph("Documento con muchas fotos.")
    for i in range(36):
        d.add_picture(BytesIO(fotos[i % 4] + bytes([i])), width=Pt(300))
    d.save(MUESTRAS / "enorme.docx")
    assert min((MUESTRAS / f"enorme.{x}").stat().st_size for x in ("pdf", "docx")) > 150e6
    seg = _abre_grande(e, MUESTRAS / "enorme.docx", "document.querySelector('.hoja')")
    assert seg < 60, seg
    with open(MUESTRAS / "enorme.log", "wb") as f:
        bloque = "".join(f"2026-12-31 08:{i % 60:02d} renglón {i} con acentos: canción\n" for i in range(20000)).encode()
        for _ in range(160_000_000 // len(bloque) + 1):
            f.write(bloque)
        f.write("EL FINAL\n".encode())
    seg = _abre_grande(e, MUESTRAS / "enorme.log", "window.barkPc.app.vista?.P?.length > 40")
    assert seg < 30, seg
    e.p.locator("#lapiz").click()
    e.js("window.barkPc.app.vista.irPieza(window.barkPc.app.vista.P.length - 1)")
    assert "EL FINAL" in e.js("window.barkPc.app.vista.a.value")
    e.p.keyboard.press("Control+End")
    e.p.keyboard.type("AGREGADO")
    e.p.wait_for_timeout(300)
    e.foto("93-texto-enorme")
    fin = _guarda(e)
    igual(fin.stat().st_size, (MUESTRAS / "enorme.log").stat().st_size + 8)


def _guarda(e, archivo=None):
    """Guarda una copia y devuelve dónde quedó."""
    e.p.keyboard.press("Control+s")
    e.p.wait_for_timeout(300)
    if e.p.get_by_text("Guardar una copia").count():
        e.p.get_by_text("Guardar una copia").first.click()
    e.espera("window.barkPc.app.doc.guardado && !window.barkPc.app.sucio", timeout=30000)
    ruta = Path(e.js("window.barkPc.app.doc.copia || window.barkPc.app.doc.uri"))
    if archivo:
        (SALIDA / archivo).write_bytes(ruta.read_bytes())
    return ruta


#: Dónde está en la pantalla el texto de un PDF que contiene ciertas palabras.
DONDE = """async ([i, t, que]) => { const v = window.barkPc.app.vista, o = await v.p.objetos(i), l = que === 'leido' ? v.leidas?.get(i) || [] : o.textos, x = l.find(q => (q.t || q.r.map(r => r.t).join(' ')).includes(t)); if (!x) return null;
  const r = v.vista4(i, x.caja), h = v.hoja(i).getBoundingClientRect(), k = h.width / v.vps[i].width; return { x: h.left + r[0] * k, y: h.top + r[1] * k, w: r[2] * k, h: r[3] * k, sz: x.sz, alinea: x.alinea, t: x.t || x.r.map(r => r.t).join(' '), b: x.b ?? x.r[0].negrita, nombre: x.nombre || x.r[0].nombre, color: x.color || x.r[0].color, subrayado: (x.figs || []).length }; }"""


def _clic_en(e, c, dx=.5, dy=.5):
    e.p.mouse.click(c["x"] + c["w"] * dx, c["y"] + c["h"] * dy)


@prueba
def pdf_con_texto(e):
    """El texto de verdad se abre como texto: un clic, el cursor donde se tocó, y toda la barra de formato."""
    e.abre("ocho.pdf")
    e.p.wait_for_timeout(1500)
    c = e.js(DONDE, [0, "Línea 3", "texto"])
    assert c, e.js("window.barkPc.app.vista.p.objetos(0).then(o => o.textos.map(t => t.r.map(r => r.t)))")
    _clic_en(e, c)
    e.espera("window.barkPc.app.vista.ed")
    e.p.wait_for_timeout(400)
    e.foto("80-pdf-escribe")
    e.p.keyboard.type("XYZ ")
    texto = e.js("window.barkPc.app.vista.ed.e.textContent")
    assert "XYZ " in texto and not texto.endswith("XYZ "), texto  # se escribió donde se hizo clic, no al final
    e.p.keyboard.press("Control+a")
    e.p.keyboard.press("Control+b")
    e.p.keyboard.press("Control+u")
    e.p.locator("#barra .letra-pc").click()
    e.p.locator("#panel .chip", has_text="Verdana").click()
    e.p.locator("#barra .tam").click()
    e.p.locator("#panel .chip", has_text="14").first.click()
    e.p.locator("#barra .hb[aria-label=Centro]").click()
    e.foto("81-pdf-formato")
    e.p.locator("#barra .hb[aria-label=Listo]").click()
    e.espera("!window.barkPc.app.vista.ed && document.querySelector('#espera').hidden", timeout=20000)
    e.p.wait_for_timeout(700)
    e.foto("82-pdf-listo")
    ruta = _guarda(e)
    shutil.copy(ruta, MUESTRAS / "vuelto.pdf")
    e.abre("vuelto.pdf")
    e.p.wait_for_timeout(1200)
    c = e.js(DONDE, [0, "XYZ", "texto"])
    assert c and abs(c["sz"] - 14) < .2 and c["b"] and "Verdana" in c["nombre"] and c["subrayado"], c
    igual(c["alinea"], "c")


@prueba
def pdf_escaneado(e):
    """Una hoja que es una foto: sus letras se reconocen solas y se escriben en su lugar."""
    _hoja_foto().save(MUESTRAS / "escaneado.pdf", quality=85, resolution=216)
    t = time.monotonic()
    e.abre("escaneado.pdf")
    e.espera("window.barkPc.app.vista.leidas?.get(0)?.length >= 6", timeout=60000)
    print(f"   leyó la hoja en {time.monotonic() - t:.1f} s", flush=True)
    e.foto("83-escaneado-leido")
    leido = e.js("window.barkPc.app.vista.leidas.get(0).map(x => [x.t, x.sz, x.nombre, x.b, x.color, x.alinea])")
    print("  ", leido, flush=True)
    igual(leido[1][0], " ".join(PARRAFO))
    igual([leido[0][0], leido[0][3], leido[0][5]], ["Contrato de servicios", True, "c"])
    igual([leido[1][2], leido[2][2]], ["Times New Roman", "Calibri"])
    igual([x[3] for x in leido], [True, False, False, False, False, False, True, False])
    assert abs(leido[0][1] - 22) < 1.2 and abs(leido[1][1] - 12) < .7, leido
    c = e.js(DONDE, [0, "El presente", "leido"])
    _clic_en(e, c, .02, .12)
    e.espera("window.barkPc.app.vista.ed")
    e.p.wait_for_timeout(300)
    e.foto("84-escaneado-escribe")
    e.p.keyboard.press("Home")
    e.p.keyboard.type("NUEVO: ")
    e.p.keyboard.press("Escape")
    e.espera("!window.barkPc.app.vista.ed && document.querySelector('#espera').hidden", timeout=30000)
    c = e.js(DONDE, [0, "NUEVO: El presente", "texto"])
    assert c and "firma de los dos" in c["t"], c
    e.p.keyboard.press("Escape")
    c = e.js(DONDE, [0, "Contrato", "leido"])
    e.js("x => { const v = window.barkPc.app.vista; v.suelta(); v.elige(0, v.leidas.get(0).find(q => q.t.includes(x))); }", "Contrato")
    e.p.locator("#barra .hb[aria-label=Derecha]").click()
    e.espera("window.barkPc.app.vista.sel?.x.tipo === 'texto' && document.querySelector('#espera').hidden", timeout=30000)
    e.p.wait_for_timeout(900)
    e.js("window.barkPc.app.vista.suelta()")
    e.foto("85-escaneado-listo")
    ruta = _guarda(e, "escaneado.pdf")
    shutil.copy(ruta, MUESTRAS / "vuelto2.pdf")
    e.abre("vuelto2.pdf")
    e.p.wait_for_timeout(1200)
    assert e.js(DONDE, [0, "NUEVO: El presente", "texto"]) and e.js(DONDE, [0, "Contrato", "texto"])
    e.espera("window.barkPc.app.vista.leidas?.get(0)?.length >= 4", timeout=60000)
    quedan = e.js("window.barkPc.app.vista.leidas.get(0).map(x => x.t)")
    assert any("Segundo párrafo" in x for x in quedan) and not any("contrato" in x.lower() for x in quedan), quedan


@prueba
def word_con_hojas_de_imagen(e):
    """Un Word cuyas hojas son fotos: con un clic el texto queda escrito, con su formato, y se guarda como texto."""
    import docx
    from docx.shared import Pt
    _hoja_foto(False).save(CASA / "sola.png")
    _hoja_foto().crop((0, 0, 1836, 1380)).save(CASA / "mixta.png")
    d = docx.Document()
    d.add_paragraph("Texto de verdad antes de la imagen.")
    d.add_picture(str(CASA / "sola.png"), width=Pt(432))
    d.add_paragraph("Entre las dos.")
    d.add_picture(str(CASA / "mixta.png"), width=Pt(400))
    d.save(MUESTRAS / "fotos.docx")
    e.abre("fotos.docx")
    e.espera("document.querySelectorAll('.escrito .con-letras').length === 2", timeout=60000)
    e.foto("86-word-leido")
    clic = """n => { const x = document.querySelectorAll('.escrito .con-letras')[n], v = window.barkPc.app.vista; x.scrollIntoView({ block: 'start' }); const r = [...v.d._letras.values()][n + (window._ya || 0)], p = r.P.find(q => q.t.includes('El presente')), c = x.querySelector('img').getBoundingClientRect(); return [c.left + (p.x + 40) / r.W * c.width, c.top + (p.y + p.sz * .5) / r.H * c.height]; }"""
    e.p.mouse.click(*e.js(clic, 0))
    e.espera("document.querySelectorAll('.escrito .con-letras').length === 1", timeout=20000)
    e.p.keyboard.press("Home")
    e.p.keyboard.type("UNO ")
    e.p.keyboard.press("Shift+End")
    e.p.keyboard.press("Control+b")
    e.p.wait_for_timeout(600)
    e.foto("87-word-texto")
    e.js("window._ya = 1")
    e.p.mouse.click(*e.js(clic, 0))
    e.espera("!document.querySelector('.escrito .con-letras') && document.querySelectorAll('.escrito .caja-texto').length >= 6", timeout=30000)
    e.p.keyboard.press("Home")
    e.p.keyboard.type("DOS ")
    e.p.wait_for_timeout(600)
    e.foto("88-word-cajas")
    ruta = _guarda(e, "fotos.docx")
    q = docx.Document(str(ruta))
    parrafos = [x.text for x in q.paragraphs]
    assert "UNO " + " ".join(PARRAFO) in parrafos, parrafos
    titulo = next(x for x in q.paragraphs if x.text == "Contrato de servicios")
    assert titulo.runs[0].bold and titulo.alignment == 1, (titulo.runs[0].bold, titulo.alignment)
    xml = q.element.xml
    assert "DOS " in xml and xml.count("<w:txbxContent>") >= 6, xml.count("<w:txbxContent>")
    igual(len(q.inline_shapes), 0)
    shutil.copy(ruta, MUESTRAS / "vuelto.docx")
    e.abre("vuelto.docx", editar=False)
    e.p.wait_for_timeout(900)
    e.foto("89-word-reabierto")


@prueba
def diapositiva_con_foto(e):
    """Una diapositiva que es una imagen completa: su texto se vuelve cuadros de texto en el mismo lugar."""
    from base64 import b64encode
    from io import BytesIO
    b = BytesIO()
    _hoja_foto().crop((0, 100, 1836, 1380)).save(b, "PNG")
    e.abre("base.pptx")
    e.js("""async b => { const v = window.barkPc.app.vista, d = Uint8Array.from(atob(b), c => c.charCodeAt(0)); v.paso(() => v.p.agregarImagen(v.d, d, 'png', 1836, 1280)); v.ver(v.i); }""", b64encode(b.getvalue()).decode())
    e.espera("document.querySelector('.fig.con-letras')", timeout=60000)
    n = e.js("document.querySelectorAll('.dia>.fig[data-fig]').length")
    e.p.mouse.click(*e.js("(() => { const f = document.querySelector('.fig.con-letras'), v = window.barkPc.app.vista, r = v.p._letras.get(f._letras), p = r.P.find(q => q.t.includes('El presente')), c = f.getBoundingClientRect(); return [c.left + (p.x + 40) / r.W * c.width, c.top + (p.y + p.sz * .5) / r.H * c.height]; })()"))
    e.espera("n => document.querySelectorAll('.dia>.fig[data-fig]').length >= n + 6", arg=n, timeout=30000)
    e.p.wait_for_timeout(400)
    e.p.keyboard.press("Home")
    e.p.keyboard.type("TRES ")
    e.p.wait_for_timeout(600)
    e.foto("90-pptx-texto")
    ruta = _guarda(e, "fotos.pptx")
    import zipfile
    with zipfile.ZipFile(ruta) as z:
        assert any("TRES " in z.read(x).decode("utf-8", "replace") for x in z.namelist() if x.startswith("ppt/slides/slide"))


@prueba
def pedidos_del_dia(e):
    """Con un programa de verdad enfrente: acomodarlo, teclear en él, capturas y tema."""
    import winreg
    from conectores import pedidos
    from nucleo import mirada
    p, hwnd, sale = otro_programa("uno dos tres")
    try:
        mirada.al_frente(hwnd)
        igual(mirada.ventana_de_trabajo(), hwnd)
        igual(pedidos.acomodar_ventana("maximizar"), "Listo, en grande.")
        time.sleep(.5)
        ancho = mirada.rectangulo(hwnd)[2] - mirada.rectangulo(hwnd)[0]
        print("MAXIMIZADA", mirada.rectangulo(hwnd), flush=True)
        pedidos.acomodar_ventana("izquierda")
        time.sleep(1.2)
        x0, _y, x1, _z = mirada.rectangulo(hwnd)
        print("IZQUIERDA", x0, x1, flush=True)
        assert x0 < 20 and x1 - x0 < ancho * .75, (x0, x1, ancho)
        mirada.al_frente(hwnd)
        mirada.copiar("PEGADO ñ")
        igual(pedidos.pulsar("pegar", dice="Pegado."), "Pegado.")
        time.sleep(.5)
        assert sale.is_file() and "PEGADO ñ" in sale.read_text(encoding="utf-8"), "no pegó en el programa"
        igual(pedidos.pulsar("alt+f4"), "Ese atajo cierra cosas. Mejor dime qué cierro.")
        n = len(COPIADOS)
        igual(pedidos.captura("ventana"), "Guardé la captura y la dejé copiada.")
        from PIL import Image
        im = Image.open(COPIADOS[-1])
        igual((len(COPIADOS), im.size), (n + 1, (mirada.rectangulo(hwnd)[2] - mirada.rectangulo(hwnd)[0], mirada.rectangulo(hwnd)[3] - mirada.rectangulo(hwnd)[1])))
        k = r"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize"
        for oscuro in (True, False):
            pedidos.tema_de_windows(oscuro)
            with winreg.OpenKey(winreg.HKEY_CURRENT_USER, k) as q:
                igual(winreg.QueryValueEx(q, "AppsUseLightTheme")[0], 0 if oscuro else 1)
        igual(pedidos.acomodar_ventana("minimizar"), "Listo, la escondí.")
        time.sleep(.3)
        assert mirada._u.IsIconic(hwnd)
        mirada._u.ShowWindow(hwnd, 9)
        mirada.al_frente(hwnd)
        pedidos.cerrar_ventana()
        p.wait(10)
        print("SUENA", pedidos.que_suena(), flush=True)
    finally:
        p.kill()


class Obras(Centro):
    """La página Archivos, manejada como cuando se le pide con la voz."""

    def __init__(self, base):
        super().__init__(base, "archivos")
        self.v = next(reversed(self.s.ventanas.values()))

    def haz(self, obra, rutas, timeout=60000, **op):
        """Regresa los archivos que salieron (rutas) y lo que dice la pantalla."""
        antes = {x for x in (CASA / "Documentos").rglob("*") if x.is_file()}
        self.js("document.querySelector('.a-hecho')?.remove(); document.querySelector('#tostada').hidden = true; document.querySelector('#tostada').textContent = ''")
        for r in rutas:
            self.v.permitir(str(r))
        self.v.avisar("datos", rutas=[str(r) for r in rutas], obra=obra, op=op)
        self.espera("document.querySelector('.a-hecho') || !document.querySelector('#tostada').hidden && document.querySelector('#tostada').textContent", timeout=timeout)
        self.p.wait_for_timeout(60)
        dice = self.js("document.querySelector('.a-hecho')?.innerText || ''")
        assert dice, f"{obra}: {self.tostada()}"
        return sorted((x for x in (CASA / "Documentos").rglob("*") if x.is_file() and x not in antes), key=lambda x: (len(x.name), x.name)), dice

    def falla(self, obra, rutas, **op):
        try:
            self.haz(obra, rutas, **op)
        except AssertionError as error:
            return str(error)
        raise AssertionError(f"{obra} no avisó")


def _copia(nombre, como=None):
    d = CASA / "obras"
    d.mkdir(exist_ok=True)
    f = d / (como or nombre)
    if not f.exists():
        shutil.copy(MUESTRAS / nombre, f)
    return f


def _hace(nombre, datos):
    d = CASA / "obras"
    d.mkdir(exist_ok=True)
    (d / nombre).write_bytes(datos if isinstance(datos, bytes) else datos.encode("utf-8"))
    return d / nombre


@prueba
def archivos_pagina(e):
    """A mano: elegir, ver lo que se puede, hacer una cosa, seguir con lo que salió."""
    from PyPDF2 import PdfReader
    a, b = _copia("tres.pdf", "Tarea uno.pdf"), _copia("ocho.pdf", "Apuntes de toda la clase de ética profesional.pdf")
    c = Centro(e, "archivos")
    c.espera("document.querySelectorAll('#pagina .c-pieza').length > 50")
    c.foto("90-archivos")
    ELIGE[:] = [str(a), str(b)]
    c.p.get_by_role("button", name="Elegir archivos").click()
    c.espera("document.querySelectorAll('.a-f').length === 2")
    c.p.wait_for_timeout(500)
    c.foto("91-elegidos")
    c.con_zoom("91-elegidos")
    c.p.get_by_role("button", name="Antes", exact=True).click()
    c.espera("/Apuntes/.test(document.querySelector('.a-f b').textContent)")
    c.p.get_by_role("searchbox").fill("unir")
    c.p.locator(".c-pieza", has_text="Unir en un PDF").click()
    c.espera("document.querySelector('.a-hecho .a-sale')", timeout=40000)
    c.foto("92-unido")
    f = next((CASA / "Documentos").rglob("Apuntes* (unido).pdf"))
    igual(len(PdfReader(str(f)).pages), 11)
    c.p.get_by_role("button", name="Copiar el archivo").click()
    c.espera("/Copiado/.test(document.querySelector('#tostada').textContent)")
    assert COPIADOS[-1].endswith("(unido).pdf"), COPIADOS
    c.p.get_by_role("button", name="Hacerle algo más").click()
    c.espera("document.querySelectorAll('.a-f').length === 1 && !document.querySelector('.a-hecho')")
    c.p.get_by_role("searchbox").fill("marca")
    c.p.locator(".c-pieza", has_text="Marca de agua").click()
    c.p.get_by_label("Texto").fill("BORRADOR")
    c.p.wait_for_timeout(400)
    c.foto("93-opciones")
    c.p.get_by_role("button", name="Hacer", exact=True).click()
    c.espera("/con marca/.test(document.querySelector('.a-hecho')?.innerText || '')", timeout=30000)
    c.p.get_by_role("searchbox").fill("contra")
    c.p.locator(".c-pieza", has_text="Ponerle contraseña").click()
    c.p.get_by_label("Contraseña").fill("gato azul")
    c.p.get_by_label("Otra vez").fill("gato rojo")
    c.p.get_by_role("button", name="Hacer", exact=True).click()
    c.espera("/no son iguales/.test(document.querySelector('#tostada').textContent)")


@prueba
def archivos_pdf(e):
    from PyPDF2 import PdfReader
    o = Obras(e)
    tres, ocho, word = _copia("tres.pdf"), _copia("ocho.pdf"), _copia("base.docx")
    pag = lambda f: len(PdfReader(str(f)).pages)
    f, _ = o.haz("unir", [tres, word, _copia("foto.jpg")])
    igual(len(f), 1)
    assert pag(f[0]) >= 5, pag(f[0])
    f, _ = o.haz("dividir", [ocho], cada=3)
    igual([pag(x) for x in f], [3, 3, 2])
    f, _ = o.haz("dividir", [ocho], en=2)
    igual([pag(x) for x in f], [4, 4])
    f, d = o.haz("dividir", [ocho], cada=1)
    igual(len(f), 8)
    assert f[0].parent.name != "Bark" and "su propia carpeta" in d, (f[0], d)
    f, _ = o.haz("sacarpag", [ocho], pag="2-3, última")
    igual(pag(f[0]), 3)
    f, d = o.haz("borrarpag", [ocho], pag="1, 4")
    igual(pag(f[0]), 6)
    assert "6 páginas" in d, d
    f, _ = o.haz("girarpag", [tres], g="90", pag="2")
    igual([int(p.get("/Rotate") or 0) % 360 for p in PdfReader(str(f[0])).pages], [0, 90, 0])
    f, _ = o.haz("ordenar", [tres])
    igual(PdfReader(str(f[0])).pages[0].extract_text().strip()[:12], PdfReader(str(tres)).pages[2].extract_text().strip()[:12])
    f, _ = o.haz("numerar", [tres], total=True)
    assert re.search(r"2\s*de\s*3", PdfReader(str(f[0])).pages[1].extract_text()), PdfReader(str(f[0])).pages[1].extract_text()[-40:]
    f, _ = o.haz("marca", [tres], texto="Confidencial")
    igual(pag(f[0]), 3)
    f, _ = o.haz("clave", [tres], clave="abc 123", otra="abc 123")
    assert b"/Encrypt" in f[0].read_bytes() and b"AESV" in f[0].read_bytes()
    assert "tiene contraseña" in o.falla("numerar", f)
    o.falla("sinclave", f, clave="mal")
    g, _ = o.haz("sinclave", f, clave="abc 123")
    assert not PdfReader(str(g[0])).is_encrypted
    igual(pag(g[0]), 3)
    f, d = o.haz("comprimir", [ocho], nivel="fuerte")
    assert f and f[0].stat().st_size < ocho.stat().st_size or "ya pesa lo mínimo" in d, d
    f, d = o.haz("sindatos", [tres, word])
    igual(len(f), 2)
    import docx
    igual(docx.Document(str(f[1] if f[1].suffix == ".docx" else f[0])).core_properties.author, "")
    f, _ = o.haz("aword", [tres])
    assert len("\n".join(p.text for p in docx.Document(str(f[0])).paragraphs)) > 20
    f, _ = o.haz("aimagen", [tres], ext="png", dpi="110", pag="")
    from PIL import Image
    igual(len(f), 3)
    assert min(Image.open(f[0]).size) > 800, Image.open(f[0]).size
    _f, d = o.haz("texto", [tres])
    assert len(o.js("document.querySelector('.a-texto').value")) > 20
    f, d = o.haz("apdf", [word, _copia("base.pptx"), _copia("base.xlsx"), _copia("leeme.md"), _copia("foto.jpg"), _copia("base.doc")], timeout=120000)
    igual(len(f), 6)
    assert all(pag(x) >= 1 for x in f)
    o.js("document.querySelector('#pagina').scrollTop = 0")
    o.foto("94-a-pdf")
    f, d = o.haz("imagenes", [_copia("base.pptx")]) if _tiene_fotos(MUESTRAS / "base.pptx", "ppt/media/") else ([1], "")
    assert f
    assert "No entendí las páginas" in o.falla("sacarpag", [tres], pag="40")
    assert o.falla("numerar", [_copia("roto.pdf")])


def _tiene_fotos(ruta, carpeta):
    import zipfile
    return any(n.startswith(carpeta) for n in zipfile.ZipFile(ruta).namelist())


@prueba
def archivos_office_y_texto(e):
    import csv
    import io
    import json
    import docx
    o = Obras(e)
    lee = lambda f: f.read_text(encoding="utf-8-sig")
    filas = lambda f: list(csv.reader(io.StringIO(lee(f))))
    a = _hace("Alumnos A.csv", "Nombre,Grupo,Promedio\nAna,401,9.5\nLuis,402,7\nAna,401,9.5\nPepe,401,8.25\n")
    b = _hace("Alumnos B.csv", "Nombre,Promedio,Grupo\nÉrika,10,403\n")
    f, _ = o.haz("unirtablas", [a, b], como="filas")
    tabla = filas(o.haz("acsv", f)[0][0])
    igual(tabla[0][:3], ["Nombre", "Grupo", "Promedio"])
    assert ["Érika", "403", "10"] in [r[:3] for r in tabla] and len(tabla) == 6, tabla
    f, d = o.haz("repetidas", [a])
    igual(len(filas(f[0])), 4)
    f, _ = o.haz("ordentabla", [a], col="Promedio", al="z")
    igual([r[2] for r in filas(f[0])[1:]], ["9.5", "9.5", "8.25", "7"])
    assert "No encontré la columna" in o.falla("ordentabla", [a], col="Edad")
    f, _ = o.haz("partirtabla", [a], col="Grupo")
    igual(len(f), 2)
    _f, d = o.haz("resumen", [a])
    assert "34.25" in d and "8.56" in d, d
    o.foto("95-resumen")
    f, _ = o.haz("aexcel", [a])
    igual(f[0].suffix, ".xlsx")
    j = json.loads(lee(o.haz("ajson", f)[0][0]))
    igual(j[0], {"Nombre": "Ana", "Grupo": 401, "Promedio": 9.5})
    f, _ = o.haz("json", [_hace("d.json", '{"a":[1,2],"ñ":"x"}')], modo="2")
    assert "\n  " in lee(f[0]) and "ñ" in lee(f[0])
    w1, w2 = CASA / "obras/Contrato viejo.docx", CASA / "obras/Contrato nuevo.docx"
    for w, t in ((w1, "treinta días"), (w2, "sesenta días")):
        x = docx.Document()
        x.add_heading("Contrato de renta", 1)
        for i in range(12):
            x.add_paragraph(f"Cláusula {i + 1}. Las partes están de acuerdo en lo que sigue.")
        q = x.add_paragraph("El aviso se da con ")
        q.add_run(t[:4]).bold = True
        q.add_run(t[4:] + " de anticipación.")
        x.save(str(w))
    _f, d = o.haz("comparar", [w1, w2])
    assert "1 parte distinta" in d and "renglones iguales" in d, d
    igual(o.js("[...document.querySelectorAll('.a-dif del')].map(x => x.textContent).join('')").strip(), "treinta")
    o.foto("96-comparar")
    _f, d = o.haz("comparar", [w1, w1])
    assert "lo mismo" in d
    f, _ = o.haz("unirword", [w1, w2, _copia("base.docx")], salto=True)
    t = "\n".join(p.text for p in docx.Document(str(f[0])).paragraphs)
    assert "treinta días" in t and "sesenta días" in t and t.count("Contrato de renta") == 2
    f, d = o.haz("reemplazar", [w1, w2, a], de="días", a="semanas", igual=False)
    igual(len(f), 2)
    assert any("treinta semanas" in "\n".join(p.text for p in docx.Document(str(x)).paragraphs) for x in f)
    _f, d = o.haz("contar", [w1])
    assert re.search(r"1\d\d", d), d
    f, _ = o.haz("lineas", [_hace("lista.txt", "pera\nárbol\npera\n\nuva\n")], que="unicos")
    igual([x for x in lee(f[0]).splitlines() if x], ["pera", "árbol", "uva"])
    f, _ = o.haz("utf8", [_hace("raro.txt", "aÃ±o nuevo, canciÃ³n".encode())])
    igual(lee(f[0]).strip(), "año nuevo, canción")
    f, _ = o.haz("ahtml", [_copia("leeme.md")])
    assert "<h1" in lee(f[0])
    f, _ = o.haz("zip", [a, b, w1])
    import zipfile
    igual(len(zipfile.ZipFile(f[0]).namelist()), 3)
    g, d = o.haz("unzip", f)
    igual(len(g), 3)
    _f, d = o.haz("huella", [a, _hace("igual.csv", a.read_bytes())])
    assert "idénticos" in d, d


@prueba
def archivos_fotos_nombres_y_busqueda(e):
    from PIL import Image
    o = Obras(e)
    foto = _copia("foto.jpg")
    w, h = Image.open(foto).size
    f, _ = o.haz("tamano", [foto], w="50%", h="", modo="caber")
    igual(Image.open(f[0]).size, (round(w / 2), round(h / 2)))
    f, _ = o.haz("tamano", [foto], w="1080", h="1350", modo="llenar")
    igual(Image.open(f[0]).size, (1080, 1350))
    f, _ = o.haz("girarfoto", [foto], g="90")
    igual(Image.open(f[0]).size, (h, w))
    f, _ = o.haz("formato", [foto], ext="webp")
    igual(Image.open(f[0]).format, "WEBP")
    f, _ = o.haz("ligera", [_copia("hoja_torcida.jpg")], kb=90)
    assert f[0].stat().st_size <= 90 * 1024, f[0].stat().st_size
    f, _ = o.haz("collage", [foto, _copia("hoja_torcida.jpg"), foto.with_name("foto.jpg")], cols=0, aire=12, fondo="#ffffff")
    igual(len(f), 1)
    f, _ = o.haz("letrero", [foto], texto="© Prueba", donde="abajo")
    f, _ = o.haz("gris", [foto], f="grayscale(1)")
    r, g, b = Image.open(f[0]).convert("RGB").getpixel((w // 2, h // 2))
    assert abs(r - g) < 6 and abs(g - b) < 6, (r, g, b)
    c = CASA / "viaje"
    c.mkdir()
    l = [c / f"IMG_{i}.jpg" for i in (11, 12, 13)]
    for x in l:
        shutil.copy(foto, x)
        o.v.permitir(str(x))
    o.v.avisar("datos", rutas=[str(x) for x in l], obra="renombrar", op={"nombre": "Viaje a la playa"}, habla=True)
    o.espera("/Viaje a la playa 3/.test(document.querySelector('.a-previa')?.textContent || '')")
    o.p.wait_for_timeout(300)
    o.foto("97-renombrar")
    assert l[0].exists(), "renombró sin preguntar"
    o.p.get_by_role("button", name="Renombrar 3").click()
    o.espera("/Renombrados/.test(document.querySelector('.a-hecho')?.innerText || '')")
    igual(sorted(x.name for x in c.iterdir()), ["Viaje a la playa 1.jpg", "Viaje a la playa 2.jpg", "Viaje a la playa 3.jpg"])
    o.p.get_by_role("button", name="Regresar los nombres de antes").click()
    o.espera("/su nombre de antes/.test(document.querySelector('#tostada').textContent)")
    igual(sorted(x.name for x in c.iterdir()), ["IMG_11.jpg", "IMG_12.jpg", "IMG_13.jpg"])
    casa = CASA / "casa_busca"
    for n in ("Descargas", "Documentos", "Escritorio"):
        (casa / n).mkdir(parents=True)
    shutil.copy(MUESTRAS / "base.docx", casa / "Descargas/otro.docx")
    (casa / "Documentos/notas de la renta.txt").write_text("Pagar antes del día cinco.\nEl depósito de garantía son dos meses.", encoding="utf-8")
    os.environ["BARK_CASA_PRUEBA"] = str(casa)
    try:
        _f, d = o.haz("buscar", [], q="deposito de garantia", donde="todo")
        assert "notas de la renta.txt" in d and "dos meses" in d, d
        o.foto("98-buscar")
        _f, d = o.haz("buscar", [], q="zanahoria morada", donde="todo")
        assert "notas de la renta" not in d, d
    finally:
        os.environ.pop("BARK_CASA_PRUEBA", None)
    v = _asset("m_video.mp4", "Junta larga.mp4")
    f, _ = o.haz("cortar", [v], de="0:02", a="0:05")
    from nucleo import cinta
    dura = cinta.Lector(str(f[0])).ms
    print(f"CORTE {dura} ms de {cinta.Lector(str(v)).ms}", flush=True)
    assert abs(dura - 3000) < 500, dura
    f, _ = o.haz("cortar", [_asset("t_cancion.m4a", "Canción.m4a")], de="0:01", a="0:03")
    assert abs(cinta.Lector(str(f[0])).ms - 2000) < 400


if __name__ == "__main__":
    codigo = principal()
    sys.stdout.flush()
    sys.stderr.flush()
    os._exit(codigo)  # la ventana principal usa Tk en otro hilo: al cerrar Python por las buenas, Tcl se queja


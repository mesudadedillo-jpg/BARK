"""Archivos y pedidos de todos los días: que se entiendan como se dicen y que se hagan bien."""
import json
import os
import tempfile
import time
import unittest
import zipfile
from pathlib import Path
from unittest import mock

from conectores import pedidos, taller
from nucleo import cerebro, leer_todo

D = cerebro._accion_directa


class Entender(unittest.TestCase):
    def que(self, dicho, que, cual="ultimo", tipo=None, **op):
        h, p = D(dicho) or (None, {})
        self.assertEqual(h, "trabajar_archivos", dicho)
        self.assertEqual((p["que"], p["cual"]), (que, cual), dicho)
        if tipo:
            self.assertEqual(p["tipo"], tipo, dicho)
        self.assertEqual(p.get("opciones") or {}, op, dicho)

    def test_archivos(self):
        q = self.que
        q("Une mis últimos tres PDF", "unir", "ultimo:3", "pdf")
        q("oye, quiero que me unas mis últimos 2 pdf por favor", "unir", "ultimo:2")
        q("junta los últimos dos word en uno", "unirword", "ultimo:2")
        q("une mis pdf", "unir", "elegir")
        q("une los últimos tres excel", "unirtablas", "ultimo:3")
        q("haz un collage con mis últimas 4 fotos", "collage", "ultimo:4", "foto")
        q("divide el último PDF en 3 partes", "dividir", en=3)
        q("divide el pdf tesis cada 10 páginas", "dividir", "nombre:tesis", cada=10)
        q("saca las páginas 2 a 5 del último PDF", "sacarpag", pag="2-5")
        q("quítale la última página al último pdf", "borrarpag", pag="última")
        q("borra las páginas 1 y 4 del pdf tarea", "borrarpag", "nombre:tarea", pag="1, 4")
        q("gira el último pdf a la izquierda", "girarpag", g="270")
        q("gira la última foto", "girarfoto", g="90")
        q("ponle marca de agua que diga Borrador Final al último pdf", "marca", texto="Borrador Final")
        q("ponle contraseña al último pdf", "clave")
        q("ponle contraseña", "clave", "esto")
        q("comprime el último pdf", "comprimir")
        q("comprime mis últimos 5 archivos en un zip", "zip", "ultimo:5")
        q("descomprime el último zip", "unzip")
        q("convierte el último word a pdf", "apdf", tipo="word")
        q("pasa a word el pdf apuntes", "aword", "nombre:apuntes", "pdf")
        q("pasa el último pdf a imágenes", "aimagen")
        q("convierte el último excel a csv", "acsv")
        q("compara mis últimos 2 word", "comparar", "ultimo:2")
        q("compara el word contrato viejo con el word contrato nuevo", "comparar", "nombre:contrato viejo|contrato nuevo")
        q("ordena el último excel por Promedio de mayor a menor", "ordentabla", col="Promedio", al="z")
        q("cambia Juan por Pedro en mis últimos 3 word", "reemplazar", "ultimo:3", de="Juan", a="Pedro")
        q("renombra mis últimas 10 fotos a Viaje a la Playa", "renombrar", "ultimo:10", nombre="Viaje a la Playa")
        q("haz la última foto de 1080 por 1350", "tamano", w="1080", h="1350", modo="llenar")
        q("recorta el último video del 0:30 al 1:15", "cortar", de="0:30", a="1:15")
        q("recorta el último video del minuto 1 al minuto 2 y medio", "cortar", de="1:00", a="2:30")
        q("resume el último pdf", "editor", orden="resume")
        q("lee el último pdf en voz alta", "leer")
        q("abre archivos", "", "esto")

    def test_preguntas(self):
        for dicho, esperado in {
            "¿Cuántas páginas tiene el último pdf?": ("datos_de_archivo", {"que": "paginas", "cual": "ultimo", "tipo": "pdf"}),
            "cuánto pesa el último video": ("datos_de_archivo", {"que": "peso", "cual": "ultimo", "tipo": "video"}),
            "abre lo que acabas de hacer": ("datos_de_archivo", {"que": "abrir", "cual": "hecho", "tipo": "archivo"}),
            "qué archivos descargué hoy": ("ultimos_archivos", {"tipo": "archivo", "cuando": "hoy"}),
            "busca en mis archivos contrato de Renta": ("buscar_dentro", {"texto": "contrato de Renta"}),
            "deshaz los nombres": ("deshacer_nombres", {}),
        }.items():
            self.assertEqual(D(dicho), esperado, dicho)

    def test_lo_de_siempre_no_cambia(self):
        for dicho, h in {"abre el pdf tarea": "abrir_en_editor", "comprime la última foto": "arreglar_foto", "convierte la última foto a png": "arreglar_foto", "transcribe el último audio": "transcribir_audio", "imagen a pdf": "imagenes_a_pdf", "abre mis documentos": "abrir_ubicacion",
                         "resume esto": "bark_encima", "saca el audio del último video": "sacar_audio", "minimiza todo": "minimizar_todo", "sube el volumen": "controlar_volumen", "cierra chrome": "cerrar_aplicacion", "pon una canción de Natalia Lafourcade": "buscar_y_reproducir_spotify",
                         "pausa la música": "controlar_spotify", "pon la alarma a las 7": "poner_alarma", "apaga la pc": "apagar_pc", "abre la calculadora": "abrir_aplicacion", "limpia mis descargas": "abrir_limpieza"}.items():
            self.assertEqual((D(dicho) or [None])[0], h, dicho)
        for dicho in ("une fuerzas", "borra el último pdf", "qué es mejor python o java", "tengo 2 perros y 3 gatos", "mi número es 775 123 4567", "2027-01-05", "elige una canción", "qué puedes hacer con un pdf", "recorta la foto"):
            self.assertIsNone(D(dicho), dicho)

    def test_pedidos(self):
        for dicho, esperado in {
            "apaga la pc en 30 minutos": ("apagar_pc", {"segundos": 1800}), "apaga la compu en media hora": ("apagar_pc", {"segundos": 1800}), "reinicia la pc en una hora y media": ("reiniciar_pc", {"segundos": 5400}),
            "modo oscuro": ("tema_de_windows", {"oscuro": True}), "quita el modo oscuro": ("tema_de_windows", {"oscuro": False}), "toma una captura": ("captura", {}), "captura de la ventana": ("captura", {"que": "ventana"}),
            "pon chrome a la izquierda": ("acomodar_ventana", {"como": "izquierda", "nombre": "chrome"}), "cierra la ventana": ("cerrar_ventana", {}), "pégalo": ("pulsar", {"atajo": "pegar", "dice": "Pegado."}),
            "busca audífonos en Mercado Libre": ("buscar_en_sitio", {"consulta": "audífonos", "sitio": "Mercado Libre"}), "abre youtube y busca Lofi": ("buscar_en_sitio", {"consulta": "Lofi", "sitio": "YouTube"}),
            "crea una carpeta que se llame Fotos 2027 en documentos": ("crear_carpeta_en", {"nombre": "Fotos 2027", "donde": "documentos"}), "elige entre pizza, tacos o sushi": ("al_azar", {"entre": ["pizza", "tacos", "sushi"]}),
            "vacía la papelera": ("abrir_papelera", {}), "qué canción es esta": ("que_suena", {}), "para el cronómetro": ("cronometro", {"que": "parar"}),
        }.items():
            self.assertEqual(D(dicho), esperado, dicho)

    def test_cuentas(self):
        for dicho, r in {"cuánto es el 15% de 340": "Son 51.", "cinco por ocho": "Son 40.", "treinta y cinco más doce": "Son 47.", "mil doscientos más iva": "Son 1,392.", "raíz cuadrada de 144": "Son 12.", "la mitad de 50": "Son 25.", "850 menos el 20%": "Son 680.",
                         "300 con 15% de propina": "Son 345.", "1,500 entre 4": "Son 375.", "dos al cubo": "Son 8.", "10 entre 3": "Son 3.33.", "5 menos 4": "Es 1.", "8 entre 0": "Entre cero no se puede.", "ciento veinte entre dos": "Son 60.", "dos mil veintisiete menos dos mil siete": "Son 20."}.items():
            self.assertEqual(pedidos.cuenta(taller._plano(dicho)), r, dicho)
        for no in ("775 123 4567", "2027-01-05", "5 de mayo", "el 15"):
            self.assertIsNone(pedidos.cuenta(no), no)

    def test_todas_existen(self):
        from conectores.registro import REGISTRO
        for h in ("trabajar_archivos", "datos_de_archivo", "ultimos_archivos", "buscar_dentro", "deshacer_nombres", "acomodar_ventana", "cerrar_ventana", "pulsar", "captura", "tema_de_windows", "calcular", "al_azar", "contrasena_nueva", "cronometro", "que_hay_en", "crear_carpeta_en", "que_suena"):
            self.assertIn(h, REGISTRO.herramientas)
        obras = Path("escritorio/web/centro/obras.js").read_text(encoding="utf-8")
        import re
        for q in set(re.findall(r'obra\("(\w+)"', Path("conectores/taller.py").read_text(encoding="utf-8"))) - {"editor"}:
            self.assertRegex(obras, rf"id: '{q}'", q)


class Hacer(unittest.TestCase):
    def setUp(self):
        self.t = tempfile.TemporaryDirectory()
        self.c = Path(self.t.name)
        for n in ("Descargas", "Escritorio", "Documentos"):
            (self.c / n).mkdir()
        self.m = mock.patch.dict(os.environ, {"BARK_CASA_PRUEBA": self.t.name, "BARK_DOCUMENTOS": str(self.c / "Documentos")})
        self.m.start()
        self.vistas = []
        self.p = [mock.patch("conectores.ventanas._pagina", lambda n, **d: self.vistas.append((n, d))), mock.patch("conectores.ventanas._lanzar", lambda *a, orden: self.vistas.append(("abre", orden)))]
        for x in self.p:
            x.start()

    def tearDown(self):
        for x in self.p:
            x.stop()
        self.m.stop()
        self.t.cleanup()

    def pon(self, ruta, texto="hola", hace=0):
        f = self.c / ruta
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_bytes(texto if isinstance(texto, bytes) else texto.encode())
        os.utime(f, (time.time() - hace,) * 2)
        return str(f)

    def test_escoge(self):
        a, b, c = self.pon("Descargas/a.pdf", hace=300), self.pon("Escritorio/Contrato de renta.pdf", hace=200), self.pon("Descargas/c.pdf", hace=100)
        self.pon("Descargas/x.docx")
        hecho = self.pon("Documentos/Bark/a (unido).pdf")
        self.assertEqual(taller._busca("ultimo", "pdf"), [c])
        self.assertEqual(taller._busca("ultimo:2", "pdf"), [b, c])  # del más viejo al más nuevo
        self.assertEqual(taller._busca("nombre:contrato renta", "pdf"), [b])
        self.assertEqual(taller._busca("nombre:no existe", "pdf"), [])
        self.assertEqual(taller._busca("hecho", "pdf"), [hecho])
        self.assertEqual(taller._busca("esto", "pdf"), [hecho])
        self.assertIsNone(taller._busca("esto", "word"))
        self.assertIsNone(taller._busca("elegir", "pdf"))
        self.assertEqual(taller.trabajar_archivos("unir", "ultimo:3", "pdf"), "Voy con eso.")
        self.assertEqual(self.vistas[-1], ("archivos", {"rutas": [a, b, c], "obra": "unir", "op": {}, "habla": True}))
        self.assertEqual(taller.trabajar_archivos("clave", "ultimo", "pdf", {"clave": "1234"}), "Ya lo tengo. Escribe ahí la contraseña.")
        self.assertEqual(self.vistas[-1][1]["op"], {})
        self.assertIn("Elige", taller.trabajar_archivos("unir", "elegir", "pdf"))
        self.assertIn("No encontré", taller.trabajar_archivos("unir", "nombre:zzz", "pdf"))

    def test_contesta(self):
        self.pon("Descargas/apuntes de física.txt", "uno dos tres, cuatro-cinco\nniño año", hace=5)
        self.assertEqual(taller.datos_de_archivo("palabras", "ultimo", "texto"), "«apuntes de física» tiene 6 palabras. Se lee en 1 minuto.")
        self.assertIn("pesa 1 KB", taller.datos_de_archivo("peso", "ultimo", "texto"))
        self.assertIn("es de ", taller.datos_de_archivo("fecha", "ultimo", "texto"))
        self.assertEqual(taller.datos_de_archivo("abrir", "ultimo", "texto"), "Lo abro.")
        self.assertIn("apuntes de física", taller.ultimos_archivos("texto"))
        self.assertIn("No encontré", taller.ultimos_archivos("video", "hoy"))
        try:
            from PyPDF2 import PdfWriter
        except ImportError:
            from pypdf import PdfWriter
        w = PdfWriter()
        for _ in range(3):
            w.add_blank_page(200, 200)
        with open(self.c / "Descargas/tres.pdf", "wb") as f:
            w.write(f)
        self.assertEqual(taller.datos_de_archivo("paginas", "nombre:tres", "pdf"), "«tres» tiene 3 páginas.")
        self.pon("Descargas/roto.pdf", b"%PDF-1.4 nada")
        self.assertIn("No pude contar", taller.datos_de_archivo("paginas", "nombre:roto", "pdf"))

    def test_busca_dentro(self):
        a = self.pon("Descargas/a.txt", "El CONTRATO de arrendamiento vence en marzo")
        b = str(self.c / "Descargas/b.docx")
        with zipfile.ZipFile(b, "w") as z:
            z.writestr("word/document.xml", "<w:document><w:body><w:p><w:r><w:t>Contra</w:t></w:r><w:r><w:t>to de Julián</w:t></w:r></w:p></w:body></w:document>")
        self.pon("Descargas/roto.docx", b"PK nada")
        r = leer_todo.buscar("contrato", [a, b, str(self.c / "Descargas/roto.docx")], lambda *_: True)
        self.assertEqual({x["ruta"] for x in r}, {a, b})
        self.assertTrue(all("ontrato" in x["trozo"] or "CONTRATO" in x["trozo"] for x in r), r)
        self.assertEqual([x["ruta"] for x in leer_todo.buscar("julian", [a, b], lambda *_: True)], [b])

    def test_renombra_y_zip(self):
        from escritorio import archivos
        l = [self.pon(f"Descargas/IMG_{i}.jpg", str(i)) for i in (1, 2, 3)]
        pares = archivos.nombres(l, "Viaje", "num")
        self.assertEqual([os.path.basename(z) for _a, z in pares], ["Viaje 1.jpg", "Viaje 2.jpg", "Viaje 3.jpg"])
        archivos.renombrar(pares)
        self.assertEqual(sorted(os.listdir(self.c / "Descargas")), ["Viaje 1.jpg", "Viaje 2.jpg", "Viaje 3.jpg"])
        self.assertEqual(Path(pares[1][1]).read_text(), "2")
        cadena = archivos.nombres([pares[0][1], pares[1][1]], "Viaje", "num")  # los mismos nombres: no se pisan
        archivos.renombrar(cadena)
        self.assertEqual(len(os.listdir(self.c / "Descargas")), 3)
        z = archivos.comprimir([p[1] for p in pares])
        c, n = archivos.descomprimir(str(z))
        self.assertEqual((n, len(list(Path(c).iterdir()))), (3, 3))

    def test_zip_malicioso(self):
        from escritorio import archivos
        f = self.c / "Descargas/malo.zip"
        with zipfile.ZipFile(f, "w") as z:
            z.writestr("../../fuera.txt", "x")
            z.writestr("bien.txt", "y")
        try:
            archivos.descomprimir(str(f))
        except Exception:
            pass
        self.assertFalse((self.c / "fuera.txt").exists() or (self.c / "Documentos/fuera.txt").exists() or (self.c.parent / "fuera.txt").exists())

    def test_carpetas_y_azar(self):
        self.assertIn("Creé", pedidos.crear_carpeta_en("Tareas: 2027", "escritorio"))
        self.assertTrue((self.c / "Escritorio/Tareas 2027").is_dir())
        self.assertIn("Ya hay", pedidos.crear_carpeta_en("Tareas: 2027", "escritorio"))
        self.assertIn("1 carpeta", pedidos.que_hay_en("escritorio"))
        self.assertIn(pedidos.al_azar(entre=["a", "b"]), ("A.", "B."))
        self.assertRegex(pedidos.al_azar(de=5, a=5), "El 5.")
        pedidos.cronometro()
        self.assertEqual(pedidos.cronometro("parar"), "Fueron cero segundos.")
        self.assertIn("No hay", pedidos.cronometro("ver"))
        copiado = []
        with mock.patch("nucleo.mirada.copiar", lambda t: copiado.append(t) or True):
            dice = pedidos.contrasena_nueva(20)
        self.assertEqual(len(copiado[0]), 20)
        self.assertNotIn(copiado[0], dice)
        self.assertEqual(pedidos.deletrear("canción"), "Canción: C, A, N, C, I, O con acento, N.")


if __name__ == "__main__":
    unittest.main()

"""Lo que une a Bark con sus ventanas: qué se entiende al pedirlas y que las piezas de Android sigan encajando."""

import re
import unittest
from pathlib import Path

from conectores import ventanas
from escritorio import parches
from nucleo.cerebro import _normalizar, _original

RAIZ = Path(__file__).resolve().parent.parent
ANDROID = RAIZ / "android/app/src/main/assets/documentos"
WEB = RAIZ / "escritorio/web/editor/js"


class TestPedirVentanas(unittest.TestCase):
    def pide(self, mensaje):
        return ventanas.orden(mensaje.strip().rstrip(" .!"), _normalizar(mensaje).strip().rstrip(" .!"), _original)

    def test_lo_que_se_entiende_sin_ia(self):
        for dicho, que in {
            "abre el editor": "abrir_editor", "Ventana de Spotify": "ventana_spotify", "abre las herramientas": "centro_de_herramientas", "Actualízate": "actualizar_bark",
            "imagen a PDF": "imagenes_a_pdf", "convierte mis fotos en un pdf": "imagenes_a_pdf", "pasa estas imágenes a PDF": "imagenes_a_pdf", "escanea la libreta": "imagenes_a_pdf",
        }.items():
            self.assertEqual((self.pide(dicho) or ("nada",))[0], que, dicho)

    def test_abrir_un_archivo_por_su_nombre(self):
        self.assertEqual(self.pide("Abre el PDF Técnicas de Depuración"), ("abrir_en_editor", {"nombre": "Técnicas de Depuración", "tipo": "pdf"}))

    def test_ensenar_una_respuesta(self):
        self.assertEqual(self.pide("Cuando te diga ya llegué responde bienvenido a casa"), ("ensenar_respuesta", {"cuando": "ya llegué", "di": "Bienvenido a casa"}))

    def test_lo_demas_sigue_su_camino(self):
        for dicho in ("abre spotify", "pon música", "abre word", "abre el editor de video", "¿qué hora es?", "mándale la foto a mamá", "busca imágenes de gatos"):
            self.assertIsNone(self.pide(dicho), dicho)


class TestPiezasCompartidas(unittest.TestCase):
    """Si Android cambia una línea que la PC adapta, esto avisa antes de que falle en silencio."""

    def test_cada_cambio_encuentra_su_texto_una_vez(self):
        for archivo, cambios in parches.PARCHES.items():
            texto = (ANDROID / archivo).read_text(encoding="utf-8")
            for viejo, _nuevo in cambios:
                self.assertEqual(texto.count(viejo), 1, f"{archivo}: {viejo[:80]}")

    def test_lo_que_la_pc_importa_existe(self):
        for f in WEB.glob("*.js"):
            for nombres, de in re.findall(r"^import \{([^}]*)\} from '\./([\w.]+)';", f.read_text(encoding="utf-8"), re.M):
                origen = WEB / de if (WEB / de).is_file() else ANDROID / "js" / de
                texto = origen.read_text(encoding="utf-8")
                for n in (x.split(" as ")[0].strip() for x in nombres.split(",")):
                    sale = re.search(rf"export (?:async )?(?:function\*?|const|let|class) {re.escape(n)}(?!\w)|export \{{[^}}]*(?<!\w){re.escape(n)}(?!\w)", texto)
                    self.assertTrue(sale, f"{f.name} importa {n} de {de}, que no lo tiene")


class TestArchivosEnormes(unittest.TestCase):
    def test_las_partes_llegan_en_desorden(self):
        """Guardar un archivo enorme manda varias partes a la vez: cada una cae en su lugar."""
        import http.client
        import json
        import os

        from escritorio.servidor import Servidor
        s = Servidor()
        s.arrancar()
        self.addCleanup(s.cerrar)
        datos = os.urandom(3_000_000)

        def manda(donde, parte):
            c = http.client.HTTPConnection("127.0.0.1", s.puerto, timeout=10)
            c.request("POST", f"/{s.clave}/{donde}", parte)
            r = json.loads(c.getresponse().read())
            c.close()
            return r["id"]
        clave = manda("nuevo", datos[:1_000_000])
        for en in (2_000_000, 1_000_000):
            self.assertEqual(manda(f"nuevo?de={clave}&en={en}", datos[en:en + 1_000_000]), clave)
        self.assertEqual(s.archivos.de(clave).read_bytes(), datos)


if __name__ == "__main__":
    unittest.main()

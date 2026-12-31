"""Bark encima: lo que se entiende al pedirlo, lo útil de un texto y los códigos QR."""

import unittest
from pathlib import Path

from PIL import Image

from conectores import encima
from nucleo import mirada, qr
from nucleo.cerebro import _normalizar

MUESTRAS = Path(__file__).resolve().parent / "muestras"


class TestOrdenes(unittest.TestCase):
    def test_lo_que_se_entiende(self):
        for dicho, espera in {
            "Lee el código QR de la pantalla": ("qr", ""), "léeme la pantalla": ("leer", ""), "¿Qué dice aquí?": ("leer", ""), "copia el código de verificación": ("codigo", ""), "copia el texto de la imagen": ("copiar", ""),
            "abre el enlace que sale ahí": ("enlaces", ""), "resume esta página": ("resumir", ""), "traduce esto al inglés": ("traducir", "ingles"), "tradúcelo al español": ("traducir", "espanol"), "corrige esto": ("faltas", ""),
            "explícame este error": ("explicar", ""), "mejora este texto": ("mejorar", ""), "ponte encima": ("salir", ""), "baja la página": ("abajo", ""), "presiona el botón Guardar cambios": ("tocar", "guardar cambios"), "dale clic en aceptar": ("tocar", "aceptar"),
        }.items():
            self.assertEqual(encima.entender(_normalizar(dicho).strip(" .¿?")), espera, dicho)

    def test_lo_demas_sigue_su_camino(self):
        for dicho in ("abre youtube", "pasa la canción", "presiona ctrl c", "traduce hola al inglés", "copia esta carpeta", "sube el volumen", "resume mi día", "lee mis correos", "pasa", "qué significa inefable", "corrige el volumen"):
            self.assertIsNone(encima.entender(_normalizar(dicho).strip(" .¿?")), dicho)


class TestHallazgos(unittest.TestCase):
    def test_saca_lo_util(self):
        h = mirada.hallazgos("Tu código de verificación es 482 913. Entra a www.upt.edu.mx/inicio, o escribe a hola@ejemplo.com.mx. Tel (775) 123 45 67 o 7751234567. Total $1,250.00")
        self.assertEqual(h, {"codigo": "482913", "enlaces": ["https://www.upt.edu.mx/inicio"], "correos": ["hola@ejemplo.com.mx"], "telefonos": ["(775) 123 45 67"]})

    def test_no_inventa(self):
        self.assertEqual(mirada.hallazgos("Son 1234 pesos del 12/05/2026, folio 99887766554433221100. etc.etc"), {"codigo": "", "enlaces": [], "correos": [], "telefonos": []})

    def test_nombre_del_programa(self):
        self.assertEqual(mirada.Mirada(titulo="Tarea - Word", programa="WINWORD.EXE").nombre, "Word")
        self.assertEqual(mirada.Mirada(titulo="lista.txt - Libreta", programa="libreta.exe").nombre, "Libreta")

    def test_limpia_renglones(self):
        self.assertEqual(mirada.limpio("Hola\r\n\r\n  Hola\n•\n\ufffc Adiós\u200b  ya "), "Hola\nAdiós ya")


class TestQr(unittest.TestCase):
    def test_lee_en_una_pantalla(self):
        p = Image.new("RGB", (1366, 768), "#e8eef2")
        p.paste(Image.open(MUESTRAS / "qr_pagina.png").convert("RGB"), (150, 200))
        p.paste(Image.open(MUESTRAS / "qr_wifi.png").convert("RGB").rotate(12, expand=True, fillcolor="#e8eef2"), (800, 300))
        self.assertEqual(sorted(t for t, _ in qr.leer(p)), ["WIFI:T:WPA;S:Casa Caro;P:prueba\\;123;;", "https://www.upt.edu.mx/alumnos"])

    def test_sin_codigo_no_inventa(self):
        self.assertEqual(qr.leer(Image.new("RGB", (800, 600), "white")), [])

    def test_dice_que_trae(self):
        self.assertEqual(qr.entender("WIFI:T:WPA;S:Casa Caro;P:prueba\\;123;;")["copiar"], "prueba;123")
        self.assertEqual(qr.entender("https://www.upt.edu.mx/a")["titulo"], "upt.edu.mx")
        self.assertIn("esconde", qr.entender("https://banco.com@malo.io/x")["ojo"])


if __name__ == "__main__":
    unittest.main()

"""Limpieza: qué se entiende al pedirla, qué se enseña y que nada se marque ni se borre de más."""

import os
import subprocess
import tempfile
import time
import unittest
from pathlib import Path
from unittest import mock

from conectores import limpieza as pedir
from nucleo import limpieza as L
from nucleo.cerebro import _accion_directa, _normalizar


class TestPedir(unittest.TestCase):
    def test_lo_que_se_entiende(self):
        for dicho, que in {"limpia mi pc": "", "Libera espacio en el disco": "", "ya no tengo espacio": "", "mi disco está lleno": "", "busca archivos repetidos": "repetidos", "borra fotos duplicadas": "repetidos", "qué archivos pesan más": "pesados", "¿Qué me está ocupando tanto espacio?": "pesados",
                           "borra las capturas de pantalla": "capturas", "limpia las descargas": "descargas", "busca instaladores": "instaladores", "borra los videos": "videos", "quita la basura de mi compu": "basura", "qué puedo borrar": "basura",
                           "¿por qué está tan lenta mi compu?": "estado", "mi laptop se traba mucho": "estado", "qué programas se abren al prender la pc": "arranque"}.items():
            self.assertEqual(pedir.entender(_normalizar(dicho).strip(" .!¿?")), que, dicho)

    def test_lo_demas_sigue_su_camino(self):
        for dicho in ("abre documentos", "qué hora es", "limpia el historial", "borra la nota del súper", "busca imágenes de gatos", "abre la carpeta de descargas", "optimiza mi pc", "libera la ram", "borra el archivo tarea.docx", "cuánto espacio tengo", "elimina la alarma", "abre fotos", "revisa mi memoria"):
            self.assertNotEqual((_accion_directa(dicho) or ("",))[0], "abrir_limpieza", dicho)


class TestMirar(unittest.TestCase):
    def setUp(self):
        self.t = tempfile.TemporaryDirectory()
        self.addCleanup(self.t.cleanup)
        self.casa = Path(self.t.name)
        self.donde = {}
        for n in ("Descargas", "Documentos", "Imágenes"):
            (self.casa / n).mkdir()
            self.donde[n] = str(self.casa / n)

    def pon(self, ruta, dato, dias=0):
        f = self.casa / ruta
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_bytes(dato)
        os.utime(f, (time.time() - dias * 86400,) * 2)
        if dias and os.name == "nt":
            subprocess.run(["powershell", "-NoProfile", "-Command", f"(Get-Item '{f}').CreationTime=(Get-Date).AddDays(-{dias})"], check=True)
        return str(f)

    def test_repetidos_conserva_el_original(self):
        a = os.urandom(90_000)
        copia, bueno, wa = self.pon("Descargas/Tarea (1).pdf", a, 30), self.pon("Documentos/Tarea.pdf", a, 2), self.pon("Imágenes/WhatsApp/x.pdf", a, 90)
        self.pon("Documentos/casi.pdf", a[:-1] + b"x")  # mismo tamaño, otro final
        self.pon("Documentos/chico.txt", b"hola"), self.pon("Imágenes/chico.txt", b"hola")
        g = L.repetidos(L.recorrer(self.donde.values()), self.donde)
        self.assertEqual([[c.ruta for c in x] for x in g], [[bueno, wa, copia]])

    def test_no_entra_a_proyectos(self):
        self.pon("Documentos/web/node_modules/x/i.js", b"1" * 5000)
        self.pon("Documentos/web/.git/a", b"1" * 5000)
        self.assertEqual(L.recorrer(self.donde.values()), [])

    def test_las_listas(self):
        exe, medio = self.pon("Descargas/zoom.exe", b"1" * 9000), self.pon("Descargas/p.mkv.crdownload", b"1" * 8000)
        self.pon("Documentos/miprograma.exe", b"1" * 9000)  # fuera de Descargas puede ser algo suyo
        cap = self.pon("Imágenes/Captura de pantalla (3).png", b"1" * 7000)
        l = L.recorrer(self.donde.values())
        self.assertEqual([c.ruta for c in L.lista("instaladores", l, self.donde)], [exe, medio])
        self.assertEqual([c.ruta for c in L.lista("capturas", l, self.donde)], [cap])

    def test_temporales_solo_los_viejos(self):
        vieja, nueva = self.pon("tmp/a/vieja.tmp", b"1" * 100, 3), self.pon("tmp/a/nueva.tmp", b"1" * 100)
        with mock.patch.object(tempfile, "gettempdir", return_value=str(self.casa / "tmp")), mock.patch.dict(os.environ, LOCALAPPDATA=""):
            t = L.basura({})[0]
            self.assertEqual([c.ruta for c in t["archivos"]], [vieja])
            self.assertEqual(L.borrar_basura(t), 100)
        self.assertTrue(os.path.exists(nueva) and not os.path.exists(vieja))

    def test_la_cache_de_un_navegador_abierto_no_se_toca(self):
        self.pon("local/Google/Chrome/User Data/Default/Cache/d", b"1" * 500)
        with mock.patch.dict(os.environ, LOCALAPPDATA=str(self.casa / "local")), mock.patch.dict(L._NAVEGADORES, {"chrome.exe": ("Chrome", "Google/Chrome/User Data")}):
            for abierto in (True, False):
                c = next(x for x in L.basura({"chrome.exe": 1} if abierto else {}) if x["id"] == "cache:chrome.exe")
                self.assertEqual((c["peso"], c["listo"]), (500, not abierto))

    def test_revision(self):
        m = {"discos": [{"letra": "C:", "total": 256e9, "libre": 9e9}], "ram": 8e9, "ram_libre": 6e9, "bark": 0, "ahorro": False, "dias": 12, "arranque": 2}
        self.assertEqual([x["id"] for x in L.revisar(m)], ["espacio", "reinicio"])


class TestServidor(unittest.TestCase):
    def test_solo_borra_lo_que_enseno(self):
        from escritorio import limpieza

        class S:
            manejadores, apagar = {}, type("E", (), {"is_set": staticmethod(lambda: False)})
        limpieza.poner(S)
        with tempfile.TemporaryDirectory() as d, mock.patch.object(L, "a_la_papelera", side_effect=lambda r: r) as manda, mock.patch.object(L, "carpetas", return_value={"Descargas": d}):
            f, otro = Path(d, "a.pdf"), Path(d, "b.txt")
            f.write_bytes(b"1" * 500), otro.write_bytes(b"1")
            S.manejadores["l:lista"](None, {"cual": "documentos"}, None)
            r = S.manejadores["l:borra"](None, {"rutas": [str(f), "/etc/passwd"]}, None)
            manda.assert_called_once_with([str(f)])
            self.assertEqual((r["idos"], r["quedan"]), ([str(f)], 1))
            otro.write_bytes(b"cambio")
            S.manejadores["l:borra"](None, {"rutas": [str(otro)]}, None)
            self.assertEqual(manda.call_args[0][0], [])


if __name__ == "__main__":
    unittest.main()

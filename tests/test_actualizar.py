"""Versiones de la PC: instalar, actualizar y regresar todo como estaba si algo falla."""

import hashlib
import json
import os
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from nucleo import actualizador, aplicar, enlaces, instalador

sha = lambda t: hashlib.sha256(t.encode()).hexdigest()


def pon(base: Path, archivos: dict[str, str]) -> None:
    for r, t in archivos.items():
        (base / r).parent.mkdir(parents=True, exist_ok=True)
        (base / r).write_bytes(t.encode())


def version(v: str, archivos: dict[str, str]) -> dict:
    return {"version": v, "fecha": "2026-12-31", "novedades": ["algo"], "archivos": {r: [sha(t), len(t.encode())] for r, t in archivos.items()}}


class TestActualizar(unittest.TestCase):
    def setUp(self):
        self.t = tempfile.TemporaryDirectory()
        self.addCleanup(self.t.cleanup)
        raiz = Path(self.t.name)
        self.base, self.origen = raiz / "bark", raiz / "bajada"
        self.base.mkdir()
        p = patch.dict(os.environ)
        p.start()
        self.addCleanup(p.stop)
        os.environ.pop("BARK_DATOS_ESCRITORIO", None)

    def publica(self, v, archivos):
        pon(self.origen, archivos)
        d = version(v, archivos)
        (self.origen / "version.json").write_text(json.dumps(d), encoding="utf-8")
        return d

    def lee(self, r):
        return (self.base / r).read_text(encoding="utf-8")

    def test_instalar_sobre_un_bark_viejo_respeta_lo_suyo(self):
        pon(self.base, {"main.py": "viejo\n", "bd_memoria/bark.sqlite3": "recuerdos", "config/.env": "CLAVE=1", "modelos/voz.onnx": "voz", "notas mias.txt": "hola"})
        self.publica("1.0.0", {"main.py": "nuevo\n", "nucleo/a.py": "a"})
        self.assertIn("1.0.0", instalador.instalar(self.origen, self.base))
        self.assertEqual([self.lee(r) for r in ("main.py", "nucleo/a.py", "bd_memoria/bark.sqlite3", "config/.env", "modelos/voz.onnx", "notas mias.txt")],
                         ["nuevo\n", "a", "recuerdos", "CLAVE=1", "voz", "hola"])
        self.assertEqual(actualizador.actual(self.base)["version"], "1.0.0")
        guardado = list((self.base / "bd_memoria/escritorio/tus_cambios").rglob("main.py"))
        self.assertEqual([x.read_text() for x in guardado], ["viejo\n"])
        self.assertIn("ya estaba", instalador.instalar(self.origen, self.base))

    def test_descarga_danada_no_cambia_nada(self):
        pon(self.base, {"main.py": "viejo"})
        self.publica("1.0.0", {"main.py": "nuevo"})
        (self.origen / "main.py").write_text("roto")
        with self.assertRaises(SystemExit):
            instalador.instalar(self.origen, self.base)
        self.assertEqual(self.lee("main.py"), "viejo")
        self.assertIsNone(aplicar.pendiente(self.base))

    def test_de_una_version_a_otra(self):
        self.publica("1.0.0", {"a.py": "1", "b.py": "igual", "viejo.py": "x"})
        instalador.instalar(self.origen, self.base)
        nuevos = {"a.py": "2", "b.py": "igual", "c/d.py": "nuevo"}
        v = version("1.1.0", nuevos)
        nube, pedidos = {**nuevos, "version.json": json.dumps(v)}, []

        def baja(url, tope, espera=20):
            r = url.split("/abc/", 1)[1] if "/abc/" in url else url.split("/main/", 1)[-1]
            pedidos.append(r)
            return nube[r].encode() if "bark-pc" not in url and r in nube else None

        with patch.object(actualizador, "_bajar", baja), patch.object(actualizador, "_commit", lambda rama: "abc"):
            r = actualizador.revisar(self.base)
            self.assertEqual((r["hay"], r["cuantos"], r["lista"]), (True, 2, False))
            pedidos.clear()
            actualizador.bajar(base=self.base)
            self.assertNotIn("b.py", pedidos)  # solo se baja lo que cambió
            self.assertTrue(actualizador.revisar(self.base)["lista"])
            self.assertEqual(self.lee("a.py"), "1")  # nada cambia hasta reiniciar
            self.assertTrue(aplicar.aplicar(self.base)[0])
            self.assertFalse(actualizador.revisar(self.base)["hay"])
        self.assertEqual((self.lee("a.py"), self.lee("c/d.py"), (self.base / "viejo.py").exists()), ("2", "nuevo", False))
        self.assertFalse((self.base / "bd_memoria/escritorio/tus_cambios").exists())  # no había cambiado nada a mano

    def test_si_falla_a_la_mitad_regresa_todo(self):
        self.publica("1.0.0", {"a.py": "1", "b.py": "1"})
        instalador.instalar(self.origen, self.base)
        self.publica("1.1.0", {"a.py": "2", "b.py": "2", "c.py": "2"})
        cambiar, veces = aplicar._cambiar, []

        def falla(t, d):
            veces.append(d)
            if len(veces) == 2:
                raise PermissionError(13, "en uso")
            cambiar(t, d)

        with patch.object(aplicar, "_cambiar", falla), self.assertRaises(SystemExit):
            instalador.instalar(self.origen, self.base)
        self.assertEqual((self.lee("a.py"), self.lee("b.py"), (self.base / "c.py").exists(), actualizador.actual(self.base)["version"]), ("1", "1", False, "1.0.0"))
        self.assertEqual(list(self.base.rglob("*.py.nuevo")), [])

    def test_rutas_que_una_version_no_puede_tocar(self):
        for r in ("../fuera.py", "/etc/x", "C:/x", "bd_memoria/x", "modelos/a.onnx", "config/.env", ".git/config", "config/conectores_mcp.json", "a\\b", ""):
            self.assertFalse(aplicar.permitida(r), r)
            self.assertFalse(actualizador.valida(version("1.0", {r: "x"})), r)
        self.assertTrue(aplicar.permitida("nucleo/voz.py") and aplicar.permitida("config/.env.example"))

    def test_finales_de_renglon_de_windows_no_cuentan_como_cambio(self):
        self.publica("1.0.0", {"a.py": "uno\ndos\n"})
        instalador.instalar(self.origen, self.base)
        (self.base / "a.py").write_bytes(b"uno\r\ndos\r\n")
        self.publica("1.1.0", {"a.py": "tres\n"})
        instalador.instalar(self.origen, self.base)
        self.assertFalse((self.base / "bd_memoria/escritorio/tus_cambios").exists())


@unittest.skipUnless(sys.platform == "win32", "el registro solo existe en Windows")
class TestExplorador(unittest.TestCase):
    def test_poner_y_quitar(self):
        import winreg as w
        antes = enlaces.activado()
        try:
            enlaces.activar()
            self.assertTrue(enlaces.activado())
            with w.OpenKey(w.HKEY_CURRENT_USER, r"Software\Classes\.docx\OpenWithProgids") as k:
                w.QueryValueEx(k, enlaces.ID)
            enlaces.quitar()
            self.assertFalse(enlaces.activado())
            with self.assertRaises(OSError):
                w.OpenKey(w.HKEY_CURRENT_USER, r"Software\Classes\Bark.Archivo")
        finally:
            if antes:
                enlaces.activar()


if __name__ == "__main__":
    unittest.main()

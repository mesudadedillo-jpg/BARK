"""Audio a texto, subtítulos y fotos: lo que no necesita ventana."""

import io
import os
import sys
import tempfile
import time
import unittest
from unittest import mock

import numpy as np
from PIL import Image

from nucleo import cinta, fotos
from nucleo import habla as H
from nucleo.cerebro import _accion_directa

MUESTRAS = os.path.join(os.path.dirname(__file__), "..", "android", "app", "src", "androidTest", "assets")


def dicho(t, paso=330, punto=500):
    c, r = 0, []
    for w in t.split(" "):
        r.append((w, c, c + 280))
        c += paso + (punto if w[-1] == "." else 0)
    return r


class TestHabla(unittest.TestCase):
    def test_cambia_la_frecuencia(self):
        for hz in (8000, 22050, 44100, 48000):
            r, x = cinta.Remuestreo(hz), (0.5 * np.sin(2 * np.pi * 440 * np.arange(hz * 2) / hz)).astype(np.float32)
            y = np.concatenate([*(r.pasar(x[i:i + 1777]) for i in range(0, len(x), 1777)), r.fin()])
            k = np.arange(2000, 30000, 97)
            self.assertLess(abs(len(y) - 32000), 60)
            self.assertLess(float(np.abs(y[k] - 0.5 * np.sin(2 * np.pi * 440 * k / 16000)).max()), 0.01)
        agudo = cinta.Remuestreo(48000).pasar(np.sin(2 * np.pi * 11000 * np.arange(48000) / 48000).astype(np.float32))
        self.assertLess(float(agudo[500:-500].std()), 0.01)

    def test_corta_en_lo_callado(self):
        x = (0.5 * np.sin(np.arange(35 * 16000) * 0.08)).astype(np.float32)
        for s in (7.0, 16.2, 24.0):
            x[int(s * 16000):int((s + 0.4) * 16000)] = 0
        l = [(t, len(a)) for t, a in H.cortar(x[i:i + 5000] for i in range(0, len(x), 5000))]
        self.assertEqual((sum(n for _, n in l), len(l)), (len(x), 4))
        for (t, _), s in zip(l[1:], (7.0, 16.2, 24.0)):
            self.assertTrue(s <= t / 1000 <= s + 0.4, l)
        self.assertEqual([t for t, _ in H.cortar([np.zeros(16000, np.float32)], 16000 * 60)], [60000])

    def test_junta_palabras(self):
        i = np.arange(16000 * 4)
        a = np.where((i >= 1600) & (i <= 48000), 0.2 * np.sin(i * 0.1), 0).astype(np.float32)
        p = H.palabras(["▁De", "s", "pe", "r", "tó", "▁con", "▁el", ".", "▁BERGA"], [0.4, 0.98, 1.06, 1.14, 1.3, 1.6, 1.8, 3.0, 4.1], 10000, a)
        self.assertEqual([w[0] for w in p], ["Despertó", "con", "el."])  # lo último cayó en puro silencio: no se dijo
        self.assertTrue(10350 <= p[0][1] <= 10500 and 10900 <= p[0][2] <= 11050 and p[2][2] < 11700, p)

    def test_no_se_come_la_primera_palabra(self):
        s = np.arange(16000 * 8) / 16000
        a = np.where((s >= 1.1) & (s <= 2.4) | (s >= 4.7) & (s <= 6), 0.2 * np.sin(s * 1600), 0).astype(np.float32)
        p = H.palabras(["▁La", "▁regla", "▁es", ".", "▁No", "▁quiero", "▁más", "?", ".", "▁CIPINZ"], [0, 1.5, 2.2, 4.6, 4.7, 5.1, 5.9, 6.3, 6.4, 8.0], 0, a)
        self.assertEqual([w[0] for w in p], ["La", "regla", "es.", "No", "quiero", "más?"])

    def test_limpia_y_cose(self):
        for a, b in (("JjóvenE", "Jóvene"), ("DIíaS", "Días"), ("UPT", "UPT"), ("Tulancingo.", "Tulancingo."), ("perro", "perro"), ("leer", "leer"), ("¿Qué", "¿Qué"), ("YouTube.", "YouTube."), ("casA", "casa")):
            self.assertEqual(H.limpia(a), b)
        une = lambda t, d: " ".join(w[0] for w in H.coser([("datos", 0, 400)], [(t, d, d + 200)]))
        self.assertEqual([une("El", 1500), une("El", 600), une("Juan", 600)], ["datos. El", "datos el", "datos Juan"])

    def test_letreros(self):
        p = dicho("La ciudad estaba en silencio, sin coches, sin perros, sin la radio de la vecina. Se asomó por la ventana y vio humo detrás del estadio. No abras la puerta.")
        for m in (H.NORMAL, H.ANGOSTOS, H.CORTOS):
            l = H.partir(p, m)
            self.assertEqual(" ".join(b["t"] for b in l), " ".join(w[0] for w in p))
            for a, b in zip(l, l[1:]):
                self.assertLessEqual(a["z"], b["a"])
            self.assertTrue(all(len(b["t"]) <= m[0] * m[1] + 7 and b["z"] - b["a"] >= 300 and "vecina. Se" not in b["t"] for b in l))
        self.assertEqual(H.partir([], H.NORMAL), [])
        self.assertTrue(3 <= len(H.parrafos(dicho(" ".join(["Una oración de cinco palabras."] * 60)))) <= 6)

    def test_srt_y_corregir(self):
        s = H.srt([{"a": 1500, "z": 3723004, "t": "Hola"}, {"a": 3723004, "z": 3724000, "t": "Una frase bastante larga que necesita dos renglones"}])
        self.assertEqual(s, "1\n00:00:01,500 --> 01:02:03,004\nHola\n\n2\n01:02:03,004 --> 01:02:04,000\nUna frase bastante larga\nque necesita dos renglones\n")
        b = H.bloque(dicho("uno dos tres"))
        w = H.de_bloque({**b, "t": "uno y dos tres cuatro"})
        self.assertTrue(len(w) == 5 and w[0][1] == 0 and w[-1][2] == b["z"] and all(x[1] < y[1] for x, y in zip(w, w[1:])))


class TestOrdenes(unittest.TestCase):
    def test_se_entienden(self):
        for t, espera in {
            "transcribe el último audio": ("transcribir_audio", {"cual": "ultimo"}), "pásame a texto el audio de la junta": ("transcribir_audio", {"cual": "nombre:junta"}), "transcribe la clase": ("transcribir_audio", {"cual": "elegir"}),
            "ponle subtítulos al último video": ("hacer_subtitulos", {"cual": "ultimo"}), "quítale el fondo a la última foto": ("arreglar_foto", {"que": "fondo", "cual": "ultimo"}),
            "bájale el peso a la última foto a menos de 200 kb": ("arreglar_foto", {"que": "peso", "cual": "ultimo", "tope": 200000}), "pasa las últimas 3 fotos a webp": ("arreglar_foto", {"que": "formato", "cual": "ultimo:3", "formato": "WEBP"}),
            "ponle fondo blanco a la última foto": ("arreglar_foto", {"que": "fondo", "cual": "ultimo", "color": "#FFFFFF"}), "sácale el audio al último video": ("sacar_audio", {"cual": "ultimo"}), "convierte el último video a mp3": ("sacar_audio", {"cual": "ultimo"}), "extrae el audio del video de la boda": ("sacar_audio", {"cual": "nombre:boda"}),
            "graba la clase": ("grabar_audio", {}), "deja de grabar": ("terminar_grabacion", {}),
        }.items():
            self.assertEqual(_accion_directa(t), espera, t)

    def test_lo_ajeno_no(self):
        from conectores import medios
        for t in ("copia el texto de la pantalla", "quita el fondo a Juan", "cambia el fondo de pantalla", "graba la pantalla", "imagen a pdf", "baja el volumen", "abre la foto del gato"):
            self.assertFalse(hasattr(medios, (_accion_directa(t) or ("",))[0]), t)

    def test_busca_lo_ultimo(self):
        from conectores import medios
        with tempfile.TemporaryDirectory() as t, mock.patch.dict(os.environ, BARK_CASA_PRUEBA=t, BARK_DOCUMENTOS=os.path.join(t, "Documentos")), mock.patch.object(medios, "_pagina") as abre:
            os.makedirs(os.path.join(t, "Descargas"))
            os.makedirs(os.path.join(t, "Documentos"))
            for i, n in enumerate(("Clase de árboles.ogg", "nota.m4a", "foto.jpg")):
                with open(r := os.path.join(t, "Descargas", n), "wb") as f:
                    f.write(b"x" * 9)
                time.sleep(0.05)
                os.utime(r, (1_760_000_000 + i * 90000,) * 2)
            self.assertIn("«nota»", medios.transcribir_audio("ultimo"))
            self.assertIn("«Clase de árboles»", medios.transcribir_audio("nombre:clase de arboles"))
            self.assertEqual(medios.transcribir_audio("nombre:vacaciones"), "No encontré ese archivo. Elígelo tú.")
            self.assertEqual([k[1] for k in abre.call_args_list][-1], {"elige": "audio"})


class TestFotos(unittest.TestCase):
    def foto(self, n):
        return os.path.join(MUESTRAS, n)

    def test_quita_el_fondo(self):
        try:
            import onnxruntime  # noqa: F401
        except ImportError:
            self.skipTest("sin onnxruntime")
        r = fotos.hacer(self.foto("m_persona.jpg"), fondo="")
        a = np.asarray(Image.open(io.BytesIO(r["datos"])))[..., 3]
        self.assertEqual((r["ext"], a[60, 500], a[250, 220]), ("png", 0, 255))
        r = fotos.hacer(self.foto("m_persona.jpg"), fondo="#FFFFFF")
        self.assertTrue(r["ext"] == "jpg" and np.asarray(Image.open(io.BytesIO(r["datos"])))[60, 500].min() > 245)

    def test_peso_formato_y_ubicacion(self):
        with tempfile.TemporaryDirectory() as t:
            ruta, i, e = os.path.join(t, "a.jpg"), Image.open(self.foto("m_persona.jpg")).resize((1600, 1200)), Image.Exif()
            e[0x0112], e[0x010F] = 6, "Prueba"
            e.get_ifd(0x8825)[1] = "N"
            i.save(ruta, exif=e, quality=95)
            for tope in (200_000, 60_000):
                r = fotos.hacer(ruta, tope=tope)
                self.assertLessEqual(len(r["datos"]), tope)
            r = fotos.hacer(ruta, formato="WEBP", sin_lugar=True)
            s = Image.open(io.BytesIO(r["datos"]))
            self.assertEqual((r["ext"], s.size, s.getexif().get(0x010F), 0x8825 in s.getexif(), s.getexif().get(0x0112)), ("webp", (1200, 1600), "Prueba", False, None))
            with open(ruta, "wb") as f:
                f.write(b"no soy una foto")
            with self.assertRaises(fotos.NoSePuede):
                fotos.hacer(ruta)


class TestTaller(unittest.TestCase):
    """La cola de trabajos, con un oído y un micrófono de mentira."""

    def setUp(self):
        from escritorio import medios
        from nucleo import reloj, transcriptor
        t = tempfile.TemporaryDirectory()
        self.addCleanup(t.cleanup)
        medios.Proyecto.vivos.clear()
        self.avisos, self.medios, dura = [], medios, H.HZ * 40

        class Sonido:
            ms = 40000

            def __init__(self, ruta):
                if "mudo" in ruta:
                    raise cinta.NoSePuede("Ese video no tiene sonido.")

            def trozos(self, desde=0):
                i = np.arange(desde * 16, dura)
                yield (0.3 * np.sin(i * 0.1)).astype(np.float32)

        for p in (mock.patch.dict(os.environ, BARK_DATOS_ESCRITORIO=t.name, BARK_DOCUMENTOS=t.name), mock.patch.object(cinta, "Sonido", Sonido), mock.patch.object(transcriptor, "disponible", lambda: True),
                  mock.patch.object(reloj, "avisar_ahora", self.avisos.append), mock.patch.object(H, "oir", lambda a, ms: [(f"p{ms}.", ms, ms + len(a) // 16)])):
            p.start()
            self.addCleanup(p.stop)

        class S:
            manejadores, ventanas, al_cerrar, trabajos = {}, {}, [], 0
        medios.poner(S)
        self.s, self.carpeta = S, t.name

    def espera(self, que):
        fin = time.monotonic() + 8
        while not que():
            self.assertLess(time.monotonic(), fin)
            time.sleep(0.01)

    def archivo(self, n):
        with open(r := os.path.join(self.carpeta, n), "wb") as f:
            f.write(b"x")
        return r

    def pide(self, q, **d):
        return self.s.manejadores["m:" + q](mock.Mock(puede=lambda r: True), d, None)

    def test_cancelar_seguir_y_avisar(self):
        P, lento = self.medios.Proyecto, H.oir
        p = P.nuevo(self.archivo("clase.mp3"), False)

        def oir(a, ms):
            if ms > 5000 and not p.d.get("ya"):
                p.d["ya"] = True
                self.pide("cancela")
            return lento(a, ms)

        with mock.patch.object(H, "oir", oir):
            self.pide("oye", id=p.id)
            self.espera(lambda: self.s.trabajos == 0)
        self.assertTrue(not p.d["listo"] and p.d["falla"] == "" and 5000 < p.d["hecho"] < 40000 and not self.avisos, p.d)
        P.vivos.clear()  # como si se hubiera cerrado Bark
        self.pide("oye", id=p.id)
        self.espera(lambda: self.s.trabajos == 0)
        p = P.abrir(p.id)
        w = [x[1] for x in p.d["palabras"]]
        self.assertTrue(p.d["listo"] and w == sorted(set(w)) and w[0] == 0, p.d)
        self.assertEqual(self.avisos, ["Ya pasé a texto «clase»."])
        self.assertEqual([x["id"] for x in self.pide("inicio")["lista"]], [p.id])
        self.pide("borra", id=p.id)
        self.assertEqual(self.pide("inicio")["lista"], [])
        self.assertTrue(os.path.isfile(os.path.join(self.carpeta, "clase.mp3")), "el original no se toca")

    def test_lo_que_falla_se_dice(self):
        r = self.pide("oye", rutas=[self.archivo("mudo.mp4")], sub=True)
        self.espera(lambda: self.s.trabajos == 0)
        self.assertEqual(self.pide("ver", id=r["id"])["falla"], "Ese video no tiene sonido.")

    def test_grabar(self):
        class Mic:
            def __init__(self, callback, **_):
                self.f = callback

            def start(self):
                for i in range(20):
                    self.f((0.3 * 32767 * np.sin(np.arange(1600) * 0.1)).astype("<i2").tobytes())

            def stop(self): ...
            close = stop

        with mock.patch.dict(sys.modules, sounddevice=mock.Mock(RawInputStream=Mic)):
            self.pide("graba")
            self.assertIsNotNone(self.pide("inicio")["graba"])
            r = self.pide("para")
        self.espera(lambda: self.s.trabajos == 0)
        import wave
        p = self.medios.Proyecto.abrir(r["id"])
        with wave.open(p.d["ruta"]) as w:
            self.assertEqual((w.getframerate(), w.getnframes()), (16000, 32000))
        self.assertTrue(p.d["listo"] and r["propio"])


class TestCinta(unittest.TestCase):
    def test_capa(self):
        y, uv = np.full((90, 120), 100, np.uint8), np.full((45, 60, 2), 128, np.uint8)
        c = np.full((21, 31, 4), 255, np.uint8)
        cinta.poner_capa(cinta.preparar_capa(c, 99, 75, 120, 90), y, uv)
        self.assertEqual((y[74, 119], y[75, 98], y[75, 99], y[89, 119], uv[40, 55, 0]), (100, 100, 235, 235, 128))
        cinta.poner_capa(cinta.preparar_capa(c, -9, -7, 120, 90), y, uv)
        self.assertEqual((y[0, 0], y[13, 21], y[14, 22]), (235, 235, 100))

    @unittest.skipUnless(sys.platform == "win32", "Media Foundation es de Windows")
    def test_lee_y_copia_un_video(self):
        for n in ("v_aac.mp4", "m_video.mp4", "t_cancion.m4a", "t_hola.wav"):
            s = cinta.Sonido(os.path.join(MUESTRAS, n))
            x = np.concatenate(list(s.trozos()))
            self.assertLess(abs(len(x) / 16 - s.ms), 250, n)
            self.assertGreater(float(np.abs(x).max()), 0.01, n)
        with self.assertRaisesRegex(cinta.NoSePuede, "no tiene sonido"):
            cinta.Sonido(os.path.join(MUESTRAS, "v_mudo.mp4"))
        medio = np.concatenate(list(cinta.Sonido(os.path.join(MUESTRAS, "t_cancion.m4a")).trozos(1000)))
        todo = np.concatenate(list(cinta.Sonido(os.path.join(MUESTRAS, "t_cancion.m4a")).trozos()))
        self.assertLess(abs(len(todo) - len(medio) - 16000), 1200)
        with tempfile.TemporaryDirectory() as t:
            for n in ("m_video.mp4", "v_aac.mp4", "t_hola.wav"):
                cinta.sacar_audio(os.path.join(MUESTRAS, n), a := os.path.join(t, "a.m4a"))
                o, l = cinta.Sonido(os.path.join(MUESTRAS, n)), cinta.Sonido(a)
                x, y = (np.concatenate(list(s.trozos())) for s in (o, l))
                self.assertTrue(abs(len(x) - len(y)) < 3200 and abs(float(x.std()) - float(y.std())) < 0.01, (n, len(x), len(y), x.std(), y.std()))
                del l
            for n in ("m_video.mp4", "v_mudo.mp4", "v_aac.mp4"):
                de, a, vistos = os.path.join(MUESTRAS, n), os.path.join(t, n), []

                def dibuja(ms, y, uv):
                    vistos.append((ms, y.shape))
                    y[-40:] = 235

                cinta.copiar_con(de, a, dibuja)
                o, l = cinta.Lector(de, True), cinta.Lector(a, True)
                print("CINTA", n, o.ms, l.ms, len(vistos), vistos[0], l.nativo(cinta.PRIMER_VIDEO).par(cinta.MEDIDA), os.path.getsize(de), os.path.getsize(a))
                self.assertLess(abs(o.ms - l.ms), 200, n)
                self.assertEqual(o.nativo(cinta.PRIMER_AUDIO) is None, l.nativo(cinta.PRIMER_AUDIO) is None)
                self.assertTrue(all(x[0] <= y[0] for x, y in zip(vistos, vistos[1:])))


if __name__ == "__main__":
    unittest.main()

"""Respuestas ya escritas, datos y frases grabadas: contestan sin modelo, sin internet y sin sintetizar."""
import unittest
from datetime import date
from unittest.mock import patch

import numpy as np

from config import config
from nucleo import cerebro, clips, dicho, numeros, respuestas, saber, voz_local


class TestClips(unittest.TestCase):
    def test_adpcm_ida_y_vuelta(self):
        t = np.arange(22050) / 22050
        s = (np.sin(2 * np.pi * 220 * t) * 9000).astype(np.int16)
        r = clips.abrir_adpcm(clips.cerrar_adpcm(s), len(s))
        self.assertEqual(len(r), len(s))
        self.assertLess(np.abs(r[500:].astype(int) - s[500:]).mean(), 260)

    def test_empacar_y_leer(self):
        import os
        import tempfile
        with tempfile.TemporaryDirectory() as c:
            ruta = os.path.join(c, "x.bin")
            with open(ruta, "wb") as f:
                f.write(clips.empacar({"hola .": np.arange(101, dtype=np.int16), "adiós .": np.zeros(50, np.int16)}))
            k = clips.Clips(ruta, os.path.join(c, "no_existe.bin"))
            self.assertEqual((len(k), len(k.sonido("hola .")), len(k.sonido("adiós ."))), (2, 101, 50))
            for datos, _, _ in list(k._indice.values())[:1]:
                k.sonido.cache_clear()
                datos.close()

    def test_todas_las_respuestas_estan_grabadas(self):
        c = clips.cargar()
        faltan = [t for t in respuestas.cargar().todas() + dicho.FRASES if not c.completa(numeros.en_palabras(t))]
        self.assertEqual(faltan, [])

    def test_lo_que_mas_dice_suena_sin_sintetizar(self):
        c = clips.cargar()
        for t in ("Aplicación 'Spotify' abierta correctamente.", "Volumen subido (~10 %).", "Dejé el volumen en aproximadamente 45 %.",
                  "Listo, te aviso en 5 min (a las 08:15): agua", "Son las 20:15.", "Hoy es 31/12/2026.", "Batería al 83 %, cargando.",
                  "Batería al 41 %, con batería. Quedan unos 1 h 14 min.", "Bloqueé la sesión.", "Resultado: 36."):
            self.assertTrue(c.completa(voz_local._para_grabadas(t)), voz_local._para_grabadas(t))

    def test_no_pega_pedacitos_en_frases_largas(self):
        t = "De acuerdo con la enciclopedia, el perro es un animal doméstico."
        self.assertEqual(clips.cargar().plan(t), [("libre", t)])
        self.assertEqual(clips.cargar().plan("Abriendo Mi programa."), [("grabada", "abriendo"), ("libre", "Mi programa.")])

    def test_sin_ninguna_voz_instalada_habla_con_lo_grabado(self):
        with patch.object(voz_local, "_hay_motor", return_value=False), patch.object(voz_local, "sintetizar", side_effect=AssertionError("no debe sintetizar")):
            partes = list(voz_local._partes("Aplicación 'Spotify' abierta correctamente."))
        self.assertEqual({f for _, f, _ in partes}, {clips.HZ})
        self.assertGreater(sum(len(a) for a, _, _ in partes), 9000)

    def test_mezcla_en_una_sola_frecuencia(self):
        with patch.object(config, "VOZ_LOCAL", "supertonic"), patch.object(config, "VOZ_SUPERTONIC", "M3"), \
                patch.object(voz_local, "sintetizar", return_value=(np.ones(4000, np.int16) * 900, 44100)) as s:
            partes = list(voz_local._partes("Abrí 'Mi programa raro' usando el catálogo."))
        s.assert_called_once()
        self.assertEqual({f for _, f, _ in partes}, {44100})

    def test_con_otra_voz_elegida_no_se_mezcla(self):
        with patch.object(config, "VOZ_SUPERTONIC", "F2"), patch.object(voz_local, "_hay_motor", return_value=True), \
                patch.object(voz_local, "sintetizar", return_value=(np.zeros(10, np.int16), 44100)) as s:
            list(voz_local._partes("Bloqueé la sesión."))
        s.assert_called()


class TestRespuestas(unittest.TestCase):
    def test_platica(self):
        r = respuestas.cargar()
        for dicho_, tema in (("que onda bark", "saludo"), ("oye cuéntame un chiste", "chiste"), ("¿Quién eres?", "quien_eres"), ("cuentame un chsite", "chiste")):
            self.assertEqual(r.buscar(dicho_).nombre, tema)
        self.assertIsNone(r.buscar("abre el documento de la escuela"))
        self.assertIn("800 911 2000", cerebro._respuesta_directa("me quiero morir"))

    def test_nada_habla_de_telefono_en_primera_persona(self):
        for t in respuestas.cargar().todas():
            self.assertNotRegex(t.lower(), r"\btu teléfono\b.*\bvivo\b|vivo en tu teléfono|play store")

    def test_ordenes_van_antes_que_los_datos(self):
        self.assertEqual(cerebro._accion_directa("abre spotify")[0], "abrir_aplicacion")
        self.assertIsNone(cerebro._respuesta_directa("abre spotify"))
        self.assertIsNone(cerebro._respuesta_sabida("abre spotify"))

    def test_datos(self):
        s, h = saber.cargar(), date(2026, 12, 31)
        for q, r in (("¿Cuál es la capital de Francia?", "La capital de Francia es París."), ("cómo se dice perro en inglés", "Perro se dice dog."),
                     ("cuantos gramos son medio kilo", "Son 500 gramos."), ("que dia cae el 5 de mayo", "Cae en miércoles.")):
            self.assertEqual(s.responder(q, hoy=h), r)
        self.assertIsNone(s.responder("abre spotify", hoy=h))

    def test_para_decir_no_cambia_lo_demas(self):
        self.assertEqual(dicho.para_decir("Mañana lloverá en Tulancingo."), "Mañana lloverá en Tulancingo.")


if __name__ == "__main__":
    unittest.main()

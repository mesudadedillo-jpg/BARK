"""Voces nuevas, oído en español y detector. Lo que necesita modelos descargados se omite si faltan."""
import io
import os
import tarfile
import tempfile
import unittest
from unittest.mock import MagicMock, patch

import numpy as np

from config import config
from nucleo import activacion, descargas, escuchar, transcriptor, voz_clonada, voz_local, voz_supertonic


class TestVoces(unittest.TestCase):
    def test_interpreta_voces_y_mezclas(self):
        self.assertEqual(voz_supertonic.interpretar_voz("m3"), [("M3", 1.0)])
        self.assertEqual(voz_supertonic.interpretar_voz("M3+M1"), [("M3", 0.5), ("M1", 0.5)])
        mezcla = dict(voz_supertonic.interpretar_voz("M3*0.7 + M2*0.3"))
        self.assertAlmostEqual(mezcla["M3"], 0.7)
        for mala in ("M9", "", "M3+", "../../etc", "M3*0"):
            with self.assertRaises(ValueError):
                voz_supertonic.interpretar_voz(mala)

    def test_texto_limpio_para_la_voz(self):
        t = voz_supertonic.limpiar("Hola [Joshua] «ya»   está")
        self.assertTrue(t.startswith("<es>") and t.endswith("</es>"))
        self.assertNotIn("[", t); self.assertNotIn("«", t); self.assertNotIn("  ", t)

    def test_si_la_voz_elegida_falla_usa_la_siguiente_y_no_insiste(self):
        voz_local._motores_fallidos.clear()
        audio = (np.ones(4000, dtype=np.int16) * 5000, 22050)
        with patch.object(config, "VOZ_LOCAL", "supertonic"), \
                patch.object(voz_local, "_sintetizar_supertonic", side_effect=FileNotFoundError("no está")) as nueva, \
                patch.object(voz_local, "_sintetizar_piper", return_value=audio) as piper:
            voz_local.sintetizar("hola")
            voz_local.sintetizar("otra")
        self.assertEqual(nueva.call_count, 1)
        self.assertEqual(piper.call_count, 2)
        voz_local._motores_fallidos.clear()

    def test_elegir_voz_en_el_menu(self):
        with patch.object(voz_supertonic, "instalado", return_value=True), patch.object(config, "VOZ_LOCAL", "piper"), \
                patch.object(config, "VOZ_SUPERTONIC", "M3"), patch.object(config, "guardar_en_env") as guardar:
            escuchar.seleccionar_voz_local("F3 · mujer, tono de locutora", recordar=True)
            self.assertEqual((config.VOZ_LOCAL, config.VOZ_SUPERTONIC), ("supertonic", "F3"))
            guardar.assert_called_once_with({"BARK_VOZ_LOCAL": "supertonic", "BARK_VOZ_SUPERTONIC": "F3"})
            self.assertTrue(escuchar.voces_locales_disponibles()[0].startswith("M3"))
            with self.assertRaises(ValueError):
                escuchar.seleccionar_voz_local("no existe")

    def test_una_voz_clonada_sin_permiso_no_se_usa(self):
        with tempfile.TemporaryDirectory() as carpeta, patch.object(config, "CARPETA_MODELOS", carpeta):
            ruta = voz_clonada.ruta_voz("alguien")
            os.makedirs(ruta)
            open(os.path.join(ruta, "muestra.wav"), "wb").close()
            self.assertEqual(voz_clonada.voces_guardadas(), [])
            with self.assertRaises(PermissionError):
                voz_clonada._cargar("alguien")
            with open(os.path.join(ruta, "consentimiento.json"), "w", encoding="utf-8") as archivo:
                archivo.write('{"autorizo": true, "dueno": "yo"}')
            self.assertEqual(voz_clonada.voces_guardadas(), ["alguien"])

    @unittest.skipUnless(voz_supertonic.instalado(), "voces sin descargar")
    def test_la_voz_real_dice_lo_que_se_le_pide(self):
        audio, frecuencia = voz_supertonic.sintetizar("Abre la carpeta de descargas y sube el volumen.", "M3")
        self.assertEqual(frecuencia, 44100)
        self.assertGreater(len(audio) / frecuencia, 1.5)
        if transcriptor.disponible():
            dicho = transcriptor.palabras(transcriptor.transcribir(
                escuchar.remuestrear(audio.astype(np.float32) / 32768, frecuencia)))
            self.assertIn("carpeta", dicho); self.assertIn("volumen", dicho)


class TestOido(unittest.TestCase):
    def test_usa_el_transcriptor_y_cae_a_whisper(self):
        audio = np.ones(16000, dtype=np.float32) * 0.1
        with patch.object(transcriptor, "disponible", return_value=True), \
                patch.object(transcriptor, "transcribir", return_value="abre discord"):
            self.assertEqual(escuchar.transcribir_audio(audio), "abre discord")
        with patch.object(transcriptor, "disponible", return_value=True), \
                patch.object(transcriptor, "transcribir", side_effect=RuntimeError("bloqueado")), \
                patch.object(escuchar, "_transcribir_whisper", return_value="desde whisper"):
            self.assertEqual(escuchar.transcribir_audio(audio), "desde whisper")
        with patch.object(config, "OIDO", "whisper"), patch.object(escuchar, "_transcribir_whisper", return_value="w"):
            self.assertEqual(escuchar.transcribir_audio(audio), "w")

    @unittest.skipUnless(transcriptor.disponible() and voz_supertonic.instalado(), "modelos sin descargar")
    def test_despierta_con_bark_y_no_con_palabras_parecidas(self):
        from nucleo import atento
        voz = voz_supertonic.cargar()

        def despertares(texto):
            audio = escuchar.remuestrear(voz.sintetizar(texto, "M3", semilla=1), voz.frecuencia)
            audio = np.concatenate([np.zeros(12000), audio / np.abs(audio).max() * 8000, np.zeros(16000)])
            audio = (audio + np.random.default_rng(0).standard_normal(len(audio)) * 6).astype(np.int16)
            motor = atento.Atento(lambda _t: "", hablar=lambda _t: None, transcribir=lambda _a: "")
            with patch.object(atento, "sonar"):
                for i in range(0, len(audio) - activacion.BLOQUE, activacion.BLOQUE):
                    motor.alimentar(audio[i:i + activacion.BLOQUE])
            return motor.despertares
        self.assertEqual(despertares("Bark, abre YouTube"), 1)
        self.assertEqual(despertares("Oye Bark, ¿qué hora es?"), 1)
        for parecida in ("El barco salió temprano", "Vamos al parque", "Qué marca es", "Oye Marcos, ven"):
            self.assertEqual(despertares(parecida), 0, parecida)


class TestDetector(unittest.TestCase):
    def test_en_silencio_no_gasta_procesador(self):
        detector = activacion.DetectorBark()
        for _ in range(100):
            self.assertEqual(detector.procesar(np.zeros(activacion.BLOQUE, dtype=np.int16)) < 0.5, True)
        self.assertLess(detector.bloques_calculados, 10)

    def test_ruido_no_lo_despierta(self):
        azar = np.random.default_rng(3)
        detector = activacion.DetectorBark()
        peor = max(detector.procesar((azar.standard_normal(activacion.BLOQUE) * 800).astype(np.int16)) for _ in range(150))
        self.assertLess(peor, detector.clasificador.umbral)

    def test_en_vivo_da_lo_mismo_que_de_golpe(self):
        azar = np.random.default_rng(1)
        audio = (azar.standard_normal(activacion.BLOQUE * 30) * 1500).astype(np.int16)
        huellas = activacion.Huellas()
        vistas = []
        detector = activacion.DetectorBark(lambda v: vistas.append(v[0]) or np.array([0.0]), huellas)
        for i in range(30):
            detector.procesar(audio[i * activacion.BLOQUE:(i + 1) * activacion.BLOQUE])
        de_golpe = huellas.de_audio(audio[-(480 + activacion.BLOQUE * 17):])[-activacion.HUELLAS:]
        self.assertLess(float(np.abs(vistas[-1] - de_golpe).max()), 1e-2)


class TestDescargas(unittest.TestCase):
    def _paquete(self, contenido, huella=None, archivos=("bueno.onnx",)):
        import hashlib
        return descargas.Paquete("Prueba", "https://github.com/x", huella or hashlib.sha256(contenido).hexdigest(), 1,
                                 "prueba", archivos, "MIT")

    @staticmethod
    def _tar(nombres):
        memoria = io.BytesIO()
        with tarfile.open(fileobj=memoria, mode="w:bz2") as tar:
            for nombre in nombres:
                info = tarfile.TarInfo(nombre)
                info.size = 4
                tar.addfile(info, io.BytesIO(b"dato"))
        return memoria.getvalue()

    def _bajar(self, contenido, paquete, carpeta):
        respuesta = MagicMock()
        respuesta.__enter__.return_value = respuesta
        respuesta.headers = {"Content-Length": str(len(contenido))}
        respuesta.iter_content.return_value = [contenido]
        with patch("nucleo.proveedores._sesion_red") as sesion, patch.object(config, "CARPETA_MODELOS", carpeta):
            sesion.return_value.get.return_value = respuesta
            descargas.descargar_paquete(paquete)

    def test_extrae_solo_lo_conocido_y_dentro_de_su_carpeta(self):
        contenido = self._tar(["modelo/bueno.onnx", "../../fuera.exe", "modelo/otro.dll"])
        with tempfile.TemporaryDirectory() as carpeta:
            self._bajar(contenido, self._paquete(contenido), carpeta)
            self.assertEqual(os.listdir(os.path.join(carpeta, "prueba")), ["bueno.onnx"])

    def test_descarga_danada_no_se_instala(self):
        contenido = self._tar(["modelo/bueno.onnx"])
        with tempfile.TemporaryDirectory() as carpeta:
            with self.assertRaises(RuntimeError):
                self._bajar(contenido, self._paquete(contenido, "0" * 64), carpeta)
            self.assertEqual(os.listdir(os.path.join(carpeta, "prueba")), [])


if __name__ == "__main__":
    unittest.main()

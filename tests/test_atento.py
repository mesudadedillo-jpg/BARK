"""Siempre atento: despertar, capturar, responder, silenciar. Sin micrófono ni altavoz."""
import threading
import time
import unittest
from unittest.mock import patch

import numpy as np

from config import config
from nucleo import atento
from nucleo.activacion import BLOQUE

SILENCIO, VOZ, NOMBRE = 0, 1, 2


def bloque(tipo):
    """El contenido solo le sirve a los detectores falsos: la primera muestra dice qué es."""
    datos = np.zeros(BLOQUE, dtype=np.int16)
    datos[0] = tipo
    return datos


class DetectorFalso:
    class clasificador:
        umbral = 0.5

    def __init__(self):
        self.reinicios = 0

    def procesar(self, b):
        return 0.95 if b[0] == NOMBRE else 0.0

    def reiniciar(self):
        self.reinicios += 1


class HablaFalsa:
    def reiniciar(self):
        pass

    def __call__(self, b):
        return 0.0 if b[0] == SILENCIO else 0.9


class Banco:
    """Atento con piezas falsas y un guion de lo que «transcribe»."""

    def __init__(self, textos, confirmar=True, respuesta="Hecho.", hablar=None):
        self.textos, self.ordenes, self.dicho, self.estados = list(textos), [], [], []
        self.confirmaciones = 0

        def al_confirmar(_audio):
            self.confirmaciones += 1
            return confirmar

        self.motor = atento.Atento(
            lambda orden: self.ordenes.append(orden) or respuesta, hablar=hablar or self.dicho.append,
            transcribir=lambda _a: self.textos.pop(0) if self.textos else "",
            detector=DetectorFalso(), detector_habla=HablaFalsa(), confirmar=al_confirmar, al_estado=self.estados.append)

    def dar(self, *tipos, veces=1):
        for _ in range(veces):
            for tipo in tipos:
                self.motor.alimentar(bloque(tipo))

    def esperar(self, condicion, segundos=3.0, alimentar=True):
        limite = time.monotonic() + segundos
        while time.monotonic() < limite:
            if condicion():
                return True
            if alimentar:
                self.dar(SILENCIO)
            time.sleep(0.002)
        return False


@patch.object(config, "AVISO_SONORO", False)
@patch.object(config, "ATENTO_SEGUIMIENTO", 0)
class TestAtento(unittest.TestCase):
    def test_no_transcribe_nada_hasta_oir_su_nombre(self):
        b = Banco(["esto no debe usarse"])
        b.dar(VOZ, veces=200)
        self.assertEqual(b.motor.estado, "atento")
        self.assertEqual(len(b.textos), 1)
        self.assertEqual(b.ordenes, [])

    def test_bark_y_orden_de_corrido(self):
        b = Banco(["Bark, abre YouTube."])
        b.dar(NOMBRE); b.dar(VOZ, veces=12)
        self.assertEqual(b.motor.estado, "capturando")
        self.assertTrue(b.esperar(lambda: b.ordenes))
        self.assertEqual(b.ordenes, ["abre YouTube."])
        self.assertTrue(b.esperar(lambda: b.motor.estado == "atento"))
        self.assertEqual(b.dicho, ["Hecho."])

    def test_solo_el_nombre_pregunta_y_espera_la_orden(self):
        b = Banco(["Bark", "qué hora es"])
        b.dar(NOMBRE)
        self.assertTrue(b.esperar(lambda: b.dicho))
        self.assertTrue(b.esperar(lambda: b.motor._captura is not None, alimentar=False))
        b.dar(VOZ, veces=8)
        self.assertTrue(b.esperar(lambda: b.ordenes))
        self.assertEqual(b.ordenes, ["qué hora es"])

    def test_barco_se_descarta_y_vuelve_a_esperar(self):
        b = Banco(["barco"], confirmar=False)
        b.dar(NOMBRE); b.dar(VOZ, veces=20)
        self.assertEqual(b.confirmaciones, 1)
        self.assertEqual(b.motor.descartados, 1)
        self.assertEqual(b.motor.estado, "atento")
        self.assertEqual(b.ordenes, [])

    def test_silenciar_ignora_todo_y_borra_la_memoria(self):
        b = Banco(["Bark abre YouTube"])
        b.dar(VOZ, veces=10)
        b.motor.silenciar()
        self.assertEqual(len(b.motor._memoria), 0)
        b.dar(NOMBRE); b.dar(VOZ, veces=30)
        self.assertEqual(b.confirmaciones, 0)
        b.motor.silenciar(False)
        self.assertEqual(b.motor.estado, "atento")

    def test_por_voz_se_silencia_y_se_cierra(self):
        b = Banco(["Bark, deja de escuchar"])
        b.dar(NOMBRE); b.dar(VOZ, veces=8)
        self.assertTrue(b.esperar(b.motor.silenciado.is_set))
        self.assertEqual(b.ordenes, [])
        b = Banco(["Bark salir"])
        b.dar(NOMBRE); b.dar(VOZ, veces=8)
        self.assertTrue(b.esperar(b.motor.salir.is_set))

    def test_un_error_al_atender_no_lo_deja_sordo(self):
        b = Banco(["Bark falla", "Bark abre YouTube"])
        original = b.motor.procesar_mensaje
        b.motor.procesar_mensaje = lambda _o: 1 / 0
        b.dar(NOMBRE); b.dar(VOZ, veces=8)
        self.assertTrue(b.esperar(lambda: len(b.textos) == 1 and b.motor.estado == "atento"))
        b.motor.procesar_mensaje = original
        b.dar(SILENCIO, veces=8); b.dar(NOMBRE); b.dar(VOZ, veces=8)
        self.assertTrue(b.esperar(lambda: b.ordenes))

    def test_decir_bark_lo_interrumpe_salvo_que_el_mismo_lo_diga(self):
        for respuesta, interrumpe in (("Te cuento una historia larga.", True), ("Soy Bark, tu asistente.", False)):
            hablando, soltar = threading.Event(), threading.Event()

            def hablar(_t):
                hablando.set()
                soltar.wait(2)

            b = Banco(["Bark cuéntame", "Bark para"], respuesta=respuesta, hablar=hablar)
            b.dar(NOMBRE); b.dar(VOZ, veces=8)
            self.assertTrue(b.esperar(hablando.is_set))
            with patch.object(atento.audio_vivo, "interrumpir") as corte:
                b.dar(SILENCIO, veces=8); b.dar(NOMBRE); b.dar(VOZ, veces=5)
                self.assertEqual(corte.called, interrumpe, respuesta)
            soltar.set()

    def test_permiso_por_voz_con_el_mismo_microfono(self):
        for contesta, esperado in (("sí, adelante", True), ("no", False)):
            b = Banco([contesta])
            resultado = []
            threading.Thread(target=lambda: resultado.append(b.motor.pedir_permiso("borrar el archivo")), daemon=True).start()
            self.assertTrue(b.esperar(lambda: b.motor._captura is not None, alimentar=False))
            b.dar(VOZ, veces=6)
            self.assertTrue(b.esperar(lambda: resultado))
            self.assertIs(resultado[0], esperado)

    def test_seguimiento_sin_repetir_el_nombre(self):
        with patch.object(config, "ATENTO_SEGUIMIENTO", 3):
            b = Banco(["Bark qué hora es", "y qué clima hace hoy", ""])
            b.dar(NOMBRE); b.dar(VOZ, veces=8)
            self.assertTrue(b.esperar(lambda: b.dicho))
            self.assertTrue(b.esperar(lambda: b.motor._captura is not None, alimentar=False))
            b.dar(VOZ, veces=8)
            self.assertTrue(b.esperar(lambda: len(b.ordenes) == 2))

    def test_no_escribe_audio_en_disco(self):
        with patch("builtins.open", side_effect=AssertionError("no debe abrir archivos")), \
                patch("wave.open", side_effect=AssertionError("no debe guardar audio")):
            b = Banco(["Bark abre YouTube"])
            b.dar(VOZ, veces=20); b.dar(NOMBRE); b.dar(VOZ, veces=10)
            self.assertTrue(b.esperar(lambda: b.ordenes))


class TestTextoDeLaOrden(unittest.TestCase):
    def test_quita_el_nombre_como_lo_haya_escrito_el_transcriptor(self):
        for dicho, orden in (("Bark, abre YouTube", "abre YouTube"), ("Oye Barg, qué hora es?", "qué hora es?"),
                             ("bar pon música", "pon música"), ("Bark.", ""), ("Hey, Bark", ""),
                             ("abre la carpeta de barcos", "abre la carpeta de barcos")):
            self.assertEqual(atento.quitar_nombre(dicho), orden, dicho)


class TestCorregirOrden(unittest.TestCase):
    def test_arregla_errores_de_oido_en_ordenes_frecuentes(self):
        self.assertEqual(atento.corregir_orden("que horara es."), "qué hora es")
        self.assertEqual(atento.corregir_orden("qué cma hace hoy"), "qué clima hace hoy")

    def test_no_toca_lo_demas(self):
        for texto in ("a qué hora es la clase de cálculo", "baja el brillo", "qué es una derivada", "sube el archivo"):
            self.assertEqual(atento.corregir_orden(texto), texto)


if __name__ == "__main__":
    unittest.main()

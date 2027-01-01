"""Bark habla desde la primera frase, aunque el modelo siga escribiendo."""

import json
import threading
import time
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from unittest.mock import patch

from nucleo import al_vuelo, audio_vivo, cerebro, fluir, ollama_local


def corta(t, trozo=3):
    c, r = al_vuelo.Cortador(), []
    for i in range(0, len(t), trozo):
        r += c.mete(t[i:i + trozo])
    return r + c.mete("", fin=True)


class Lector(unittest.TestCase):
    def lee(self, t, trozo):
        l = fluir.Lector()
        return "".join(l.lee(t[i:i + trozo]) for i in range(0, len(t), trozo))

    def test_saca_el_mensaje_por_pedazos(self):
        m = 'Hola «Ñandú» 😀 dijo "sí"\ny ya \\ fin.'
        for asci in (True, False):
            for trozo in (1, 2, 5, 400):
                t = json.dumps({"plan": "ver \"tipo\"", "tipo": "respuesta_final", "mensaje": m, "otro": 1}, ensure_ascii=asci)
                self.assertEqual(self.lee(t, trozo), m, (asci, trozo))

    def test_lo_que_piensa_y_las_acciones_no_se_dicen(self):
        self.assertEqual(self.lee('{"tipo":"accion","herramienta":"x","parametros":{"mensaje":"no"}}', 4), "")
        self.assertEqual(self.lee('<think>{"tipo":"respuesta_final","mensaje":"no"}</think>{"tipo":"respuesta_final","mensaje":"sí"}', 4), "sí")


class Cortes(unittest.TestCase):
    def test_frases(self):
        self.assertEqual(corta("Claro. El Dr. Pérez mide 1.80 metros. ¿Algo más?"), ["Claro.", "El Dr. Pérez mide 1.80 metros.", "¿Algo más?"])

    def test_la_primera_larga_empieza_en_su_coma(self):
        r = corta("El cielo se ve azul porque la luz del sol choca con el aire, y el azul se reparte más que los otros colores. Y ya, eso es todo lo que pasa aquí arriba.")
        self.assertEqual(r[0], "El cielo se ve azul porque la luz del sol choca con el aire,")
        self.assertEqual(r[-1], "Y ya, eso es todo lo que pasa aquí arriba.")

    def test_listas_y_codigo(self):
        self.assertEqual(corta("Hay dos:\n- Uno\n- Dos\nListo."), ["Hay dos:", "Uno.", "Dos.", "Listo."])
        self.assertEqual(corta("Pasos:\n1. a uno\n2. b dos\n3. c tres\n4. d cuatro\n5. e\nFin."), ["Pasos:", "Te dejé el detalle en pantalla."])
        self.assertEqual(corta("Así:\n```py\nprint('hola. no')\n```\nPruébalo."), ["Así:", "Te dejé el código en pantalla.", "Pruébalo."])

    def test_lo_largo_se_queda_en_pantalla(self):
        r = corta("Esta es una frase cualquiera de prueba. " * 30)
        self.assertEqual(r[-1], "El resto está en pantalla.")
        self.assertLess(sum(map(len, r)), 480)


class Modelo(BaseHTTPRequestHandler):
    trozos, pausa = [], 0.05

    def do_POST(self):
        self.rfile.read(int(self.headers["Content-Length"]))
        self.send_response(200)
        self.end_headers()
        for t in self.trozos:
            try:
                self.wfile.write(json.dumps({"message": {"content": t}}).encode() + b"\n")
                self.wfile.flush()
            except OSError:  # ya no quiso oír más
                return
            time.sleep(self.pausa)

    def log_message(self, *_):
        pass


class Entero(unittest.TestCase):
    def setUp(self):
        self.s = ThreadingHTTPServer(("127.0.0.1", 0), Modelo)
        threading.Thread(target=self.s.serve_forever, daemon=True).start()
        self.dichas, self.enteras, self.inicio = [], [], time.monotonic()
        for p in (patch.object(ollama_local, "_url", lambda r: f"http://127.0.0.1:{self.s.server_port}{r}"),
                  patch.object(ollama_local, "modelos", lambda: ["qwen3:4b"]), patch.object(ollama_local, "elegir_modelo", lambda _l: "qwen3:4b"),
                  patch.object(cerebro, "responder", lambda m, local: (local(m), "local")), patch.object(cerebro, "guardar_turno"),
                  patch.object(cerebro, "_respuesta_sabida", lambda _m: None), patch.object(cerebro, "_guardar_recuerdo_si_corresponde", lambda _m: None),
                  patch("nucleo.voz_local.hablar_local", lambda t, literal=False: self.dichas.append(("espera", t, time.monotonic() - self.inicio))),
                  patch("nucleo.voz_local.grabada_completa", lambda _t: True)):
            p.start()
            self.addCleanup(p.stop)
        self.addCleanup(self.s.server_close)
        self.addCleanup(self.s.shutdown)

    def sonar(self, frases, al_empezar):
        for f in frases:
            if al_empezar:
                al_empezar()
                al_empezar = None
            self.dichas.append(("frase", f, time.monotonic() - self.inicio))

    def contesta(self, texto, pausa=0.05, crudo=None, sonar=None):
        t = crudo or json.dumps({"tipo": "respuesta_final", "mensaje": texto}, ensure_ascii=False)
        Modelo.trozos, Modelo.pausa = [t[i:i + 6] for i in range(0, len(t), 6)], pausa
        return al_vuelo.contestar(cerebro.procesar_mensaje, "explícame por qué el cielo se ve azul al mediodía", self.enteras.append, sonar or self.sonar)

    def test_habla_antes_de_que_termine(self):
        m = "Es por la luz del sol. " + "Cada color se reparte distinto en el aire que respiramos. " * 4
        r, cortado = self.contesta(m)
        total = time.monotonic() - self.inicio
        self.assertEqual((r, cortado, self.enteras), (m, False, []))
        self.assertEqual(self.dichas[0][:2], ("frase", "Es por la luz del sol."))
        self.assertLess(self.dichas[0][2], total / 2)
        self.assertEqual(" ".join(d[1] for d in self.dichas), m.strip())

    def test_si_tarda_avisa_y_no_se_repite(self):
        self.contesta("Ya lo tengo.", pausa=0.28)
        self.assertEqual(([d[0] for d in self.dichas], self.enteras), (["espera"], ["Ya lo tengo."]))
        self.assertIn(self.dichas[0][1], al_vuelo.PENSANDO)

    def test_si_se_corta_lo_dicho_es_la_respuesta(self):
        r, _ = self.contesta("", crudo='{"tipo":"respuesta_final","mensaje":"Esto sí llegó. Y esto qued')
        self.assertEqual(r, "Esto sí llegó. Y esto qued")
        self.assertEqual(self.enteras, [])

    def test_lo_directo_suena_como_siempre(self):
        r, _ = al_vuelo.contestar(lambda _o: "Son las ocho.", "hora", self.enteras.append, self.sonar)
        self.assertEqual((self.enteras, self.dichas), ([r], []))

    def test_interrumpir_deja_de_pensar(self):
        def sonar(frases, _):
            next(frases)
            audio_vivo.interrumpir()
        r, cortado = self.contesta("Es por la luz. " + "Sigue y sigue hablando de lo mismo. " * 20, sonar=sonar)
        self.assertTrue(cortado)
        self.assertLess(len(r), 200)

    def test_una_accion_calla_la_espera(self):
        v = al_vuelo.AlVuelo(self.enteras.append, self.sonar, espera=0.2)
        v.piensa()
        v.actua()
        time.sleep(0.4)
        self.assertEqual(self.dichas, [])
        v.termina("Listo.")
        self.assertEqual(self.enteras, ["Listo."])


if __name__ == "__main__":
    unittest.main()

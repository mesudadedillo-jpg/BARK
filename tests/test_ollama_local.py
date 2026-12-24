"""Bark ↔ Ollama por HTTP real contra un servidor de mentira que responde como el de verdad."""
import json
import os
import threading
import unittest
from http.server import BaseHTTPRequestHandler, HTTPServer
from unittest.mock import patch

from config import config, hardware
from nucleo import cerebro, ollama_local, proveedores

GB = 1024 ** 3


class OllamaFalso(BaseHTTPRequestHandler):
    modelos = []
    pedidos = []
    respuesta = '{"tipo":"respuesta_final","mensaje":"Hola desde Ollama"}'
    admite_think = True

    def log_message(self, *_):
        pass

    def _json(self, codigo, datos):
        cuerpo = json.dumps(datos).encode()
        self.send_response(codigo)
        self.send_header("Content-Length", str(len(cuerpo)))
        self.end_headers()
        self.wfile.write(cuerpo)

    def do_GET(self):
        self._json(200, {"models": self.modelos})

    def do_POST(self):
        cuerpo = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        self.pedidos.append(cuerpo)
        if "think" in cuerpo and not self.admite_think:
            return self._json(400, {"error": f'"{cuerpo["model"]}" does not support thinking'})
        self._json(200, {"model": cuerpo["model"], "message": {"role": "assistant", "content": self.respuesta}, "done": True})


def equipo(ram):
    return hardware.Equipo(ram, ram / 2, 8, 4, "", 0.0)


class TestOllama(unittest.TestCase):
    def setUp(self):
        self.servidor = HTTPServer(("127.0.0.1", 0), OllamaFalso)
        threading.Thread(target=self.servidor.serve_forever, daemon=True).start()
        OllamaFalso.modelos = [{"name": "qwen3:4b-instruct", "size": int(2.5 * GB)}]
        OllamaFalso.pedidos, OllamaFalso.admite_think = [], True
        ollama_local._sin_pensar_no_admitido.clear()
        ollama_local._estado = (0.0, None)
        self.ajuste = patch.object(config, "OLLAMA_URL", f"http://127.0.0.1:{self.servidor.server_port}")
        self.ajuste.start()

    def tearDown(self):
        self.ajuste.stop()
        self.servidor.shutdown()
        self.servidor.server_close()
        ollama_local._estado = (0.0, None)

    def test_pide_json_sin_pensar_y_en_este_equipo(self):
        texto = ollama_local.responder([{"role": "user", "content": "hola"}])
        self.assertIn("Hola desde Ollama", texto)
        pedido = OllamaFalso.pedidos[0]
        self.assertEqual((pedido["format"], pedido["think"], pedido["stream"]), ("json", False, False))
        self.assertEqual(pedido["model"], "qwen3:4b-instruct")

    def test_modelo_que_no_admite_think_se_reintenta_una_sola_vez(self):
        OllamaFalso.admite_think = False
        ollama_local.responder([{"role": "user", "content": "hola"}])
        ollama_local.responder([{"role": "user", "content": "otra"}])
        self.assertEqual(len(OllamaFalso.pedidos), 3)

    def test_ignora_modelos_de_la_nube_y_de_huellas(self):
        OllamaFalso.modelos = [{"name": "gpt-oss:120b-cloud", "size": 1, "remote_host": "https://ollama.com"},
                               {"name": "nomic-embed-text:latest", "size": GB // 4}]
        self.assertFalse(ollama_local.disponible())
        with self.assertRaises(ollama_local.OllamaNoDisponible) as error:
            ollama_local.responder([{"role": "user", "content": "hola"}])
        self.assertIn("ollama pull", str(error.exception))

    def test_elige_segun_la_ram(self):
        lista = [{"name": "qwen3:1.7b", "size": int(1.4 * GB)}, {"name": "llama3:70b", "size": 40 * GB},
                 {"name": "mistral:latest", "size": 4 * GB}]
        self.assertEqual(ollama_local.elegir_modelo(lista, equipo(8)), "qwen3:1.7b")
        self.assertEqual(ollama_local.elegir_modelo(lista, equipo(16)), "mistral:latest")
        with patch.object(config, "OLLAMA_MODELO", "mistral"):
            self.assertEqual(ollama_local.elegir_modelo(lista, equipo(8)), "mistral:latest")

    def test_bark_responde_sin_red_por_ollama(self):
        with patch.object(proveedores, "_hay_red", return_value=False), patch.object(cerebro, "_importar_llama", return_value=None), \
                patch.object(cerebro, "guardar_turno"), patch.object(cerebro, "_guardar_recuerdo_si_corresponde", return_value=None):
            self.assertEqual(cerebro.procesar_mensaje("explícame por qué el cielo se ve azul al mediodía"), "Hola desde Ollama")

    def test_sin_ningun_modelo_lo_dice_en_vez_de_caerse(self):
        with patch.object(config, "OLLAMA_URL", "http://127.0.0.1:9"), patch.object(ollama_local, "ejecutable", return_value=None), \
                patch.object(proveedores, "_hay_red", return_value=False), patch.object(cerebro, "_importar_llama", return_value=None), \
                patch.object(cerebro, "_modelo", None):
            ollama_local._estado = (0.0, None)
            respuesta = cerebro.procesar_mensaje("explícame por qué el cielo se ve azul al mediodía")
        self.assertIn("no tengo internet ni un modelo local", respuesta)
        self.assertIn("Ollama", respuesta)

    def test_importa_el_gguf_que_ya_tenias(self):
        import tempfile
        with tempfile.TemporaryDirectory() as carpeta:
            ruta = os.path.join(carpeta, "mi modelo.gguf")
            open(ruta, "wb").close()
            with patch.object(config, "CARPETA_BD", carpeta), patch.object(ollama_local, "ejecutable", return_value="ollama"), \
                    patch.object(ollama_local.subprocess, "run") as correr:
                correr.return_value.returncode = 0
                ollama_local.importar_gguf(ruta, lambda _t: None)
            with open(os.path.join(carpeta, "Modelfile.bark"), encoding="utf-8") as receta:
                self.assertIn('FROM "', receta.read())
            self.assertEqual(correr.call_args[0][0][:3], ["ollama", "create", "bark-local"])


if __name__ == "__main__":
    unittest.main()

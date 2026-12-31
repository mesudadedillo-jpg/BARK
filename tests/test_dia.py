"""Tu día: lo que se entiende, cómo se acomoda y que las alarmas suenen cuando toca."""

import os
import tempfile
import unittest
from datetime import date, datetime, timedelta
from unittest import mock

from config import config
from conectores import dia as pedir
from nucleo import dia as D
from nucleo import reloj
from nucleo.cerebro import _accion_directa

AHORA = datetime(2026, 12, 31, 10, 0)  # jueves


class ConCarpeta(unittest.TestCase):
    def setUp(self):
        self.t = tempfile.TemporaryDirectory()
        self.addCleanup(self.t.cleanup)
        for p in (mock.patch.object(config, "CARPETA_BD", self.t.name), mock.patch.dict(os.environ, BARK_SIN_TAREAS="1"), mock.patch.object(pedir, "_pagina")):
            p.start()
            self.addCleanup(p.stop)


class TestEntender(unittest.TestCase):
    def test_ordenes(self):
        for dicho, espera in {
            "organiza mi día": ("planear_dia", {"fecha": ""}), "Hazme un plan para mañana: gimnasio una hora, tarea y súper a las 5": ("planear_dia", {"lista": "gimnasio una hora, tarea y súper a las 5", "fecha": "manana"}),
            "qué tengo planeado hoy": ("leer_plan", {"fecha": "hoy"}), "abre mis notas": ("abrir_dia", {"que": "notas"}), "agrega lavar la ropa a mi plan a las 5": ("agregar_al_plan", {"texto": "lavar la ropa a las 5", "fecha": ""}),
            "pon una alarma de lunes a viernes a las 6 y media": ("poner_alarma", {"hora": "pon una alarma a las 6 y media", "dias": 31}), "pon una alarma a las 6 con Campana": ("poner_alarma", {"hora": "pon una alarma a las 6", "sonido": "Campana"}),
            "ponle a mi alarma Campana": ("sonido_de_alarma", {"sonido": "Campana", "hora": ""}),
            "quita todas las alarmas": ("quitar_alarma", {"hora": "todas"}), "recuérdame mañana a las 9 llamar al banco": ("recordar", {"que": "mañana a las 9 llamar al banco"}),
            "recuérdame en 10 minutos la sopa": ("crear_temporizador", {"minutos": 10.0, "mensaje": "Recordatorio: la sopa"}),
        }.items():
            self.assertEqual(_accion_directa(dicho), espera, dicho)

    def test_lo_demas_sigue_su_camino(self):
        for dicho in ("pon música", "mueve la ventana a la derecha", "anota comprar leche", "avísame cuando termine", "cambia el volumen a 50", "qué hora es", "pasa la canción", "pon a Alarma de Beéle"):
            self.assertFalse(hasattr(pedir, (_accion_directa(dicho) or ("",))[0]), dicho)

    def test_encargos(self):
        self.assertEqual([(e["texto"], e["dura"], e["desde"]) for e in D.encargos("Estudiar una hora, ir al súper a las 5 y lavar hora y media", AHORA)], [("Estudiar", 60, -1), ("Ir al súper", 45, 1020), ("Lavar", 90, -1)])
        for dicho, espera in {"gym de 6 a 7": ("Gym", 60, 1080), "cena con mis papás a las 8": ("Cena con mis papás", 45, 1200), "cita a las 9:30 de la mañana": ("Cita", 45, 570), "a las 8 menos cuarto desayunar": ("Desayunar", 45, 465), "junta 4pm": ("Junta", 45, 960)}.items():
            e = D.encargo(dicho, AHORA)
            self.assertEqual((e["texto"], e["dura"], e["desde"]), espera, dicho)

    def test_horas_dichas(self):
        self.assertEqual([D.a_la(m) for m in (780, 750, 0, 1200)], ["a la 1 de la tarde", "a las 12:30 de la tarde", "a las 12 de la madrugada", "a las 8 de la noche"])
        self.assertEqual(D.sacar_dias("los martes y jueves a las 7")[0], 10)


class TestAcomodar(unittest.TestCase):
    def test_no_encima_nada(self):
        l = D.acomodar(D.encargos("gimnasio una hora, tarea dos horas, súper a las 5", AHORA), [(660, 720)], 600)
        self.assertEqual([(e["texto"], e["desde"]) for e in l], [("Gimnasio", 600), ("Tarea", 735), ("Súper", 1020)])

    def test_lo_que_no_cabe_lo_dice(self):
        self.assertEqual([e["desde"] for e in D.acomodar([{"texto": "a", "dura": 60, "desde": -1}, {"texto": "b", "dura": 60, "desde": -1}], [], 19 * 60 + 30)], [1170, -1])


class TestAlarmas(ConCarpeta):
    def test_proxima(self):
        a = {"activa": True, "minuto": 360, "dias": 31, "fecha": ""}
        self.assertEqual(D.proxima(a, AHORA), datetime(2027, 1, 1, 6))
        self.assertEqual(D.proxima(a, datetime(2027, 1, 1, 6)), datetime(2027, 1, 4, 6))
        self.assertIsNone(D.proxima({**a, "activa": False}, AHORA))

    def test_se_pone_como_se_dijo(self):
        dice = pedir.poner_alarma("pon una alarma a las 6 y media", dias=31, sonido="campana")
        self.assertEqual(dice, "Alarma puesta de lunes a viernes a las 6:30 de la mañana, con Campana.")
        self.assertEqual({k: D.ALARMAS.leer()[0][k] for k in ("minuto", "dias", "sonido")}, {"minuto": 390, "dias": 31, "sonido": "bark:campana"})
        self.assertEqual(pedir.quitar_alarma("las 6 y media"), "Quité la alarma.")
        self.assertEqual(D.siguientes(datetime.now()), [])

    def test_suena_una_vez_y_se_apaga(self):
        ahora = datetime.now().replace(second=0, microsecond=0)
        D.ALARMAS.guardar([{"id": "a", "minuto": ahora.hour * 60 + ahora.minute, "dias": 0, "nombre": "Escuela", "sonido": "bark:pulso", "dicho": "", "activa": True, "fecha": ahora.date().isoformat()}])
        D.AVISOS.guardar([{"id": "v", "cuando": (ahora - timedelta(minutes=30)).isoformat(), "texto": "La sopa"}])
        with open(os.path.join(self.t.name, "reloj.json"), "w") as f:
            f.write('{"hasta": "%s"}' % (ahora - timedelta(hours=1)).isoformat())
        l = reloj.vencidos(ahora + timedelta(seconds=3))
        self.assertEqual([(x["de"], x["titulo"], x["tarde"]) for x in l], [("aviso", "Recordatorio", True), ("alarma", "Escuela", False)])
        self.assertEqual((reloj.vencidos(ahora + timedelta(seconds=5)), D.AVISOS.leer(), D.ALARMAS.leer()[0]["activa"]), ([], [], False))

    def test_la_tarea_de_windows_es_valida(self):
        import xml.dom.minidom
        x = xml.dom.minidom.parseString(reloj._xml([datetime(2027, 1, 1, 6), datetime(2027, 1, 1, 6), datetime(2027, 1, 2, 6)], True).replace(' encoding="UTF-16"', ""))
        self.assertEqual([n.firstChild.data for n in x.getElementsByTagName("StartBoundary")], ["2027-01-01T06:00:00", "2027-01-02T06:00:00"])

    def test_recordar(self):
        manana = date.today() + timedelta(days=1)
        self.assertEqual(pedir.recordar("mañana a las 9 de la mañana llamar al banco"), "Listo, te aviso mañana a las 9 de la mañana: llamar al banco.")
        self.assertEqual(D.AVISOS.leer()[0]["cuando"], f"{manana.isoformat()}T09:00:00")


class TestPlan(ConCarpeta):
    def test_agregar_mover_y_tachar(self):
        m = "mañana"
        self.assertIn("lavar la ropa", pedir.agregar_al_plan("lavar la ropa a las 5 de la tarde", m))
        p = D.PASOS.leer()[0]
        self.assertEqual((p["dia"], p["desde"]), ((date.today() + timedelta(days=1)).isoformat(), 1020))
        self.assertEqual(pedir.mover_del_plan("lavar", "las 7 de la noche"), "Moví «Lavar la ropa» a las 7 de la noche.")
        self.assertIn("Lavar la ropa", pedir.leer_plan(m))
        self.assertEqual(pedir.tachar_del_plan("la ropa"), "Hecho. Uno menos.")
        self.assertEqual(pedir.leer_plan(m), "No tienes nada para mañana.")


class TestVentana(ConCarpeta):
    def test_los_pedidos_de_la_pagina(self):
        from escritorio import dia

        class S:
            manejadores = {}
        dia.poner(S)
        pide = lambda q, **d: S.manejadores["d:" + q](mock.Mock(puede=lambda r: False), d, None)
        f = (date.today() + timedelta(days=1)).isoformat()
        r = pide("acomoda", fecha=f, lista="estudiar una hora, comer a las 2")
        pide("guarda", fecha=f, pasos=r["pasos"])
        pide("nuevo", de="evento", texto="Dentista", fecha=f, desde=600)
        self.assertEqual([(c["texto"], c["desde"]) for c in pide("dia", fecha=f)["cosas"]], [("Estudiar", 480), ("Dentista", 600), ("Comer", 840)])
        pide("alarma", minuto=400, dias=3, nombre="Trabajo", sonido="C:\\algo\\ajeno.mp3")
        a = pide("alarmas")["alarmas"][0]
        self.assertEqual((a["cuando"], a["sonido"]), ("Los lunes y martes", "bark:amanecer"))  # un archivo que no eligió aquí no se usa
        i = pide("nota", texto="Comprar leche y pan")["id"]
        self.assertEqual(pide("notas", busca="LECHE")["notas"][0]["titulo"], "Comprar leche y pan")
        pide("nota", id=i, quita=True)
        self.assertEqual(pide("notas")["notas"], [])


if __name__ == "__main__":
    unittest.main()

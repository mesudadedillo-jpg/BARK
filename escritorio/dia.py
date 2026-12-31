"""La ventana de Tu día: el plan, el mes, las alarmas, las notas y los pendientes."""

from __future__ import annotations

import os
from datetime import date, datetime, timedelta

from escritorio.archivero import Falla
from nucleo import dia as D
from nucleo import reloj


def _dia(d: dict, k: str = "fecha") -> date:
    try:
        return date.fromisoformat(str(d.get(k) or date.today()))
    except ValueError:
        raise Falla("Esa fecha no existe.") from None


def _minuto(x) -> int:
    n = int(x)
    if not -1 <= n < 1440:
        raise Falla("Esa hora no existe.")
    return n


def poner(s) -> None:
    hace = lambda nombre: lambda f: s.manejadores.setdefault(nombre, f) and f

    @hace("d:dia")
    def dia(v, d, _):
        f = _dia(d)
        lunes = f - timedelta(days=f.weekday())
        hay = D.varios(lunes, lunes + timedelta(days=6))
        from conectores.productividad import PENDIENTES
        n = datetime.now()
        return {"fecha": f.isoformat(), "hoy": n.date().isoformat(), "ahora": n.hour * 60 + n.minute, "cosas": hay.get(f, []), "semana": [{"fecha": (lunes + timedelta(days=i)).isoformat(), "cuantas": len([c for c in hay.get(lunes + timedelta(days=i), []) if c["de"] != "alarma"])} for i in range(7)],
                "pendientes": [p for p in PENDIENTES.leer() if not p.get("hecho")][:40]}

    @hace("d:mes")
    def mes(v, d, _):
        f = _dia(d).replace(day=1)
        a = f - timedelta(days=f.weekday())
        hay = D.varios(a, a + timedelta(days=41))
        return {"mes": f.isoformat(), "hoy": date.today().isoformat(), "dias": [{"fecha": x.isoformat(), "fuera": x.month != f.month, "cosas": [{"de": c["de"], "texto": c["texto"], "desde": c["desde"]} for c in hay.get(x, []) if c["de"] != "alarma"][:4], "mas": max(0, len([c for c in hay.get(x, []) if c["de"] != "alarma"]) - 4)} for x in (a + timedelta(days=i) for i in range(42))]}

    @hace("d:acomoda")
    def acomoda(v, d, _):
        """Propone dónde cabe cada cosa. No guarda nada."""
        f = _dia(d)
        l = [{"texto": str(e["texto"])[:200], "dura": max(5, min(int(e.get("dura") or D.DURA), 720)), "desde": _minuto(e.get("desde", -1))} for e in (d.get("pasos") or [])[:30]]
        l += D.encargos(str(d.get("lista") or "")[:600], datetime.now() if f == date.today() else None)
        if d.get("pendientes"):
            from conectores.productividad import PENDIENTES
            ya = {D.plano(e["texto"]) for e in l}
            l += [e for e in (D.encargo(p["tarea"]) for p in PENDIENTES.leer() if not p.get("hecho")) if D.plano(e["texto"]) not in ya][:14]
        return {"pasos": D.acomodar(l, D.ocupado(f), D.desde(f))}

    @hace("d:guarda")
    def guarda(v, d, _):
        f = _dia(d)
        D.guardar_pasos(f, [{"texto": str(e["texto"]).strip(), "desde": _minuto(e.get("desde", -1)), "dura": max(5, min(int(e.get("dura") or D.DURA), 720))} for e in d.get("pasos") or [] if str(e.get("texto") or "").strip()])
        reloj.cambio()
        return {}

    @hace("d:paso")
    def paso(v, d, _):
        """Cambia o quita una cosa del día, sea del plan, del calendario o un aviso."""
        from conectores.productividad import EVENTOS
        de, i = str(d.get("de")), str(d.get("id"))
        cual = {"plan": D.PASOS, "evento": EVENTOS, "aviso": D.AVISOS}.get(de)
        if cual is None:
            raise Falla("Eso se cambia en Alarmas.")
        if d.get("quita"):
            D.quitar(cual, i)
        elif de == "plan":
            D.cambiar(cual, i, **{k: x for k, x in (("hecho", d.get("hecho")), ("texto", d.get("texto")), ("desde", d.get("desde")), ("dura", d.get("dura")), ("dia", d.get("dia"))) if x is not None})
        elif de == "evento":
            m = _minuto(d.get("desde", -1))
            D.cambiar(cual, i, titulo=str(d["texto"]), fecha=_dia(d, "dia").isoformat(), hora=f"{m // 60:02d}:{m % 60:02d}" if m >= 0 else "")
        else:
            m = _minuto(d.get("desde", 540))
            D.cambiar(cual, i, texto=str(d["texto"]), cuando=datetime.combine(_dia(d, "dia"), datetime.min.time()).replace(hour=max(0, m) // 60, minute=max(0, m) % 60).isoformat())
        reloj.cambio()
        return {}

    @hace("d:nuevo")
    def nuevo(v, d, _):
        """Un evento o un aviso, con fecha y hora."""
        from conectores.productividad import EVENTOS
        t, f, m = str(d.get("texto") or "").strip()[:200], _dia(d), _minuto(d.get("desde", -1))
        if not t:
            raise Falla("Escribe qué es.")
        if d.get("de") == "aviso":
            c = datetime.combine(f, datetime.min.time()).replace(hour=max(0, m) // 60, minute=max(0, m) % 60)
            if m < 0 or c <= datetime.now():
                raise Falla("Elige una hora que todavía no pase.")
            D.poner_aviso(c, t)
        elif d.get("de") == "evento":
            EVENTOS.agregar({"id": D.nuevo(), "titulo": t, "fecha": f.isoformat(), "hora": f"{m // 60:02d}:{m % 60:02d}" if m >= 0 else ""})
        else:
            D.guardar_pasos(f, [{"texto": t, "desde": m, "dura": int(d.get("dura") or D.DURA)}])
        reloj.cambio()
        return {}

    # ------------------------------------------------------------ alarmas
    @hace("d:alarmas")
    def alarmas(v, d, _):
        n = datetime.now()
        l = [{**a, "cuando": D.decir_dias(a["dias"]) if a["dias"] else "", "sigue": (lambda c: f"{D.decir_dia(c.date())} {D.a_la(a['minuto'])}" if c else "")(D.proxima(a, n)), "orden": (D.proxima(a, n) or datetime.max).isoformat()} for a in D.ALARMAS.leer()]
        return {"alarmas": sorted(l, key=lambda a: (not a["activa"], a["orden"], a["minuto"])), "sonidos": [{"id": "bark:" + k, "nombre": n_} for k, n_ in D.SONIDOS.items()], "windows": reloj.ES_WINDOWS}

    @hace("d:alarma")
    def alarma(v, d, _):
        if d.get("quita"):
            D.quitar(D.ALARMAS, str(d["id"]))
        elif "activa" in d and "minuto" not in d:
            a = next((a for a in D.ALARMAS.leer() if a["id"] == d["id"]), None)
            if a and d["activa"]:  # si era de una sola vez, la vuelve a poner para la próxima
                D.poner_alarma(a["minuto"], a["dias"], a["nombre"], a["sonido"], a["dicho"], id_=a["id"])
            elif a:
                D.cambiar(D.ALARMAS, a["id"], activa=False, luego=[])
        else:
            son = str(d.get("sonido") or "")
            if not son.startswith("bark:") and son and not v.puede(son):
                son = ""
            D.poner_alarma(_minuto(d["minuto"]), int(d.get("dias") or 0) & 127, str(d.get("nombre") or ""), son, str(d.get("dicho") or ""), id_=str(d.get("id") or ""))
        reloj.cambio()
        return {}

    @hace("d:oir")
    def oir(v, d, _):
        """La dirección de un sonido para probarlo en la página."""
        from escritorio.servidor import direccion_media
        r = reloj.ruta_sonido(str(d.get("sonido") or ""))
        v.permitir(r)
        return {"u": direccion_media(r)}

    @hace("d:cancion")
    def cancion(v, d, _):
        from escritorio import dialogos
        r = dialogos.elegir(["audio/*"], False)
        if not r:
            raise Falla("cancelado", "cancelado")
        if not r[0].lower().endswith((".mp3", ".wav", ".wma", ".m4a")):
            raise Falla("Para alarmas uso mp3, wav, m4a o wma.")
        v.permitir(r[0])
        return {"sonido": r[0], "dicho": os.path.splitext(os.path.basename(r[0]))[0]}

    @hace("d:prueba")
    def prueba(v, d, _):
        """La pantalla de la alarma, tal como se va a ver, dentro de unos segundos."""
        import subprocess
        import sys
        from config import config
        subprocess.Popen([sys.executable, "-B", "-m", "nucleo.reloj", "--prueba", str(d.get("sonido") or "bark:amanecer")], cwd=config.CARPETA_BASE, creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
        return {}

    # ------------------------------------------------------------ notas y pendientes
    @hace("d:notas")
    def notas(v, d, _):
        from conectores.productividad import NOTAS
        q = D.plano(str(d.get("busca") or "")).split()
        l = [n for n in NOTAS.leer() if all(w in D.plano(n["titulo"] + " " + n["texto"]) for w in q)]
        return {"notas": sorted(l, key=lambda n: (n.get("fija", False), n.get("cambio") or n["creada"]), reverse=True)[:300]}

    @hace("d:nota")
    def nota(v, d, _):
        from conectores.productividad import NOTAS
        i = str(d.get("id") or "")
        if d.get("quita"):
            D.quitar(NOTAS, i)
            return {}
        if "fija" in d and "texto" not in d:
            D.cambiar(NOTAS, i, fija=bool(d["fija"]))
            return {}
        t = str(d.get("texto") or "").strip()[:60000]
        titulo = str(d.get("titulo") or "").strip()[:120] or " ".join(t.split()[:6])
        ahora = datetime.now().isoformat(timespec="minutes")
        if i and D.cambiar(NOTAS, i, titulo=titulo, texto=t, cambio=ahora):
            return {"id": i}
        if not t and not titulo:
            return {}
        n = {"id": D.nuevo(), "titulo": titulo, "texto": t, "creada": ahora}
        NOTAS.agregar(n)
        return {"id": n["id"]}

    @hace("d:pendiente")
    def pendiente(v, d, _):
        from conectores.productividad import PENDIENTES
        if d.get("quita"):
            D.quitar(PENDIENTES, str(d["id"]))
        elif d.get("id"):
            D.cambiar(PENDIENTES, str(d["id"]), hecho=bool(d.get("hecho", True)))
        elif str(d.get("texto") or "").strip():
            PENDIENTES.agregar({"id": D.nuevo(), "tarea": str(d["texto"]).strip()[:200], "fecha": "", "hecho": False})
        return {}

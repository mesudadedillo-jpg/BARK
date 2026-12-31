"""Tu día: el plan, las alarmas, los recordatorios y los eventos juntos. Todo se queda en esta PC.

Aquí solo se piensa y se guarda. Quien hace sonar las cosas a su hora es nucleo/reloj.py.
"""

from __future__ import annotations

import re
import unicodedata
import uuid
from datetime import date, datetime, time, timedelta

from conectores._util import Almacen

PASOS, ALARMAS, AVISOS = Almacen("plan"), Almacen("alarmas"), Almacen("avisos")

DURA, AIRE, TEMPRANO, TARDE = 45, 10, 8 * 60, 21 * 60
DIARIO, HABILES, FINDE = 127, 31, 96
DIAS = ("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")
MESES = ("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
#: Los que trae Bark; están en escritorio/datos/sonidos.
SONIDOS = {"amanecer": "Amanecer", "campana": "Campana", "pulso": "Pulso", "urgente": "Urgente"}


def nuevo() -> str:
    return uuid.uuid4().hex[:8]


def plano(t: str) -> str:
    """Minúsculas y sin acentos, del mismo largo que el original."""
    r = "".join(unicodedata.normalize("NFD", c)[0] if unicodedata.normalize("NFD", c) else c for c in t.lower())
    return r if len(r) == len(t) else "".join(c for c in unicodedata.normalize("NFD", t.lower()) if not unicodedata.combining(c))


# ------------------------------------------------------------ números y horas dichos con palabras
_N = {"una": 1, "un": 1, "uno": 1, "dos": 2, "tres": 3, "cuatro": 4, "cinco": 5, "seis": 6, "siete": 7, "ocho": 8, "nueve": 9, "diez": 10, "once": 11, "doce": 12, "trece": 13, "catorce": 14, "quince": 15, "dieciseis": 16, "diecisiete": 17,
      "dieciocho": 18, "diecinueve": 19, "veinte": 20, "veinticinco": 25, "treinta": 30, "cuarenta": 40, "cuarenta y cinco": 45, "cincuenta": 50}
_P = "|".join(sorted((k for k in _N if k != "un"), key=len, reverse=True))
_HORA = re.compile(rf"(?:\b(?:a|de|desde|para|como a)\s+)?\blas?\s+(\d{{1,2}}|{_P})(?:\s*[:.]\s*(\d{{2}})|\s+y\s+(media|cuarto|\d{{1,2}}|{_P})|\s+(\d{{2}})(?=\s|$)|\s+menos\s+(cuarto|\d{{1,2}}|{_P}))?(?:\s+en punto)?(?:\s*([ap])\.?\s?m\b\.?|\s+(?:de|en|por)\s+la\s+(manana|tarde|noche|madrugada))?"
                   r"|(?:\b(?:a|al|para el|de)\s+)?\b(medio ?dia|media ?noche)\b|\b(\d{1,2})(?::(\d{2}))?\s*([ap])\.?\s?m\b\.?|\b(\d{1,2}):(\d{2})\b")
_DURA = re.compile(rf"\b(?:durante |por |de |unas? )?(?:(\d+|{_P}|un|media|medio)\s+(horas?|minutos?|min)\b(?:\s+y\s+(media|cuarto|\d+)(?:\s+(?:minutos|min))?)?|(tres cuartos) de hora|(hora y (?:media|cuarto)))")
_DE_A = re.compile(r"\bde (?:las? )?(\d{1,2})(?::(\d\d))? a (?:las? )?(\d{1,2})(?::(\d\d))?(?: de la (manana|tarde|noche))?(?=\s|$)")


def _num(t: str) -> int:
    return int(t) if t.isdigit() else _N.get(t, 0)


def sacar_hora(t: str, ahora: datetime | None = None, *, despertar: bool = False) -> tuple[int, str] | None:
    """(minuto del día, el texto sin la hora). Sin «mañana» ni «tarde» elige lo razonable: despertar es de mañana; lo demás, la próxima vez que den esa hora."""
    p = plano(t)
    m = _HORA.search(p)
    if not m:
        return None
    if m[8]:
        minuto = 720 if "dia" in m[8] else 0
    else:
        h = _num(m[1] or m[9] or m[12])
        x = _num(m[2] or m[10] or m[13] or m[4] or "0") if not m[3] else {"media": 30, "cuarto": 15}.get(m[3]) or _num(m[3])
        if m[5]:
            h, x = (h - 1) % 24 or 12, 60 - (15 if m[5] == "cuarto" else _num(m[5]))
        if h > 23 or x > 59:
            return None
        ap, parte = m[6] or m[11], m[7]
        if (ap == "p" or parte in ("tarde", "noche")) and h < 12:
            h += 0 if parte == "noche" and h == 0 else 12
        elif (ap == "a" or parte in ("manana", "madrugada")) and h == 12:
            h = 0
        elif not ap and not parte and 1 <= h < 12 and not (m[1] or m[12] or "").startswith("0"):
            if despertar:
                h += 12 if h < 4 else 0
            elif ahora and ahora.time() > time(0, 5):
                h += 12 if h * 60 + x <= ahora.hour * 60 + ahora.minute or h < 6 else 0
            else:
                h += 12 if h < 7 else 0
        elif m[1] and h == 12 and parte == "noche":
            h = 0
        minuto = h % 24 * 60 + x
    return minuto, re.sub(r"\s+", " ", t[:m.start()] + " " + t[m.end():]).strip(" ,")


def sacar_duracion(t: str) -> tuple[int, str] | None:
    """(minutos, el texto sin eso). «en media hora» no es lo que dura: es cuándo."""
    p = plano(t)
    for m in _DURA.finditer(p):
        if re.search(r"(?:en|dentro de|cada)\s*$", p[:m.start()]):
            continue
        if m[4]:
            n = 45
        elif m[5]:
            n = 90 if m[5].endswith("media") else 75
        else:
            base = 60 if m[2].startswith("hora") else 1
            n = 30 if m[1] in ("media", "medio") else _num(m[1] if m[1] != "un" else "1") * base
            if m[3]:
                n += {"media": 30, "cuarto": 15}.get(m[3]) or int(m[3])
        if n:
            return max(5, min(n, 720)), re.sub(r"\s+", " ", t[:m.start()] + " " + t[m.end():]).strip(" ,")
    return None


def hora(m: int, corta: bool = False) -> str:
    """750 → «12:30 de la tarde»; corta: «12:30 p. m.»"""
    h, x = m // 60 % 24, m % 60
    n = f"{(h + 11) % 12 + 1}:{x:02d}"
    if corta:
        return f"{n} {'a. m.' if h < 12 else 'p. m.'}"
    return n.removesuffix(":00") + (" de la madrugada" if h < 5 else " de la mañana" if h < 12 else " de la tarde" if h < 19 else " de la noche")


def a_la(m: int) -> str:
    return ("a la " if (m // 60 + 11) % 12 == 0 else "a las ") + hora(m)


def decir_dia(d: date, hoy: date | None = None) -> str:
    n = (d - (hoy or date.today())).days
    return {0: "hoy", 1: "mañana", 2: "pasado mañana", -1: "ayer"}.get(n) or (f"el {DIAS[d.weekday()]}" if 0 < n < 7 else f"el {d.day} de {MESES[d.month - 1]}")


# ------------------------------------------------------------ el plan
def encargo(t: str, ahora: datetime | None = None) -> dict:
    """«estudiar una hora a las 5» → {texto, dura, desde}; desde -1 = sin hora."""
    dura, desde, dicho0 = DURA, -1, t
    r = _DE_A.search(plano(t))
    if r and int(r[1]) < 24 and int(r[3]) < 24:  # «gym de 6 a 7»
        junta = lambda h, x: f"a las {h}:{x or '00'}" + (f" de la {r[5]}" if r[5] else "")
        desde = sacar_hora(junta(r[1], r[2]), ahora)[0]
        dura = (int(r[3]) * 60 + int(r[4] or 0) - int(r[1]) * 60 - int(r[2] or 0)) % 720 or DURA
        t = (t[:r.start()] + t[r.end():]).strip()
    h = None if r else sacar_hora(t, ahora)
    if h:
        desde, t = h
        if "desayun" in plano(t) and 960 <= desde < 1440 and not re.search(r"tarde|noche|p\.?m", plano(dicho0)):
            desde -= 720
        if re.search(r"\b(?:cena|cenar|fiesta|antro)\b", plano(t)) and 360 <= desde < 660:
            desde += 720
    d = None if r else sacar_duracion(t)
    if d:
        dura, t = d
    while (n := re.sub(r"(?i)^(?:que|de|para|tengo que|quiero|necesito|hay que|hoy|luego|después|despues|también|tambien|y)\s+(?=\S)|\s+(?:de|por|a|en|hoy|para|como)$", "", t.strip(" .,;"))) != t:
        t = n
    return {"texto": t[:1].upper() + t[1:], "dura": dura, "desde": desde}


def encargos(dicho: str, ahora: datetime | None = None) -> list[dict]:
    """«Estudiar una hora, ir al súper a las 5 y lavar» → tres cosas."""
    dicho = re.sub(r"(?<=\d)\.(?=\d)", ":", dicho)
    partes = re.split(rf"(?i)\s*[,;\n]\s*(?:y |e )?|\s+(?:y|e) (?:luego |después |despues |también |tambien )?(?!(?:media|cuarto|un cuarto|cinco|diez|quince|veinte|veinticinco|treinta|cuarenta|cincuenta|\d+)\b)|\s+(?:luego|después|despues) ", dicho)
    return [x for x in (encargo(p.strip(" ."), ahora) for p in partes if len(p.strip(" .")) > 1) if x["texto"]]


def redondo(m: int) -> int:
    return -(-m // 15) * 15


def acomodar(l: list[dict], ocupado: list[tuple[int, int]], desde: int, hasta: int = TARDE) -> list[dict]:
    """Primero lo que ya tiene hora; lo demás, en orden, en el primer hueco donde quepa. Lo que no cupo sale con -1."""
    lleno = list(ocupado) + [(e["desde"], e["desde"] + e["dura"]) for e in l if e["desde"] >= 0]
    r = []
    for e in l:
        if e["desde"] >= 0:
            r.append(e)
            continue
        t, puse = redondo(desde), -1
        while t + e["dura"] <= hasta:
            choca = [b for a, b in lleno if t < b and t + e["dura"] > a]
            if not choca:
                puse = t
                break
            t = redondo(max(t + 5, max(choca) + AIRE))
        if puse >= 0:
            lleno.append((puse, puse + e["dura"] + AIRE))
        r.append({**e, "desde": puse})
    return sorted(r, key=lambda e: 9999 if e["desde"] < 0 else e["desde"])


def guardar_pasos(d: date, l: list[dict]) -> list[dict]:
    van = [{"id": nuevo(), "texto": e["texto"][:200], "dia": d.isoformat(), "desde": int(e.get("desde", -1)), "dura": int(e.get("dura") or DURA), "hecho": False} for e in l]
    PASOS.guardar(PASOS.leer() + van)
    return van


def pasos(a: date, b: date) -> list[dict]:
    return [p for p in PASOS.leer() if a.isoformat() <= p["dia"] <= b.isoformat()]


def cambiar(cual: Almacen, id_: str, **mas) -> dict | None:
    l = cual.leer()
    x = next((x for x in l if x["id"] == id_), None)
    if x:
        x.update(mas)
        cual.guardar(l)
    return x


def quitar(cual: Almacen, *ids: str) -> int:
    l = cual.leer()
    q = [x for x in l if x["id"] not in ids]
    cual.guardar(q)
    return len(l) - len(q)


# ------------------------------------------------------------ alarmas y avisos
def proxima(a: dict, ahora: datetime) -> datetime | None:
    """La próxima vez que suena, o None si ya no."""
    if not a.get("activa"):
        return None
    h = time(a["minuto"] // 60, a["minuto"] % 60)
    if a.get("dias"):
        for i in range(8):
            d = ahora.date() + timedelta(days=i)
            if a["dias"] >> d.weekday() & 1 and datetime.combine(d, h) > ahora:
                return datetime.combine(d, h)
        return None
    c = datetime.combine(date.fromisoformat(a["fecha"]), h) if a.get("fecha") else None
    return c if c and c > ahora else None


def decir_dias(n: int) -> str:
    if n in (0, DIARIO, HABILES, FINDE):
        return {0: "Una vez", DIARIO: "Todos los días", HABILES: "De lunes a viernes", FINDE: "Sábados y domingos"}[n]
    l = [(DIAS[i] if i in (0, 1, 2, 3, 4) else DIAS[i] + "s") for i in range(7) if n >> i & 1]
    t = l[0] if len(l) == 1 else ", ".join(l[:-1]) + " y " + l[-1]
    return "Los " + t


_DIAS_N = r"lunes|martes|miercoles|jueves|viernes|sabados?|domingos?"
_CADA = re.compile(rf"\b(?:(todos los dias|diario|diari[ao]s?|diariamente|cada dia|todas las mananas)|(de lunes a viernes|entre semana|los dias (?:habiles|de escuela|de trabajo|de clases)|de lunes a jueves|de lunes a sabado)"
                   rf"|(los fines de semana|cada fin de semana|(?:los )?sabados y domingos)|(?:(?:todos )?los|cada) ((?:{_DIAS_N})(?:(?:,? y (?:los )?|,? )(?:{_DIAS_N}))*))\b")


def sacar_dias(t: str) -> tuple[int, str] | None:
    p = plano(t)
    m = _CADA.search(p)
    if not m:
        return None
    if m[1]:
        n = DIARIO
    elif m[2]:
        n = 15 if "jueves" in m[2] else 63 if "sabado" in m[2] else HABILES
    elif m[3]:
        n = FINDE
    else:
        n = sum(1 << i for i, d in enumerate(DIAS) if re.search(rf"\b{plano(d)}s?\b", m[4]))
    return n, re.sub(r"\s+", " ", t[:m.start()] + " " + t[m.end():]).strip(" ,")


def poner_alarma(minuto: int, dias: int = 0, nombre: str = "", sonido: str = "", dicho: str = "", fecha: date | None = None, id_: str = "") -> dict:
    """Sin día ni fecha suena la próxima vez que den esa hora."""
    ahora = datetime.now()
    if not dias:
        fecha = fecha or ahora.date()
        if datetime.combine(fecha, time(minuto // 60, minuto % 60)) <= ahora:
            fecha = ahora.date() + timedelta(days=0 if datetime.combine(ahora.date(), time(minuto // 60, minuto % 60)) > ahora else 1)
    a = {"id": id_ or nuevo(), "minuto": minuto, "dias": dias, "nombre": nombre.strip()[:80], "sonido": sonido or "bark:amanecer", "dicho": dicho or (SONIDOS["amanecer"] if not sonido else ""), "activa": True, "fecha": fecha.isoformat() if fecha and not dias else ""}
    ALARMAS.guardar([x for x in ALARMAS.leer() if x["id"] != a["id"]] + [a])
    return a


def buscar_alarma(l: list[dict], minuto: int) -> list[dict]:
    """La que suena a esa hora; si no la hay exacta, la misma hora de la mañana o de la tarde. -1 = cualquiera."""
    return l if minuto < 0 else [a for a in l if a["minuto"] == minuto] or [a for a in l if a["minuto"] % 720 == minuto % 720]


def poner_aviso(cuando: datetime, texto: str) -> dict:
    a = {"id": nuevo(), "cuando": cuando.isoformat(timespec="seconds"), "texto": texto.strip()[:400]}
    AVISOS.agregar(a)
    return a


# ------------------------------------------------------------ todo junto
def varios(a: date, b: date) -> dict[date, list[dict]]:
    """Por día: [{de, id, texto, desde, hasta, nota, hecho}] con el calendario, el plan, los avisos y las alarmas."""
    from conectores.productividad import EVENTOS
    r: dict[date, list[dict]] = {}

    def pon(d: date, de: str, id_: str, texto: str, desde: int, hasta: int, nota: str = "", hecho: bool = False) -> None:
        if a <= d <= b:
            r.setdefault(d, []).append({"de": de, "id": id_, "texto": texto, "desde": desde, "hasta": hasta, "nota": nota, "hecho": hecho})
    for e in EVENTOS.leer():
        m = int(e["hora"][:2]) * 60 + int(e["hora"][3:]) if e.get("hora") else -1
        pon(date.fromisoformat(e["fecha"]), "evento", e["id"], e["titulo"], m, m + 60 if m >= 0 else 1440)
    for p in pasos(a, b):
        pon(date.fromisoformat(p["dia"]), "plan", p["id"], p["texto"], p["desde"], p["desde"] + p["dura"] if p["desde"] >= 0 else -1, hecho=p.get("hecho", False))
    for x in AVISOS.leer():
        c = datetime.fromisoformat(x["cuando"])
        pon(c.date(), "aviso", x["id"], x["texto"], c.hour * 60 + c.minute, c.hour * 60 + c.minute)
    ahora = datetime.now()
    for x in ALARMAS.leer():
        d = max(a, ahora.date())
        c = proxima(x, ahora)
        if c and not x.get("dias"):
            pon(c.date(), "alarma", x["id"], x["nombre"] or "Alarma", x["minuto"], x["minuto"], x.get("dicho", ""))
        while c and x.get("dias") and d <= b:
            if x["dias"] >> d.weekday() & 1 and d >= c.date():
                pon(d, "alarma", x["id"], x["nombre"] or "Alarma", x["minuto"], x["minuto"], x.get("dicho", ""))
            d += timedelta(days=1)
    for l in r.values():
        l.sort(key=lambda c: (c["desde"], c["de"]))
    return r


def ocupado(d: date) -> list[tuple[int, int]]:
    return [(c["desde"], max(c["hasta"], c["desde"] + 10)) for c in varios(d, d).get(d, []) if c["desde"] >= 0 and not c["hecho"] and c["de"] != "alarma"]


def desde(d: date) -> int:
    """Desde cuándo se puede planear: hoy, en quince minutos; otro día, a las ocho."""
    n = datetime.now()
    return max(TEMPRANO, n.hour * 60 + n.minute + 15) if d == n.date() else TEMPRANO


def leer(d: date, cuando: str = "") -> str:
    n = datetime.now()
    ya = n.hour * 60 + n.minute if d == n.date() else -1
    cuando = cuando or decir_dia(d)
    l = [c for c in varios(d, d).get(d, []) if not c["hecho"] and c["de"] != "alarma" and (c["desde"] < 0 or max(c["hasta"], c["desde"]) >= ya)]
    if not l:
        return f"No tienes nada para {cuando}."
    dice = "; ".join(c["texto"] if c["desde"] < 0 else f"{a_la(c['desde'])}, {c['texto']}" for c in l[:8])
    return f"{'Tienes una cosa' if len(l) == 1 else f'Tienes {len(l)} cosas'} para {cuando}: {dice}" + (f"; y {len(l) - 8} más." if len(l) > 8 else ".")


def parecido(l: list[dict], que: str, umbral: float = 0.6) -> dict | None:
    """El paso cuyo texto más se parece a lo que dijo."""
    from difflib import SequenceMatcher
    q = re.sub(r"^(?:lo de|el|la|los|las) ", "", plano(que))
    palabras = [w for w in q.split() if len(w) > 3]

    def puntos(t: str) -> float:
        t = plano(t)
        if len(q) > 2 and f" {q} " in f" {t} ":
            return 0.95
        c = sum(any(SequenceMatcher(None, x, w).ratio() > 0.8 for x in t.split()) for w in palabras)
        return max(SequenceMatcher(None, t, q).ratio(), c * 0.9 / len(palabras) if palabras else 0)
    n, x = max(((puntos(x["texto"]), i) for i, x in enumerate(l)), default=(0, -1))
    return l[x] if n > umbral else None


# ------------------------------------------------------------ lo que sigue, para el reloj
def siguientes(ahora: datetime, cuantos: int = 40) -> list[tuple[datetime, str, str]]:
    """[(cuándo, 'alarma'|'aviso'|'plan'|'evento', id)] lo próximo que tiene que sonar o avisar."""
    from conectores.productividad import EVENTOS
    r = []
    for x in ALARMAS.leer():
        c = proxima(x, ahora)
        if c:
            r.append((c, "alarma", x["id"]))
        for o in x.get("luego", []):
            if (c := datetime.fromisoformat(o)) > ahora:
                r.append((c, "alarma", x["id"]))
    for x in AVISOS.leer():
        if (c := datetime.fromisoformat(x["cuando"])) > ahora:
            r.append((c, "aviso", x["id"]))
    for p in PASOS.leer():
        if p["desde"] >= 0 and not p.get("hecho") and p["dia"] >= ahora.date().isoformat():
            c = datetime.combine(date.fromisoformat(p["dia"]), time(p["desde"] // 60 % 24, p["desde"] % 60))
            if c > ahora:
                r.append((c, "plan", p["id"]))
    for e in EVENTOS.leer():
        if e.get("hora") and e["fecha"] >= ahora.date().isoformat():
            c = datetime.combine(date.fromisoformat(e["fecha"]), time.fromisoformat(e["hora"])) - timedelta(minutes=10)
            if c > ahora:
                r.append((c, "evento", e["id"]))
    return sorted(r)[:cuantos]

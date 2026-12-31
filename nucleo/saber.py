"""Preguntas que se contestan aquí mismo, sin modelo ni internet: capitales, inglés, unidades, fechas, husos horarios y azar.

Equivale a cerebro/Saber.kt de Android y usa la misma lista (assets/saber.txt).
"""

from __future__ import annotations

import calendar
import os
import random
import re
import threading
from datetime import date, datetime, timedelta
from decimal import ROUND_HALF_UP, Decimal

from nucleo.numeros import a_cifras, hora, parecido, plano
from nucleo.respuestas import ASSETS, _lineas

MESES = "enero febrero marzo abril mayo junio julio agosto septiembre octubre noviembre diciembre".split()
DIAS = "lunes martes miércoles jueves viernes sábado domingo".split()


def _fija(m, d):
    return lambda a: date(a, m, d)


def _del_mes(m, semana, dia):
    """El n-ésimo lunes (0) o domingo (6) del mes."""
    return lambda a: [d for d in calendar.Calendar().itermonthdates(a, m) if d.month == m and d.weekday() == dia][semana - 1]


def _pascua(a: int) -> date:
    g, c = a % 19, a // 100
    h = (c - c // 4 - (8 * c + 13) // 25 + 19 * g + 15) % 30
    i = h - h // 28 * (1 - 29 // (h + 1) * ((21 - g) // 11))
    l = i - (a + a // 4 + i + 2 - c + c // 4) % 7
    m = 3 + (l + 40) // 44
    return date(a, m, l + 28 - 31 * (m // 4))


FIESTAS = [
    ("nochebuena", "Nochebuena", _fija(12, 24)), ("navidad", "Navidad", _fija(12, 25)), ("año nuevo|fin de año", "Año Nuevo", _fija(1, 1)),
    ("(?:dia de )?reyes", "Día de Reyes", _fija(1, 6)), ("san valentin|dia del amor|14 de febrero", "San Valentín", _fija(2, 14)),
    ("(?:dia de las )?madres|dia de la madre", "el Día de las Madres", _fija(5, 10)), ("(?:dia del )?padre", "el Día del Padre", _del_mes(6, 3, 6)),
    ("dia del niño", "el Día del Niño", _fija(4, 30)), ("independencia|grito", "la Independencia", _fija(9, 16)), ("dia de muertos|muertos", "el Día de Muertos", _fija(11, 2)),
    ("halloween", "Halloween", _fija(10, 31)), ("revolucion", "el puente de la Revolución", _del_mes(11, 3, 0)),
    ("constitucion", "el puente de la Constitución", _del_mes(2, 1, 0)), ("natalicio|juarez", "el puente de Juárez", _del_mes(3, 3, 0)),
    ("semana santa", "Semana Santa", lambda a: _pascua(a) - timedelta(days=7)), ("pascua", "Pascua", _pascua),
    ("virgen|guadalupe", "el Día de la Virgen", _fija(12, 12)), ("dia del trabajo", "el Día del Trabajo", _fija(5, 1)),
]
#: Nombres de zona de Windows no hacen falta: si falta la base de husos (tzdata), se usa la diferencia fija de aquí.
ZONAS = {
    "mexico|ciudad de mexico|cdmx|monterrey|guadalajara": ("America/Mexico_City", -6), "tijuana": ("America/Tijuana", None), "cancun": ("America/Cancun", -5), "hermosillo|sonora": ("America/Hermosillo", -7),
    "nueva york|new york|miami|washington": ("America/New_York", None), "los angeles|california|san francisco|las vegas": ("America/Los_Angeles", None), "chicago|houston|dallas|texas": ("America/Chicago", None), "denver": ("America/Denver", None),
    "canada|toronto": ("America/Toronto", None), "colombia|bogota": ("America/Bogota", -5), "peru|lima": ("America/Lima", -5), "ecuador|quito": ("America/Guayaquil", -5), "venezuela|caracas": ("America/Caracas", -4), "chile|santiago": ("America/Santiago", None),
    "argentina|buenos aires": ("America/Argentina/Buenos_Aires", -3), "uruguay|montevideo": ("America/Montevideo", -3), "brasil|sao paulo|rio de janeiro|brasilia": ("America/Sao_Paulo", -3), "bolivia": ("America/La_Paz", -4), "paraguay": ("America/Asuncion", None),
    "cuba|la habana|habana": ("America/Havana", None), "guatemala": ("America/Guatemala", -6), "costa rica": ("America/Costa_Rica", -6), "panama": ("America/Panama", -5), "el salvador|salvador": ("America/El_Salvador", -6), "honduras": ("America/Tegucigalpa", -6),
    "españa|madrid|barcelona": ("Europe/Madrid", None), "francia|paris": ("Europe/Paris", None), "alemania|berlin": ("Europe/Berlin", None), "italia|roma": ("Europe/Rome", None), "inglaterra|londres|reino unido": ("Europe/London", None), "portugal|lisboa": ("Europe/Lisbon", None),
    "rusia|moscu": ("Europe/Moscow", 3), "ucrania|kiev": ("Europe/Kiev", None), "turquia|estambul": ("Europe/Istanbul", 3), "grecia|atenas": ("Europe/Athens", None), "egipto|el cairo|cairo": ("Africa/Cairo", None), "israel|jerusalen": ("Asia/Jerusalem", None),
    "dubai|emiratos": ("Asia/Dubai", 4), "india|nueva delhi": ("Asia/Kolkata", 5.5), "china|pekin|shanghai|hong kong": ("Asia/Shanghai", 8), "japon|tokio": ("Asia/Tokyo", 9), "corea|corea del sur|seul": ("Asia/Seoul", 9), "australia|sidney|sydney": ("Australia/Sydney", None), "nueva zelanda": ("Pacific/Auckland", None), "hawai": ("Pacific/Honolulu", -10),
}
_U = """L 1 metros:metro,metros,m|L 1000 kilómetros:kilometro,kilometros,km|L .01 centímetros:centimetro,centimetros,cm|L .001 milímetros:milimetro,milimetros
L 1609.344 millas:milla,millas|L .3048 pies:pie,pies|L .0254 pulgadas:pulgada,pulgadas|L .9144 yardas:yarda,yardas
M 1 kilos:kilo,kilos,kilogramo,kilogramos,kg|M .001 gramos:gramo,gramos,g|M .45359237 libras:libra,libras|M .028349523 onzas:onza,onzas|M 1000 toneladas:tonelada,toneladas
V 1 litros:litro,litros,l|V .001 mililitros:mililitro,mililitros,ml|V 3.785411784 galones:galon,galones|V .24 tazas:taza,tazas|V .015 cucharadas:cucharada,cucharadas|V .005 cucharaditas:cucharadita,cucharaditas
H 1 segundos:segundo,segundos|H 60 minutos:minuto,minutos|H 3600 horas:hora,horas|H 86400 días:dia,dias|H 604800 semanas:semana,semanas|H 31557600 años:año,años
D 1 megas:mega,megas,megabytes,mb|D 1024 gigas:giga,gigas,gigabytes,gb|D 1048576 teras:tera,teras,terabytes
T 1 grados centígrados:grados,grados centigrados,grados celsius,centigrados,celsius|T 1 grados Fahrenheit:fahrenheit,grados fahrenheit,farenheit,grados farenheit"""
UNIDADES = {}
for _x in _U.replace("\n", "|").split("|"):
    _izq, _der = _x.split(":")
    _tipo, _factor, _nombre = _izq.split(" ", 2)
    for _d in _der.split(","):
        UNIDADES[_d] = (_tipo, float(_factor), _nombre)


def numero(v: float) -> str:
    if abs(v) >= 100:
        return str(int(Decimal(v).quantize(Decimal(1), ROUND_HALF_UP)))
    t = format(Decimal(v).quantize(Decimal(".1" if abs(v) >= 10 else ".01"), ROUND_HALF_UP), "f")
    return t.rstrip("0").rstrip(".") if "." in t else t


def capital(p: str, c: str) -> str:
    return f"La capital de {p} es {c}."


def en_ingles(es: str, en: str) -> str:
    return es[:1].upper() + es[1:] + " se dice" + (f" {en}" if en else "") + "."


class Saber:
    def __init__(self, lineas):
        self.capitales, self.estados, self.ingles = {}, {}, {}
        donde = self.capitales
        for l in lineas:
            if not l.strip() or l[0] == "#":
                continue
            if l[0] == "[":
                donde = {"[estados]": self.estados, "[ingles]": self.ingles}.get(l.strip(), self.capitales)
            else:
                k, _, v = l.partition("=")
                donde[k.strip()] = v.strip()
        self._lugares = {plano(k): (k, v) for m in (self.estados, self.capitales) for k, v in m.items()}  # el país gana si se repite
        self._palabras = {plano(k): (k, v) for k, v in self.ingles.items()}
        self._al_reves = {}
        for k, v in self.ingles.items():
            self._al_reves.setdefault(plano(v), k)

    def responder(self, dicho: str, hoy: date | None = None, azar=random.randrange) -> str | None:
        hoy = hoy or date.today()
        t = a_cifras(plano(dicho)).strip()
        m = re.fullmatch(r"(?:(?:y )?(?:cual es|dime|cual) )?(?:la )?capital (?:de|del) (?:la |el |los )?(.+)", t)
        if m:
            q = m[1].removeprefix("estado de ").removeprefix("pais de ")
            if q == "mexico" and "estado de mexico" in t:
                q = "estado de mexico"
            l = self._lugares.get(q)
            if not l:
                p, k = max(((parecido(k, q), k) for k in self._lugares), default=(0, ""))
                l = self._lugares[k] if p > 0.8 else None
            return capital(*l) if l else None
        m = re.fullmatch(r"(?:y )?(?:como se dice|como digo|como se escribe|que es|traduce|traduceme|traducir)?\s*(.+?) (?:en|al|a) ingles", t)
        if m:
            q = m[1].removeprefix("la palabra ")
            p = self._palabras.get(q) or self._palabras.get(re.sub(r"^(?:el|la|los|las|un|una) ", "", q))
            return en_ingles(*p) if p else None
        m = re.fullmatch(r"(?:que significa|que quiere decir|como se dice|traduce) ([a-z ]+?)(?: en español| al español)?", t)
        if m and m[1] in self._al_reves:
            return f"Significa {self._al_reves[m[1]]}."
        for f in (self._unidades, lambda x: self._fechas(x, hoy), self._hora_en):
            r = f(t)
            if r:
                return r
        if re.fullmatch(r"(?:lanza|tira|echa|avienta|gira)(?:me)? (?:una |la )?moneda|cara o cruz|aguila o sol|(?:echa|tira) un volado|un volado", t):
            return ("Águila." if azar(2) == 0 else "Sol.") if "aguila" in t else ("Salió cara." if azar(2) == 0 else "Salió cruz.")
        if re.fullmatch(r"(?:lanza|tira|echa|avienta)(?:me)? (?:un |el |los |2 )?dados?|un dado", t):
            return f"Salió el {azar(6) + 1} y el {azar(6) + 1}." if "dados" in t else f"Salió el {azar(6) + 1}."
        m = re.fullmatch(r"(?:dime|dame|piensa|elige|escoge) (?:un )?numero(?: al azar| cualquiera)?(?: (?:del|de|entre) (?:el )?(\d+) (?:al|a|y) (?:el )?(\d+))?", t)
        if m:
            a, b = int(m[1] or 1), int(m[2] or 100)
            return f"{min(a, b) + azar(abs(b - a) + 1)}."
        m = re.fullmatch(r"(?:elige|escoge|que prefieres|que elijo|que escojo)(?: entre)? (.+?) (?:o|y) (.+)", t)
        if m:
            return f"Yo digo que {m[1 + azar(2)]}."
        if re.fullmatch(r"(?:dime |tu que dices )?si o no", t):
            return "Yo digo que sí." if azar(2) == 0 else "Yo digo que no."
        m = re.fullmatch(r"(?:cuenta|cuentame) (?:hasta|del 1 al) (?:el )?(\d{1,2})", t)
        if m and 1 <= int(m[1]) <= 30:
            return ", ".join(str(i) for i in range(1, int(m[1]) + 1)) + "."
        m = re.fullmatch(r"(?:dime |cual es )?(?:la )?tabla del (\d{1,2})", t)
        if m and 1 <= int(m[1]) <= 20:
            return ". ".join(f"{m[1]} por {i}, {int(m[1]) * i}" for i in range(1, 11)) + "."
        return None

    def _unidades(self, t: str) -> str | None:
        n = r"(-?[\d.,]+|un|una|medio|media)"
        m = re.fullmatch(rf"(?:cuanto es|cuanto son|cuantos son|convierte|convierteme|pasa|a cuanto equivalen?|cuanto equivalen?|cambia)?\s*{n} ([a-zñ ]+?) (?:a|en) ([a-zñ ]+)", t)
        if m:
            cuanto, de, a = m.groups()
        else:
            m = re.fullmatch(rf"cuant[oa]s ([a-zñ ]+?) (?:son|hay en|tiene|tienen|equivalen a|es) {n} ([a-zñ ]+)", t)
            if not m:
                return None
            a, cuanto, de = m.groups()
        o, d = UNIDADES.get(de), UNIDADES.get(a)
        try:
            x = {"un": 1.0, "una": 1.0, "medio": .5, "media": .5}.get(cuanto) or float(cuanto.replace(",", ""))
        except ValueError:
            return None
        if not o or not d or o[0] != d[0]:
            return None
        if o[0] == "T":
            c = (x - 32) / 1.8 if o[2] == "grados Fahrenheit" else x
            v = c * 1.8 + 32 if d[2] == "grados Fahrenheit" else c
        else:
            v = x * o[1] / d[1]
        return f"Son {numero(v)} {d[2]}."

    def _fechas(self, t: str, hoy: date) -> str | None:
        if not re.search(r"\b(?:falta|faltan|cae|dia es|dia sera|dia fue|cuando es|puente|feriado|festivo)\b", t):
            return None
        fiesta = next(((n, f) for k, n, f in FIESTAS if re.search(rf"\b(?:{k})\b", t)), None)
        if fiesta:
            que, f = fiesta[0], fiesta[1](hoy.year)
            f = fiesta[1](hoy.year + 1) if f < hoy else f
        else:
            m = re.search(rf"\b(\d{{1,2}}|primero) de ({'|'.join(MESES)})\b", t)
            if not m:
                return None
            dia, mes = 1 if m[1] == "primero" else int(m[1]), MESES.index(m[2]) + 1
            try:
                f = date(hoy.year, mes, dia)
                f = f.replace(year=hoy.year + 1) if f < hoy else f
            except ValueError:
                return None
            que = f"el {dia} de {MESES[mes - 1]}"
        dias = (f - hoy).days
        if "falta" in t:
            return "¡Hoy es!" if dias == 0 else f"Falta un día para {que}." if dias == 1 else f"Faltan {dias} días para {que}."
        s = DIAS[f.weekday()]
        return f"Es el {s} {f.day} de {MESES[f.month - 1]}." if fiesta else f"Cae en {s}."

    def _hora_en(self, t: str) -> str | None:
        m = re.fullmatch(r"(?:que hora es|que horas son|dime la hora|la hora|hora)(?: ahorita| ahora)? (?:en|de) (?:el |la |los )?(.+)", t)
        z = m and next((v for k, v in ZONAS.items() if m[1] in k.split("|")), None)
        if not z:
            return None
        ahora = datetime.now().astimezone()
        try:
            from zoneinfo import ZoneInfo
            h = ahora.astimezone(ZoneInfo(z[0]))
        except Exception:  # Windows no trae la base de husos; sin tzdata solo se contesta donde no hay horario de verano
            if z[1] is None:
                return None
            from datetime import timezone
            h = ahora.astimezone(timezone(timedelta(hours=z[1])))
        nombre = next((k for k in self.capitales if plano(k) == m[1]), None) or " ".join(p[:1].upper() + p[1:] for p in m[1].split())
        return ("Es " if h.hour % 12 == 1 else "Son ") + hora(h.hour, h.minute) + f" en {nombre}" + (", ya es otro día." if h.date() != ahora.date() else ".")


_unico: Saber | None = None
_cerrojo = threading.Lock()


def cargar() -> Saber:
    global _unico
    with _cerrojo:
        if _unico is None:
            _unico = Saber(_lineas(os.path.join(ASSETS, "saber.txt")))
        return _unico

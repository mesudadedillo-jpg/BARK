"""Números en español, de cifras a palabras y al revés. Mismas reglas que texto/Numeros.kt de Android:
así cada pedazo de una respuesta coincide con lo que ya está grabado."""

from __future__ import annotations

import re
import unicodedata

BASICOS = ("cero uno dos tres cuatro cinco seis siete ocho nueve diez once doce trece catorce quince dieciséis diecisiete dieciocho diecinueve veinte "
           "veintiuno veintidós veintitrés veinticuatro veinticinco veintiséis veintisiete veintiocho veintinueve").split()
DECENAS = ["", "", "veinte", "treinta", "cuarenta", "cincuenta", "sesenta", "setenta", "ochenta", "noventa"]
CENTENAS = ["", "ciento", "doscientos", "trescientos", "cuatrocientos", "quinientos", "seiscientos", "setecientos", "ochocientos", "novecientos"]


def sin_acentos(t: str) -> str:
    """Quita acentos, menos la eñe: «año» y «ano» no son lo mismo."""
    t = t.replace("ñ", "\1").replace("Ñ", "\2")
    t = "".join(c for c in unicodedata.normalize("NFD", t) if unicodedata.category(c) != "Mn")
    return t.replace("\1", "ñ").replace("\2", "Ñ")


def plano(t: str) -> str:
    """Minúsculas, sin acentos ni signos y con espacios sencillos."""
    t = re.sub(r"[^a-z0-9ñ:.,%+*/()\-]", " ", sin_acentos(t.lower()))
    return re.sub(r"\s+", " ", re.sub(r"(?<!\d)[.,:]|[.,:](?!\d)", " ", t)).strip()


def _apocope(t: str) -> str:
    return t[:-3] + "ún" if t.endswith("veintiuno") else t[:-1] if t.endswith("uno") else t


def palabra(n: int) -> str:
    if n < 0:
        return "menos " + palabra(-n)
    if n < 30:
        return BASICOS[n]
    if n < 100:
        return DECENAS[n // 10] + (" y " + palabra(n % 10) if n % 10 else "")
    if n == 100:
        return "cien"
    if n < 1000:
        return CENTENAS[n // 100] + (" " + palabra(n % 100) if n % 100 else "")
    if n < 10**6:
        return ("mil" if n // 1000 == 1 else _apocope(palabra(n // 1000)) + " mil") + (" " + palabra(n % 1000) if n % 1000 else "")
    if n < 10**12:
        return ("un millón" if n // 10**6 == 1 else _apocope(palabra(n // 10**6)) + " millones") + (" " + palabra(n % 10**6) if n % 10**6 else "")
    return str(n)


def hora(h: int, m: int, periodo: bool = True) -> str:
    doce = h % 12 or 12
    articulo = "la una" if doce == 1 else "las " + palabra(doce)
    minutos = {0: "", 15: " y cuarto", 30: " y media"}.get(m, " y " + palabra(m))
    parte = "" if not periodo else " de la madrugada" if h < 5 else " de la mañana" if h < 12 else " de la tarde" if h < 19 else " de la noche"
    return articulo + minutos + parte


_HORA = re.compile(r"\b(?:(las?)\s+)?([01]?\d|2[0-3]):([0-5]\d)(?:\s*(a\.?\s?m\.?|p\.?\s?m\.?))?(?![\d:])", re.I)
_PESOS = re.compile(r"\$\s?(\d[\d,]*)(?:\.(\d{2}))?")
_CIFRA = re.compile(r"(?<![\w.])(-?)(\d{1,3}(?:,\d{3})+|\d+)(?:\.(\d+))?(?!\w)")


def en_palabras(texto: str) -> str:
    def _hora(m):
        h, mi, s = int(m[2]), int(m[3]), "".join(c for c in (m[4] or "").lower() if c.isalpha())
        h = h + 12 if s == "pm" and h < 12 else 0 if s == "am" and h == 12 else h
        return hora(h, mi, bool(s) or h >= 13)

    def _pesos(m):
        n, c = int(m[1].replace(",", "") or 0), int(m[2] or 0)
        return _apocope(palabra(n)) + (" peso" if n == 1 else " pesos") + (f" con {palabra(c)} centavos" if c else "")

    def _cifra(m):
        entero, dec = m[2].replace(",", ""), m[3] or ""
        if len(entero) >= 10 or (len(entero) > 1 and entero[0] == "0"):  # teléfonos y códigos: de dos en dos, como se dictan
            pares = [entero[i:i + 2] for i in range(0, len(entero), 2)]
            dicho = " ".join("cero " + palabra(int(p[1])) if len(p) == 2 and p[0] == "0" else palabra(int(p)) for p in pares)
        else:
            dicho = palabra(int(entero))
        fin = "" if not dec else " punto " + (palabra(int(dec)) if len(dec) <= 2 and dec[0] != "0" else " ".join(palabra(int(c)) for c in dec))
        return ("menos " if m[1] else "") + dicho + fin

    return _CIFRA.sub(_cifra, _PESOS.sub(_pesos, _HORA.sub(_hora, texto)))


_VALOR = {sin_acentos(p): i for i, p in enumerate(BASICOS)}
_VALOR.update({p: i * 10 for i, p in enumerate(DECENAS) if p})
_VALOR.update({p: i * 100 for i, p in enumerate(CENTENAS) if p})
_VALOR.update({CENTENAS[i][:-2] + "as": i * 100 for i in range(2, 10)})
_VALOR.update(un=1, una=1, cien=100, veintiun=21, veintiuna=21)


def a_cifras(texto_plano: str) -> str:
    """«veinticinco por cuatro» → «25 por 4». Espera texto de plano()."""
    p, salida, i = texto_plano.split(), [], 0
    while i < len(p):
        w = p[i]
        if (w not in _VALOR and w != "mil") or (w == "ciento" and i and p[i - 1] == "por"):
            salida.append(w)
            i += 1
            continue
        total = grupo = usados = 0
        ultimo, j = None, i
        while j < len(p):
            q, v = p[j], _VALOR.get(p[j])
            if q == "y" and j > i and 30 <= grupo % 100 <= 90 and grupo % 10 == 0 and j + 1 < len(p) and 1 <= _VALOR.get(p[j + 1], 99) <= 9:
                j += 1
                continue
            if q == "mil":
                total, grupo, ultimo = total + (grupo or 1) * 1000, 0, 1000
                j, usados = j + 1, usados + 1
                continue
            if q in ("millon", "millones"):
                if not usados:
                    break
                total, grupo, ultimo = (total + grupo) * 10**6, 0, None
                j += 1
                continue
            if v is None:
                break
            cabe = usados == 0 or ultimo in (None, 1000) or (ultimo >= 100 and v < 100) or (20 <= ultimo <= 90 and ultimo % 10 == 0 and 1 <= v <= 9 and p[j - 1] == "y")
            if not cabe:
                break
            grupo, ultimo = grupo + v, v
            j, usados = j + 1, usados + 1
        if w in ("un", "una", "uno") and j == i + 1:  # «una alarma» no es «1 alarma»
            salida.append(w)
            i += 1
            continue
        salida.append(str(total + grupo))
        i = j
    return " ".join(salida)


def parecido(a: str, b: str) -> float:
    """Parecido entre dos textos, de 0 a 1."""
    if a == b:
        return 1.0
    if not a or not b:
        return 0.0
    d = list(range(len(b) + 1))
    for i, x in enumerate(a, 1):
        previo, d[0] = d[0], i
        for j, y in enumerate(b, 1):
            previo, d[j] = d[j], min(d[j] + 1, d[j - 1] + 1, previo + (x != y))
    return 1 - d[-1] / max(len(a), len(b))

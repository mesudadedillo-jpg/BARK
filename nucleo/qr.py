"""Lee códigos QR de una imagen con puro numpy: nada sale de la PC y no hace falta instalar otra cosa.

Está hecho para lo que se ve en una pantalla: códigos derechos, girados o al revés de color, de cualquier versión.
"""

from __future__ import annotations

import itertools
import math
import re
import time

import numpy as np

_EC = {  # nivel: (palabras de corrección por bloque, número de bloques) para las versiones 1 a 40
    "L": ("7 10 15 20 26 18 20 24 30 18 20 24 26 30 22 24 28 30 28 28 28 28 30 30 26 28 30 30 30 30 30 30 30 30 30 30 30 30 30 30",
          "1 1 1 1 1 2 2 2 2 4 4 4 4 4 6 6 6 6 7 8 8 9 9 10 12 12 12 13 14 15 16 17 18 19 19 20 21 22 24 25"),
    "M": ("10 16 26 18 24 16 18 22 22 26 30 22 22 24 24 28 28 26 26 26 26 28 28 28 28 28 28 28 28 28 28 28 28 28 28 28 28 28 28 28",
          "1 1 1 2 2 4 4 4 5 5 5 8 9 9 10 10 11 13 14 16 17 17 18 20 21 23 25 26 28 29 31 33 35 37 38 40 43 45 47 49"),
    "Q": ("13 22 18 26 18 24 18 22 20 24 28 26 24 20 30 24 28 28 26 30 28 30 30 30 30 28 30 30 30 30 30 30 30 30 30 30 30 30 30 30",
          "1 1 2 2 4 4 6 6 8 8 8 10 12 16 12 17 16 18 21 20 23 23 25 27 29 34 34 35 38 40 43 45 48 51 53 56 59 62 65 68"),
    "H": ("17 28 22 16 22 28 26 26 24 28 24 28 22 24 24 30 28 28 26 28 30 24 30 30 30 30 30 30 30 30 30 30 30 30 30 30 30 30 30 30",
          "1 1 2 4 4 4 5 6 8 8 11 11 16 16 18 16 19 21 25 25 25 34 30 32 35 37 40 42 45 48 51 54 57 60 63 66 70 74 77 81"),
}
_EC = {k: tuple([int(x) for x in t.split()] for t in v) for k, v in _EC.items()}
_NIVEL = {1: "L", 0: "M", 3: "Q", 2: "H"}
_ALFA = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"

# ------------------------------------------------------------ campo de Galois y corrección de errores
_EXP, _LOG = [0] * 512, [0] * 256
_x = 1
for _i in range(255):
    _EXP[_i], _LOG[_x] = _x, _i
    _x = (_x << 1) ^ (0x11D if _x & 0x80 else 0)
for _i in range(255, 512):
    _EXP[_i] = _EXP[_i - 255]


def _por(a: int, b: int) -> int:
    return _EXP[_LOG[a] + _LOG[b]] if a and b else 0


def _eval(p: list[int], x: int) -> int:
    y = 0
    for c in p:
        y = _por(y, x) ^ c
    return y


def _corregir(b: list[int], n: int) -> list[int] | None:
    """Reed-Solomon con n palabras de corrección. None si trae más errores de los que se pueden arreglar."""
    s = [_eval(b, _EXP[i]) for i in range(n)]
    if not any(s):
        return b
    c, viejo, grado, m, bb = [1], [1], 0, 1, 1  # Berlekamp-Massey, del término menor al mayor
    for i in range(n):
        d = s[i]
        for j in range(1, grado + 1):
            d ^= _por(c[j] if j < len(c) else 0, s[i - j])
        if not d:
            m += 1
            continue
        t, f = c[:], _por(d, _EXP[255 - _LOG[bb]])
        c += [0] * (len(viejo) + m - len(c))
        for j, x in enumerate(viejo):
            c[j + m] ^= _por(f, x)
        if 2 * grado <= i:
            grado, viejo, bb, m = i + 1 - grado, t, d, 1
        else:
            m += 1
    while len(c) > 1 and not c[-1]:
        c.pop()
    lugares = [i for i in range(len(b)) if not _eval(c[::-1], _EXP[(255 - i) % 255])]
    if len(lugares) != len(c) - 1:
        return None
    omega = [0] * n
    for i in range(n):
        for j in range(min(i + 1, len(c))):
            omega[i] ^= _por(c[j], s[i - j])
    b = b[:]
    for i in lugares:
        inv = _EXP[(255 - i) % 255]
        arriba, abajo = _eval(omega[::-1], inv), 0
        for j in range(1, len(c), 2):
            abajo ^= _por(c[j], _EXP[(_LOG[inv] * (j - 1)) % 255])
        if not abajo:
            return None
        b[len(b) - 1 - i] ^= _por(_EXP[i], _por(arriba, _EXP[255 - _LOG[abajo]]))
    return None if any(_eval(b, _EXP[i]) for i in range(n)) else b


# ------------------------------------------------------------ de cuadritos a texto
def _alineacion(v: int) -> list[int]:
    if v == 1:
        return []
    n = v // 7 + 2
    paso = 26 if v == 32 else (v * 4 + n * 2 + 1) // (n * 2 - 2) * 2
    return [6] + sorted(17 + 4 * v - 7 - i * paso for i in range(n - 1))


def _reservados(v: int) -> np.ndarray:
    t = 17 + 4 * v
    f = np.zeros((t, t), bool)
    f[:9, :9] = f[:9, -8:] = f[-8:, :9] = True
    f[6, :] = f[:, 6] = True
    c = _alineacion(v)
    for y, x in itertools.product(c, c):
        if (y, x) not in ((6, 6), (6, t - 7), (t - 7, 6)):
            f[y - 2:y + 3, x - 2:x + 3] = True
    if v >= 7:
        f[:6, t - 11:t - 8] = f[t - 11:t - 8, :6] = True
    return f


def _formato(m: np.ndarray) -> tuple[str, int] | None:
    t = len(m)
    a = [m[8, i] for i in (0, 1, 2, 3, 4, 5, 7, 8)] + [m[i, 8] for i in (7, 5, 4, 3, 2, 1, 0)]
    b = [m[t - 1 - i, 8] for i in range(7)] + [m[8, t - 8 + i] for i in range(8)]
    mejor = (4, None)
    for leido in (a, b):
        n = int("".join("1" if x else "0" for x in leido), 2)
        for d in range(32):
            r = d
            for _ in range(10):
                r = (r << 1) ^ ((r >> 9) * 0x537)
            dif = bin(n ^ ((d << 10 | r) ^ 0x5412)).count("1")
            if dif < mejor[0]:
                mejor = (dif, (_NIVEL[d >> 3], d & 7))
    return mejor[1]


_MASCARA = [lambda i, j: (i + j) % 2, lambda i, j: i % 2, lambda i, j: j % 3, lambda i, j: (i + j) % 3, lambda i, j: (i // 2 + j // 3) % 2,
            lambda i, j: i * j % 2 + i * j % 3, lambda i, j: (i * j % 2 + i * j % 3) % 2, lambda i, j: ((i + j) % 2 + i * j % 3) % 2]


def _texto(m: np.ndarray) -> str | None:
    t = len(m)
    v = (t - 17) // 4
    f = _formato(m)
    if not f:
        return None
    nivel, mascara = f
    i, j = np.indices((t, t))
    m = m ^ (_MASCARA[mascara](i, j) == 0)
    libre, bits, x, sube = ~_reservados(v), [], t - 1, True
    while x > 0:
        if x == 6:
            x -= 1
        for y in (range(t - 1, -1, -1) if sube else range(t)):
            for c in (x, x - 1):
                if libre[y, c]:
                    bits.append(m[y, c])
        x, sube = x - 2, not sube
    palabras = np.packbits(np.array(bits[:len(bits) // 8 * 8], bool)).tolist()
    ec, nb = _EC[nivel][0][v - 1], _EC[nivel][1][v - 1]
    corto, largos = len(palabras) // nb, len(palabras) % nb
    datos = [corto - ec + (1 if b >= nb - largos else 0) for b in range(nb)]
    bloques, it = [[] for _ in range(nb)], iter(palabras)
    for k in range(max(datos)):
        for b in range(nb):
            if k < datos[b]:
                bloques[b].append(next(it))
    for _ in range(ec):
        for b in range(nb):
            bloques[b].append(next(it))
    todo: list[int] = []
    for b, n in zip(bloques, datos):
        r = _corregir(b, ec)
        if r is None:
            return None
        todo += r[:n]
    return _segmentos("".join(f"{x:08b}" for x in todo), v)


def _segmentos(b: str, v: int) -> str | None:
    p, r, eci = 0, bytearray(), None
    g = 0 if v < 10 else 1 if v < 27 else 2

    def n(k: int) -> int:
        nonlocal p
        x = b[p:p + k]
        p += k
        if len(x) < k:
            raise ValueError
        return int(x, 2) if k else 0

    try:
        while len(b) - p >= 4:
            modo = n(4)
            if modo == 0:
                break
            if modo == 1:
                c = n((10, 12, 14)[g])
                while c > 0:
                    k = min(3, c)
                    r += str(n((0, 4, 7, 10)[k])).zfill(k).encode()
                    c -= k
            elif modo == 2:
                c = n((9, 11, 13)[g])
                while c > 1:
                    x = n(11)
                    r += (_ALFA[x // 45] + _ALFA[x % 45]).encode()
                    c -= 2
                if c:
                    r += _ALFA[n(6)].encode()
            elif modo == 4:
                r += bytes(n(8) for _ in range(n((8, 16, 16)[g])))
            elif modo == 8:
                for _ in range(n((8, 10, 12)[g])):
                    x = n(13)
                    x = x // 0xC0 << 8 | x % 0xC0
                    x += 0x8140 if x < 0x1F00 else 0xC140
                    r += bytes([x >> 8, x & 255]).decode("shift_jis", "replace").encode()
            elif modo == 7:
                x = n(8)
                eci = x if x < 128 else (x & 63) << 8 | n(8) if x < 192 else (x & 31) << 16 | n(16)
            elif modo == 3:
                n(16)
            elif modo in (5, 9):
                n(8 if modo == 9 else 0)
            else:
                return None
    except (ValueError, IndexError):
        if not r:
            return None
    for c in (["shift_jis"] if eci == 20 else []) + ["utf-8", "latin-1"]:
        try:
            return bytes(r).decode(c)
        except UnicodeDecodeError:
            pass
    return None


# ------------------------------------------------------------ encontrarlo en la imagen
def _tramos(z: np.ndarray) -> np.ndarray:
    """Los lugares de cada renglón con el dibujo 1:1:3:1:1 de las esquinas: [renglón, centro, cuadrito]."""
    alto, ancho = z.shape
    lado = np.pad(z, ((0, 0), (1, 1)), constant_values=False).astype(np.int8)
    y, x = np.nonzero(np.diff(lado, axis=1))
    # x alterna: empieza negro, termina negro, empieza…
    if len(x) < 6:
        return np.empty((0, 3))
    a = np.stack([x[i:len(x) - 5 + i] for i in range(6)], 1).astype(np.float32)
    ok = (y[:-5] == y[5:]) & z[y[:-5], np.minimum(x[:-5], ancho - 1)]
    w = np.diff(a, axis=1)
    m = w.sum(1) / 7
    ok &= m >= 1
    d = np.abs(w - m[:, None] * np.array([1, 1, 3, 1, 1])) <= m[:, None] * np.array([.6, .6, 1.2, .6, .6]) + .4
    ok &= d.all(1)
    return np.stack([y[:-5][ok].astype(np.float32), (a[ok, 2] + a[ok, 3]) / 2, m[ok]], 1)


def _firmes(p: np.ndarray, forma: tuple[int, int]) -> np.ndarray:
    """Deja solo los tramos que se repiten en los renglones de junto: el centro de una esquina mide tres cuadritos."""
    d = np.zeros((forma[0] + 4, forma[1] + 2), bool)
    y, x = p[:, 0].astype(int) + 2, p[:, 1].astype(int) + 1
    for k in (-1, 0, 1):
        d[y, x + k] = True
    return p[(d[y - 1, x] & d[y + 1, x]) | (d[y - 1, x] & d[y - 2, x]) | (d[y + 1, x] & d[y + 2, x])]


def _marcas(z: np.ndarray) -> list[tuple[float, float, float]]:
    h, v = _tramos(z), _tramos(z.T)
    if not len(h) or not len(v) or len(h) > 40000:
        return []
    h, v = _firmes(h, z.shape), _firmes(v, z.T.shape)[:, [1, 0, 2]]  # las dos quedan como renglón, columna, cuadrito
    if not len(h) or not len(v):
        return []
    # Solo cuentan los que también se ven así de arriba abajo.
    d = np.zeros(z.shape, bool)
    d[np.minimum(v[:, 0].astype(int), z.shape[0] - 1), np.minimum(v[:, 1].astype(int), z.shape[1] - 1)] = True
    c = np.cumsum(np.cumsum(np.pad(d, ((1, 0), (1, 0))).astype(np.int32), 0), 1)
    y, x, r = h[:, 0].astype(int), h[:, 1].astype(int), np.maximum(1, h[:, 2] * 1.4).astype(int)
    y1, y2, x1, x2 = np.maximum(0, y - r), np.minimum(z.shape[0], y + r + 1), np.maximum(0, x - r), np.minimum(z.shape[1], x + r + 1)
    h = h[c[y2, x2] - c[y1, x2] - c[y2, x1] + c[y1, x1] > 0]
    marcas = []
    h = h[:2500]
    juntos = ((np.abs(h[:, None, 0] - h[None, :, 0]) <= h[:, None, 2] * 1.6) & (np.abs(h[:, None, 1] - h[None, :, 1]) <= h[:, None, 2] * .8) & (np.abs(h[:, None, 2] / h[None, :, 2] - 1) < .35)).sum(1) / h[:, 2]
    h = h[np.argsort(-np.minimum(juntos, 3.2), kind="stable")]  # primero los que más se repiten
    while len(h):
        p = h[0]
        g = (np.abs(h[:, 1] - p[1]) <= p[2] * 1.2) & (np.abs(h[:, 0] - p[0]) <= p[2] * 3)
        a, h = h[g], h[~g]
        y, x, m = a[:, 0].mean(), a[:, 1].mean(), float(np.median(a[:, 2]))
        w = v[(np.abs(v[:, 0] - y) <= m * 1.8) & (np.abs(v[:, 1] - x) <= m * 1.8)]
        if len(a) >= m * 1.6 and len(w) >= m * 1.6 and .55 < np.median(w[:, 2]) / m < 1.8:
            marcas.append((float(np.median(w[:, 0])), float(x), float((m + np.median(w[:, 2])) / 2), min(len(a), len(w)) / m))
    marcas.sort(key=lambda q: -min(q[3], 3))
    return [q[:3] for q in marcas]


def _leer(z: np.ndarray) -> list[tuple[str, tuple[int, int, int, int]]]:
    marcas = _marcas(z)[:26]
    r, usadas = [], set()
    for t in itertools.combinations(range(len(marcas)), 3):
        if usadas & set(t):
            continue
        p = [marcas[i] for i in t]
        tam = [x[2] for x in p]
        if max(tam) > min(tam) * 1.45:
            continue
        for k in range(3):  # la esquina es la que ve a las otras dos en ángulo recto
            o, a, b = p[k], p[(k + 1) % 3], p[(k + 2) % 3]
            ua, ub = (a[0] - o[0], a[1] - o[1]), (b[0] - o[0], b[1] - o[1])
            la, lb = math.hypot(*ua), math.hypot(*ub)
            if la and lb and abs(ua[0] * ub[0] + ua[1] * ub[1]) < la * lb * .12 and .85 < la / lb < 1.18:
                break
        else:
            continue
        if ua[1] * ub[0] - ua[0] * ub[1] < 0:  # a queda a la derecha y b abajo
            a, b, ua, ub = b, a, ub, ua
        giro = max(abs(ua[0]), abs(ua[1])) / la  # el ancho medido en diagonal sale más grande
        n0 = round(((la + lb) / 2 / (sum(tam) / 3 * giro) + 7 - 17) / 4)
        for v in sorted(range(max(1, n0 - 2), min(40, n0 + 2) + 1), key=lambda q: abs(q - n0)):
            lado = 17 + 4 * v
            e = np.arange(lado) - 3
            fy = o[0] + e[:, None] * ub[0] / (lado - 7) + e[None, :] * ua[0] / (lado - 7)
            fx = o[1] + e[:, None] * ub[1] / (lado - 7) + e[None, :] * ua[1] / (lado - 7)
            iy, ix = np.floor(fy).astype(int), np.floor(fx).astype(int)
            if iy.min() < 0 or ix.min() < 0 or iy.max() >= z.shape[0] or ix.max() >= z.shape[1]:
                continue
            m = z[iy, ix]
            raya = np.arange(8, lado - 8)
            if ((m[6, raya] == (raya % 2 == 0)).mean() + (m[raya, 6] == (raya % 2 == 0)).mean()) / 2 < .8:
                continue
            s = _texto(m)
            if s and s.strip():
                r.append((s, (int(fx.min()), int(fy.min()), int(fx.max()) + 1, int(fy.max()) + 1)))
                usadas |= set(t)
                break
    return r


def leer(imagen) -> list[tuple[str, tuple[int, int, int, int]]]:
    """[(texto, (x1, y1, x2, y2))] de arriba hacia abajo. imagen: de PIL o un arreglo de grises."""
    g = np.asarray(imagen.convert("L") if hasattr(imagen, "convert") else imagen).astype(np.uint8)
    r: dict[str, tuple[int, int, int, int]] = {}
    fin = time.monotonic() + 1.6
    for umbral in (128, 90, 170):
        if time.monotonic() > fin:
            break
        for z in (g < umbral, g >= umbral):  # el segundo, para los blancos sobre negro
            for s, caja in _leer(z):
                r.setdefault(s, caja)
        if r:
            break
    return sorted(r.items(), key=lambda x: (x[1][1], x[1][0]))


# ------------------------------------------------------------ qué trae
def sitio(url: str) -> str:
    h = re.split(r"[/?#]", url.split("://", 1)[-1], maxsplit=1)[0].rsplit("@", 1)[-1].split(":")[0].lower()
    return h.removeprefix("www.")


def sospecha(url: str) -> str:
    """No dice que sea malo: dice qué tiene de raro, para mirarlo antes."""
    h, l = sitio(url), url.lower()
    if re.search(r"://[^/]*@", l):
        return "Ojo: la dirección esconde a dónde va de verdad."
    if re.fullmatch(r"[\d.]+", h):
        return "Ojo: lleva a un número y no a un sitio con nombre."
    if "xn--" in h or any(ord(c) > 127 for c in h):
        return "Ojo: el nombre del sitio usa letras que se confunden con otras."
    if h in ("bit.ly", "tinyurl.com", "t.co", "goo.gl", "is.gd", "cutt.ly", "ow.ly", "rb.gy", "acortar.link", "n9.cl"):
        return "Es un enlace recortado: no se ve a dónde lleva hasta abrirlo."
    if re.search(r"\.(?:apk|exe|msi|bat|scr|zip)(?:$|\?)", l):
        return "Ojo: baja un archivo."
    return "No va cifrado: no escribas contraseñas ahí." if l.startswith("http://") else ""


def _campos(t: str) -> dict[str, str]:
    r = {}
    for m in re.finditer(r"([A-Za-z]+):((?:\\.|[^;\\])*);", t + ";"):
        r.setdefault(m[1].upper(), re.sub(r"\\(.)", r"\1", m[2]))
    return r


def entender(t: str) -> dict:
    """{tipo, titulo, nota, ojo, crudo, abrir?, copiar?}"""
    s, b = t.strip(), t.strip().lower()
    base = {"crudo": s, "nota": "", "ojo": "", "copiar": s}
    linea = lambda k: (lambda m: m[1].strip().replace("\\,", ",").replace("\\n", " ") if m else "")(re.search(rf"(?im)^{k}(?:;[^:\n]*)?:(.*)$", s))
    if re.fullmatch(r"000201\d{4}.*", s, re.S) or b.startswith("bitcoin:") or b.startswith("{") and re.search(r'"ic"|codi|cifrado', b):
        return {**base, "tipo": "pago", "titulo": "Código de pago", "nota": "Ábrelo desde la app de tu banco, en tu teléfono."}
    if re.match(r"https?://", b) or re.fullmatch(r"(?:www\.)?[a-z0-9-]+(?:\.[a-z0-9-]+)*\.[a-z]{2,10}(?:/\S*)?", b):
        u = s if "://" in s else "https://" + s
        return {**base, "tipo": "pagina", "titulo": sitio(u), "nota": u, "ojo": sospecha(u), "abrir": u}
    if b.startswith("wifi:"):
        c = _campos(s[5:])
        return {**base, "tipo": "wifi", "titulo": "Wi-Fi " + (c.get("S") or "sin nombre"), "nota": "Trae la contraseña" if c.get("P") else "Red abierta, sin contraseña", "copiar": c.get("P") or c.get("S") or s}
    if b.startswith(("begin:vcard", "mecard:")):
        c = _campos(s[7:]) if b.startswith("mecard") else {"N": linea("FN") or linea("N").replace(";", " ").strip(), "TEL": linea("TEL"), "EMAIL": linea("EMAIL")}
        return {**base, "tipo": "contacto", "titulo": c.get("N") or "Contacto", "nota": " · ".join(x for x in (c.get("TEL"), c.get("EMAIL")) if x), "copiar": c.get("TEL") or s}
    for k, tipo in (("tel:", "telefono"), ("mailto:", "correo"), ("smsto:", "mensaje"), ("sms:", "mensaje")):
        if b.startswith(k):
            x = re.split(r"[?:]", s[len(k):], maxsplit=1)
            return {**base, "tipo": tipo, "titulo": x[0], "nota": x[1] if tipo == "mensaje" and len(x) > 1 else "", "copiar": x[0], **({"abrir": s} if tipo == "correo" else {})}
    if b.startswith("geo:"):
        return {**base, "tipo": "lugar", "titulo": s[4:].split("?")[0], "abrir": "https://www.google.com/maps/search/?api=1&query=" + s[4:].split("?")[0]}
    if "begin:vevent" in b:
        return {**base, "tipo": "evento", "titulo": linea("SUMMARY") or "Evento", "nota": linea("LOCATION")}
    return {**base, "tipo": "texto", "titulo": s[:160]}

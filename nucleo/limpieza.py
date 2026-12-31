"""Qué ocupa el disco y qué frena a la PC. Aquí solo se mira y se mide; se borra únicamente lo que la persona marcó y confirmó.

Los archivos de la persona van a la Papelera de reciclaje. Lo temporal y las cachés se borran de una vez, y así se dice.
"""

from __future__ import annotations

import ctypes
import glob
import hashlib
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
from dataclasses import dataclass
from pathlib import Path

ES_WINDOWS = sys.platform == "win32"
_SIN_VENTANA = getattr(subprocess, "CREATE_NO_WINDOW", 0)
DIA = 86400

TIPOS = {
    "foto": frozenset(".jpg .jpeg .png .gif .bmp .webp .heic .tif .tiff .raw .dng".split()), "video": frozenset(".mp4 .mkv .avi .mov .wmv .webm .m4v .mpg .3gp".split()),
    "audio": frozenset(".mp3 .wav .m4a .ogg .opus .flac .aac .wma".split()), "documento": frozenset(".pdf .doc .docx .xls .xlsx .ppt .pptx .txt .csv .odt .rtf .epub .md".split()),
}
_SALTAR = frozenset("node_modules .git .venv venv env __pycache__ appdata $recycle.bin .gradle .idea .vs dist-packages site-packages".split())
_MEDIAS = frozenset(".crdownload .part .partial .download .opdownload".split())
_INSTALA = frozenset(".exe .msi .msix .msixbundle .appx .appxbundle .apk .xapk".split())
_CAPTURA = re.compile(r"screenshots?|captura|screen_?record|grabaci[oó]n(?:es)? de pantalla", re.I)
_COPIA = re.compile(r"\(\d+\)|\bcopi?a\b|\bcopy\b|-\d$", re.I)


@dataclass(frozen=True)
class Cosa:
    ruta: str
    tamano: int
    fecha: float

    @property
    def nombre(self) -> str:
        return os.path.basename(self.ruta)

    @property
    def ext(self) -> str:
        return os.path.splitext(self.ruta)[1].lower()

    @property
    def tipo(self) -> str:
        return next((t for t, l in TIPOS.items() if self.ext in l), "otro")


def peso(n: float) -> str:
    for u in ("bytes", "KB", "MB"):
        if n < 1000:
            return f"{n:.0f} {u}"
        n /= 1024
    return f"{n:.1f} GB".replace(".0 ", " ")


# ------------------------------------------------------------ los archivos de la persona
def carpetas() -> dict[str, str]:
    """Escritorio, Descargas, Documentos… donde de verdad están, aunque se hayan movido o vivan en OneDrive."""
    casa = os.path.expanduser("~")
    if os.environ.get("BARK_CASA_PRUEBA"):
        casa = os.environ["BARK_CASA_PRUEBA"]
        return {n: os.path.join(casa, n) for n in ("Descargas", "Escritorio", "Documentos", "Imágenes", "Videos", "Música") if os.path.isdir(os.path.join(casa, n))}
    from escritorio.rutas import _conocida
    r = {}
    for nombre, guid, otro in (("Descargas", "374DE290-123F-4565-9164-39C4925E467B", "Downloads"), ("Escritorio", "B4BFCC3A-DB2C-424C-B029-7FE99A87C641", "Desktop"), ("Documentos", "FDD39AD0-238F-46AF-ADB4-6C85480369C7", "Documents"),
                               ("Imágenes", "33E28130-4E1E-4676-835A-98395C3BC3BB", "Pictures"), ("Videos", "18989B1D-99B5-455B-841C-AB7C74E4DDFC", "Videos"), ("Música", "4BD8D571-6D19-48D3-BE97-422220080E43", "Music")):
        ruta = _conocida(guid) or os.path.join(casa, otro)
        if os.path.isdir(ruta):
            r[nombre] = ruta
    return r


def recorrer(raices, seguir=lambda: True) -> list[Cosa]:
    """Todos los archivos, sin entrar a carpetas de programas ni tocar los que solo están en la nube."""
    r, vistas, pila = [], set(), [os.path.normpath(x) for x in raices]
    while pila and seguir():
        d = pila.pop()
        if os.path.normcase(d) in vistas:
            continue
        vistas.add(os.path.normcase(d))
        try:
            with os.scandir(d) as hay:
                for e in hay:
                    try:
                        s = e.stat(follow_symlinks=False)
                        a = getattr(s, "st_file_attributes", 0)
                        if e.is_symlink() or getattr(s, "st_reparse_tag", 0) in (0xA000000C, 0xA0000003):  # enlaces y uniones: llevan a otra parte
                            continue
                        if e.is_dir(follow_symlinks=False):
                            if e.name.lower() not in _SALTAR and not e.name.startswith(".") and not a & 0x4:
                                pila.append(e.path)
                        elif s.st_size and not a & (0x4 | 0x1000 | 0x400000) and e.name.lower() != "desktop.ini":  # del sistema, o solo en la nube
                            r.append(Cosa(e.path, s.st_size, max(s.st_mtime, getattr(s, "st_birthtime", s.st_mtime))))
                    except OSError:
                        continue
        except OSError:
            continue
    return r


def _en(c: Cosa, carpeta: str) -> bool:
    return bool(carpeta) and os.path.normcase(c.ruta).startswith(os.path.normcase(os.path.join(carpeta, "")))


LISTAS = {
    "pesados": ("Los que más pesan", "Archivos de más de 50 MB."), "repetidos": ("Archivos repetidos", "Copias idénticas, comparadas por su contenido. Marqué las copias y dejé una de cada una."),
    "instaladores": ("Instaladores y descargas a medias", "Los instaladores ya usados se pueden borrar: el programa instalado no se toca."), "descargas": ("Descargas", "Todo lo que has bajado, lo más viejo primero."),
    "capturas": ("Capturas de pantalla", "Las más viejas primero."), "whatsapp": ("Lo que bajaste de WhatsApp", ""), "fotos": ("Fotos", ""), "videos": ("Videos", ""), "audios": ("Audios", ""), "documentos": ("Documentos", ""),
}


def lista(cual: str, l: list[Cosa], donde: dict[str, str] | None = None) -> list[Cosa]:
    bajadas = (donde or {}).get("Descargas", "")
    pesa, vieja = (lambda c: -c.tamano), (lambda c: c.fecha)
    if cual == "pesados":
        return sorted((c for c in l if c.tamano >= 50_000_000), key=pesa)
    if cual == "instaladores":
        return sorted((c for c in l if c.ext in _MEDIAS or c.ext in _INSTALA and _en(c, bajadas)), key=pesa)
    if cual == "descargas":
        return sorted((c for c in l if _en(c, bajadas)), key=vieja)
    if cual == "capturas":
        return sorted((c for c in l if c.tipo in ("foto", "video") and _CAPTURA.search(c.ruta)), key=vieja)
    if cual == "whatsapp":
        return sorted((c for c in l if "whatsapp" in c.ruta.lower()), key=pesa)
    if cual in ("fotos", "videos", "audios", "documentos"):
        return sorted((c for c in l if c.tipo == cual[:-1]), key=pesa)
    return []


def _huella(c: Cosa, tope: int, seguir) -> str | None:
    """None si no se pudo leer o cambió: lo que no se comprobó nunca cuenta como repetido."""
    try:
        h, n = hashlib.sha256(), 0
        with open(c.ruta, "rb") as f:
            while n < tope:
                if not seguir():
                    return None
                x = f.read(min(1 << 20, tope - n))
                if not x:
                    break
                h.update(x)
                n += len(x)
        return h.hexdigest() if n == min(c.tamano, tope) else None
    except OSError:
        return None


def repetidos(l: list[Cosa], donde: dict[str, str] | None = None, avance=lambda _: None, seguir=lambda: True) -> list[list[Cosa]]:
    """Grupos con exactamente el mismo contenido; el primero de cada uno es el que conviene conservar. De lo barato a lo caro: tamaño, principio y archivo completo."""
    def grupos(g, clave, desde, hasta):
        total, n, r = sum(len(x) for x in g) or 1, 0, []
        for x in g:
            por: dict = {}
            for c in x:
                k = clave(c) if seguir() else None
                n += 1
                avance(desde + (hasta - desde) * n // total)
                if k:
                    por.setdefault(k, []).append(c)
            r += [y for y in por.values() if len(y) > 1]
        return r

    por: dict[int, dict] = {}
    for c in l:
        if c.tamano >= 4096:
            por.setdefault(c.tamano, {})[os.path.normcase(c.ruta)] = c
    chico = 64 * 1024
    g = grupos([list(x.values()) for x in por.values() if len(x) > 1], lambda c: _huella(c, chico, seguir), 0, 30)
    g = grupos(g, lambda c: "corto" if c.tamano <= chico else _huella(c, 1 << 62, seguir), 30, 100)
    bajadas = (donde or {}).get("Descargas", "")
    conserva = lambda c: (bool(_COPIA.search(os.path.splitext(c.nombre)[0])) or bool(_CAPTURA.search(c.nombre)), "whatsapp" in c.ruta.lower() or _en(c, bajadas), c.fecha, c.ruta)
    return sorted((sorted(x, key=conserva) for x in g), key=lambda x: -x[0].tamano * (len(x) - 1))


# ------------------------------------------------------------ lo que se puede tirar sin extrañarlo
def _viejos(raiz: str, dias: float = 1) -> list[Cosa]:
    return [c for c in recorrer([raiz]) if time.time() - c.fecha > dias * DIA] if raiz and os.path.isdir(raiz) else []


_NAVEGADORES = {"msedge.exe": ("Edge", r"Microsoft\Edge\User Data"), "chrome.exe": ("Chrome", r"Google\Chrome\User Data"), "brave.exe": ("Brave", r"BraveSoftware\Brave-Browser\User Data")}


def _abiertos() -> dict[str, int]:
    """{programa: memoria en bytes} de lo que está corriendo."""
    from acciones.comandos import _procesos_con_memoria
    r: dict[str, int] = {}
    for n, _, kb in _procesos_con_memoria():
        r[n.lower()] = r.get(n.lower(), 0) + kb * 1024
    return r


def basura(corriendo: dict[str, int] | None = None) -> list[dict]:
    """[{id, titulo, nota, peso, archivos, listo}]. Nada de aquí son archivos que la persona haya hecho."""
    local, abiertos = os.environ.get("LOCALAPPDATA", ""), _abiertos() if corriendo is None else corriendo
    r = [{"id": "temporales", "titulo": "Archivos temporales", "nota": "Sobras de los programas, de hace más de un día.", "archivos": _viejos(tempfile.gettempdir()), "listo": True}]
    if local:
        fallas = [c for x in (r"CrashDumps", r"Microsoft\Windows\WER\ReportArchive", r"Microsoft\Windows\WER\ReportQueue") for c in _viejos(os.path.join(local, x), 0)]
        r.append({"id": "fallas", "titulo": "Reportes de fallas", "nota": "Lo que guardan los programas cuando se cierran solos.", "archivos": fallas, "listo": True})
        for exe, (nombre, donde) in _NAVEGADORES.items():
            partes = [p for q in ("Cache", "Code Cache", "GPUCache", r"Service Worker\CacheStorage") for p in glob.glob(os.path.join(glob.escape(os.path.join(local, donde)), "*", q))]
            if partes:
                r.append({"id": "cache:" + exe, "titulo": f"Caché de {nombre}", "nota": f"Cierra {nombre} para poder borrarla." if exe in abiertos else "Copias de páginas. No borra contraseñas, historial ni sesiones.",
                          "archivos": recorrer(partes), "listo": exe not in abiertos})
    for x in r:
        x["peso"] = sum(c.tamano for c in x["archivos"])
    n, p = papelera()
    r.append({"id": "papelera", "titulo": "Papelera de reciclaje", "nota": f"{n:,} {'elemento' if n == 1 else 'elementos'}. Al vaciarla ya no se recuperan." if n else "Está vacía.", "peso": p, "archivos": [], "listo": n > 0})
    return r


def borrar_basura(x: dict) -> int:
    """Borra de una vez los archivos de esa categoría. → bytes que de verdad se liberaron; lo que está en uso se queda."""
    if x["id"] == "papelera":
        return x["peso"] if vaciar_papelera() else 0
    n, dirs = 0, set()
    for c in x["archivos"]:
        try:
            os.unlink(c.ruta)
            n += c.tamano
            dirs.add(os.path.dirname(c.ruta))
        except OSError:
            continue
    raiz = os.path.normcase(tempfile.gettempdir())
    for d in sorted(dirs, key=len, reverse=True):  # las carpetas que quedaron vacías, sin subir de donde empezó
        while x["id"] == "temporales" and os.path.normcase(d) != raiz and os.path.normcase(d).startswith(raiz):
            try:
                os.rmdir(d)
            except OSError:
                break
            d = os.path.dirname(d)
    return n


# ------------------------------------------------------------ la Papelera de reciclaje
def papelera() -> tuple[int, int]:
    """(cuántos, cuánto pesan)"""
    if not ES_WINDOWS:
        return 0, 0

    class _INFO(ctypes.Structure):
        _fields_ = [("n", ctypes.c_uint32), ("peso", ctypes.c_int64), ("cuantos", ctypes.c_int64)]
    i = _INFO(n=ctypes.sizeof(_INFO))
    return (i.cuantos, i.peso) if ctypes.windll.shell32.SHQueryRecycleBinW(None, ctypes.byref(i)) == 0 else (0, 0)


def vaciar_papelera() -> bool:
    return ES_WINDOWS and ctypes.windll.shell32.SHEmptyRecycleBinW(None, None, 7) == 0


def a_la_papelera(rutas: list[str]) -> list[str]:
    """Manda archivos a la Papelera. → los que sí se fueron. Si alguno no cabe ahí, Windows pregunta antes de borrarlo."""
    rutas = [os.path.abspath(r) for r in rutas if os.path.isfile(r)]
    if not ES_WINDOWS or not rutas:
        return []

    class _OP(ctypes.Structure):
        _fields_ = [("hwnd", ctypes.c_void_p), ("que", ctypes.c_uint), ("de", ctypes.c_void_p), ("a", ctypes.c_void_p), ("f", ctypes.c_ushort), ("paro", ctypes.c_int), ("m", ctypes.c_void_p), ("t", ctypes.c_wchar_p)]
    for i in range(0, len(rutas), 200):
        de = ctypes.create_unicode_buffer("\0".join(rutas[i:i + 200]) + "\0\0")
        op = _OP(que=3, de=ctypes.cast(de, ctypes.c_void_p).value, f=0x40 | 0x10 | 0x4 | 0x400 | 0x4000)  # deshacer, sin preguntar lo de siempre, pero avisar si se perdería
        ctypes.windll.shell32.SHFileOperationW(ctypes.byref(op))
    return [r for r in rutas if not os.path.exists(r)]


# ------------------------------------------------------------ cómo está la PC
def discos() -> list[dict]:
    if not ES_WINDOWS:
        t = shutil.disk_usage("/")
        return [{"letra": "/", "total": t.total, "libre": t.free}]
    r, bits = [], ctypes.windll.kernel32.GetLogicalDrives()
    for i in range(26):
        d = f"{chr(65 + i)}:\\"
        if bits >> i & 1 and ctypes.windll.kernel32.GetDriveTypeW(d) == 3:
            try:
                t = shutil.disk_usage(d)
                r.append({"letra": d[:2], "total": t.total, "libre": t.free})
            except OSError:
                continue
    return r


def medidas() -> dict:
    """Una foto de cómo está la PC. Solo números leídos."""
    d = {"discos": discos(), "ram": 0, "ram_libre": 0, "dias": 0, "ahorro": False, "bark": 0, "programas": [], "arranque": 0}
    abiertos = _abiertos()
    d["programas"] = [{"exe": n, "nombre": n.removesuffix(".exe"), "peso": p} for n, p in sorted(abiertos.items(), key=lambda x: -x[1]) if n not in _DE_WINDOWS][:6]
    d["bark"] = sum(p for n, p in abiertos.items() if n.startswith(("ollama", "llama")))
    if ES_WINDOWS:
        class _MEM(ctypes.Structure):
            _fields_ = [("n", ctypes.c_uint32), ("uso", ctypes.c_uint32), ("total", ctypes.c_uint64), ("libre", ctypes.c_uint64), *((f"x{i}", ctypes.c_uint64) for i in range(5))]
        m = _MEM(n=ctypes.sizeof(_MEM))
        ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(m))
        d["ram"], d["ram_libre"] = m.total, m.libre
        ctypes.windll.kernel32.GetTickCount64.restype = ctypes.c_uint64
        d["dias"] = ctypes.windll.kernel32.GetTickCount64() // 1000 // DIA
        e = (ctypes.c_ubyte * 12)()
        if ctypes.windll.kernel32.GetSystemPowerStatus(e):
            d["ahorro"] = e[3] == 1
        from acciones.comandos import _carpetas_inicio_windows, _registro_inicio_windows
        d["arranque"] = sum(1 for x in _registro_inicio_windows() + _carpetas_inicio_windows() if x["activo"])
    return d


_DE_WINDOWS = frozenset("system registry explorer.exe dwm.exe csrss.exe svchost.exe lsass.exe services.exe wininit.exe winlogon.exe smss.exe msmpeng.exe searchhost.exe startmenuexperiencehost.exe shellexperiencehost.exe "
                        "runtimebroker.exe sihost.exe taskhostw.exe ctfmon.exe textinputhost.exe conhost.exe fontdrvhost.exe audiodg.exe spoolsv.exe dllhost.exe searchindexer.exe securityhealthservice.exe memcompression "
                        "tasklist.exe pythonw.exe python.exe powershell.exe cmd.exe widgets.exe widgetservice.exe applicationframehost.exe systemsettings.exe secure system".split()) | {"memory compression", "secure system", "system idle process"}


def revisar(m: dict) -> list[dict]:
    """[{id, titulo, nota, boton}] Lo que hay que atender, lo más pesado primero, y luego los consejos."""
    r = []
    pon = lambda i, t, n, b=None, consejo=False: r.append({"id": i, "titulo": t, "nota": n, "boton": b, "consejo": consejo})
    for d in m["discos"][:1]:
        if d["libre"] < max(15e9, d["total"] * 0.08):
            pon("espacio", f"Casi no queda espacio en {d['letra']}", f"Quedan {peso(d['libre'])} de {peso(d['total'])}. Con tan poco, Windows tarda en guardar y no se actualiza. Libera por lo menos 20 GB.", "Ver los más pesados")
    if m["ram"] and m["ram_libre"] < m["ram"] * 0.15:
        pon("memoria", "Queda poca memoria libre", f"Hay {peso(m['ram_libre'])} libres de {peso(m['ram'])}. Abajo están los programas que más ocupan, por si puedes cerrar alguno.")
    if m["bark"] > 1.5e9:
        pon("bark", "Yo ocupo mucha memoria", f"Ocupo {peso(m['bark'])}, casi todo por el modelo con el que platico. Lo suelto y lo vuelvo a cargar cuando haga falta.", "Soltar mi memoria")
    if m["ahorro"]:
        pon("ahorro", "El ahorro de batería está puesto", "Windows baja la velocidad a propósito para que la batería dure.", "Abrir ese ajuste")
    if m["dias"] >= 7:
        pon("reinicio", "Lleva días sin reiniciarse", f"{m['dias']} días encendida. «Apagar» no siempre cierra todo en Windows: usa Inicio › Encendido › Reiniciar.")
    if m["arranque"] >= 6:
        pon("arranque", f"{m['arranque']} programas arrancan solos", "Es lo que más tarda al prender la PC. Deja los que uses diario y apaga los demás.", "Elegir cuáles", True)
    return r


def soltar_modelo() -> bool:
    """Pide a Ollama que saque de la memoria los modelos que tiene cargados."""
    from nucleo import ollama_local
    try:
        with ollama_local._sesion() as s:
            for x in s.get(ollama_local._url("/api/ps"), timeout=3).json().get("models", []):
                s.post(ollama_local._url("/api/generate"), json={"model": x["name"], "keep_alive": 0}, timeout=8)
        return True
    except Exception:  # noqa: BLE001 - no está abierto: no hay nada que soltar
        return False


def cerrar(exe: str) -> bool:
    """Le pide a un programa que se cierre, como tocar su ✕: si hay algo sin guardar, él pregunta."""
    if not ES_WINDOWS or not re.fullmatch(r"[\w .+()-]+\.exe", exe) or exe.lower() in _DE_WINDOWS:
        return False
    subprocess.run(["taskkill", "/IM", exe], capture_output=True, timeout=15, creationflags=_SIN_VENTANA)
    time.sleep(1.2)
    return exe.lower() not in _abiertos()

"""El puente entre las páginas de Bark y la PC.

Solo escucha en 127.0.0.1, cada dirección lleva una clave que cambia en cada arranque y se rechaza cualquier petición
que no venga de una página de Bark. Las páginas tampoco pueden llamar a internet (Content-Security-Policy).
"""

from __future__ import annotations

import json
import mimetypes
import os
import queue
import re
import secrets
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, quote, unquote, urlsplit

from escritorio import parches, rutas, ventana
from escritorio.archivero import Archivero, Falla

TIPOS = {".js": "text/javascript; charset=utf-8", ".mjs": "text/javascript; charset=utf-8", ".css": "text/css; charset=utf-8", ".html": "text/html; charset=utf-8",
         ".wasm": "application/wasm", ".ttf": "font/ttf", ".svg": "image/svg+xml", ".json": "application/json", ".gz": "application/gzip", ".png": "image/png", ".ico": "image/x-icon"}
CSP = ("default-src 'none'; script-src 'self' 'wasm-unsafe-eval' blob:; worker-src 'self' blob:; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; "
       "font-src 'self' data: blob:; media-src 'self' blob:; connect-src 'self' data: blob:; frame-src 'self' blob:; form-action 'none'; base-uri 'none'; frame-ancestors 'self'")


class Ventana:
    """Una ventana abierta: sus avisos pendientes y si sigue viva."""

    def __init__(self, clave: str, pagina: str):
        self.clave, self.pagina = clave, pagina
        self.cola: queue.Queue = queue.Queue()
        self.conectada = 0
        self.nacio = self.ultima = time.monotonic()
        self.cancelar = threading.Event()
        self.permitidas: set[str] = set()
        self.documento = ""

    def avisar(self, que: str, **d) -> None:
        self.cola.put({"que": que, "d": d})

    def permitir(self, ruta: str | Path) -> None:
        self.permitidas.add(os.path.normcase(str(ruta)))

    def puede(self, ruta: str | Path) -> bool:
        return os.path.normcase(str(ruta)) in self.permitidas


class Servidor:
    def __init__(self, puerto: int = 0):
        self.clave = secrets.token_urlsafe(24)
        self.archivos = Archivero()
        self.ventanas: dict[str, Ventana] = {}
        self._cuenta = 0
        self._cerrojo = threading.Lock()
        self.trabajos = 0
        self.manejadores: dict[str, object] = {}
        self.hojas: dict[str, str] = {}
        self.al_cerrar: list = []
        yo = self

        class Atiende(_Atiende):
            servidor = yo

        self.http = ThreadingHTTPServer(("127.0.0.1", puerto), Atiende)
        self.http.daemon_threads = True
        self.puerto = self.http.server_address[1]
        self.apagar = threading.Event()

    def arrancar(self) -> None:
        threading.Thread(target=self.http.serve_forever, kwargs={"poll_interval": 0.2}, name="bark-escritorio", daemon=True).start()

    def cerrar(self) -> None:
        self.apagar.set()
        for f in self.al_cerrar:
            try:
                f()
            except Exception as error:  # noqa: BLE001
                print(f"[ESCRITORIO] al cerrar: {error}")
        self.http.shutdown()
        self.http.server_close()

    def ventana(self, pagina: str = "ed/index.html", mostrar: bool = True, tamano=(1320, 860)) -> Ventana:
        """Crea la ventana y la enseña. Cada una lleva su nombre para no compartir el límite de conexiones del navegador."""
        with self._cerrojo:
            self._cuenta += 1
            v = Ventana(f"v{self._cuenta}", pagina)
            self.ventanas[v.clave] = v
        if mostrar:
            ventana.abrir(self.direccion(v), *tamano)
        return v

    def direccion(self, v: Ventana) -> str:
        return f"http://{v.clave}.localhost:{self.puerto}/{self.clave}/{v.pagina}"

    def abrir_archivo(self, ruta: str, orden: str = "", mostrar: bool = True) -> Ventana:
        v = self.ventana(mostrar=mostrar)
        self.mandar_archivo(v, ruta, orden, fuera=True)
        return v

    def mandar_archivo(self, v: Ventana, ruta: str, orden: str = "", fuera: bool = False) -> None:
        try:
            d = self.archivos.traer(ruta)
            v.permitir(ruta)
            self.archivos.recordar(ruta)
            v.avisar("abrir", **d, orden=orden or None, fuera=fuera)
        except Falla as error:
            v.avisar("inicio")
            v.avisar("dice", texto=str(error))

    def vivas(self) -> bool:
        """¿Queda alguna ventana? Una recién pedida cuenta mientras el navegador la pinta."""
        ahora = time.monotonic()
        with self._cerrojo:
            for k, v in list(self.ventanas.items()):
                if not v.conectada and ahora - max(v.ultima, v.nacio) > (90 if v.ultima == v.nacio else 12):
                    del self.ventanas[k]
            return bool(self.ventanas) or self.trabajos > 0


class _Atiende(BaseHTTPRequestHandler):
    servidor: Servidor
    protocol_version = "HTTP/1.1"
    rbufsize = 1 << 18
    server_version = "Bark"
    sys_version = ""

    def log_message(self, *_):
        pass

    # ------------------------------------------------------------ entrada
    def _ventana_y_ruta(self) -> tuple[Ventana | None, str, dict]:
        s = self.servidor
        host = (self.headers.get("Host") or "").lower()
        m = re.fullmatch(r"(?:(v\d{1,6})\.localhost|127\.0\.0\.1|localhost):(\d+)", host)
        u = urlsplit(self.path)
        partes = unquote(u.path).lstrip("/").split("/", 1)
        if not m or int(m[2]) != s.puerto or not secrets.compare_digest(partes[0].encode(), s.clave.encode()):
            return None, "", {}
        origen = self.headers.get("Origin")
        if origen and origen.lower() != f"http://{host}" and origen != "null":
            return None, "", {}
        v = s.ventanas.get(m[1] or "")
        if v:
            v.ultima = max(v.ultima, time.monotonic())
        return v or Ventana("", ""), partes[1] if len(partes) > 1 else "", {k: x[0] for k, x in parse_qs(u.query).items()}

    def _nada(self, codigo: int = 404) -> None:
        self._mandar(b"No existe", "text/plain; charset=utf-8", codigo)

    def _cabeceras(self, tipo: str, largo: int | None, codigo: int = 200, extra: dict | None = None) -> None:
        self.send_response(codigo)
        self.send_header("Content-Type", tipo)
        if largo is not None:
            self.send_header("Content-Length", str(largo))
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Referrer-Policy", "no-referrer")
        self.send_header("Cross-Origin-Resource-Policy", "same-origin")
        if tipo != "application/pdf":  # el visor de PDF del navegador no abre con estas reglas
            self.send_header("Content-Security-Policy", CSP)
        for k, x in (extra or {}).items():
            self.send_header(k, x)
        self.end_headers()

    def _mandar(self, datos: bytes, tipo: str, codigo: int = 200, extra: dict | None = None) -> None:
        try:
            self._cabeceras(tipo, len(datos), codigo, extra)
            if self.command != "HEAD":
                self.wfile.write(datos)
        except (BrokenPipeError, ConnectionError):
            pass

    def _cuerpo(self) -> bytes:
        return self.rfile.read(int(self.headers.get("Content-Length") or 0))

    def _al_disco(self, f: Path, en: int | None) -> None:
        """Lo que manda la página se escribe conforme llega: un archivo de varios gigas no pasa entero por la memoria."""
        falta = int(self.headers.get("Content-Length") or 0)
        with open(f, "wb" if en is None else "r+b") as sale:
            sale.seek(en or 0)
            while falta > 0:
                trozo = self.rfile.read(min(1 << 20, falta))
                if not trozo:
                    raise OSError("se cortó")
                sale.write(trozo)
                falta -= len(trozo)

    # ------------------------------------------------------------ GET
    def do_GET(self) -> None:
        v, ruta, q = self._ventana_y_ruta()
        if v is None:
            return self._nada()
        if ruta == "eventos":
            return self._eventos(v)
        if ruta.startswith("ed/_e/") or ruta.startswith("centro/_e/"):
            try:
                archivo = self.servidor.archivos.de(ruta.split("_e/", 1)[1])
                return self._archivo(archivo, q["tipo"] if q.get("tipo") in ("application/pdf",) else "application/octet-stream")
            except Falla:
                return self._nada()
        if ruta.startswith("ed/_m") or ruta.startswith("centro/_m"):
            pedida = q.get("ruta", "")
            if not v.puede(pedida):
                return self._nada(403)
            return self._archivo(Path(pedida), mimetypes.guess_type(pedida)[0] or "application/octet-stream")
        if ruta.startswith("ed/_p/"):
            hoja = self.servidor.hojas.get(ruta[6:])
            return self._mandar(hoja.encode(), TIPOS[".html"]) if hoja else self._nada()
        return self._estatico(ruta)

    do_HEAD = do_GET

    def _estatico(self, ruta: str) -> None:
        raiz, _, resto = ruta.partition("/")
        if ".." in resto or "\\" in resto or ":" in resto or not resto:
            return self._nada()
        if raiz == "ed" and resto.startswith("fuentes-pc/"):
            f = rutas.letra_de_windows(unquote(resto[11:]))
            return self._mandar(f.read_bytes(), "font/ttf") if f else self._nada()
        carpetas = {"ed": [rutas.ENCIMA, rutas.EDITOR], "centro": [rutas.CENTRO, rutas.ENCIMA, rutas.EDITOR]}.get(raiz, [])
        for carpeta in carpetas:
            f = carpeta / resto
            if f.is_file():
                datos = f.read_bytes()
                if carpeta == rutas.EDITOR and (resto == "index.html" or f.suffix == ".js" and resto.startswith("js/")):
                    datos = parches.aplicar(resto, datos.decode("utf-8")).encode()
                return self._mandar(datos, TIPOS.get(f.suffix.lower(), "application/octet-stream"))
        return self._nada()

    def _archivo(self, f: Path, tipo: str) -> None:
        """Con rangos, para que el audio y el video se puedan adelantar sin leerlos completos."""
        try:
            largo = f.stat().st_size
            m = re.fullmatch(r"bytes=(\d*)-(\d*)", self.headers.get("Range") or "")
            a, b, codigo = 0, largo - 1, 200
            if m and (m[1] or m[2]) and largo:
                a = int(m[1]) if m[1] else max(0, largo - int(m[2]))
                b = min(largo - 1, int(m[2])) if m[1] and m[2] else largo - 1
                if a > b:
                    return self._cabeceras(tipo, 0, 416, {"Content-Range": f"bytes */{largo}"})
                codigo = 206
            with open(f, "rb") as entrada:
                extra = {"Accept-Ranges": "bytes"}
                if codigo == 206:
                    extra["Content-Range"] = f"bytes {a}-{b}/{largo}"
                self._cabeceras(tipo, max(0, b - a + 1), codigo, extra)
                if self.command == "HEAD":
                    return
                entrada.seek(a)
                falta = b - a + 1
                while falta > 0:
                    trozo = entrada.read(min(1 << 16, falta))
                    if not trozo:
                        break
                    self.wfile.write(trozo)
                    falta -= len(trozo)
        except FileNotFoundError:
            self._nada()
        except (BrokenPipeError, ConnectionError):
            pass

    def _eventos(self, v: Ventana) -> None:
        if not v.clave:
            return self._nada()
        self.close_connection = True
        v.conectada += 1
        try:
            self._cabeceras("text/event-stream; charset=utf-8", None, extra={"Connection": "close"})
            self.wfile.write(b": hola\n\n")
            self.wfile.flush()
            while not self.servidor.apagar.is_set():
                try:
                    aviso = v.cola.get(timeout=5)
                except queue.Empty:
                    self.wfile.write(b": aqui sigo\n\n")
                    self.wfile.flush()
                    continue
                try:
                    self.wfile.write(b"data: " + json.dumps(aviso, ensure_ascii=False).encode() + b"\n\n")
                    self.wfile.flush()
                except OSError:
                    v.cola.put(aviso)  # la página se recargó: el aviso espera a la siguiente
                    raise
        except OSError:
            pass
        finally:
            v.conectada -= 1
            v.ultima = time.monotonic()

    # ------------------------------------------------------------ POST
    def do_POST(self) -> None:
        v, ruta, q = self._ventana_y_ruta()
        if v is None:
            return self._nada()
        try:
            if ruta == "nuevo":
                clave = q.get("de") or ""
                f = self.servidor.archivos.de(clave) if clave else None
                if not f:
                    clave, f = self.servidor.archivos.nuevo()
                self._al_disco(f, int(q.get("en") or 0) if q.get("de") else None)  # las partes llegan juntas, cada una a su lugar
                return self._json({"id": clave})
            datos = json.loads(self._cuerpo() or b"{}")
        except Falla as error:
            return self._json({"error": str(error)})
        except (ValueError, OSError):
            return self._json({"error": "No pude recibir eso."})
        if ruta == "pedir":
            return self._pedir(v, str(datos.get("que")), datos.get("datos") or {})
        if ruta == "decir":
            self._hacer(v, "decir:" + str(datos.get("que")), datos.get("datos") or {}, lambda _: None)
            return self._json({})
        if ruta == "ctl":
            return self._json(self._hacer(v, "ctl:" + str(datos.get("que")), datos.get("datos") or {}, lambda _: None))
        return self._nada()

    def _json(self, d) -> None:
        self._mandar(json.dumps(d, ensure_ascii=False).encode(), TIPOS[".json"])

    def _hacer(self, v: Ventana, que: str, d: dict, parte) -> dict:
        s = self.servidor
        funcion = s.manejadores.get(que)
        if funcion is None:
            return {"error": "No sé hacer eso."}
        s.trabajos += 1
        try:
            return funcion(v, d, parte) or {}
        except Falla as error:
            return {"error": str(error), "tipo": error.tipo}
        except Exception as error:  # noqa: BLE001 - la página siempre recibe una respuesta
            tipo = getattr(error, "tipo", "")
            if type(error).__name__ in ("SinIA", "Cancelada"):
                return {"error": str(error), "tipo": "cancelado" if type(error).__name__ == "Cancelada" else "ia"}
            print(f"[ESCRITORIO] {que}: {type(error).__name__}: {error}")
            return {"error": "Algo salió mal. El original sigue intacto.", "tipo": tipo}
        finally:
            s.trabajos -= 1

    def _pedir(self, v: Ventana, que: str, d: dict) -> None:
        """Contesta por renglones de JSON: primero los avances y al final el resultado."""
        cerrojo = threading.Lock()

        def renglon(x: dict) -> None:
            crudo = json.dumps(x, ensure_ascii=False).encode() + b"\n"
            with cerrojo:
                self.wfile.write(f"{len(crudo):x}\r\n".encode() + crudo + b"\r\n")
                self.wfile.flush()

        try:
            self._cabeceras("application/x-ndjson; charset=utf-8", None, extra={"Transfer-Encoding": "chunked"})
            renglon(self._hacer(v, que, d, lambda p: renglon({"parte": p})))
            self.wfile.write(b"0\r\n\r\n")
        except (BrokenPipeError, ConnectionError):
            self.close_connection = True


def direccion_media(ruta: str) -> str:
    return "_m?ruta=" + quote(ruta, safe="")

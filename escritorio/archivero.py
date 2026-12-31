"""Leer y guardar documentos con cuidado: el original se respalda antes de cambiarlo y todo lo escrito se vuelve a leer.

Es el equivalente en la PC de documentos/Archivero.kt; la página usa los mismos nombres.
"""

from __future__ import annotations

import hashlib
import json
import os
import re
import shutil
import threading
import time
from pathlib import Path

from escritorio import rutas

#: Audio y video se tocan desde su lugar, sin copiarlos: pueden pesar mucho más.
REPRODUCIBLES = {"mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac", "weba", "mp4", "m4v", "webm", "mov", "mkv", "ogv"}
DIAS_RESPALDO = 30
MAX_RESPALDOS = 30
PESO_RESPALDOS = 3_000_000_000


class Falla(Exception):
    """Algo que la persona debe leer tal cual."""

    def __init__(self, mensaje: str, tipo: str = "archivo"):
        super().__init__(mensaje)
        self.tipo = tipo


def _huella(ruta: Path) -> str:
    resumen = hashlib.sha256()
    with open(ruta, "rb") as archivo:
        for trozo in iter(lambda: archivo.read(1 << 22), b""):
            resumen.update(trozo)
    return resumen.hexdigest()


def limpio(nombre: str) -> str:
    """Un nombre que Windows acepta."""
    base, punto, ext = nombre.rpartition(".")
    if not punto:
        base, ext = nombre, ""
    base = re.sub(r"\s+", " ", re.sub(r'[\\/:*?"<>|\x00-\x1f]', " ", base)).strip().strip(".")[:100].rstrip()
    if not base or re.fullmatch(r"(?i)con|prn|aux|nul|com\d|lpt\d", base):
        base = "Documento"
    ext = re.sub(r"[^A-Za-z0-9]", "", ext)[:12]
    return f"{base}.{ext}" if ext else base


class Archivero:
    def __init__(self):
        self.trabajo = rutas.datos("trabajo")
        self.borradores = rutas.datos("borradores")
        self.respaldos = rutas.datos("respaldos")
        self.guardados = rutas.datos("guardado")
        self._recientes = rutas.datos() / "recientes.json"
        self._cerrojo = threading.RLock()
        self._cuenta = 0
        ayer = time.time() - 86_400
        for viejo in self.trabajo.iterdir():
            try:
                if viejo.stat().st_mtime < ayer:
                    viejo.unlink()
            except OSError:
                pass

    # ------------------------------------------------------------ copias de trabajo
    def de(self, clave: str) -> Path:
        if not re.fullmatch(r"[a-z0-9]{1,40}", str(clave)):
            raise Falla("No encontré ese archivo.")
        return self.trabajo / clave

    def nuevo(self) -> tuple[str, Path]:
        with self._cerrojo:
            self._cuenta += 1
            clave = f"d{time.time_ns():x}{self._cuenta:x}"
        return clave, self.trabajo / clave

    def traer(self, ruta: str | Path) -> dict:
        """Copia el archivo a un lugar propio para leerlo sin tocar el original."""
        ruta = Path(ruta)
        try:
            if ruta.is_dir():
                raise Falla("Eso es una carpeta. Abre un archivo de adentro.")
            tamano = ruta.stat().st_size
        except FileNotFoundError:
            raise Falla(f"«{ruta.name}» ya no está ahí. Pudo moverse o borrarse.") from None
        except OSError:
            raise Falla(f"No pude leer «{ruta.name}».") from None
        ext = ruta.suffix[1:].lower()
        base = {"nombre": ruta.name, "ext": ext, "tam": tamano, "uri": str(ruta), "escribible": os.access(ruta, os.W_OK)}
        if ext in REPRODUCIBLES:
            return {**base, "medio": True}
        libre = shutil.disk_usage(self.trabajo).free
        if tamano + 50_000_000 > libre:  # sin tope de tamaño: lo único que hace falta es lugar para la copia de trabajo
            raise Falla(f"Para abrir «{ruta.name}» hacen falta {tamano // 1_000_000 + 50} MB libres en tu disco y quedan {libre // 1_000_000}. Libera un poco y vuelve a intentar.")
        clave, copia = self.nuevo()
        try:
            shutil.copyfile(ruta, copia)
        except PermissionError:
            copia.unlink(missing_ok=True)
            raise Falla(f"Windows no me deja leer «{ruta.name}». Puede estar abierto en otro programa o ser de otra cuenta.", "permiso") from None
        except OSError:
            copia.unlink(missing_ok=True)
            raise Falla(f"No pude leer «{ruta.name}».") from None
        return {**base, "id": clave, "tam": copia.stat().st_size}

    # ------------------------------------------------------------ guardar
    def _escribir(self, destino: Path, origen: Path) -> None:
        """Escribe al lado y cambia de un golpe: si se va la luz, queda el archivo de antes completo."""
        temporal = destino.with_name(f".{destino.name}.{os.getpid()}.bark")
        try:
            resumen = hashlib.sha256()
            with open(origen, "rb") as viejo, open(temporal, "wb") as nuevo:
                for trozo in iter(lambda: viejo.read(1 << 22), b""):
                    resumen.update(trozo)
                    nuevo.write(trozo)
            if _huella(temporal) != resumen.hexdigest():
                raise OSError("no quedó igual")
            os.replace(temporal, destino)
        finally:
            temporal.unlink(missing_ok=True)

    def _falla_al_escribir(self, error: OSError, destino: Path, origen: Path) -> Falla:
        if isinstance(error, PermissionError):
            return Falla(f"Windows no me dejó escribir «{destino.name}». Si lo tienes abierto en Word, Excel u otro programa, ciérralo ahí y vuelve a guardar.")
        try:
            if shutil.disk_usage(destino.parent).free < origen.stat().st_size * 2 + 5_000_000:
                return Falla("Tu disco no tiene espacio para guardarlo. Libera un poco y vuelve a intentar.")
        except OSError:
            pass
        return Falla("No pude guardar ahí. Prueba con «Elegir carpeta y nombre».")

    def copia(self, origen: Path, nombre: str, antes: str = "") -> dict:
        """Guarda en Documentos › Bark. ``antes``: la copia que ya se había hecho, para actualizarla y no llenar la carpeta."""
        if antes:
            destino = Path(antes)
            if destino.is_file():
                try:
                    self.respaldar(destino)
                    self._escribir(destino, origen)
                    return self._listo(destino, self._lugar(destino))
                except OSError as error:
                    raise self._falla_al_escribir(error, destino, origen) from None
        carpeta = rutas.documentos()
        nombre = limpio(nombre)
        base, punto, ext = nombre.rpartition(".")
        if not punto:
            base, ext = nombre, ""
        destino, k = carpeta / nombre, 1
        while destino.exists():
            destino = carpeta / (f"{base} ({k})" + (f".{ext}" if ext else ""))
            k += 1
        try:
            self._escribir(destino, origen)
        except OSError as error:
            raise self._falla_al_escribir(error, destino, origen) from None
        return self._listo(destino, "Documentos › Bark")

    def en(self, ruta: str, origen: Path) -> dict:
        destino = Path(ruta)
        try:
            if destino.exists():
                self.respaldar(destino)
            self._escribir(destino, origen)
        except OSError as error:
            raise self._falla_al_escribir(error, destino, origen) from None
        return self._listo(destino, self._lugar(destino))

    def original(self, ruta: str, origen: Path) -> dict:
        """Cambia el original. Antes guarda cómo estaba."""
        destino = Path(ruta)
        try:
            self.respaldar(destino)
        except OSError:
            raise Falla("No pude hacer el respaldo, así que no toqué el original. Guarda una copia.") from None
        try:
            self._escribir(destino, origen)
        except OSError as error:
            raise self._falla_al_escribir(error, destino, origen) from None
        return self._listo(destino, "el mismo lugar")

    def _lugar(self, destino: Path) -> str:
        try:
            if destino.parent.resolve() == rutas.documentos().resolve():
                return "Documentos › Bark"
        except OSError:
            pass
        return f"la carpeta {destino.parent.name or destino.parent}"

    def _listo(self, destino: Path, lugar: str) -> dict:
        self.recordar(destino)
        return {"uri": str(destino), "nombre": destino.name, "lugar": lugar}

    # ------------------------------------------------------------ versiones: cómo estaba antes de cada guardado
    def _carpeta_de(self, ruta: str | Path) -> Path:
        clave = os.path.normcase(os.path.abspath(str(ruta)))
        return self.respaldos / hashlib.sha256(clave.encode()).hexdigest()[:20]

    @staticmethod
    def _lista(carpeta: Path) -> list[Path]:
        try:
            return sorted((f for f in carpeta.iterdir() if f.name != "nombre"), key=lambda f: f.name, reverse=True)
        except OSError:
            return []

    def respaldar(self, ruta: Path) -> Path:
        with self._cerrojo:
            carpeta = self._carpeta_de(ruta)
            carpeta.mkdir(parents=True, exist_ok=True)
            (carpeta / "nombre").write_text(str(ruta), encoding="utf-8")
            ext = re.sub(r"[^a-z0-9]", "", ruta.suffix.lower())[:12] or "x"
            respaldo = carpeta / f"{time.time_ns() // 1_000_000}.{ext}"
            while respaldo.exists():
                respaldo = respaldo.with_name(f"{int(respaldo.stem) + 1}.{ext}")
            shutil.copyfile(ruta, respaldo)
            anteriores = self._lista(carpeta)[1:]
            # Si no cambió desde el último respaldo, no se guarda dos veces.
            if anteriores and anteriores[0].stat().st_size == respaldo.stat().st_size and _huella(anteriores[0]) == _huella(respaldo):
                anteriores[0].unlink(missing_ok=True)
            self._limpiar_respaldos(carpeta)
            return respaldo

    def _limpiar_respaldos(self, actual: Path) -> None:
        for sobra in self._lista(actual)[MAX_RESPALDOS:]:
            sobra.unlink(missing_ok=True)
        todos = sorted((f for d in self.respaldos.iterdir() if d.is_dir() for f in self._lista(d)), key=lambda f: f.name, reverse=True)
        limite, total = time.time() - DIAS_RESPALDO * 86_400, 0
        for i, f in enumerate(todos):
            total += f.stat().st_size
            if i and (int(re.sub(r"\D", "", f.stem) or 0) / 1000 < limite or total > PESO_RESPALDOS):
                f.unlink(missing_ok=True)

    def versiones(self, ruta: str) -> list[dict]:
        return [{"n": f.name, "cuando": int(f.stem), "tam": f.stat().st_size} for f in self._lista(self._carpeta_de(ruta)) if f.stem.isdigit()]

    def version(self, ruta: str, nombre: str) -> dict:
        if not re.fullmatch(r"\d{10,16}\.[a-z0-9]{1,12}", nombre):
            raise Falla("Ya no tengo esa versión.")
        origen = self._carpeta_de(ruta) / nombre
        if not origen.is_file():
            raise Falla("Ya no tengo esa versión.")
        clave, destino = self.nuevo()
        shutil.copyfile(origen, destino)
        return {"id": clave, "ext": origen.suffix[1:]}

    # ------------------------------------------------------------ borrador, por si se cierra la ventana o se va la luz
    def borrador(self, origen: Path, nombre: str, ext: str) -> None:
        with self._cerrojo:
            nuevo = self.borradores / "nuevo"
            shutil.copyfile(origen, nuevo)
            os.replace(nuevo, self.borradores / "actual")
            (self.borradores / "datos.json").write_text(json.dumps({"nombre": nombre, "ext": ext, "cuando": int(time.time() * 1000)}), encoding="utf-8")

    def hay_borrador(self) -> dict | None:
        try:
            if (self.borradores / "actual").stat().st_size > 0:
                return json.loads((self.borradores / "datos.json").read_text(encoding="utf-8"))
        except (OSError, ValueError):
            pass
        return None

    def recuperar(self) -> dict:
        datos = self.hay_borrador()
        if not datos:
            raise Falla("Ya no está ese borrador.")
        clave, destino = self.nuevo()
        shutil.copyfile(self.borradores / "actual", destino)
        return {**datos, "id": clave}

    def tirar_borrador(self) -> None:
        for f in self.borradores.iterdir():
            f.unlink(missing_ok=True)

    # ------------------------------------------------------------ recientes
    def _leer_recientes(self) -> list[dict]:
        try:
            return [r for r in json.loads(self._recientes.read_text(encoding="utf-8")) if isinstance(r, dict) and r.get("uri")]
        except (OSError, ValueError, TypeError):
            return []

    def recordar(self, ruta: str | Path) -> None:
        with self._cerrojo:
            ruta = str(ruta)
            lista = [{"uri": ruta, "nombre": Path(ruta).name, "cuando": int(time.time() * 1000)}]
            lista += [r for r in self._leer_recientes() if os.path.normcase(r["uri"]) != os.path.normcase(ruta)]
            temporal = self._recientes.with_suffix(".tmp")
            temporal.write_text(json.dumps(lista[:30], ensure_ascii=False), encoding="utf-8")
            os.replace(temporal, self._recientes)

    def recientes(self) -> list[dict]:
        ahora, salida = time.time() * 1000, []
        for r in self._leer_recientes():
            if not os.path.isfile(r["uri"]):
                continue
            dias = int((ahora - r.get("cuando", 0)) // 86_400_000)
            salida.append({"uri": r["uri"], "nombre": r["nombre"], "ext": Path(r["uri"]).suffix[1:].lower(),
                           "cuando": "Hoy" if dias <= 0 else "Ayer" if dias == 1 else f"Hace {dias} días",
                           "carpeta": Path(r["uri"]).parent.name})
        return salida

    def es_conocido(self, ruta: str) -> bool:
        """¿La página lo pidió antes por el selector, el Explorador o la lista de recientes?"""
        return any(os.path.normcase(r["uri"]) == os.path.normcase(str(ruta)) for r in self._leer_recientes())

    # ------------------------------------------------------------ preferencias sueltas de la página
    def guardado(self, clave: str, valor: str | None = None, escribir: bool = False) -> dict:
        if not re.fullmatch(r"[a-z][a-z0-9]{1,40}", clave):
            raise Falla("No pude guardar eso.")
        ruta = self.guardados / f"{clave}.json"
        if not escribir:
            return {"v": ruta.read_text(encoding="utf-8") if ruta.is_file() else None}
        if not valor:
            ruta.unlink(missing_ok=True)
            return {}
        temporal = ruta.with_suffix(".nuevo")
        temporal.write_text(valor, encoding="utf-8")
        os.replace(temporal, ruta)
        return {}

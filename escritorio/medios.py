"""Audio a texto, subtítulos y fotos: la cola de trabajos y lo que piden las páginas. Los archivos originales solo se leen."""

from __future__ import annotations

import bisect
import io
import json
import os
import queue
import re
import shutil
import tempfile
import threading
import time
import uuid
import wave
from pathlib import Path

import numpy as np

from escritorio import dialogos, rutas
from escritorio.archivero import Falla, limpio
from escritorio.servidor import direccion_media
from nucleo import habla as H

AUDIO = (".mp3", ".m4a", ".wav", ".ogg", ".opus", ".oga", ".aac", ".flac", ".wma", ".amr", ".3ga", ".weba")
VIDEO = (".mp4", ".mov", ".mkv", ".webm", ".avi", ".wmv", ".m4v", ".3gp", ".mpg", ".mpeg", ".ts")
FOTO = (".jpg", ".jpeg", ".png", ".webp", ".bmp", ".tif", ".tiff", ".gif", ".jfif")
MODELOS = {"clasico": "Clásico", "caja": "Con fondo", "amarillo": "Amarillo", "grande": "Grande", "resaltado": "Palabra por palabra", "terminal": "Terminal"}
SIN_OIDO = "Me falta el oído en español. Son 100 MB y solo se bajan una vez."


class Proyecto:
    """Lo que Bark oyó de un archivo. Se guarda mientras avanza, para seguir donde se quedó."""
    vivos: dict[str, "Proyecto"] = {}

    def __init__(self, id_: str, d: dict):
        self.id, self.d, self.cerrojo = id_, d, threading.Lock()

    @staticmethod
    def raiz() -> Path:
        return rutas.datos("medios")

    @classmethod
    def nuevo(cls, ruta: str, video: bool, subtitulos: bool = False, titulo: str = "") -> "Proyecto":
        p = cls(uuid.uuid4().hex[:12], {"titulo": titulo or os.path.splitext(os.path.basename(ruta))[0][:80] or "Audio", "ruta": ruta, "video": video, "sub": subtitulos, "fecha": time.time(), "dura": 0, "hecho": 0, "listo": False,
                                        "falla": "", "parado": False, "palabras": [], "parrafos": None, "letreros": None, "estilo": {"modelo": "clasico", "altura": 84, "tamano": 100}})
        cls.vivos[p.id] = p
        p.guardar()
        return p

    @classmethod
    def abrir(cls, id_: str) -> "Proyecto":
        if not re.fullmatch(r"[0-9a-f]{12}", str(id_)):
            raise Falla("Eso ya no está en Bark.")
        if id_ not in cls.vivos:
            try:
                cls.vivos[id_] = cls(id_, json.loads((cls.raiz() / id_ / "datos.json").read_text(encoding="utf-8")))
            except (OSError, ValueError):
                raise Falla("Eso ya no está en Bark.") from None
        return cls.vivos[id_]

    @classmethod
    def todos(cls) -> list["Proyecto"]:
        r = []
        for f in cls.raiz().iterdir():
            try:
                r.append(cls.abrir(f.name))
            except Falla:
                pass
        return sorted(r, key=lambda p: -p.d["fecha"])

    @property
    def carpeta(self) -> Path:
        c = self.raiz() / self.id
        c.mkdir(exist_ok=True)
        return c

    def guardar(self) -> None:
        with self.cerrojo:
            t = self.carpeta / "datos.nuevo"
            t.write_text(json.dumps(self.d, ensure_ascii=False), encoding="utf-8")
            os.replace(t, self.carpeta / "datos.json")

    def borrar(self) -> None:
        self.vivos.pop(self.id, None)
        shutil.rmtree(self.raiz() / self.id, ignore_errors=True)

    def parrafos(self) -> list[dict]:
        return self.d["parrafos"] if self.d["parrafos"] is not None else H.parrafos(self.d["palabras"])

    def partir(self, de: list[dict] | None = None) -> list[dict]:
        l = H.partir([w for b in (de if de is not None else self.parrafos()) for w in H.de_bloque(b)], H.medida(self.d["estilo"]["modelo"], self.d["parado"]))
        if l and self.d["dura"]:
            l[-1]["z"] = max(l[-1]["a"] + 100, min(l[-1]["z"], self.d["dura"]))
        return l

    def letreros(self) -> list[dict]:
        if self.d["letreros"] is None and self.d["listo"]:
            self.d["letreros"] = self.partir()
        return self.d["letreros"] or []

    def texto(self) -> str:
        return "\n\n".join(b["t"] for b in self.parrafos())

    def corto(self) -> dict:
        d = self.d
        n = sum(len(b["t"].split()) for b in d["parrafos"]) if d["parrafos"] is not None else len(d["palabras"])
        return {"id": self.id, **{k: d[k] for k in ("titulo", "video", "sub", "fecha", "dura", "hecho", "listo", "falla")}, "cuantas": n, "propio": self.es_grabacion()}

    def es_grabacion(self) -> bool:
        return Path(self.d["ruta"]).parent == self.raiz() / self.id


class Cancelado(Exception):
    pass


class Taller:
    """Un trabajo a la vez, en su hilo. La ventana se puede cerrar: Bark avisa al terminar."""

    def __init__(self, s):
        self.s, self.cola, self.actual, self.hilo, self.cerrojo = s, [], None, None, threading.Lock()
        self.pcm: queue.Queue = queue.Queue()
        self.grabando: dict | None = None
        s.al_cerrar.append(lambda: self.parar_grabacion(False))

    # ------------------------------------------------------------ avisar
    def ventanas(self) -> list:
        return [v for v in list(self.s.ventanas.values()) if v.pagina.startswith("centro/") and v.conectada]

    def di(self, que: str, **d) -> None:
        for v in self.ventanas():
            v.avisar(que, **d)

    def estado(self) -> dict | None:
        t = self.actual or (self.cola[0] if self.cola else None)
        return {k: t[k] for k in ("n", "tipo", "id", "titulo", "avance", "falta", "dice")} | {"espera": len(self.cola) - (self.actual is None)} if t else None

    def avanza(self, t: dict, hecho: float, dice: str = "") -> None:
        if t["cancelar"]:
            raise Cancelado
        ahora = time.monotonic()
        t["avance"], t["dice"] = max(t["avance"], min(99, int(hecho * 100))), dice or t["dice"]
        t.setdefault("base", (ahora, hecho))
        t0, h0 = t["base"]
        if ahora - t0 > 6 and hecho > h0 + 0.02:
            s = (ahora - t0) * (1 - hecho) / (hecho - h0)
            t["falta"] = "Falta menos de un minuto." if s < 55 else f"Falta{'n' if s >= 90 else ''} como {round(s / 60)} minuto{'s' if s >= 90 else ''}."
        if ahora - t.get("dicho", 0) > 0.25:
            t["dicho"] = ahora
            self.di("m_avance", **self.estado())

    # ------------------------------------------------------------ la cola
    def poner(self, tipo: str, id_: str, titulo: str, hace, **mas) -> dict:
        with self.cerrojo:
            for t in [*self.cola, *([self.actual] if self.actual else [])]:
                if id_ and t["tipo"] == tipo and t["id"] == id_ and not t["cancelar"]:
                    return t
            t = {"n": uuid.uuid4().hex[:8], "tipo": tipo, "id": id_, "titulo": titulo, "hace": hace, "avance": 0, "falta": "", "dice": "", "cancelar": False, **mas}
            self.cola.append(t)
            self.s.trabajos += 1
            if not self.hilo:
                self.hilo = threading.Thread(target=self._corre, name="bark-medios", daemon=True)
                self.hilo.start()
        return t

    def cancelar(self, n: str = "") -> None:
        with self.cerrojo:
            for t in [*self.cola, *([self.actual] if self.actual else [])]:
                if not n or n in (t["n"], t["id"]):
                    t["cancelar"] = True

    def _corre(self) -> None:
        from nucleo import cinta, fotos
        while True:
            with self.cerrojo:
                if not self.cola:
                    self.hilo = self.actual = None
                    return
                t = self.actual = self.cola.pop(0)
            falla, r = "", None
            try:
                self.avanza(t, 0)
                r = t["hace"](t)
            except Cancelado:
                falla = "Cancelado."
            except (Falla, cinta.NoSePuede, fotos.NoSePuede) as e:
                falla = str(e)
            except MemoryError:
                falla = "No alcanzó la memoria. Cierra otros programas e inténtalo otra vez."
            except Exception as e:  # noqa: BLE001 - la cola sigue con lo demás
                print(f"[MEDIOS] {t['tipo']}: {type(e).__name__}: {e}")
                falla = "Algo salió mal con ese archivo. El original sigue intacto."
            self.actual = None
            if t["id"] in Proyecto.vivos and t["tipo"] == "oir":
                p = Proyecto.vivos[t["id"]]
                p.d["falla"] = "" if falla == "Cancelado." else falla
                p.guardar()
            self.di("m_fin", tipo=t["tipo"], id=t["id"], falla=falla, r=r)
            try:
                if falla != "Cancelado." and not self.ventanas():
                    from nucleo import reloj
                    reloj.avisar_ahora(f"{falla} ({t['titulo']})" if falla else {"oir": f"Ya pasé a texto «{t['titulo']}».", "quemar": f"Tu video con subtítulos quedó en {(r or {}).get('lugar', 'Documentos › Bark')}.", "fotos": "Terminé con tus fotos.", "sacar": f"El audio de «{t['titulo']}» quedó en Documentos › Bark."}[t["tipo"]])
            except OSError as e:
                print(f"[MEDIOS] aviso: {e}")
            self.s.trabajos -= 1  # hasta aquí: sin ventanas ni trabajos, Bark se cierra

    # ------------------------------------------------------------ oír
    def oir(self, p: Proyecto) -> dict:
        from nucleo import transcriptor
        if not transcriptor.disponible():
            raise Falla(SIN_OIDO, "oido")
        if not os.path.isfile(p.d["ruta"]):
            raise Falla("Ya no encuentro ese archivo. ¿Lo moviste o lo borraste?")
        p.d["falla"] = ""
        return self.poner("oir", p.id, p.d["titulo"], lambda t: self._oye(t, p))

    def _trozos(self, t: dict, p: Proyecto):
        """(milisegundos que dura, trozos desde donde se quedó). Si Windows no conoce el formato, lo abre el navegador."""
        from nucleo import cinta
        desde = p.d["hecho"]
        try:
            s = cinta.Sonido(p.d["ruta"])
            return s.ms, s.trozos(desde)
        except cinta.NoSePuede as e:
            if "no tiene sonido" in str(e) or os.path.getsize(p.d["ruta"]) > 500_000_000:
                raise
            falla = e
        l = self.ventanas()
        if not l:
            raise falla
        while not self.pcm.empty():
            self.pcm.get_nowait()
        l[0].permitir(p.d["ruta"])
        l[0].avisar("m_pcm", n=t["n"], u=direccion_media(p.d["ruta"]))
        for _ in range(1200):
            self.avanza(t, 0, "Preparando el audio…")
            try:
                n, f, error = self.pcm.get(timeout=0.25)
            except queue.Empty:
                continue
            if n == t["n"]:
                break
        else:
            raise falla
        if error:
            raise Falla("Ese archivo no tiene sonido, o no conozco su formato.")
        x = np.fromfile(f, "<i2").astype(np.float32) / 32768
        os.unlink(f)
        return len(x) * 1000 // H.HZ, (x[i:i + H.HZ] for i in range(desde * H.HZ // 1000, len(x), H.HZ))

    def _oye(self, t: dict, p: Proyecto) -> None:
        d = p.d
        dura, trozos = self._trozos(t, p)
        d["dura"] = dura
        for ms, audio in H.cortar(trozos, d["hecho"] * H.HZ // 1000):
            self.avanza(t, ms / max(dura, 1), " ")
            d["palabras"] = [list(w) for w in H.coser([tuple(w) for w in d["palabras"]], H.oir(audio, ms))]
            d["hecho"] = ms + len(audio) * 1000 // H.HZ
            p.guardar()
            self.di("m_oido", id=p.id, hecho=d["hecho"], dura=dura, parrafos=p.parrafos())
        d.update(listo=True, hecho=max(dura, d["hecho"]), dura=max(dura, d["hecho"]))
        if d["sub"]:
            p.letreros()
        p.guardar()

    # ------------------------------------------------------------ el video con las letras puestas
    def quemar(self, p: Proyecto, capas: list[dict], archivo: Path, ancho: int, alto: int) -> dict:
        """`capas`: cuándo entra y sale cada dibujo, dónde va y en qué parte del archivo está su PNG. Los dibuja la misma página que los enseña."""
        if not os.path.isfile(p.d["ruta"]):
            raise Falla("Ya no encuentro ese video. ¿Lo moviste o lo borraste?")
        capas = sorted(({k: int(c[k]) for k in ("a", "z", "x", "y", "de", "n")} for c in capas), key=lambda c: c["a"])
        datos = archivo.read_bytes()
        return self.poner("quemar", p.id, p.d["titulo"], lambda t: self._quema(t, p, capas, datos, ancho, alto))

    def _quema(self, t: dict, p: Proyecto, capas: list[dict], datos: bytes, ancho: int, alto: int) -> dict:
        from PIL import Image
        from nucleo import cinta
        empiezan, lista = [c["a"] for c in capas], {}

        def dibuja(ms: int, y, uv) -> None:
            i = bisect.bisect_right(empiezan, ms) - 1
            if i < 0 or ms >= capas[i]["z"]:
                return
            c = capas[i]
            if i not in lista:
                lista.clear()
                im = Image.open(io.BytesIO(datos[c["de"]:c["de"] + c["n"]])).convert("RGBA")
                e = y.shape[1] / ancho
                if abs(e - 1) > 0.01:
                    im = im.resize((max(1, round(im.width * e)), max(1, round(im.height * e))), Image.BILINEAR)
                lista[i] = cinta.preparar_capa(np.asarray(im), round(c["x"] * e), round(c["y"] * y.shape[0] / alto), y.shape[1], y.shape[0])
            cinta.poner_capa(lista[i], y, uv)

        f, temporal = tempfile.mkstemp(".mp4", "bark_video_")
        os.close(f)
        dura = max(p.d["dura"], 1)

        def avance(ms: int) -> bool:
            self.avanza(t, ms / dura)
            return True

        try:
            cinta.copiar_con(p.d["ruta"], temporal, dibuja, avance)
            r = self.s.archivos.copia(Path(temporal), limpio(p.d["titulo"] + " con subtítulos.mp4"))
        finally:
            try:
                os.unlink(temporal)
            except OSError:
                pass
        p.d["hecho_video"] = r["uri"]
        p.guardar()
        for v in self.ventanas():
            v.permitir(r["uri"])
        return r | {"u": direccion_media(r["uri"])}

    # ------------------------------------------------------------ solo el sonido de un video
    def sacar(self, ruta: str) -> dict:
        from nucleo import cinta

        def hace(t: dict) -> dict:
            f, temporal = tempfile.mkstemp(".m4a", "bark_audio_")
            os.close(f)
            try:
                dura = max(1, cinta.Lector(ruta).ms)

                def avance(ms: int) -> bool:
                    self.avanza(t, ms / dura)
                    return True

                cinta.sacar_audio(ruta, temporal, avance)
                return self.s.archivos.copia(Path(temporal), limpio(os.path.splitext(os.path.basename(ruta))[0] + ".m4a"))
            finally:
                try:
                    os.unlink(temporal)
                except OSError:
                    pass
        return self.poner("sacar", "", os.path.splitext(os.path.basename(ruta))[0], hace)

    # ------------------------------------------------------------ fotos
    def fotos(self, lista: list[str], pedido: dict) -> dict:
        def hace(t: dict) -> list[dict]:
            from nucleo import fotos as F
            r = []
            for i, ruta in enumerate(lista):
                self.avanza(t, i / len(lista), f"{i + 1} de {len(lista)}")
                n = os.path.basename(ruta)
                try:
                    x = F.hacer(ruta, **pedido)
                    f, temporal = tempfile.mkstemp("." + x["ext"], "bark_foto_")
                    with os.fdopen(f, "wb") as a:
                        a.write(x.pop("datos"))
                    fondo = pedido.get("fondo")
                    cola = (" sin fondo" if fondo == "" and not pedido.get("otra") else " con otro fondo") if fondo is not None or pedido.get("otra") else " ligera" if pedido.get("bajar") or pedido.get("tope") else ""
                    try:
                        g = self.s.archivos.copia(Path(temporal), limpio(os.path.splitext(n)[0] + cola + "." + x["ext"]))
                    finally:
                        os.unlink(temporal)
                    for v in self.ventanas():
                        v.permitir(g["uri"])
                    r.append({"de": n, **x, **g, "peso": os.path.getsize(g["uri"]), "u": direccion_media(g["uri"])})
                except F.NoSePuede as e:
                    r.append({"de": n, "falla": str(e)})
                self.di("m_foto", va=r[-1], i=i)
            return r
        return self.poner("fotos", "", f"{len(lista)} fotos" if len(lista) > 1 else os.path.basename(lista[0]), hace)

    # ------------------------------------------------------------ grabar
    def grabar(self) -> None:
        if self.grabando:
            return
        try:
            import sounddevice as sd
        except Exception as e:  # noqa: BLE001
            raise Falla("No pude usar el micrófono.") from e
        p = Proyecto.nuevo("", False, titulo=time.strftime("Grabación %d-%m-%Y %H.%M"))
        p.d["ruta"] = str(p.carpeta / "grabacion.wav")
        g = {"p": p, "cola": queue.Queue(), "desde": time.time(), "nivel": 0.0}
        try:
            hz = 16000
            try:
                g["mic"] = sd.RawInputStream(samplerate=hz, channels=1, dtype="int16", blocksize=1600, callback=lambda x, *_: g["cola"].put(bytes(x)))
            except Exception:  # noqa: BLE001 - hay micrófonos que solo dan su propia frecuencia
                hz = int(sd.query_devices(kind="input")["default_samplerate"])
                g["mic"] = sd.RawInputStream(samplerate=hz, channels=1, dtype="int16", blocksize=hz // 10, callback=lambda x, *_: g["cola"].put(bytes(x)))
            g["mic"].start()
        except Exception as e:  # noqa: BLE001
            p.borrar()
            raise Falla("No pude usar el micrófono. Revisa que esté conectado y que Windows lo permita.") from e
        g["hz"] = hz
        self.grabando = g
        self.s.trabajos += 1
        g["hilo"] = threading.Thread(target=self._graba, args=(g,), daemon=True)
        g["hilo"].start()

    def _graba(self, g: dict) -> None:
        with wave.open(g["p"].d["ruta"], "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(g["hz"])
            n = 0
            while (x := g["cola"].get()) is not None:
                w.writeframes(x)
                n += 1
                if n % 2 == 0:
                    nivel = float(np.abs(np.frombuffer(x, np.int16)).max(initial=0)) / 32768
                    self.di("m_nivel", s=int(time.time() - g["desde"]), nivel=round(min(1, nivel * 2.5), 3))

    def parar_grabacion(self, pasar: bool = True) -> dict | None:
        g, self.grabando = self.grabando, None
        if not g:
            return None
        g["mic"].stop()
        g["mic"].close()
        g["cola"].put(None)
        g["hilo"].join(10)
        self.s.trabajos -= 1
        g["p"].d["dura"] = int((time.time() - g["desde"]) * 1000)
        g["p"].guardar()
        if pasar:
            try:
                self.oir(g["p"])
            except Falla:
                pass  # la grabación ya está guardada; la página ofrece bajar el oído
        return g["p"].corto()


# ------------------------------------------------------------ lo último que llegó a la PC
def recientes(tipos: tuple[str, ...], tope: int = 300) -> list:
    from nucleo import limpieza
    propia = os.path.normcase(str(rutas.documentos()))
    l = [c for c in limpieza.recorrer(limpieza.carpetas().values()) if c.ext in tipos and not os.path.normcase(c.ruta).startswith(propia)]
    return sorted(l, key=lambda c: -c.fecha)[:tope]


def _rutas(v, d: dict) -> list[str]:
    l = [str(x) for x in d.get("rutas") or []]
    if not l or any(not v.puede(x) for x in l):
        raise Falla("Vuelve a elegir el archivo.")
    return l


def poner(s) -> None:
    hace = lambda nombre: lambda f: s.manejadores.setdefault(nombre, f) and f
    t = s.medios = Taller(s)

    @hace("m:inicio")
    def inicio(v, d, _):
        from nucleo import transcriptor
        return {"lista": [p.corto() for p in Proyecto.todos()[:60]], "oido": transcriptor.disponible(), "trabajo": t.estado(), "graba": int(time.time() - t.grabando["desde"]) if t.grabando else None}

    @hace("m:oido")
    def oido(v, d, parte):
        from nucleo import descargas, transcriptor
        from nucleo.proveedores import requests
        try:
            descargas.descargar_paquete(next(p for p in descargas.paquetes_sin_internet() if p.carpeta == "escucha"), parte)
        except (OSError, requests.RequestException, ValueError, RuntimeError) as e:
            raise Falla("No se pudo bajar. Revisa tu internet y el espacio en el disco.") from e
        if not transcriptor.disponible():
            raise Falla("Se bajó, pero falta ONNX Runtime. Vuelve a correr el instalador de Bark.")
        return {}

    @hace("m:elige")
    def elige(v, d, _):
        que = d.get("que")
        l = dialogos.elegir(["image/*"] if que == "foto" else ["video/*"] if que == "video" else ["audio/*", "video/*"], que == "foto")
        for r in l:
            v.permitir(r)
        return {"rutas": l}

    @hace("m:soltado")
    def soltado(v, d, _):
        """Lo que se arrastra a la ventana llega sin su lugar en el disco: se guarda una copia en Bark."""
        f = s.archivos.de(str(d["id"]))
        nombre = limpio(str(d.get("nombre") or "archivo"))
        destino = Path(tempfile.mkdtemp(prefix="bark_medios_")) / nombre
        shutil.move(str(f), destino)
        v.permitir(destino)
        return {"rutas": [str(destino)]}

    @hace("m:fichas")
    def fichas(v, d, _):
        return {"l": [{"ruta": r, "nombre": os.path.basename(r), "peso": os.path.getsize(r), "u": direccion_media(r)} for r in _rutas(v, d)]}

    @hace("m:oye")
    def oye(v, d, _):
        if d.get("id"):
            p = Proyecto.abrir(d["id"])
        else:
            r = _rutas(v, d)[0]
            p = Proyecto.nuevo(r, r.lower().endswith(VIDEO), bool(d.get("sub")))
            if "bark_medios_" in r:
                destino = p.carpeta / ("original" + os.path.splitext(r)[1])
                shutil.move(r, destino)
                p.d["ruta"] = str(destino)
                p.guardar()
        try:
            t.oir(p)
        except Falla as e:
            if e.tipo != "oido":
                p.d["falla"] = str(e)
        return p.corto()

    @hace("m:pcm")
    def pcm(v, d, _):
        t.pcm.put((str(d.get("n")), "" if d.get("falla") else str(s.archivos.de(str(d["id"]))), d.get("falla")))

    @hace("m:ver")
    def ver(v, d, _):
        p = Proyecto.abrir(d["id"])
        if d.get("sub") and not p.d["sub"]:
            p.d["sub"] = True
            p.guardar()
        hay = os.path.isfile(p.d["ruta"])
        if hay:
            v.permitir(p.d["ruta"])
        hecho = p.d.get("hecho_video")
        if hecho and os.path.isfile(hecho):
            v.permitir(hecho)
        else:
            hecho = ""
        return {**p.corto(), "u": direccion_media(p.d["ruta"]) if hay else "", "parrafos": p.parrafos(), "letreros": p.letreros() if p.d["sub"] else [], "estilo": p.d["estilo"], "parado": p.d["parado"], "hecho_video": hecho,
                "trabaja": next(({k: x[k] for k in ("n", "tipo", "avance", "falta")} for x in [t.actual, *t.cola] if x and x["id"] == p.id), None)}

    @hace("m:fija")
    def fija(v, d, _):
        p = Proyecto.abrir(d["id"])
        limpia = lambda l: [{"a": max(0, int(b["a"])), "z": max(1, int(b["z"])), "t": str(b["t"])[:4000], "p": [int(x) for x in b.get("p") or []]} for b in l if str(b["t"]).strip()]
        if "titulo" in d:
            p.d["titulo"] = limpio(str(d["titulo"]))[:80] or p.d["titulo"]
        if "parrafos" in d and p.d["listo"]:
            p.d["parrafos"] = limpia(d["parrafos"])
        if "letreros" in d and p.d["listo"]:
            p.d["letreros"] = sorted(limpia(d["letreros"]), key=lambda b: b["a"])
        if "parado" in d and bool(d["parado"]) != p.d["parado"]:
            p.d["parado"] = bool(d["parado"])
            if p.d["letreros"] is not None and not d.get("letreros"):
                p.d["letreros"] = p.partir()
        if "estilo" in d:
            e, antes = d["estilo"], H.medida(p.d["estilo"]["modelo"], p.d["parado"])
            p.d["estilo"] = {"modelo": e["modelo"] if e.get("modelo") in MODELOS else "clasico", "altura": max(0, min(100, int(e.get("altura", 84)))), "tamano": max(60, min(160, int(e.get("tamano", 100))))}
            if H.medida(p.d["estilo"]["modelo"], p.d["parado"]) != antes and p.d["letreros"]:  # con lo que ya corregiste
                p.d["letreros"] = p.partir(p.d["letreros"])
        if d.get("de_nuevo"):
            p.d["letreros"] = p.partir()
        p.guardar()
        return {"letreros": p.letreros() if p.d["sub"] else [], "parrafos": p.parrafos(), "titulo": p.d["titulo"], "estilo": p.d["estilo"]}

    @hace("m:cancela")
    def cancela(v, d, _):
        t.cancelar(str(d.get("n") or d.get("id") or ""))

    @hace("m:borra")
    def borra(v, d, _):
        p = Proyecto.abrir(d["id"])
        t.cancelar(p.id)
        for _i in range(40):
            if not t.actual or t.actual["id"] != p.id:
                break
            time.sleep(0.1)
        p.borrar()

    @hace("m:guarda")
    def guarda(v, d, _):
        p, como = Proyecto.abrir(d["id"]), d.get("como")
        titulo = p.d["titulo"]
        if como == "audio" and p.es_grabacion():
            return s.archivos.copia(Path(p.d["ruta"]), titulo + os.path.splitext(p.d["ruta"])[1])
        if como in ("srt", "vtt"):
            l = p.letreros() or p.partir()
            ext, datos = como, (H.srt(l) if como == "srt" else H.vtt(l)).encode("utf-8-sig" if como == "srt" else "utf-8")
        elif como == "minutos":
            ext, titulo, datos = "txt", titulo + " (con minutos)", "\r\n\r\n".join(f"[{H.minuto(b['a'])}] {b['t']}" for b in p.parrafos()).encode("utf-8-sig")
        elif como == "word":
            import docx
            w = docx.Document()
            w.add_heading(titulo, 0)
            for b in p.parrafos():
                w.add_paragraph(b["t"])
            m = io.BytesIO()
            w.save(m)
            ext, datos = "docx", m.getvalue()
        else:
            ext, datos = "txt", p.texto().replace("\n", "\r\n").encode("utf-8-sig")
        f, temporal = tempfile.mkstemp("." + ext, "bark_")
        try:
            with os.fdopen(f, "wb") as a:
                a.write(datos)
            return s.archivos.copia(Path(temporal), limpio(f"{titulo}.{ext}"))
        finally:
            os.unlink(temporal)

    @hace("m:quema")
    def quema(v, d, _):
        p, f = Proyecto.abrir(d["id"]), s.archivos.de(str(d["archivo"]))
        try:
            return {"n": t.quemar(p, d["capas"], f, max(2, int(d["ancho"])), max(2, int(d["alto"])))["n"]}
        finally:
            f.unlink(missing_ok=True)

    @hace("m:saca")
    def saca(v, d, _):
        r = Proyecto.abrir(d["id"]).d["ruta"] if d.get("id") else _rutas(v, d)[0]
        if not os.path.isfile(r):
            raise Falla("Ya no encuentro ese video. ¿Lo moviste o lo borraste?")
        return {"n": t.sacar(r)["n"]}

    @hace("m:fotos")
    def fotos(v, d, _):
        x, pedido = d.get("pedido") or {}, {}
        if x.get("formato") in ("JPG", "PNG", "WEBP"):
            pedido["formato"] = x["formato"]
        if x.get("fondo") is not None:
            if not re.fullmatch(r"|difuminado|#[0-9A-Fa-f]{6}", str(x["fondo"])):
                raise Falla("No conozco ese color.")
            pedido["fondo"] = x["fondo"]
        if x.get("otra"):
            if not v.puede(x["otra"]):
                raise Falla("Vuelve a elegir la foto de atrás.")
            pedido["otra"] = x["otra"]
        pedido.update(bajar=bool(x.get("bajar")), tope=max(0, int(x.get("tope") or 0)), lado=max(0, int(x.get("lado") or 0)), sin_lugar=bool(x.get("sin_lugar")))
        return {"n": t.fotos(_rutas(v, d), pedido)["n"]}

    @hace("m:carpeta")
    def carpeta(v, d, _):
        r = str(d.get("ruta") or "")
        if not v.puede(r) and Path(r).parent != rutas.documentos():
            raise Falla("Ese archivo ya no está.")
        dialogos.mostrar_en_carpeta(r)

    @hace("m:graba")
    def graba(v, d, _):
        t.grabar()

    @hace("m:para")
    def para(v, d, _):
        return t.parar_grabacion() or {}

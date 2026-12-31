"""Lo que la página del editor le pide a la PC. Los nombres son los mismos que usa en Android (documentos/DocumentosActivity.kt)."""

from __future__ import annotations

import re
import shutil
import threading
import time
from pathlib import Path

from escritorio import dialogos, ia_texto, rutas, ventana
from escritorio.archivero import Falla, limpio
from escritorio.servidor import Servidor, Ventana, direccion_media


def poner(s: Servidor) -> None:
    A = s.archivos
    M = s.manejadores

    def hace(nombre):
        def deco(f):
            M[nombre] = f
            return f
        return deco

    def permitido(v: Ventana, ruta: str) -> str:
        """La página solo toca archivos que la persona eligió o que Bark guardó."""
        if not ruta or not (v.puede(ruta) or A.es_conocido(ruta)):
            raise Falla("Ese archivo no lo abriste aquí. Ábrelo otra vez.")
        return ruta

    # ------------------------------------------------------------ archivos
    @hace("inicio")
    def inicio(v, d, _):
        return {"recientes": A.recientes(), "borrador": A.hay_borrador(), "ia": ia_texto.datos()}

    @hace("ia?")
    def ia_datos(v, d, _):
        return {"ia": ia_texto.datos()}

    @hace("reciente")
    def reciente(v, d, _):
        ruta = permitido(v, d.get("uri", ""))
        r = A.traer(ruta)
        v.permitir(ruta)
        A.recordar(ruta)
        return r

    @hace("elegir")
    def elegir(v, d, _):
        elegidos = dialogos.elegir(d.get("mimes"), bool(d.get("varios")))
        if not elegidos:
            return {"error": "", "tipo": "cancelado"}
        lista = []
        for ruta in elegidos[:60]:
            lista.append(A.traer(ruta))
            v.permitir(ruta)
            if d.get("documento"):
                A.recordar(ruta)
        return {"l": lista}

    @hace("guardar")
    def guardar(v, d, _):
        origen, modo = A.de(d.get("id", "")), d.get("modo")
        if modo == "original":
            r = A.original(permitido(v, d.get("uri", "")), origen)
        elif modo == "como":
            destino = dialogos.guardar_como(d.get("nombre") or "Documento", str(rutas.documentos()))
            if not destino:
                return {"error": "", "tipo": "cancelado"}
            r = A.en(destino, origen)
        else:
            antes = d.get("uri") or ""
            r = A.copia(origen, d.get("nombre") or "Documento", permitido(v, antes) if antes else "")
        v.permitir(r["uri"])
        try:
            origen.unlink()  # ya quedó en su lugar: no se guarda dos veces en el disco
        except OSError:
            pass
        return r

    @hace("pega")
    def pega(v, d, _):
        """Lo que no cambió de un archivo enorme se copia de su copia de trabajo, sin pasar por la página."""
        with open(A.de(d["de"]), "rb") as viejo, open(A.de(d["id"]), "r+b") as nuevo:
            for en, desde, falta in d["partes"]:
                viejo.seek(desde)
                nuevo.seek(en)
                while falta > 0:
                    trozo = viejo.read(min(1 << 22, falta))
                    if not trozo:
                        raise Falla("El archivo de trabajo está incompleto. Guarda una copia y vuelve a abrirlo.")
                    nuevo.write(trozo)
                    falta -= len(trozo)

    @hace("borrador")
    def borrador(v, d, _):
        A.borrador(A.de(d["id"]), str(d.get("nombre") or "Documento"), str(d.get("ext") or ""))

    M["recuperar"] = lambda v, d, _: A.recuperar()
    M["versiones"] = lambda v, d, _: {"l": A.versiones(d.get("uri", ""))}
    M["version"] = lambda v, d, _: A.version(d.get("uri", ""), d.get("n", ""))
    M["guardado"] = lambda v, d, _: A.guardado(str(d.get("k", "")), d.get("v"), "v" in d)
    M["decir:tirarBorrador"] = lambda v, d, _: A.tirar_borrador()

    @hace("mostrar")
    def mostrar(v, d, _):
        dialogos.mostrar_en_carpeta(permitido(v, d.get("uri", "")))

    @hace("con_windows")
    def con_windows(v, d, _):
        dialogos.abrir_con_windows(permitido(v, d.get("uri", "")))

    @hace("otra_ventana")
    def otra_ventana(v, d, _):
        if d.get("uri"):
            s.abrir_archivo(permitido(v, d["uri"]))
        else:
            s.ventana().avisar("inicio")

    @hace("presenta")
    def presenta(v, d, _):
        """Pone la ventana a tapar toda la pantalla y la regresa a como estaba. Mientras, Bark no saca avisos."""
        from nucleo import mirada, pantalla
        antes = getattr(v, "presenta", None)
        if d.get("si") and not antes:
            if getattr(s, "encima", None):
                s.encima.esconder()
            titulo, hwnd, fin = str(d.get("titulo") or "?")[:60], 0, time.monotonic() + 2
            while not hwnd and mirada.ES_WINDOWS and time.monotonic() < fin:  # el título nuevo tarda un momento en llegar a la ventana
                hwnd = mirada.buscar_ventana(titulo, exacto=True) or time.sleep(0.03) or 0
            if not hwnd:
                return {"bien": False}
            como = mirada.presentar(hwnd)
            if not como:
                mirada.sobre_todo(hwnd, True)  # la pone completa el navegador; aquí solo se cuida que nada la tape
            v.presenta = (hwnd, como)
            pantalla.presentando(hwnd)
            return {"bien": bool(como)}
        if not d.get("si"):
            pantalla.presentando(0)
            if antes:
                v.presenta = None
                mirada.volver(*antes) if antes[1] else mirada.sobre_todo(antes[0], False)
        return {"bien": bool(d.get("si"))}

    @hace("medio")
    def medio(v, d, _):
        return {"url": direccion_media(permitido(v, d.get("uri", "")))}

    @hace("extraer")
    def extraer(v, d, _):
        """Saca un ZIP en Documentos › Bark, sin dejar que un nombre raro escriba en otra parte."""
        import zipfile
        carpeta = rutas.documentos() / limpio(Path(str(d.get("nombre") or "Archivos")).stem or "Archivos").rstrip(".")
        base, k = carpeta, 1
        while carpeta.exists():
            carpeta, k = base.with_name(f"{base.name} ({k})"), k + 1
        n = peso = 0
        try:
            with zipfile.ZipFile(A.de(d.get("id", ""))) as z:
                lista = [i for i in z.infolist() if not i.is_dir()]
                cabe = shutil.disk_usage(carpeta.parent).free - 500_000_000
                if sum(i.file_size for i in lista) > cabe:
                    raise Falla("Lo que trae adentro no cabe en tu disco. Libera espacio y vuelve a intentar.")
                for i in lista:
                    partes = [limpio(x) for x in re.split(r"[\\/]", i.filename) if x not in ("", ".", "..")]
                    if not partes:
                        continue
                    destino = carpeta.joinpath(*partes)
                    destino.parent.mkdir(parents=True, exist_ok=True)
                    with z.open(i) as entra, open(destino, "wb") as sale:
                        while trozo := entra.read(1 << 18):
                            peso += len(trozo)
                            if peso > cabe:  # un ZIP puede mentir sobre lo que pesa
                                raise Falla("Lo que trae adentro no cabe en tu disco. Libera espacio y vuelve a intentar.")
                            sale.write(trozo)
                    n += 1
        except RuntimeError:
            raise Falla("Este ZIP tiene contraseña. Ábrelo con el Explorador de Windows.") from None
        except (zipfile.BadZipFile, NotImplementedError, OSError):
            raise Falla("Este ZIP está dañado o usa un formato que no conozco.") from None
        v.permitir(carpeta)
        return {"n": n, "uri": str(carpeta), "lugar": f"Documentos › Bark › {carpeta.name}"}

    @hace("ver_pdf")
    def ver_pdf(v, d, _):
        destino = rutas.datos("compartir") / (limpio(d.get("nombre") or "Documento") + ".pdf")
        shutil.copyfile(A.de(d.get("id", "")), destino)
        dialogos.abrir_con_windows(str(destino))

    @hace("compartir")
    def compartir(v, d, _):
        """En la PC «compartir» deja el archivo listo para pegar en WhatsApp, un correo o una carpeta."""
        destino = rutas.datos("compartir") / (Path(d.get("nombre") or "Documento").name)
        shutil.copyfile(A.de(d.get("id", "")), destino)
        copiado = dialogos.copiar_archivo(str(destino))
        v.permitir(destino)
        v.avisar("compartido", copiado=copiado, uri=str(destino), nombre=destino.name)

    # ------------------------------------------------------------ PDF e impresión
    @hace("pdf")
    def pdf(v, d, _):
        clave, destino = A.nuevo()
        w, h = float(d.get("w") or 612), float(d.get("h") or 792)
        s.hojas[clave] = (f'<!doctype html><html lang="es"><meta charset="utf-8"><base href="/{s.clave}/ed/"><link rel="stylesheet" href="estilo.css">'
                          f"<style>@page{{size:{w}pt {h}pt;margin:0}}html,body{{margin:0;padding:0;background:#fff}}</style>{d.get('estilos') or ''}"
                          f'<body class="imprimiendo"><div id="impresion">{d.get("html") or ""}</div></body></html>')
        try:
            ventana.a_pdf(f"http://127.0.0.1:{s.puerto}/{s.clave}/ed/_p/{clave}", destino.with_suffix(".pdf"))
            destino.with_suffix(".pdf").replace(destino)
        except RuntimeError as error:
            raise Falla(str(error)) from None
        finally:
            s.hojas.pop(clave, None)
        return {"id": clave}

    # ------------------------------------------------------------ IA
    def con_cancelar(v):
        v.cancelar.clear()
        return {"cancelado": v.cancelar.is_set}

    @hace("ia")
    def ia(v, d, parte):
        crudo = A.de(d["pdf"]).read_bytes() if d.get("pdf") else None
        return {"texto": ia_texto.pedir(str(d.get("texto") or ""), en_json=bool(d.get("json")), pdf=crudo, parte=parte, **con_cancelar(v))}

    @hace("ia_texto")
    def ia_en_texto(v, d, parte):
        return {"texto": ia_texto.trabajar(str(d.get("accion")), str(d.get("texto") or ""), str(d.get("extra") or ""), str(d.get("antes") or ""), parte=parte, **con_cancelar(v))}

    @hace("ia_cual")
    def ia_cual(v, d, _):
        from nucleo import permisos
        permisos.guardar_preferencia("editor_ia", "externa" if d.get("externa") else "local")
        return {"ia": ia_texto.datos()}

    @hace("cancelar")
    def cancelar(v, d, _):
        v.cancelar.set()

    @hace("wiki")
    def wiki(v, d, _):
        from escritorio.enciclopedia import articulo
        return articulo(str(d.get("tema") or ""))

    # ------------------------------------------------------------ voz
    @hace("leer")
    def leer(v, d, _):
        from nucleo import audio_vivo, voz_local
        import time
        inicio_ = time.monotonic()
        try:
            voz_local.hablar_local(str(d.get("texto") or "")[:1500], literal=True)
        except Exception as error:
            raise Falla("No pude usar mi voz. Instálala con «python descargar_modelo.py --sin-internet».") from error
        return {"bien": not audio_vivo.interrumpido_desde(inicio_)}

    @hace("decir:callar")
    def callar(v, d, _):
        from nucleo import voz_local
        voz_local.detener_voz()

    @hace("voz")
    def voz(v, d, _):
        from escritorio.dictado import una_frase
        return {"texto": una_frase(lambda e: v.avisar("oyendo", estado=e))}

    @hace("decir:decir")
    def decir_(v, d, _):
        from nucleo import voz_local
        threading.Thread(target=lambda: voz_local.hablar_local(str(d.get("texto") or "")[:400]), daemon=True).start()

    # ------------------------------------------------------------ lo demás
    @hace("decir:documento")
    def documento(v, d, _):
        v.documento = str(d.get("nombre") or "") if d.get("hay") else ""

    for nada in ("listo", "lista", "bordes", "salir", "pantalla", "copiar"):
        M[f"decir:{nada}"] = lambda v, d, _: None

    @hace("ajustesIA")
    def ajustes(v, d, _):
        from escritorio.centro import abrir_pagina
        abrir_pagina(s, "ia")

    @hace("guia")
    def guia(v, d, _):
        from escritorio.centro import abrir_pagina
        abrir_pagina(s, "guia", tema=re.sub(r"[^\w áéíóúñ]", "", str(d.get("tema") or ""))[:60])

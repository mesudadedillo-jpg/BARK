"""Trae un artículo completo de Wikipedia en español. Solo sale el tema que la persona escribió."""

from __future__ import annotations

import time

import requests

from escritorio.archivero import Falla
from nucleo.proveedores import _sesion_red


def articulo(tema: str, otra: bool = True) -> dict:
    try:
        r = _sesion_red().get("https://es.wikipedia.org/w/api.php", timeout=(8, 15), headers={"User-Agent": "BarkPC/1.0"}, params={
            "action": "query", "format": "json", "formatversion": 2, "redirects": 1, "generator": "search", "gsrlimit": 1, "gsrsearch": tema[:200],
            "prop": "extracts|info|description", "explaintext": 1, "exlimit": 1, "inprop": "url"})
        if r.status_code != 200:
            raise Falla("Wikipedia no respondió. Intenta en un momento.", "red")
        j = r.json()
    except requests.RequestException:
        raise Falla("Para eso necesito internet. También puedes usar una plantilla.", "red") from None
    except ValueError:
        raise Falla("Wikipedia no respondió. Intenta en un momento.", "red") from None
    if "query" not in j and ("error" in j or "warnings" in j):
        if not otra:
            raise Falla("Wikipedia no respondió. Intenta en un momento.", "red")
        time.sleep(1.2)
        return articulo(tema, False)
    paginas = (j.get("query") or {}).get("pages") or []
    if not paginas:
        return {"texto": ""}
    p, d = paginas[0], paginas[0].get("description") or ""
    return {"titulo": p.get("title", ""), "descripcion": d[:1].upper() + d[1:], "texto": p.get("extract", ""), "url": p.get("fullurl", "")}

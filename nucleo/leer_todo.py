"""El texto de un archivo, sin abrir Office ni el editor: sirve para buscar dentro de tus documentos."""

from __future__ import annotations

import os
import re
import unicodedata
import zipfile
from html import unescape

TEXTO = (".txt", ".md", ".markdown", ".csv", ".tsv", ".json", ".html", ".htm", ".xml", ".log", ".srt", ".vtt", ".ini", ".cfg", ".yml", ".yaml", ".css", ".js", ".ts", ".py", ".java", ".kt", ".c", ".cpp", ".h", ".cs", ".php", ".sql", ".sh", ".ps1", ".bat", ".lua")
OFFICE = (".docx", ".docm", ".dotx", ".xlsx", ".xlsm", ".pptx", ".ppsx", ".pptm", ".odt", ".ods", ".odp")
TIPOS = (*TEXTO, *OFFICE, ".pdf", ".rtf")
TOPE = 60_000_000
_PARTES = re.compile(r"(?:word/(?:document|header\d*|footer\d*|footnotes|endnotes)|ppt/(?:slides|notesSlides)/[^/]+|xl/sharedStrings|xl/worksheets/[^/]+|content)\.xml$")


def _decodifica(b: bytes) -> str:
    if b[:2] in (b"\xff\xfe", b"\xfe\xff"):
        return b.decode("utf-16", "replace")
    try:
        return b.decode("utf-8-sig")
    except UnicodeDecodeError:
        return b.decode("cp1252", "replace")


def _de_xml(x: str, hoja: bool) -> str:
    if hoja:  # en Excel el texto vive aparte; de la hoja solo lo que trae escrito ahí mismo
        x = " ".join(re.findall(r"<t[ >][^<]*(?=</t>)", x))
    x = re.sub(r"</(?:\w+:)?(?:p|h|si|tr|table-row)>|<(?:\w+:)?(?:br|tab)\b[^>]*/>", "\n", x)
    return unescape(re.sub(r"<[^>]*>", "", x))


def texto_de(ruta: str, seguir=lambda: True) -> str:
    """Todo su texto. "" si no trae o no se puede leer: buscar no debe detenerse por un archivo dañado."""
    ext = os.path.splitext(ruta)[1].lower()
    try:
        if os.path.getsize(ruta) > TOPE:
            return ""
        if ext in OFFICE:
            r = []
            with zipfile.ZipFile(ruta) as z:
                total = 0
                for p in z.infolist():
                    if _PARTES.search(p.filename) and seguir():
                        total += p.file_size
                        if total > 300_000_000:  # una bomba ZIP, o algo que no vale la pena
                            break
                        r.append(_de_xml(z.read(p).decode("utf-8", "replace"), p.filename.startswith("xl/worksheets")))
            return "\n".join(r)
        if ext == ".pdf":
            try:
                from PyPDF2 import PdfReader
            except ImportError:
                from pypdf import PdfReader
            lector = PdfReader(ruta)
            if lector.is_encrypted and not lector.decrypt(""):
                return ""
            r = []
            for p in lector.pages:
                if not seguir():
                    break
                r.append(p.extract_text() or "")
            return "\n".join(r)
        with open(ruta, "rb") as f:
            t = _decodifica(f.read())
        if ext == ".rtf":
            t = re.sub(r"\\'([0-9a-fA-F]{2})", lambda m: bytes([int(m[1], 16)]).decode("cp1252", "replace"), t)
            return re.sub(r"\{\\\*[^{}]*\}|\\[a-z]+-?\d* ?|[{}]", "", t)
        return _de_xml(t, False) if ext in (".html", ".htm", ".xml") else t
    except Exception:  # noqa: BLE001 - dañado, abierto en otro programa o de otra cuenta
        return ""


def sencillo(t: str) -> str:
    return re.sub(r"\s+", " ", "".join(c for c in unicodedata.normalize("NFD", t.lower()) if not unicodedata.combining(c)))


def trozo(texto: str, q: str, ancho: int = 70) -> str | None:
    """La parte donde lo dice, con «…» a los lados. None si no lo dice. No distingue acentos ni mayúsculas."""
    corrido = re.sub(r"\s+", " ", unicodedata.normalize("NFC", texto))
    plano = "".join((unicodedata.normalize("NFD", c)[0] if unicodedata.normalize("NFD", c) else c) for c in corrido.lower()) if len(corrido.lower()) == len(corrido) else sencillo(corrido)
    i = plano.find(q)
    if i < 0:
        return None
    a, z = max(0, i - ancho), min(len(corrido), i + len(q) + ancho)
    return ("…" if a else "") + corrido[a:z].strip() + ("…" if z < len(corrido) else "")


def buscar(q: str, rutas: list[str], avance=lambda n, total, hallados: True, tope: int = 200) -> list[dict]:
    q, r = sencillo(q).strip(), []
    if not q:
        return r
    for n, ruta in enumerate(rutas):
        if not avance(n, len(rutas), len(r)) or len(r) >= tope:
            break
        t = trozo(texto_de(ruta), q)
        if t:
            r.append({"ruta": ruta, "trozo": t})
    return r

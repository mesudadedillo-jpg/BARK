#!/usr/bin/env python3
"""Prepara lo que se sube a un Release para que Bark se actualice desde la app.

    python3 publicar.py Bark-0.12.0.apk salida/ [codigo version]

Deja en la carpeta el APK con el nombre que la app espera y `bark.json`, que dice qué versión es y de qué trozos está hecha.
La app corta su propio APK con las mismas reglas (version/Trozos.kt) y baja solo los trozos que no tiene.
El Release se llama v<version>. No necesita ni guarda la llave de firma: el APK ya debe venir firmado con la de siempre.
"""
import base64, hashlib, json, mmap, os, re, shutil, subprocess, sys

MINIMO, MAXIMO, MARCA, HUELLA = 16 * 1024, 512 * 1024, b"\x5a\xc3", 12


def trozos(b):
    n, i = len(b), 0
    while i < n:
        tope = min(n, i + MAXIMO)
        j = b.find(MARCA, i + MINIMO - 2, tope)
        f = j + 2 if j >= 0 else tope
        yield i, f - i
        i = f


def aviso(apk, codigo, version, novedades):
    with open(apk, "rb") as f:
        b = mmap.mmap(f.fileno(), 0, access=mmap.ACCESS_READ)
    largos, huellas = [], bytearray()
    for i, n in trozos(b):
        largos.append(n)
        huellas += hashlib.sha256(b[i:i + n]).digest()[:HUELLA]
    return {"version": version, "codigo": codigo, "minimo": 28, "peso": len(b), "sha256": hashlib.sha256(b).hexdigest(),
            "novedades": novedades, "largos": largos, "huellas": base64.b64encode(bytes(huellas)).decode()}


def main():
    apk, salida = sys.argv[1:3]
    if len(sys.argv) > 4:
        codigo, version = int(sys.argv[3]), sys.argv[4]
    else:
        t = subprocess.run(["aapt2", "dump", "badging", apk], capture_output=True, text=True, check=True).stdout
        codigo, version = int(re.search(r"versionCode='(\d+)'", t)[1]), re.search(r"versionName='([^']+)'", t)[1]
    aqui = os.path.dirname(os.path.abspath(__file__))
    with open(os.path.join(aqui, "../app/src/main/assets/novedades.txt"), encoding="utf-8") as f:
        novedades = [x.strip() for x in f if x.strip() and not x.startswith("#")]
    os.makedirs(salida, exist_ok=True)
    a = aviso(apk, codigo, version, novedades)
    with open(os.path.join(salida, "bark.json"), "w", encoding="utf-8") as f:
        json.dump(a, f, ensure_ascii=False, separators=(",", ":"))
    d = os.path.join(salida, f"Bark-{version}.apk")
    if os.path.abspath(d) != os.path.abspath(apk):
        shutil.copyfile(apk, d)
    print(f"Bark {version} ({codigo}): {a['peso'] / 1e6:.1f} MB en {len(a['largos'])} trozos, bark.json de {os.path.getsize(os.path.join(salida, 'bark.json')) / 1000:.0f} KB")


if __name__ == "__main__":
    main()

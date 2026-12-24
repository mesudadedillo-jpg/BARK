#!/usr/bin/env python3
"""Baja lo que Bark necesita para compilarse en Android y lo deja en su lugar.

    python herramientas/preparar.py          # para el teléfono (arm64)
    python herramientas/preparar.py --emulador   # agrega x86_64 para el emulador

Solo usa la biblioteca estándar de Python. Cada archivo se comprueba con su SHA-256.
Los modelos (unos 270 MB) no se suben al repositorio.
"""
import hashlib, io, os, struct, sys, tarfile, urllib.request, zipfile

BASE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
CACHE = os.path.join(BASE, ".descargas")
APP = os.path.join(BASE, "app")
SHERPA = "https://github.com/k2-fsa/sherpa-onnx/releases/download"
LLAMA = "https://github.com/ggml-org/llama.cpp/releases/download/b13400/llama-b13400-bin-android-arm64.tar.gz"
ARCHIVOS = {
    "sherpa.aar": (f"{SHERPA}/v2.0.4/sherpa-onnx-static-link-onnxruntime-2.0.4.aar", "0a8a733aeec4da28f0a22375606ee1c7d8b9c7125babd707a9a0d4e3a3975087"),
    "oido.tar.bz2": (f"{SHERPA}/asr-models/sherpa-onnx-nemo-fast-conformer-ctc-es-1424-int8.tar.bz2", "75053ea480a95eb9df7831cf085e016dbde34fb99d017a85faec964bef395b6f"),
    "voz.tar.bz2": (f"{SHERPA}/tts-models/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2", "82fa96f91c4ef8abaae3a14a3f4153facf88bed821d1f7331cec2700f432c427"),
    "silero_vad.onnx": (f"{SHERPA}/asr-models/silero_vad.onnx", "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6"),
    "llama.tar.gz": (LLAMA, "c89450dce58d9a96fe699a653e6d0ec0371882e0d802331925a49268b4b76ece"),
}
OIDO = ("model.int8.onnx", "tokens.txt")
VOZ = ("duration_predictor.int8.onnx", "text_encoder.int8.onnx", "vector_estimator.int8.onnx", "vocoder.int8.onnx",
       "tts.json", "unicode_indexer.bin", "voice.bin", "LICENSE")
LIBS = ("libggml-base.so", "libggml.so", "libllama-common.so", "libllama-server-impl.so", "libllama.so", "libmtmd.so")


def bajar(nombre: str) -> str:
    url, sha = ARCHIVOS[nombre]
    ruta = os.path.join(CACHE, nombre)
    if not (os.path.isfile(ruta) and huella(ruta) == sha):
        print(f"Bajando {url.rsplit('/', 1)[1]}…", flush=True)
        os.makedirs(CACHE, exist_ok=True)
        with urllib.request.urlopen(url) as r, open(ruta + ".parte", "wb") as f:
            while bloque := r.read(1 << 20):
                f.write(bloque)
        if huella(ruta + ".parte") != sha:
            sys.exit(f"{nombre} no coincide con su SHA-256: no se usa.")
        os.replace(ruta + ".parte", ruta)
    return ruta


def huella(ruta: str) -> str:
    h = hashlib.sha256()
    with open(ruta, "rb") as f:
        while bloque := f.read(1 << 20):
            h.update(bloque)
    return h.hexdigest()


def guardar(ruta: str, datos: bytes) -> None:
    os.makedirs(os.path.dirname(ruta), exist_ok=True)
    with open(ruta, "wb") as f:
        f.write(datos)


def adelgazar(elf: bytes) -> bytes:
    """Quita los símbolos de depuración de una librería .so de 64 bits (334 MB → 30 MB en total).

    Es lo que hace «strip», escrito aquí para que funcione igual en Windows sin instalar el NDK.
    Conserva las secciones que el teléfono carga y rehace la tabla de secciones.
    """
    assert elf[:5] == b"\x7fELF\x02", "no es un ELF de 64 bits"
    sh_en, n, nombres = struct.unpack_from("<Q", elf, 40)[0], *struct.unpack_from("<HH", elf, 60)
    sec = [list(struct.unpack_from("<IIQQQQIIQQ", elf, sh_en + i * 64)) for i in range(n)]
    tabla = sec[nombres]
    def nombre(s): a = tabla[4] + s[0]; return elf[a:elf.index(b"\0", a)]
    quedan = [i for i, s in enumerate(sec) if i == 0 or s[2] & 2]  # SHF_ALLOC
    fin = max([s[4] + (0 if s[1] == 8 else s[5]) for s in (sec[i] for i in quedan)])
    for i in range(struct.unpack_from("<H", elf, 56)[0]):  # los segmentos también se conservan enteros
        t, _, off, _, _, tam = struct.unpack_from("<IIQQQQ", elf, 64 + i * 56)
        fin = max(fin, off + tam) if t == 1 else fin
    nuevo = {v: k for k, v in enumerate(quedan)}
    textos, cabeceras = bytearray(b"\0"), []
    for i in quedan:
        s = list(sec[i]); nom = nombre(sec[i])
        s[0] = len(textos) if nom else 0
        if nom:
            textos += nom + b"\0"
        s[6] = nuevo.get(s[6], 0)
        if s[1] in (4, 9):  # REL/RELA: sh_info apunta a otra sección
            s[7] = nuevo.get(s[7], 0)
        cabeceras.append(s)
    propio = len(textos); textos += b".shstrtab\0"
    salida = bytearray(elf[:fin])
    cabeceras.append([propio, 3, 0, 0, len(salida), len(textos), 0, 0, 1, 0])
    salida += textos + b"\0" * (-len(textos + salida) % 8)
    struct.pack_into("<Q", salida, 40, len(salida))
    struct.pack_into("<HH", salida, 60, len(cabeceras), len(cabeceras) - 1)
    for s in cabeceras:
        salida += struct.pack("<IIQQQQIIQQ", *s)
    return bytes(salida)


def extraer(tar: str, elegidos, destino: str) -> None:
    faltan = set(elegidos)
    with tarfile.open(tar) as t:
        for m in t:
            b = os.path.basename(m.name)
            if m.isfile() and b in faltan and "test" not in m.name:
                guardar(os.path.join(destino, b), t.extractfile(m).read()); faltan.discard(b)
    if faltan:
        sys.exit(f"Faltan archivos en {tar}: {faltan}")


def main() -> None:
    assets, jni = os.path.join(APP, "src", "main", "assets"), os.path.join(APP, "src", "main", "jniLibs")
    extraer(bajar("oido.tar.bz2"), OIDO, os.path.join(assets, "modelos", "oido"))
    extraer(bajar("voz.tar.bz2"), VOZ, os.path.join(assets, "modelos", "voz"))
    with open(bajar("silero_vad.onnx"), "rb") as f:
        guardar(os.path.join(assets, "silero_vad.onnx"), f.read())
    abis = ["arm64-v8a"] + (["x86_64"] if "--emulador" in sys.argv else [])
    with zipfile.ZipFile(bajar("sherpa.aar")) as z:
        guardar(os.path.join(APP, "libs", "sherpa-onnx.jar"), z.read("classes.jar"))
        for abi in abis:
            for n in z.namelist():
                if n.startswith(f"jni/{abi}/") and n.endswith(".so"):
                    guardar(os.path.join(jni, abi, os.path.basename(n)), z.read(n))
    with tarfile.open(bajar("llama.tar.gz")) as t:
        for m in t:
            b = os.path.basename(m.name)
            if b in LIBS or b.startswith("libggml-cpu-"):
                guardar(os.path.join(jni, "arm64-v8a", b), adelgazar(t.extractfile(m).read()))
            elif b == "llama-server":  # Android solo deja ejecutar archivos lib*.so de la propia app
                guardar(os.path.join(jni, "arm64-v8a", "libllama-server.so"), adelgazar(t.extractfile(m).read()))
    print("Listo. Ya puedes compilar con Android Studio o con ./gradlew :app:assembleDebug")


if __name__ == "__main__":
    main()

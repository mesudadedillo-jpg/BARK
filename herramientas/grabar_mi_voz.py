"""Graba tu voz para que Bark hable como tú. Todo se queda en tu equipo.

    python herramientas/grabar_mi_voz.py                      muestra corta (10 frases, ~1 minuto) para clonar
    python herramientas/grabar_mi_voz.py --completo           las 100 frases para entrenar una voz Piper propia
    python herramientas/grabar_mi_voz.py --importar audio.wav usa una grabación que ya tienes (de 15 a 90 s)
    python herramientas/grabar_mi_voz.py --nombre mi_voz      nombre con el que aparecerá en Bark

Puedes parar cuando quieras: lo grabado se conserva y la próxima vez sigue donde te quedaste.
"""

from __future__ import annotations

import argparse
import json
import os
import sys
import time
import wave

import numpy as np

RAIZ = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, RAIZ)

from nucleo import transcriptor, voz_clonada  # noqa: E402

FRECUENCIA = 44100
CORTAS = 10


def frases() -> list[str]:
    with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "frases_voz.txt"), encoding="utf-8") as archivo:
        return [linea.strip() for linea in archivo if linea.strip() and not linea.startswith("#")]


def revisar(audio: np.ndarray, frecuencia: int, texto: str = "") -> list[str]:
    """Problemas de una toma (float32): volumen, saturación, ruido de fondo y si se leyó otra cosa."""
    problemas = []
    if len(audio) < frecuencia * 0.5:
        return ["quedó muy corta"]
    pico = float(np.abs(audio).max())
    bloque = frecuencia // 50
    niveles = np.sqrt(np.mean(audio[:len(audio) // bloque * bloque].reshape(-1, bloque) ** 2, axis=1)) + 1e-7
    voz, fondo = np.percentile(niveles, 90), np.percentile(niveles, 5)
    if pico >= 0.99:
        problemas.append("se satura: aléjate un poco o baja el volumen del micrófono")
    elif voz < 0.015:
        problemas.append("se oye muy bajito: acércate a un palmo del micrófono")
    if 20 * np.log10(voz / fondo) < 22:
        problemas.append("hay mucho ruido de fondo: apaga ventiladores y cierra la ventana")
    if texto and transcriptor.disponible():
        from nucleo.escuchar import remuestrear
        dicho = transcriptor.palabras(transcriptor.transcribir(remuestrear(audio, frecuencia)))
        esperado = transcriptor.palabras(texto)
        comunes = sum(1 for p in set(esperado) if p in dicho)
        if comunes < 0.6 * len(set(esperado)):
            problemas.append("no coincide con el texto: " + " ".join(dicho)[:80])
    return problemas


def recortar(audio: np.ndarray, frecuencia: int) -> np.ndarray:
    activos = np.nonzero(np.abs(audio) > max(0.01, 0.03 * float(np.abs(audio).max())))[0]
    if not len(activos):
        return audio
    margen = int(0.15 * frecuencia)
    return audio[max(0, activos[0] - margen):activos[-1] + margen]


def guardar_wav(ruta: str, audio: np.ndarray, frecuencia: int) -> None:
    with wave.open(ruta, "wb") as archivo:
        archivo.setnchannels(1)
        archivo.setsampwidth(2)
        archivo.setframerate(frecuencia)
        archivo.writeframes((np.clip(audio, -1, 1) * 32767).astype(np.int16).tobytes())


def leer_wav(ruta: str) -> tuple[np.ndarray, int]:
    with wave.open(ruta, "rb") as archivo:
        if archivo.getsampwidth() != 2:
            raise ValueError("El WAV debe ser de 16 bits.")
        audio = np.frombuffer(archivo.readframes(archivo.getnframes()), dtype=np.int16).astype(np.float32) / 32768
        return audio.reshape(-1, archivo.getnchannels()).mean(1), archivo.getframerate()


def pedir_permiso(carpeta: str, nombre: str) -> bool:
    """Deja constancia de quién es la voz. Lo contesta la persona, nunca Bark."""
    ruta = os.path.join(carpeta, "consentimiento.json")
    if voz_clonada.tiene_permiso(nombre):
        return True
    print("\nBark solo usa voces con permiso de su dueño: la tuya o la de alguien que te autorizó.")
    print("No sirve para voces de famosos, locutores ni programas comerciales.")
    dueno = input("¿De quién es esta voz? (nombre): ").strip()
    respuesta = input("¿Es tuya o esa persona aceptó que Bark la use? Escribe «sí» para continuar: ").strip().lower()
    if not dueno or respuesta not in {"si", "sí"}:
        print("Sin permiso no se guarda la voz.")
        return False
    with open(ruta, "w", encoding="utf-8") as archivo:
        json.dump({"dueno": dueno, "autorizo": True, "fecha": time.strftime("%Y-%m-%d")}, archivo, ensure_ascii=False)
    return True


def _grabar_toma() -> np.ndarray:
    import sounddevice as sd
    trozos = []
    with sd.InputStream(samplerate=FRECUENCIA, channels=1, dtype="float32", callback=lambda d, *_: trozos.append(d.copy())):
        input("   ● Grabando… lee la frase y presiona Enter al terminar. ")
    return np.concatenate(trozos).ravel() if trozos else np.zeros(0, dtype=np.float32)


def unir_muestra(carpeta: str, rutas: list[str]) -> float:
    """Junta las tomas en muestra.wav (lo que usa el clon). Devuelve su duración."""
    partes = []
    for ruta in rutas:
        audio, frecuencia = leer_wav(ruta)
        partes += [audio, np.zeros(int(0.3 * frecuencia), dtype=np.float32)]
    total = np.concatenate(partes)
    total = total / max(1e-6, float(np.abs(total).max())) * 0.9
    guardar_wav(os.path.join(carpeta, "muestra.wav"), total, frecuencia)
    return len(total) / frecuencia


def grabar(nombre: str, completo: bool) -> int:
    carpeta = voz_clonada.ruta_voz(nombre)
    tomas = os.path.join(carpeta, "wav")
    os.makedirs(tomas, exist_ok=True)
    if not pedir_permiso(carpeta, nombre):
        return 1
    lista = frases() if completo else frases()[:CORTAS]
    print("\nConsejos: cuarto en silencio, micrófono a un palmo, siempre a la misma distancia.")
    print("Habla con el tono que quieres que tenga Bark: la voz copia tu manera de hablar.")
    print("En cada frase: Enter para grabar · «s» y Enter para salir.\n")
    for numero, texto in enumerate(lista, 1):
        ruta = os.path.join(tomas, f"{numero:03d}.wav")
        while not os.path.isfile(ruta):
            print(f"[{numero}/{len(lista)}]  {texto}")
            if input("   Enter para empezar: ").strip().lower() == "s":
                return _terminar(carpeta, tomas, lista)
            audio = recortar(_grabar_toma(), FRECUENCIA)
            problemas = revisar(audio, FRECUENCIA, texto)
            if problemas:
                print("   Aviso: " + "; ".join(problemas))
                if input("   Enter para repetirla · «g» para guardarla así: ").strip().lower() != "g":
                    continue
            guardar_wav(ruta, audio, FRECUENCIA)
            print("   ✓ Guardada\n")
    return _terminar(carpeta, tomas, lista)


def _terminar(carpeta: str, tomas: str, lista: list[str]) -> int:
    hechas = [(n, t) for n, t in enumerate(lista, 1) if os.path.isfile(os.path.join(tomas, f"{n:03d}.wav"))]
    if not hechas:
        print("No quedó ninguna toma.")
        return 1
    with open(os.path.join(carpeta, "metadata.csv"), "w", encoding="utf-8") as archivo:
        archivo.writelines(f"{n:03d}.wav|{t}\n" for n, t in hechas)
    segundos = unir_muestra(carpeta, [os.path.join(tomas, f"{n:03d}.wav") for n, _ in hechas[:CORTAS]])
    print(f"\nListo: {len(hechas)} frases. La muestra dura {segundos:.0f} segundos y está en:\n  {carpeta}")
    print("Sigue docs/MI_VOZ.md para que Bark hable con ella.")
    return 0


def importar(nombre: str, origen: str) -> int:
    carpeta = voz_clonada.ruta_voz(nombre)
    os.makedirs(carpeta, exist_ok=True)
    if not pedir_permiso(carpeta, nombre):
        return 1
    try:
        audio, frecuencia = leer_wav(origen)
    except (wave.Error, EOFError):
        print("Ese archivo no es un WAV. Conviértelo primero (por ejemplo, con Audacity › Exportar como WAV).")
        return 1
    audio = recortar(audio, frecuencia)
    segundos = len(audio) / frecuencia
    if segundos < 10:
        print(f"Dura {segundos:.0f} s; hacen falta al menos 10, y mejor entre 30 y 60.")
        return 1
    for problema in revisar(audio, frecuencia):
        print("Aviso: " + problema)
    audio = audio[:frecuencia * 90]
    guardar_wav(os.path.join(carpeta, "muestra.wav"), audio / max(1e-6, float(np.abs(audio).max())) * 0.9, frecuencia)
    print(f"Listo: muestra de {min(90, segundos):.0f} s en {carpeta}. Sigue docs/MI_VOZ.md.")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--nombre", default="mi_voz")
    parser.add_argument("--completo", action="store_true")
    parser.add_argument("--importar", metavar="ARCHIVO.wav")
    args = parser.parse_args()
    try:
        return importar(args.nombre, args.importar) if args.importar else grabar(args.nombre, args.completo)
    except KeyboardInterrupt:
        print("\nPausado: lo grabado se conserva.")
        return 0


if __name__ == "__main__":
    sys.exit(main())

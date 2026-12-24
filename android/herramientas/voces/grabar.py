"""Graba con la voz 8 de Bark (Supertonic 3) todo lo de Guion.kt y lo junta en assets/clips.bin.

1. Corre la prueba GuionTest: deja la lista en app/build/guion.tsv (clave, texto, inglés).
2. python grabar.py guion.tsv MODELO_VOZ MODELO_DICTADO TEMPORAL ../../app/src/main/assets/clips.bin

Cada grabación se comprueba con el mismo dictado que lleva la app; si no dice lo que debe, se repite.
Pide numpy, soundfile y sherpa_onnx. Lo ya grabado en TEMPORAL no se repite.
"""
import hashlib, multiprocessing as mp, os, re, struct, sys, unicodedata
import numpy as np, soundfile as sf

HZ, VOZ, PASOS, INTENTOS = 22050, 7, 8, 5


def ruta(tmp, clave): return os.path.join(tmp, hashlib.sha1(clave.encode()).hexdigest()[:20] + ".wav")


def plano(t):
    t = unicodedata.normalize("NFD", t.lower()); t = "".join(c for c in t if unicodedata.category(c) != "Mn")
    return re.sub(r"[^a-z0-9]+", " ", t).strip()


def parecido(a, b):
    a, b = a.replace(" ", ""), b.replace(" ", "")
    if not a or not b: return 0.0
    p = list(range(len(b) + 1))
    for i, x in enumerate(a, 1):
        q = [i]
        for j, y in enumerate(b, 1): q.append(min(p[j] + 1, q[-1] + 1, p[j - 1] + (x != y)))
        p = q
    return 1 - p[-1] / max(len(a), len(b))


def recortar(s, hz, cola):
    """Quita el silencio de los lados: entre pedazos no debe haber huecos."""
    e = np.sqrt(np.convolve(s * s, np.ones(hz // 100) / (hz // 100), "same")); v = np.where(e > max(0.004, e.max() * 0.02))[0]
    if len(v) == 0: return s
    a, b = max(0, v[0] - hz // 100), min(len(s), v[-1] + int(hz * cola))
    s = s[a:b].copy(); n = min(hz // 100, len(s) // 4)
    s[:n] *= np.linspace(0, 1, n); m = min(int(hz * cola), len(s) // 3); s[-m:] *= np.linspace(1, 0, m)
    return s


def nivelar(s):
    e = np.sqrt(np.convolve(s * s, np.ones(2205) / 2205, "same")); r = np.sqrt(np.mean(e[e > e.max() * 0.3] ** 2))
    return np.clip(s * min(0.11 / max(r, 1e-4), 0.95 / max(1e-4, np.abs(s).max())), -1, 1)


def trabajar(a):
    lineas, voz, dictado, tmp = a
    import sherpa_onnx as so
    v = lambda n: os.path.join(voz, n)
    tts = so.OfflineTts(so.OfflineTtsConfig(model=so.OfflineTtsModelConfig(num_threads=1, supertonic=so.OfflineTtsSupertonicModelConfig(
        duration_predictor=v("duration_predictor.int8.onnx"), text_encoder=v("text_encoder.int8.onnx"), vector_estimator=v("vector_estimator.int8.onnx"),
        vocoder=v("vocoder.int8.onnx"), tts_json=v("tts.json"), unicode_indexer=v("unicode_indexer.bin"), voice_style=v("voice.bin")))))
    asr = so.OfflineRecognizer.from_nemo_ctc(model=os.path.join(dictado, "model.int8.onnx"), tokens=os.path.join(dictado, "tokens.txt"), num_threads=1)

    def decir(t, idioma):
        g = so.GenerationConfig(); g.sid, g.speed, g.num_steps, g.extra = VOZ, 1.0, PASOS, {"lang": idioma}
        r = tts.generate(t, g); return np.asarray(r.samples, np.float32), r.sample_rate

    def oir(s, hz):
        x = np.interp(np.arange(0, len(s), hz / 16000), np.arange(len(s)), np.convolve(s, np.hanning(7) / np.hanning(7).sum(), "same")).astype(np.float32)
        e = asr.create_stream(); e.accept_waveform(16000, np.concatenate([np.zeros(6400, np.float32), x, np.zeros(8000, np.float32)])); asr.decode_stream(e); return e.result.text

    malas = []
    for clave, texto, ingles in lineas:
        f = ruta(tmp, clave)
        if os.path.exists(f): continue
        cola = 0.09 if texto[-1] in ".?!" else 0.03; mejor = None
        for _ in range(INTENTOS):
            s, hz = decir(texto, "es"); s = nivelar(recortar(s, hz, cola if not ingles else 0.03))
            p = parecido(plano(texto), plano(oir(s, hz))); largo = len(s) / hz / (0.25 + len(texto) / 13)
            nota = p - max(0, largo - 1.5) * 0.3  # si dura mucho más de lo normal, inventó algo
            if mejor is None or nota > mejor[0]: mejor = (nota, s, hz)
            if nota >= (0.9 if len(texto) > 12 else 0.8): break
        s, hz = mejor[1:]
        if ingles:
            i, _ = decir(ingles + ".", "en"); s = np.concatenate([s, np.zeros(int(hz * 0.12), np.float32), nivelar(recortar(i, hz, 0.09))])
        elif mejor[0] < 0.6: malas.append((round(mejor[0], 2), texto))
        sf.write(f + ".tmp", s, hz, format="WAV", subtype="PCM_16"); os.replace(f + ".tmp", f)
    return malas


PASO = np.array([7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767])
INDICE = np.array([-1, -1, -1, -1, 2, 4, 6, 8])


def adpcm(clips):
    """IMA ADPCM de todos los clips a la vez (igual que voz/Adpcm.kt)."""
    orden = np.argsort([-len(c) for c in clips]); largo = np.array([len(clips[i]) for i in orden]); n = len(clips)
    m = np.zeros((largo[0], n), np.int32)
    for j, i in enumerate(orden): m[: largo[j], j] = np.clip(clips[i] * 32767, -32768, 32767)
    v = np.zeros(n, np.int64); k = np.zeros(n, np.int64); c = np.zeros((largo[0], n), np.uint8)
    for t in range(largo[0]):
        q = int(np.searchsorted(-largo, -t, "left")); p = PASO[k[:q]]; d = m[t, :q] - v[:q]
        s = d < 0; d = np.abs(d); a = d >= p; d = d - np.where(a, p, 0); b = d >= p >> 1; d = d - np.where(b, p >> 1, 0); e = d >= p >> 2
        g = (p >> 3) + np.where(a, p, 0) + np.where(b, p >> 1, 0) + np.where(e, p >> 2, 0)
        v[:q] = np.clip(np.where(s, v[:q] - g, v[:q] + g), -32768, 32767); x = a * 4 + b * 2 + e * 1
        k[:q] = np.clip(k[:q] + INDICE[x], 0, 88); c[t, :q] = x + s * 8
    r = [None] * n
    for j, i in enumerate(orden):
        z = c[: largo[j], j]; z = np.append(z, 0) if len(z) % 2 else z; r[i] = (z[::2] | z[1::2] << 4).astype(np.uint8).tobytes()
    return r


def main():
    guion, voz, dictado, tmp, salida = sys.argv[1:]; os.makedirs(tmp, exist_ok=True)
    lineas = [(l.split("\t") + ["", ""])[:3] for l in open(guion, encoding="utf-8").read().split("\n") if l]
    n = os.cpu_count() or 2
    with mp.get_context("spawn").Pool(n) as p:
        for m in p.imap_unordered(trabajar, [(lineas[i::n * 4], voz, dictado, tmp) for i in range(n * 4)]):
            for x in m: print("revisar:", *x, flush=True)
    clips = []
    for clave, _, _ in lineas:
        s, hz = sf.read(ruta(tmp, clave), dtype="float32"); assert hz == 2 * HZ
        s = np.convolve(s, np.array([-1, 0, 9, 16, 9, 0, -1]) / 32, "same")[::2]; clips.append(s)
    datos = adpcm(clips); indice = b""; d = 0
    for (clave, _, _), s, b in zip(lineas, clips, datos):
        k = clave.encode(); indice += struct.pack(">H", len(k)) + k + struct.pack(">ii", d, len(s)); d += len(b)
    with open(salida, "wb") as f: f.write(struct.pack(">iii", 0x42434C50, len(lineas), 12 + len(indice))); f.write(indice); f.write(b"".join(datos))
    print(len(lineas), "clips,", round(sum(map(len, clips)) / HZ / 60, 1), "minutos,", round(os.path.getsize(salida) / 1e6, 1), "MB")


if __name__ == "__main__": main()

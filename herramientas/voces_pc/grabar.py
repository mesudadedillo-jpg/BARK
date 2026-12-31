"""Graba con la voz de Bark (Supertonic, M3) lo que falta para la PC y lo junta en escritorio/datos/clips_pc.bin.

    python herramientas/voces_pc/grabar.py MODELO_VOZ MODELO_DICTADO TEMPORAL

Lo que Android ya trae grabado no se repite. Cada grabación se vuelve a escuchar con el dictado de la app de Android
(NeMo CTC en español): si no dice lo que debe, se graba otra vez. Pide numpy y onnxruntime.
"""
import hashlib, multiprocessing as mp, os, re, sys, unicodedata
import numpy as np

RAIZ = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))); sys.path.insert(0, RAIZ)
from nucleo import clips, dicho, numeros, respuestas  # noqa: E402

INTENTOS = 6
#: Nombres en inglés que la voz lee mal: cómo escribirlos para que suenen bien.
SUENA = {"mysql workbench": "Mai ese cu ele Uorkbench.", "riot client": "Ráiot Cláient.", "xampp": "Shamp.", "obs": "O be ese.", "obs studio": "O be ese Studio."}


def guion():
    """[(clave, texto)] sin lo que ya trae Android ni lo que se arma con pedazos."""
    ya = clips.Clips(os.path.join(respuestas.ASSETS, "clips.bin")); r = {}
    def pon(t):
        k = clips.clave(t)
        if k and k not in ya: r.setdefault(k, t)
    for t in dicho.INICIOS: pon(t)
    for t in dicho.PROGRAMAS: pon(t + ".")
    fijas = dicho.FRASES + [b for _, b in dicho.DICHOS if "\\" not in b] + ["No pude hacerlo. Te dejé el detalle en pantalla."]
    for t in fijas + respuestas.cargar().todas():
        t = numeros.en_palabras(t)
        if ya.completa(t): continue
        for f in re.findall(r"[^.?!]+[.?!]*", t):  # frase por frase: las que se repiten se graban una vez
            f = f.strip()
            if clips.clave(f).strip(" .?,") and not ya.completa(f): pon(f if f[-1] in ".?!" else f + ".")
    return list(r.items())


class Oido:
    """El mismo dictado de Android, directo con ONNX Runtime."""
    def __init__(self, ruta):
        import onnxruntime as ort
        o = ort.SessionOptions(); o.intra_op_num_threads = 1
        self.m = ort.InferenceSession(os.path.join(ruta, "model.int8.onnx"), o, providers=["CPUExecutionProvider"])
        self.t = [l.rsplit(" ", 1)[0] for l in open(os.path.join(ruta, "tokens.txt"), encoding="utf-8").read().split("\n") if l]
        hz = lambda m: np.where(m < 15, m * 200 / 3, 1000 * np.exp((m - 15) * np.log(6.4) / 27)); tope = 15 + np.log(8) / (np.log(6.4) / 27)
        f = hz(np.linspace(0, tope, 82)); x = np.linspace(0, 8000, 257)
        self.mel = np.maximum(0, np.minimum((x - f[:-2, None]) / (f[1:-1] - f[:-2])[:, None], (f[2:, None] - x) / (f[2:] - f[1:-1])[:, None])) * (2 / (f[2:] - f[:-2]))[:, None]

    def __call__(self, s16k):
        x = np.append(s16k[0], s16k[1:] - 0.97 * s16k[:-1]); x = np.pad(x, 256); v = np.zeros(512); v[56:456] = np.hanning(400)
        t = np.lib.stride_tricks.sliding_window_view(x, 512)[::160] * v; e = np.log(np.abs(np.fft.rfft(t)) ** 2 @ self.mel.T + 2 ** -24)
        e = ((e - e.mean(0)) / (e.std(0) + 1e-5)).T[None].astype(np.float32); n = [i.name for i in self.m.get_inputs()]
        y = self.m.run(None, {n[0]: e, n[1]: np.array([e.shape[2]], np.int64)})[0][0].argmax(-1); r, a = [], -1
        for k in y:
            if k != a and k < len(self.t) and self.t[k] not in ("<blk>", "<blank>"): r.append(self.t[k])
            a = k
        return "".join(r).replace("▁", " ").strip()


def plano(t):
    t = unicodedata.normalize("NFD", t.lower()); return re.sub(r"[^a-z0-9]+", "", "".join(c for c in t if unicodedata.category(c) != "Mn"))


def parecido(a, b):
    if not a or not b: return 0.0
    p = list(range(len(b) + 1))
    for i, x in enumerate(a, 1):
        q = [i]
        for j, y in enumerate(b, 1): q.append(min(p[j] + 1, q[-1] + 1, p[j - 1] + (x != y)))
        p = q
    return 1 - p[-1] / max(len(a), len(b))


def recortar(s, hz, cola):
    e = np.sqrt(np.convolve(s * s, np.ones(hz // 100) / (hz // 100), "same")); v = np.where(e > max(0.004, e.max() * 0.02))[0]
    if not len(v): return s
    s = s[max(0, v[0] - hz // 100):v[-1] + int(hz * cola)].copy(); n = min(hz // 100, len(s) // 4); m = min(int(hz * cola), len(s) // 3)
    s[:n] *= np.linspace(0, 1, n); s[-m:] *= np.linspace(1, 0, m); return s


def ruta(tmp, clave): return os.path.join(tmp, hashlib.sha1(clave.encode()).hexdigest()[:20] + ".npy")


def trabajar(a):
    lineas, voz, dictado, tmp = a
    from nucleo.voz_supertonic import Supertonic
    m, oir, r = Supertonic(voz, 1), Oido(dictado), []
    for k, t in lineas:
        f = ruta(tmp, k)
        if os.path.exists(f): continue
        mejor = None; t = SUENA.get(k.rstrip(" ."), t)
        for n in range(INTENTOS):
            s = m.sintetizar(t, "M3", 1.0, 8, semilla=n + 1); s = recortar(s, m.frecuencia, 0.09 if t[-1] in ".?!" else 0.03)
            s = clips.a_hz((np.clip(s, -1, 1) * 32767).astype(np.int16), m.frecuencia, clips.HZ); s = clips.nivelar(s)
            o = oir(np.concatenate([np.zeros(6400), clips.a_hz(s, clips.HZ, 16000) / 32768, np.zeros(8000)]))
            nota = parecido(plano(t), plano(o)) - max(0, len(s) / clips.HZ / (0.25 + len(t) / 13) - 1.5) * 0.3
            if mejor is None or nota > mejor[0]: mejor = (nota, s, o)
            if nota >= 0.92: break
        np.save(f, mejor[1]); r.append((round(mejor[0], 2), t, mejor[2]))
    return r


def main():
    voz, dictado, tmp = sys.argv[1:4]; os.makedirs(tmp, exist_ok=True); g = guion(); n = os.cpu_count() or 2
    print(len(g), "frases", flush=True)
    with mp.get_context("spawn").Pool(n) as p:
        for l in p.imap_unordered(trabajar, [(g[i::n * 3], voz, dictado, tmp) for i in range(n * 3)]):
            for nota, t, o in l:
                if nota < 0.85: print("revisar", nota, "|", t, "|", o, flush=True)
    todo = {k: np.load(ruta(tmp, k)) for k, _ in g}; datos = clips.empacar(todo)
    with open(os.path.join(respuestas.DATOS_PC, "clips_pc.bin"), "wb") as f: f.write(datos)
    print(len(todo), "grabaciones,", round(sum(map(len, todo.values())) / clips.HZ), "segundos,", round(len(datos) / 1e6, 2), "MB")


if __name__ == "__main__": main()

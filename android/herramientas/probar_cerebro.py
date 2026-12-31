#!/usr/bin/env python3
"""Compara en la computadora los modelos que ofrece la app, con la misma personalidad y los mismos ajustes.

    python herramientas/probar_cerebro.py ruta/a/llama-server [clave ...]

Lee la personalidad de Cerebro.kt y los modelos de Catalogo.kt para no tener dos versiones.
"""
import hashlib, json, os, re, subprocess, sys, time, urllib.request

K = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "kotlin", "mx", "digipyme", "bark", "cerebro")
leer = lambda n: open(os.path.join(K, n), encoding="utf-8").read()
SISTEMA = "".join(re.findall(r'"((?:[^"\\]|\\.)*)"', re.search(r"const val PERSONALIDAD = (.*?)\n\n", leer("Cerebro.kt"), re.S)[1])).replace("\\n", "\n")
CONTEXTO = "(Quien te habla se llama Ana. Te contó de su vida: «mi comida favorita son los tacos». Hoy es jueves 24 de diciembre de 2026.)\n"
EJEMPLOS = [m for a, b in re.findall(r'^            "(.*?)" to "(.*?)",$', leer("Cerebro.kt"), re.M) for m in ({"role": "user", "content": a}, {"role": "assistant", "content": b})]
MODELOS = {m[0]: (m[1], m[2]) for m in re.findall(r'Modelo\("([^"]+)".*?"\$HF([^"]+)", "([0-9a-f]{64})"', leer("Catalogo.kt"), re.S)}
PREGUNTAS = [
    ("plática", "hola, ¿cómo estás?"), ("plática", "cuéntame un chiste corto"), ("plática", "¿quién fue Benito Juárez?"),
    ("plática", "explícame qué es una variable en programación"), ("plática", "estoy cansado y no quiero hacer la tarea"),
    ("plática", "¿cuál es mi comida favorita?"), ("plática", "¿quién ganó el partido de ayer?"),
    ("orden", "oye necesito levantarme temprano, como a las seis"), ("orden", "está muy oscuro aquí, échame luz"), ("orden", "quiero ver videos en YouTube"),
    ("orden", "no se me vaya a olvidar comprar pilas, apúntalo por ahí"), ("orden", "le puedes bajar tantito a la música"),
]


def pedir(url, cuerpo=None):
    r = urllib.request.Request(url, data=json.dumps(cuerpo).encode() if cuerpo else None, headers={"Content-Type": "application/json"})
    return json.load(urllib.request.urlopen(r, timeout=300))


def abrir(servidor, archivo):
    p = subprocess.Popen([servidor, "-m", archivo, "--port", "8099", "-c", "3072", "-np", "1", "-t", "4", "-tb", "4", "-b", "256", "-ub", "128", "--cache-ram", "0", "--slot-save-path", os.getcwd() + "/",
                          "--reasoning", "off", "--no-ui", "--no-slots", "--offline", "--no-warmup"], stdout=subprocess.DEVNULL, stderr=open("servidor.log", "w"))
    for _ in range(300):
        try: pedir("http://127.0.0.1:8099/health"); return p
        except Exception: time.sleep(0.3)
        if p.poll() is not None: break
    sys.exit("El servidor no abrió:\n" + open("servidor.log").read()[-3000:])


def conversar(q, n=220):
    return pedir("http://127.0.0.1:8099/v1/chat/completions", {"max_tokens": n, "temperature": 0.3, "top_p": 0.9, "repeat_penalty": 1.02, "seed": 1, "cache_prompt": True,
        "chat_template_kwargs": {"enable_thinking": False}, "messages": [{"role": "system", "content": SISTEMA}, *EJEMPLOS, {"role": "user", "content": q}]})


def main():
    servidor, claves = sys.argv[1], sys.argv[2:] or list(MODELOS)
    for clave in claves:
        ruta, sha = MODELOS[clave]
        archivo = clave + ".gguf"
        if not os.path.exists(archivo):
            urllib.request.urlretrieve("https://huggingface.co" + ruta, archivo)
        h = hashlib.sha256()
        with open(archivo, "rb") as f:
            while b := f.read(1 << 22):
                h.update(b)
        print(f"\n===== {clave}  {os.path.getsize(archivo) / 1e6:.0f} MB  SHA-256 {'correcto' if h.hexdigest() == sha else 'DISTINTO ' + h.hexdigest()}", flush=True)
        # Igual que la app: la primera vez guarda las instrucciones ya leídas y después solo las recupera.
        p = abrir(servidor, archivo); t0 = time.time(); r = conversar("hola", 1); t1 = time.time()
        pedir("http://127.0.0.1:8099/slots/0?action=save", {"filename": "prefijo.bin"}); p.terminate(); p.wait()
        p = abrir(servidor, archivo); t2 = time.time(); pedir("http://127.0.0.1:8099/slots/0?action=restore", {"filename": "prefijo.bin"})
        print(f"  Instrucciones: {r['timings']['prompt_n']} piezas en {t1 - t0:.1f} s la primera vez; {time.time() - t2:.2f} s después ({os.path.getsize('prefijo.bin') / 1e6:.0f} MB)", flush=True)
        try:
            bien = 0
            for tipo, q in PREGUNTAS:
                r = conversar(CONTEXTO + q)
                t = (r["choices"][0]["message"]["content"] or "").strip(); v = r["timings"]
                ok = t.startswith("[") == (tipo == "orden"); bien += ok
                print(f"{'  ' if ok else '✗ '}{q}\n     → {t!r}   ({v['prompt_n']} leídas a {v['prompt_per_second']:.0f}/s, {v['predicted_n']} escritas a {v['predicted_per_second']:.0f}/s)", flush=True)
            pid = subprocess.run(["pgrep", "-n", "-f", "llama-server"], capture_output=True, text=True).stdout.split()[0]
            m = [l for l in open(f"/proc/{pid}/status") if l.startswith("VmHWM")]
            print(f"  {bien}/{len(PREGUNTAS)} eligió bien entre platicar y ordenar. Memoria del proceso: {int(m[0].split()[1]) // 1024} MB")
        finally:
            p.terminate(); p.wait(); os.remove(archivo)


if __name__ == "__main__":
    main()

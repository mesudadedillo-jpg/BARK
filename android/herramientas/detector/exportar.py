"""Junta una o varias redes entrenadas en el archivo que lee la app: python exportar.py red1.npz red2.npz salida.bin"""
import numpy as np, struct, sys
*redes, salida = sys.argv[1:]
o = struct.pack('>2i', 0x4241524C, len(redes))
def capa(w, b, paso): return struct.pack('>4i', *w.shape, paso) + w.astype('>f4').tobytes() + b.astype('>f4').tobytes()
for r in redes:
    z = np.load(r); p = [z[k] for k in z.files]
    for i, paso in enumerate((2, 2, 2)): o += capa(p[2 * i], p[2 * i + 1], paso)
    for i in (6, 8): o += capa(p[i][None], p[i + 1], 1)
open(salida, 'wb').write(o); print(len(o))

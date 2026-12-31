import unittest, sys, time, os
sys.path.insert(0,'.')
from tests import test_medios as T
from nucleo import cinta as C
unittest.TextTestRunner(verbosity=1).run(unittest.TestSuite([T.TestCinta('test_lee_y_copia_un_video'),T.TestOrdenes('test_busca_lo_ultimo')]))
A='android/app/src/androidTest/assets/'
l=C.Lector(A+'m_video.mp4',True); n=l.nativo(C.PRIMER_VIDEO); print('RAP nativo',n.par(C.MEDIDA),n.par(C.CUADROS),n.entero(C.GIRO),n.entero(C.BITRATE))
t=time.time(); import numpy as np
from PIL import Image
g=[]
def d(ms,y,uv):
    if len(g)==0 and ms>3000: g.append(y.copy())
C.copiar_con(A+'m_video.mp4','a.mp4',d); print('RAP',time.time()-t,g[0].shape,os.path.getsize('a.mp4'))
import base64,io
b=io.BytesIO(); i=Image.fromarray(g[0]); i.thumbnail((400,400)); i.save(b,'JPEG'); print('FOTO',base64.b64encode(b.getvalue()).decode())

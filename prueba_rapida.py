import sys, numpy as np, os
sys.path.insert(0,'.')
from nucleo import cinta as C
A='android/app/src/androidTest/assets/'
def lee(n, tarjeta, comprimido, todo=False):
    l=C.Lector.__new__(C.Lector); C._empezar(); a=C._Cosa(); C._mf.MFCreateAttributes(C.byref(a.p),2)
    if tarjeta: a.poner(C.TARJETA,1)
    l.r=C._Cosa(); C._rw.MFCreateSourceReaderFromURL(A+n,a.p,C.byref(l.r.p))
    if not todo: l.elige(C.CUALQUIERA,False)
    l.elige(C.PRIMER_AUDIO)
    if not comprimido: l.pide_tipo(C.PRIMER_AUDIO,C._tipo(MAYOR=C.AUDIO,SUBTIPO=C.PCM,BITS=16))
    t=l.tipo(C.PRIMER_AUDIO); print('==',n,tarjeta,comprimido,todo,'hz',t.entero(C.FRECUENCIA),'c',t.entero(C.CANALES))
    k=0; tot=0; ult=0; fl=[]
    while k<4000:
        i,f,c,m=l.lee(C.PRIMER_AUDIO); k+=1
        if m: tot+=len(C._bytes(m)); ult=c
        if f: fl.append((k,hex(f),c))
        if f&3: break
        if not m and not f: fl.append((k,'nada',c))
    print('lecturas',k,'bytes',tot,'ultimo',ult/1e7,'banderas',fl[:8],flush=True)
for a in ((True,False),(False,False),(True,True),(True,False,True)): 
    try: lee('m_video.mp4',*a)
    except Exception as e: print('error',a,e)

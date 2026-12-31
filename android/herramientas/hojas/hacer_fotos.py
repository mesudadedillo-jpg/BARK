"""Fotos de hojas difíciles, hechas aquí, con sus esquinas conocidas: sombra, inclinadas, curvas, con cuadrícula y sobre varios fondos.
    python3 hacer_fotos.py carpeta semilla cuantas
    node medir.mjs carpeta
"""
import numpy as np, json, sys
from PIL import Image, ImageDraw, ImageFont, ImageFilter
import glob
rng=np.random.default_rng(int(sys.argv[2]))
FU=[f for f in glob.glob('/usr/share/fonts/**/*.ttf',recursive=True)]
FU=[f for f in FU if 'Italic' in f or 'Oblique' in f] or FU
W,H=900,1200
def ruido(h,w,e,s=None):
    r=rng.normal(size=(max(2,h//e+2),max(2,w//e+2)));return np.asarray(Image.fromarray(r.astype('f4')).resize((w,h),Image.BICUBIC))
def pagina(tipo):
    pw,ph=1020,1320; col=(250,249,244) if tipo!='amarilla' else (252,240,150)
    p=Image.new('RGB',(pw,ph),col);d=ImageDraw.Draw(p)
    if tipo in('cuadro','cuadrofuerte'):
        c=(176,200,226) if tipo=='cuadro' else (120,150,190)
        for x in range(0,pw,28): d.line((x,0,x,ph),fill=c,width=2)
        for y in range(0,ph,28): d.line((0,y,pw,y),fill=c,width=2)
        d.line((140,0,140,ph),fill=(225,120,130),width=3)
    elif tipo in('raya','amarilla'):
        for y in range(120,ph,44): d.line((0,y,pw,y),fill=(150,180,215),width=2)
        d.line((130,0,130,ph),fill=(225,110,120),width=3)
    tinta=Image.new('L',(pw,ph),0);t=ImageDraw.Draw(tinta);f=ImageFont.truetype(FU[rng.integers(len(FU))],int(rng.integers(26,40)))
    T='La derivada de una función mide cómo cambia. Volumen = base por altura / 3; x² + 2x − 8 = 0, entonces (x + 4)(x − 2). El agua hierve a 100 °C. Tarea para el lunes: leer capítulo 4 y resolver.'.split()
    y=130; k=0
    while y<ph*rng.uniform(.6,.92):
        x=160; r=''
        while f.getlength(r)<pw-330: r+=T[k%len(T)]+' ';k+=1
        t.text((x+rng.integers(-4,20),y+rng.integers(-3,4)),r,fill=int(rng.integers(200,256)),font=f);y+=int(rng.integers(44,66))
    if rng.random()<.5:
        x,y=rng.integers(200,600),rng.integers(700,1000); t.rectangle((x,y,x+260,y+180),outline=230,width=4); t.line((x,y+180,x+260,y),fill=230,width=4)
    a=np.asarray(p).astype('f4'); m=np.asarray(tinta).astype('f4')[...,None]/255; ink=np.array([[28,46,120],[30,30,34],[95,95,100],[150,30,40]][rng.integers(4)],'f4'); 
    return a*(1-m)+ink*m, m[...,0], a
def fondo(tipo):
    y,x=np.mgrid[0:H,0:W]
    if tipo=='madera':
        n=ruido(H,W,6)*0+np.asarray(Image.fromarray(rng.normal(size=(H//140+2,W//3)).astype('f4')).resize((W,H),Image.BICUBIC)); b=np.array([150,105,66])+n[...,None]*np.array([16,14,11])
    elif tipo=='maderaclara':
        n=np.asarray(Image.fromarray(rng.normal(size=(H//200+2,W//5)).astype('f4')).resize((W,H),Image.BICUBIC)); b=np.array([221,196,160])+n[...,None]*np.array([9,9,9])
    elif tipo=='blanca': b=np.array([228,227,224])+ruido(H,W,200)[...,None]*4
    elif tipo=='oscura': b=np.array([38,36,40])+ruido(H,W,30)[...,None]*5
    elif tipo=='mantel':
        q=((x//70+y//70)%2)[...,None]; b=np.where(q,np.array([205,60,60]),np.array([240,235,232]))+ruido(H,W,3)[...,None]*4
    elif tipo=='tela': b=np.array([90,110,150])+ruido(H,W,3)[...,None]*9+ruido(H,W,60)[...,None]*8
    elif tipo=='papeles':
        i=Image.new('RGB',(W,H),(110,88,70));d=ImageDraw.Draw(i)
        for _ in range(5):
            cx,cy=rng.integers(0,W),rng.integers(0,H);an=rng.uniform(0,np.pi);w,h=300,390;P=[(cx+u*w*np.cos(an)-v*h*np.sin(an),cy+u*w*np.sin(an)+v*h*np.cos(an)) for u,v in((-.5,-.5),(.5,-.5),(.5,.5),(-.5,.5))];c=tuple(int(q) for q in rng.integers(170,240,3));d.polygon(P,fill=c)
        b=np.asarray(i).astype('f4')
    return np.broadcast_to(b,(H,W,3)).astype('f4').copy()
def homog(src,dst):
    A=[]
    for (x,y),(u,v) in zip(src,dst): A+= [[x,y,1,0,0,0,-u*x,-u*y],[0,0,0,x,y,1,-v*x,-v*y]]
    return np.append(np.linalg.solve(np.array(A,float),np.array(dst,float).ravel()),1).reshape(3,3)
def caso(n,pag,fon,luz,ang,persp,esc=.8,curva=0,fuera=0,sombra=.45):
    P,m,base=pagina(pag);ph,pw=P.shape[:2]; B=fondo(fon)
    w=W*esc; h=w*ph/pw
    if h>H*.92*max(1,esc/.8): h=H*.92*max(1,esc/.8); w=h*pw/ph
    c=np.array([[-w/2,-h/2],[w/2,-h/2],[w/2,h/2],[-w/2,h/2]]); z=1+persp*(c[:,1]/h)+persp*.35*rng.uniform(-1,1)*(c[:,0]/w)
    q=c*z[:,None]; r=np.deg2rad(ang);q=q@np.array([[np.cos(r),np.sin(r)],[-np.sin(r),np.cos(r)]]); q-= (q.max(0)+q.min(0))/2
    s=min(1,(W*.96)/(np.ptp(q[:,0])),(H*.96)/(np.ptp(q[:,1]))) if not fuera else 1; q=q*s+[W/2+fuera*W,H/2+fuera*.4*H]
    M=homog(q,[(0,0),(pw,0),(pw,ph),(0,ph)]); y,x=np.mgrid[0:H,0:W].astype('f8'); d=M[2,0]*x+M[2,1]*y+1; u=(M[0,0]*x+M[0,1]*y+M[0,2])/d; v=(M[1,0]*x+M[1,1]*y+M[1,2])/d
    if curva: v=v-curva*ph*4*(np.clip(u/pw,-.2,1.2)*(1-np.clip(u/pw,-.2,1.2)))
    den=(u>=0)&(u<pw-1)&(v>=0)&(v<ph-1); ui=np.clip(u,0,pw-2);vi=np.clip(v,0,ph-2);a=ui.astype(int);b=vi.astype(int);fu=(ui-a)[...,None];fv=(vi-b)[...,None]
    S=(P[b,a]*(1-fu)+P[b,a+1]*fu)*(1-fv)+(P[b+1,a]*(1-fu)+P[b+1,a+1]*fu)*fv
    # sombra que la hoja deja en la mesa
    mk=Image.fromarray((den*255).astype('u1')); so=np.asarray(mk.filter(ImageFilter.GaussianBlur(9))).astype('f4')/255; so=np.roll(so,(6,5),(0,1)); B=B*(1-.38*so[...,None])
    al=np.asarray(mk.filter(ImageFilter.GaussianBlur(.7))).astype('f4')[...,None]/255; I=B*(1-al)+S*al
    if curva: I=I*(1-al*.16*np.clip(np.cos((u/pw)*np.pi*2),-1,1)[...,None]*1)
    g=np.ones((H,W),'f4'); 
    if luz in('suave','mixta'): t=rng.uniform(0,2*np.pi); g*=1-.42*np.clip(((x-W/2)*np.cos(t)+(y-H/2)*np.sin(t))/(W*.7)+.4,0,1)
    if luz in('dura','mixta'):
        i=Image.new('L',(W,H),0);dd=ImageDraw.Draw(i);x0=int(rng.integers(W*.25,W*.6));dd.polygon([(x0,H),(x0+40,H*.45),(x0+120,H*.36),(x0+260,H*.4),(W+200,H*.62),(W+200,H)],fill=255); g*=1-sombra*np.asarray(i.filter(ImageFilter.GaussianBlur(float(rng.uniform(2,9))))).astype('f4')/255
    if luz=='poca': g*=.42
    tinte=np.array([1,.94,.80]) if rng.random()<.5 else np.array([.97,1,1.0])
    I=I*g[...,None]*tinte; I+=rng.normal(size=I.shape)*(7 if luz=='poca' else 2.5); I=np.clip(I,0,255).astype('u1')
    im=Image.fromarray(I).filter(ImageFilter.GaussianBlur(.6)); im.save(f'{sys.argv[1]}/{n}.jpg',quality=85); open(f'{sys.argv[1]}/{n}.rgba','wb').write(Image.open(f'{sys.argv[1]}/{n}.jpg').convert('RGBA').tobytes())
    return dict(n=n,pag=pag,fon=fon,luz=luz,ang=ang,persp=persp,curva=curva,fuera=fuera,q=[[float(a/W),float(b/H)] for a,b in q],ratio=ph/pw)

import os
os.makedirs(sys.argv[1],exist_ok=True);L=[]
P=['cuadro','raya','cuadrofuerte','blanca','amarilla'];F=['madera','maderaclara','blanca','oscura','tela','papeles','mantel'];Z=['suave','dura','mixta','poca','normal']
for k in range(int(sys.argv[3])):
    pag=P[k%5];fon=F[k%7];luz=Z[rng.integers(5)];cu=float(rng.uniform(.015,.045)) if k%4==0 else 0
    n=f'{sys.argv[2]}_{k:02d}_{fon}_{pag}_{luz}'+('_curva' if cu else '')
    L.append(caso(n,pag,fon,luz,float(rng.uniform(-35,35)),float(rng.uniform(.03,.38)),esc=float(rng.uniform(.6,.9)),curva=cu))
json.dump([dict(c,w=W,h=H) for c in L],open(sys.argv[1]+'/lista.json','w'))

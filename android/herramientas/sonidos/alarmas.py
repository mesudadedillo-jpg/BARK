# Sonidos de alarma hechos desde cero con ondas simples: son de Bark.
import numpy as np, wave
R=44100
def nota(f,d,a=.01,c=3.0,arm=((1,1),(2,.35),(3,.12)),v=1):
    t=np.arange(int(R*d))/R; e=np.minimum(1,t/a)*np.exp(-c*t)*np.minimum(1,(d-t)/.02); return v*e*sum(k*np.sin(2*np.pi*f*n*t) for n,k in arm)
def pon(x,s,t):
    i=int(t*R)%len(x); s=s[:len(x)]; n=min(len(s),len(x)-i); x[i:i+n]+=s[:n]; x[:len(s)-n]+=s[n:]   # la cola da la vuelta: se repite sin corte
def m(n): return 440*2**((n-69)/12)
def sal(n,x,e=.35):
    d=np.zeros_like(x)
    for r,k in((.21,.35),(.43,.18)): d+=k*np.roll(x,int(r*R))
    x=x+d*e*2; x=np.tanh(1.2*x/np.abs(x).max())*.85
    w=wave.open(n+'.wav','wb'); w.setparams((1,2,R,0,'NONE','')); w.writeframes((x*32767).astype('<i2').tobytes()); w.close()
# Amanecer: arpegio suave que sube
x=np.zeros(R*16)
for b,ac in enumerate([(60,64,67,71),(57,60,64,67),(65,69,72,76),(55,62,67,71)]):
    for k in range(8): pon(x,nota(m(ac[k%4]+(12 if k>3 else 0)),2.4,.03,1.7,((1,1),(2,.2),(4,.05)),.6+.05*k),b*4+k*.5)
    pon(x,nota(m(ac[0]-12),4,.4,.5,((1,1),(2,.3)),.5),b*4)
sal('b_amanecer',x)
# Pulso: el orbe de Bark, dos golpes y un barrido
x=np.zeros(R*6)
for b in range(3):
    for k,(n,t) in enumerate([(76,0),(76,.18),(83,.42),(88,.62)]): pon(x,nota(m(n),.7,.004,6,((1,1),(2,.5),(3,.25),(5,.08)),.8),b*2+t)
    t=np.arange(int(R*.8))/R; pon(x,.25*np.sin(2*np.pi*(220*t+330*t*t))*np.minimum(1,t/.1)*np.exp(-3*t),b*2+1)
sal('b_pulso',x,.25)
# Campana: parciales de campana de verdad
x=np.zeros(R*8)
for b,(n,t) in enumerate([(72,0),(67,1.3),(69,2.6),(64,4)]): pon(x,nota(m(n),4,.003,1.1,((.5,.4),(1,1),(1.19,.5),(1.5,.35),(2,.45),(2.74,.2),(3.76,.1)),.8),t)
sal('b_campana',x,.2)
# Urgente: para el que no oye ninguna
x=np.zeros(R*4)
for b in range(4):
    for k in range(4): pon(x,nota(m(88 if k%2 else 84),.13,.003,1,((1,1),(3,.4),(5,.25)),1),b+k*.14)
sal('b_urgente',x,.05)

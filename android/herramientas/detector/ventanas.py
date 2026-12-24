# arma ventanas de entrenamiento con aumentos
# uso: python ventanas.py <parte> <positivos> <negativos>
import sys,json,glob,random,numpy as np,soundfile as sf; from feat import *; from scipy.signal import fftconvolve,lfilter,resample
part=int(sys.argv[1]); NP,NN=int(sys.argv[2]),int(sys.argv[3]); r=random.Random(part); g=np.random.default_rng(part)
L=WIN+HOP*(CTX-1)
rd=lambda f:sf.read(f,dtype='float32')[0]
P=[(rd(f)[a:b]) for f,a,b in json.load(open('ok2.json'))]; N1=3302; HARD=np.load('hard.npy').astype(np.float32)
Nf=[f for f in sorted(glob.glob('n/*.wav')) if not f.startswith('n/3_')]+glob.glob('kn/*.wav')+glob.glob('ln/*.wav')*2; Cf=sorted(glob.glob('c/*.wav'))
r.shuffle(Nf); NEG=[rd(f) for f in Nf[:1100]]
CM=[rd(f) for f in Cf]
def noise(n):
    k=r.randrange(5)
    if k==0: x=g.standard_normal(n)
    elif k==1: x=lfilter([1],[1,-.97],g.standard_normal(n))
    elif k==2: x=lfilter([1],[1,-.85],g.standard_normal(n))
    elif k==3:
        x=np.zeros(n)
        for _ in range(5): y=r.choice(NEG); o=r.randrange(max(1,len(y)-n)) if len(y)>n else 0; y=y[o:o+n]; x[:len(y)]+=y*r.random()
    else:
        t=np.arange(n)/SR; f=r.uniform(80,900); x=sum(np.sin(2*np.pi*f*h*t*(1+.01*np.sin(2*np.pi*r.uniform(1,6)*t))+r.random())/h for h in range(1,6))+.2*g.standard_normal(n)
    return x/(x.std()+1e-6)
def aug(y):
    if r.random()<.55:
        T=r.uniform(6,40); n=int(.3*SR); ir=g.standard_normal(n)*np.exp(-np.arange(n)/SR*T); ir[0]=r.uniform(4,25); y=fftconvolve(y,ir)[:len(y)]
    if r.random()<.3: y=lfilter([1,-r.uniform(.2,.9)],[1],y)
    if r.random()<.3: y=lfilter([1-(a:=r.uniform(.2,.7))],[1,-a],y)
    e=np.sqrt((y**2).mean())+1e-5
    if r.random()<.85: y=y+noise(len(y))*e*10**(-r.uniform(4,30)/20)
    if r.random()<.1: m=np.abs(y).max(); y=np.clip(y,-m*.4,m*.4)
    y=y/(np.abs(y).max()+1e-6)*10**(r.uniform(-34,-3)/20)
    return y.astype(np.float32)
def piece(n):
    y=r.choice(NEG)
    if len(y)<=n: z=np.zeros(n,np.float32); z[-len(y):]=y; return z
    o=r.randrange(len(y)-n); return y[o:o+n]
def sp(y):
    s=r.uniform(.85,1.2); return resample(y,max(800,int(len(y)/s))).astype(np.float32)
X=np.zeros((NP+NN,CTX,NM),np.float32); Y=np.zeros(NP+NN,np.float32)
for i in range(NP+NN):
    z=np.zeros(L+4000,np.float32); end=L+2000
    if i<NP:
        b=sp(P[r.randrange(N1)] if r.random()<.6 else P[r.randrange(N1,len(P))])*r.uniform(.6,1); tail=int(r.uniform(.03,.38)*SR); e=end-tail; s=max(0,e-len(b)); z[s:e]=b[-(e-s):]
        if r.random()<.45:  # algo antes: «oye», plática
            q=piece(max(400,s-int(r.uniform(.02,.25)*SR))); q=q[:max(0,s-200)]; z[:len(q)]+=q*r.uniform(.2,1)
        if r.random()<.6: c=r.choice(CM); o=e+int(r.uniform(0,.2)*SR); c=c[np.argmax(np.abs(c)>.03):]; m=max(0,min(len(c),len(z)-o)); z[o:o+m]+=c[:m]*r.uniform(.5,1)
        Y[i]=1
    else:
        k=r.random()
        if k<.3: h=HARD[r.randrange(len(HARD))]; z[2000:2000+L]=h
        elif k<.35: z+=noise(len(z))*.05
        elif k<.45: c=r.choice(CM); o=r.randrange(len(z)-3000); c=c[r.randrange(max(1,len(c)-3000)):]; m=max(0,min(len(c),len(z)-o)); z[o:o+m]=c[:m]
        elif k<.5 : # solo el inicio de «bark» («ba»)
            b=sp(r.choice(P)); b=b[:int(len(b)*r.uniform(.25,.5))]; z[end-len(b):end]=b; z[end:]=0
        else:
            y=sp(r.choice(NEG)); 
            if len(y)>len(z): o=r.randrange(len(y)-len(z)); z=y[o:o+len(z)].copy()
            else: o=r.randrange(len(z)-len(y)+1); z[o:o+len(y)]=y
    z=aug(z+1e-4*g.standard_normal(len(z)))[2000:2000+L]
    X[i]=logmel(z)
np.savez(f'tu{part}.npz',X=X.astype(np.float16),Y=Y); print(part,X.shape)

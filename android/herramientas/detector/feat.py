import numpy as np
SR=16000; WIN=400; HOP=160; NFFT=512; NM=40; CTX=98
h=0.5-0.5*np.cos(2*np.pi*np.arange(WIN)/WIN)
def melfb():
    m=lambda f:2595*np.log10(1+f/700); im=lambda x:700*(10**(x/2595)-1)
    p=im(np.linspace(m(60),m(7600),NM+2)); f=np.arange(NFFT//2+1)*SR/NFFT; fb=np.zeros((NM,NFFT//2+1))
    for i in range(NM):
        a,b,c=p[i:i+3]; fb[i]=np.maximum(0,np.minimum((f-a)/(b-a),(c-f)/(c-b)))
    return fb.astype(np.float32)
FB=melfb()
def logmel(y):
    n=1+(len(y)-WIN)//HOP
    if n<=0: return np.zeros((0,NM),np.float32)
    idx=np.arange(WIN)[None]+HOP*np.arange(n)[:,None]
    P=np.abs(np.fft.rfft(y[idx]*h,NFFT))**2
    return np.log(P@FB.T+1e-6).astype(np.float32)
def normw(X):  # ventanas (...,CTX,NM): quita la ganancia
    return (X-X.mean(axis=(-2,-1),keepdims=True))/4

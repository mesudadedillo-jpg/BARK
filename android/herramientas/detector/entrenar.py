# uso: python entrenar.py <épocas> <salida.npz>
import numpy as np,jax,jax.numpy as jnp,optax,sys,glob
from feat import *
F=sorted(glob.glob('t[su]?.npz')); X=np.concatenate([np.load(f)['X'] for f in F]).astype(np.float32); Y=np.concatenate([np.load(f)['Y'] for f in F]); X=normw(X); print(X.shape,Y.mean())
CH=[(40,64,5,2),(64,64,5,2),(64,64,3,2)]
def init(k):
    ps=[]
    for a,b,w,s in CH: k,q=jax.random.split(k); ps+= [jax.random.normal(q,(w,a,b))*np.sqrt(2/(w*a)),jnp.zeros(b)]
    k,q,q2=jax.random.split(k,3); ps+=[jax.random.normal(q,(10*64,48))*np.sqrt(2/640),jnp.zeros(48),jax.random.normal(q2,(48,1))*.1,jnp.zeros(1)]
    return ps
def fwd(p,x,key=None):
    i=0
    for a,b,w,s in CH:
        x=jax.lax.conv_general_dilated(x,p[i],(s,),'VALID',dimension_numbers=('NWC','WIO','NWC'))+p[i+1]; x=jax.nn.relu(x); i+=2
        if key is not None: key,q=jax.random.split(key); x=x*jax.random.bernoulli(q,.9,(x.shape[0],1,x.shape[2]))/.9
    x=x.reshape(x.shape[0],-1); x=jax.nn.relu(x@p[i]+p[i+1])
    if key is not None: x=x*jax.random.bernoulli(key,.7,x.shape)/.7
    return (x@p[i+2]+p[i+3])[:,0]
n=len(X); perm=np.random.default_rng(0).permutation(n); va=perm[:2000]; tr=perm[2000:]
EP=int(sys.argv[1]); B=256; steps=EP*(len(tr)//B); opt=optax.adamw(optax.cosine_decay_schedule(2e-3,steps),weight_decay=1e-3)
def loss(p,x,y,k):
    k,a,b=jax.random.split(k,3)  # SpecAugment simple
    t0=jax.random.randint(a,(x.shape[0],1),0,90); T=jnp.arange(98)[None]; x=jnp.where(((T>=t0)&(T<t0+8)&(t0%3==0))[...,None],0,x)
    f0=jax.random.randint(b,(x.shape[0],1),0,38); Fq=jnp.arange(40)[None]; x=jnp.where(((Fq>=f0)&(Fq<f0+5)&(f0%2==0))[:,None],0,x)
    l=optax.sigmoid_binary_cross_entropy(fwd(p,x,k),y*.98+.01); return (l*(1+(1-y)*1.0)).mean()
@jax.jit
def step(p,o,x,y,k): l,g=jax.value_and_grad(loss)(p,x,y,k); u,o=opt.update(g,o,p); return optax.apply_updates(p,u),o,l
p=init(jax.random.PRNGKey(0)); o=opt.init(p); k=jax.random.PRNGKey(1); r=np.random.default_rng(1); ev=jax.jit(fwd)
for e in range(EP):
    q=r.permutation(tr); L=0
    for i in range(0,len(q)-B,B): k,s=jax.random.split(k); j=np.sort(q[i:i+B]); p,o,l=step(p,o,X[j],Y[j],s); L+=float(l)
    if e%4==3 or e==EP-1:
        z=np.array(ev(p,X[va])); y=Y[va]; print(e,round(L/(len(q)//B),4),'rec@.5',(z[y==1]>0).mean().round(3),'fpr@.5',(z[y==0]>0).mean().round(4),'rec@.9',(z[y==1]>2.2).mean().round(3),'fpr@.9',(z[y==0]>2.2).mean().round(4),flush=True)
np.savez(sys.argv[2],*[np.array(a) for a in p])

/* El orbe de Bark: una esfera de luz que se mueve con la voz. WebGL; si la PC no puede, un círculo con brillo. */
const COLOR = { 'en espera': [[.16, .72, 1], [.48, .36, 1]], escuchando: [[.14, .95, .95], [.2, .5, 1]], pensando: [[.62, .4, 1], [1, .36, .68]], hablando: [[.45, .88, 1], [.55, .42, 1]], suspendido: [[1, .7, .32], [.75, .32, .2]] };
const VERT = 'attribute vec2 p;void main(){gl_Position=vec4(p,0.,1.);}';
const FRAG = `precision highp float;uniform vec2 r;uniform float t,n;uniform vec3 a,b;
float h(vec3 p){p=fract(p*.3183099+.1);p*=17.;return fract(p.x*p.y*p.z*(p.x+p.y+p.z));}
float ru(vec3 x){vec3 i=floor(x),f=fract(x);f=f*f*(3.-2.*f);return mix(mix(mix(h(i),h(i+vec3(1,0,0)),f.x),mix(h(i+vec3(0,1,0)),h(i+vec3(1,1,0)),f.x),f.y),mix(mix(h(i+vec3(0,0,1)),h(i+vec3(1,0,1)),f.x),mix(h(i+vec3(0,1,1)),h(i+vec3(1,1,1)),f.x),f.y),f.z);}
float fb(vec3 p){float s=0.,k=.5;for(int i=0;i<4;i++){s+=k*ru(p);p=p*2.03+vec3(1.7,9.2,3.1);k*=.5;}return s;}
void main(){float px=2./min(r.x,r.y);vec2 u=(gl_FragCoord.xy*2.-r)/min(r.x,r.y);float d=length(u),R=.56+.07*n;
 float an=atan(u.y,u.x),on=ru(vec3(cos(an)*1.6,sin(an)*1.6,t*.7))-.5;R+=on*(.018+.10*n);
 vec3 c=vec3(0.);float al=0.;
 if(d<R){float z=sqrt(R*R-d*d)/R;vec3 q=vec3(u/R,z);float s=t*.16;mat2 m=mat2(cos(s),-sin(s),sin(s),cos(s));vec3 p=q;p.xz=m*p.xz;
  float w=fb(p*1.5+vec3(0.,t*.12,0.)),f=fb(p*2.3+w*2.4+vec3(t*.10,-t*.07,t*.05));
  float ve=smoothstep(.34,.86,f),hi=pow(smoothstep(.45,.95,f),3.);
  vec3 co=mix(b*.30,a,ve);co=mix(co,vec3(1.),hi*.75);
  float bo=pow(1.-z,2.2);co+=mix(a,b,.5+.5*sin(an+t*.4))*bo*1.35;co*=.55+.55*z+.5*n;
  co+=vec3(1.)*pow(max(0.,dot(normalize(q),normalize(vec3(-.45,.6,.66)))),26.)*.45;
  c=co;al=smoothstep(R,R-px*2.,d);}
 float ha=exp(-max(0.,d-R)*(6.2-2.6*n))*(.42+.5*n)*smoothstep(R-px*2.,R,d);c+=mix(a,b,.5+.5*sin(an*1.+t*.3))*ha;al=max(al,ha*.9);
 for(int i=0;i<2;i++){float k=float(i),ro=R+.10+.10*k+.05*n+.012*sin(t*1.3+k*2.);float g=(ru(vec3(cos(an-t*(.25-.4*k))*2.,sin(an-t*(.25-.4*k))*2.,k*7.+t*.1)));float li=smoothstep(px*1.8+.002,0.,abs(d-ro))*smoothstep(.42,.8,g)*(.55+n);c+=mix(a,vec3(1.),.35)*li;al=max(al,li);}
 float ma=smoothstep(1.,.86,d);gl_FragColor=vec4(c*ma,clamp(al,0.,1.)*ma);}`;
export class Orbe {
  constructor(c) {
    this.c = c; this.n = 0; this.va = 0; this.e = 'en espera'; this.col = COLOR['en espera'].map(x => [...x]); this.t = 0; this.quieto = matchMedia('(prefers-reduced-motion:reduce)').matches;
    try { this.gl = c.getContext('webgl', { alpha: true, premultipliedAlpha: true, antialias: false, powerPreference: 'low-power' }); if (this.gl) this.arma(); } catch (e) { console.warn(e); this.gl = null; }
    if (!this.gl) c.classList.add('sin-gl');
    this.ojo = new ResizeObserver(() => this.mide()); this.ojo.observe(c); this.mide(); this.sigue = m => { this.id = requestAnimationFrame(this.sigue); this.pinta(m); }; this.id = requestAnimationFrame(this.sigue);
  }
  arma() {
    const g = this.gl, s = (tipo, x) => { const y = g.createShader(tipo); g.shaderSource(y, x); g.compileShader(y); if (!g.getShaderParameter(y, g.COMPILE_STATUS)) throw new Error(g.getShaderInfoLog(y)); return y; }, p = g.createProgram();
    g.attachShader(p, s(g.VERTEX_SHADER, VERT)); g.attachShader(p, s(g.FRAGMENT_SHADER, FRAG)); g.linkProgram(p); if (!g.getProgramParameter(p, g.LINK_STATUS)) throw new Error('no enlaza'); g.useProgram(p);
    g.bindBuffer(g.ARRAY_BUFFER, g.createBuffer()); g.bufferData(g.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), g.STATIC_DRAW); const l = g.getAttribLocation(p, 'p'); g.enableVertexAttribArray(l); g.vertexAttribPointer(l, 2, g.FLOAT, false, 0, 0);
    this.u = Object.fromEntries(['r', 't', 'n', 'a', 'b'].map(k => [k, g.getUniformLocation(p, k)]));
  }
  mide() { const w = this.c.clientWidth, h = this.c.clientHeight, k = Math.min(devicePixelRatio, 760 / Math.max(1, Math.min(w, h))); this.c.width = Math.max(2, Math.round(w * k)); this.c.height = Math.max(2, Math.round(h * k)); this.hecho = 0; }
  nivel(n) { this.n = n; this.visto = performance.now(); }
  estado(e) { this.e = e; if (!/escuchando|hablando/.test(e)) this.n = 0; }
  pinta(m) {
    const activo = this.e !== 'en espera' && this.e !== 'suspendido', pasa = activo ? 15 : 32; if (document.hidden || m - (this.hecho || 0) < pasa || this.quieto && this.hecho && m - this.hecho < 900) return; const dt = Math.min(.1, (m - (this.antes || m)) / 1000); this.antes = this.hecho = m;
    if (this.visto && m - this.visto > 500) this.n = 0; const meta = this.e === 'pensando' ? .32 + .2 * Math.sin(m / 260) : this.n || .05 + .03 * Math.sin(m / 900); this.va += (meta - this.va) * Math.min(1, dt * 9); this.t += dt * (this.e === 'pensando' ? 2.6 : 1 + this.va * 1.6);
    const C = COLOR[this.e] || COLOR['en espera']; this.col.forEach((x, i) => x.forEach((v, j) => { x[j] = v + (C[i][j] - v) * Math.min(1, dt * 4); }));
    const g = this.gl; if (!g) { this.c.style.setProperty('--n', this.va.toFixed(3)); return; }
    g.viewport(0, 0, this.c.width, this.c.height); g.uniform2f(this.u.r, this.c.width, this.c.height); g.uniform1f(this.u.t, this.t); g.uniform1f(this.u.n, this.va); g.uniform3fv(this.u.a, this.col[0]); g.uniform3fv(this.u.b, this.col[1]); g.drawArrays(g.TRIANGLES, 0, 3);
  }
  fuera() { cancelAnimationFrame(this.id); this.ojo.disconnect(); this.gl?.getExtension('WEBGL_lose_context')?.loseContext(); }
}

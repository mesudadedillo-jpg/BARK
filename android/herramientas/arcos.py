"""Android no entiende los arcos con las banderas pegadas («a6 6 0 0013 0»), como los escriben los SVG compactos. Los separa. Uso: arcos.py archivo.xml…"""
import re, sys
N = re.compile(r'[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?')
def separa(d):
    fuera = []
    for c, r in re.findall(r'([A-Za-z])([^A-Za-z]*)', d):
        if c not in 'aA': fuera.append(c + r); continue
        i, k, v = 0, 0, []
        while i < len(r):
            if r[i] in ' ,\n\t': i += 1; continue
            if k % 7 in (3, 4): assert r[i] in '01', d; v.append(r[i]); i += 1
            else: m = N.match(r, i); assert m, (d, r[i:]); v.append(m[0]); i = m.end()
            k += 1
        assert k % 7 == 0, d; fuera.append(c + ' '.join(v))
    return ''.join(fuera)
if __name__ == '__main__':
    for f in sys.argv[1:]:
        s = open(f, encoding='utf-8').read(); t = re.sub(r'(android:pathData=")([^"]*)(")', lambda m: m[1] + separa(m[2]) + m[3], s)
        if t != s: open(f, 'w', encoding='utf-8').write(t); print(f)

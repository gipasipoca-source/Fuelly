"""Costruisce il modello 3D dell'auto (app/src/main/assets/car3d.js). Tutto è calcolato qui, nessun modello esterno.
Metri; x dal muso (0) alla coda (4.36), y verso la destra dell'auto, z in alto. Serve: pip install numpy scipy manifold3d"""
import base64, json, sys
import numpy as np
from scipy.interpolate import PchipInterpolator as P
from manifold3d import Manifold as M, Mesh, CrossSection as C, OpType

def curve(*p):
    f = P([a for a, _ in p], [b for _, b in p]); lo, hi = p[0][0], p[-1][0]
    return lambda t: f(np.clip(t, lo, hi))
def smax(a, b, k):
    h = np.maximum(k - np.abs(a - b), 0) / k
    return np.maximum(a, b) + h * h * k / 4
def smin(a, b, k): return -smax(-a, -b, k)
def bump(t, c, w): return np.exp(-((t - c) / w) ** 2)

AX, RX, R = .84, 3.51, .345          # assi e raggio delle ruote
plan = curve((0, .885), (.4, .895), (.84, .91), (1.3, .895), (2.3, .893), (3.0, .9), (3.5, .912), (4.0, .895), (4.36, .865))
prof = curve((.15, .93), (.28, .955), (.40, .968), (.52, .965), (.66, .978), (.82, .995), (.90, 1.0), (.95, .992), (1.02, .965), (1.1, .93))
nose = curve((.15, .13), (.24, .06), (.36, .02), (.5, .0), (.62, .0), (.74, .008), (.82, .028), (.88, .07), (.95, .2))
tail = curve((.18, 4.22), (.3, 4.31), (.45, 4.35), (.6, 4.355), (.72, 4.335), (.8, 4.30), (.95, 4.295), (1.04, 4.27), (1.1, 4.2), (1.2, 4.1))
deck = curve((0, .855), (.1, .895), (.3, .952), (.6, 1.0), (.9, 1.035), (1.2, 1.06), (1.7, 1.06), (2.4, 1.07), (3.2, 1.10), (3.8, 1.125), (4.1, 1.12), (4.36, 1.07))
roof = curve((1.5, 1.455), (1.9, 1.478), (2.3, 1.505), (2.7, 1.507), (3.1, 1.49), (3.5, 1.448), (3.8, 1.398), (4.05, 1.345))

def body(x, y, z):
    a = np.abs(y)
    w = plan(x) * prof(z)
    w = w + .012 * sum(bump(np.hypot(x - c, z - .36), .44, .07) for c in (AX, RX))            # passaruota
    w = w - .010 * bump(z, .50 + .03 * (x - 2.2), .07) * np.clip((x - 1.1) * 4, 0, 1) * np.clip((3.2 - x) * 4, 0, 1)
    side = a - w
    top = z - (deck(x) - .085 * (a / .87) ** 3.2 + .014 * bump(a, .50 - .14 * (1.2 - x), .07) * np.clip((1.3 - x) * 3, 0, 1))
    front = nose(z) + .30 * (a / .88) ** 4 - x
    rear = x - (tail(z) - .20 * (a / .88) ** 4)
    low = smax(smax(side, top * .97, .09), smax(front * .95, rear * .97, .02), .07)
    low = smax(low, (.19 + .05 * np.clip((.5 - x) / .5, 0, 1) + .07 * np.clip((x - 3.9) / .4, 0, 1)) - z, .05)
    wg = .812 - .40 * (z - 1.0) - .22 * np.clip(z - 1.0, 0, 1) ** 2 - .11 * np.clip((x - 2.7) / 1.3, 0, 2) ** 2 - .05 * np.clip((1.9 - x) / .8, 0, 2) ** 2
    gs = (a - wg) * .92
    gt = z - (roof(x) - .045 * (a / .6) ** 2.4)
    gf = (1.10 + (z - 1.03) * 1.90 + .17 * (a / .7) ** 2 - x) / 2.15
    gr = (x - (4.20 - np.maximum(z - 1.08, -.01) * 1.12 - .09 * (a / .6) ** 2)) / 1.5
    top2 = smax(smax(gs, gt, .10), smax(gf, gr, .02), .05)
    top2 = smax(top2, .9 - z, .01)
    return smin(low, top2, .05)

def grad(p, f=body, e=1e-3):
    g = np.stack([(f(*(p + d).T) - f(*(p - d).T)) / (2 * e) for d in np.eye(3) * e], 1)
    return g
def unit(v): return v / np.maximum(np.linalg.norm(v, axis=-1, keepdims=True), 1e-9)

def nets(f, lo, hi, h):
    """Superficie f=0 come solido chiuso (surface nets), con i vertici riportati esattamente sulla superficie."""
    ax = [np.arange(a, b + h, h) for a, b in zip(lo, hi)]
    v = f(*np.meshgrid(*ax, indexing='ij')); s = v < 0
    n = np.array(v.shape) - 1
    corners = [(i, j, k) for i in (0, 1) for j in (0, 1) for k in (0, 1)]
    sl = lambda c: tuple(slice(o, o + m) for o, m in zip(c, n))
    cnt = sum(s[sl(c)].astype(int) for c in corners); act = (cnt > 0) & (cnt < 8)
    acc = np.zeros(act.shape + (3,)); num = np.zeros(act.shape)
    for a in corners:
        for d in range(3):
            if a[d]: continue
            b = tuple(1 if q == d else a[q] for q in range(3))
            va, vb = v[sl(a)], v[sl(b)]; x = (va < 0) != (vb < 0)
            t = np.where(x, va / np.where(x, va - vb, 1), 0)
            for q in range(3): acc[..., q] += np.where(x, a[q] + (t if q == d else 0), 0)
            num += x
    idx = -np.ones(act.shape, int); idx[act] = np.arange(act.sum())
    p = (np.argwhere(act) + acc[act] / num[act][:, None]) * h + np.array([a[0] for a in ax])
    for _ in range(6):
        g = grad(p, f); val = f(*p.T)
        p = p - np.clip(val / np.maximum((g * g).sum(1), .2), -h / 2, h / 2)[:, None] * g
    tri = []
    for d in range(3):
        u, w = (d + 1) % 3, (d + 2) % 3
        sa = [slice(None)] * 3; sb = [slice(None)] * 3; sa[d] = slice(0, -1); sb[d] = slice(1, None)
        ch = s[tuple(sa)] != s[tuple(sb)]; e = np.argwhere(ch); e = e[(e[:, u] > 0) & (e[:, w] > 0)]
        inside = s[tuple(e.T)]
        def cell(du, dw):
            q = e.copy(); q[:, u] -= du; q[:, w] -= dw; return idx[tuple(q.T)]
        q = np.stack([cell(1, 1), cell(0, 1), cell(0, 0), cell(1, 0)], 1)
        q[~inside] = q[~inside][:, ::-1]
        tri += [q[:, [0, 1, 2]], q[:, [0, 2, 3]]]
    return M(Mesh(p.astype(np.float32), np.concatenate(tri).astype(np.uint32)))

LO, HI = (-.12, -1.05, .05), (4.5, 1.05, 1.62)
H = .022 if '--bozza' not in sys.argv else .05
def shell(off, h=H): return nets(lambda x, y, z: body(x, y, z) + off, LO, HI, h)
OUT = shell(0); INN = shell(.045, .03)
print('carrozzeria', OUT.num_tri(), OUT.status(), INN.status())

def rounded(pts, r):
    c = C([np.array(pts, float)]) if r <= 0 else C([np.array(pts, float)]).offset(-r).offset(r)
    return c
def area(pts):
    p = np.array(pts, float); q = np.roll(p, -1, 0); return (p[:, 0] * q[:, 1] - q[:, 0] * p[:, 1]).sum()
def poly(pts, r=0):
    pts = pts if area(pts) > 0 else pts[::-1]
    return rounded(pts, r)
def smooth(pts, n=8):
    """Contorno morbido che passa dai punti (Catmull-Rom chiusa)."""
    p = np.array(pts, float); o = []
    for i in range(len(p)):
        a, b, c, d = p[i - 1], p[i], p[(i + 1) % len(p)], p[(i + 2) % len(p)]
        for t in np.arange(n) / n: o.append(.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t ** 3))
    return o
def fromside(cs, y0=.3, y1=1.1):      # contorno (x,z) visto di lato, lato destro (+y)
    m = cs.extrude(y1 - y0)            # (x,z,h) -> (x, y, z)
    return m.transform([[1, 0, 0, 0], [0, 0, -1, y1], [0, 1, 0, 0]])
def fromfront(cs, x0, x1):            # contorno (y,z) visto lungo x
    return cs.extrude(x1 - x0).transform([[0, 0, 1, x0], [1, 0, 0, 0], [0, 1, 0, 0]])
def fromtop(cs, z0, z1): return cs.extrude(z1 - z0).translate([0, 0, z0])
def slant(cs, ang, at, depth=.8):
    """contorno (t,z) visto da una direzione nel piano: ang in gradi da -x verso +y; at = punto (x,y) di t=0."""
    a = np.radians(ang); d = np.array([-np.cos(a), np.sin(a)]); t = np.array([np.sin(a), np.cos(a)])
    o = np.array(at) - d * depth / 2
    return cs.extrude(depth).transform([[t[0], 0, d[0], o[0]], [t[1], 0, d[1], o[1]], [0, 1, 0, 0]])
def mir(m): return m.mirror([0, 1, 0])
def both(m): return m + mir(m)
def box(x0, x1, y0, y1, z0, z1): return M.cube([x1 - x0, y1 - y0, z1 - z0]).translate([x0, y0, z0])
def rbox(x0, x1, y0, y1, z0, z1, r):
    s = M.sphere(r, 16)
    return M.batch_hull([s.translate([x, y, z]) for x in (x0 + r, x1 - r) for y in (y0 + r, y1 - r) for z in (z0 + r, z1 - r)])
def hull(*b): return M.batch_hull(list(b))
def ycyl(r, y0, y1, x, z, n=64, r2=None):
    return M.cylinder(y1 - y0, r, r if r2 is None else r2, n).rotate([-90, 0, 0]).translate([x, y0, z])

PAINT, GLASS, GLOSS, TRIM, CHROME, TYRE, LAMP, RED, CABIN, MESH, RIM, DARKRIM, LED = range(13)
parts = []           # (nodo, materiale, solido, liscio?)
def add(node, mat, m, skin=False):
    if not m.is_empty(): parts.append((node, mat, m, skin))

# ---- Passaruota e guscio
arch = M()
for c in (AX, RX): arch += ycyl(.392, .52, 1.2, c, .365)
SH = (OUT - INN) - both(arch)
GAP = .0045
# ---- Linee delle aperture, viste di lato (x, z)
belt = lambda x: 1.012 + .030 * (x - 1.5)
railp = [(1.73, 1.262), (1.87, 1.342), (2.0, 1.392), (2.18, 1.427), (2.45, 1.442), (2.8, 1.432), (3.1, 1.402), (3.35, 1.352), (3.5, 1.302)]
rail = curve(*railp)
def up(a, b, d=0, n=10): return [(x, float(rail(x)) - d) for x in np.linspace(a, b, n)]
fdoor = [(1.27, .335), (2.315, .335), (2.33, 1.0), (2.318, 1.2)] + [(x, float(rail(x)) + .022) for x in np.linspace(2.30, 1.77, 12)] + [(1.62, 1.20), (1.40, 1.045), (1.275, .93), (1.255, .6)]
rdoor = [(2.33, .335), (2.97, .335), (3.02, .42), (3.10, .56), (3.24, .70), (3.315, .80), (3.33, .92), (3.25, 1.055), (3.17, 1.09)] + [(x, float(rail(x)) + .022) for x in np.linspace(3.14, 2.33, 12)]
fwin = [(1.505, belt(1.5)), (2.262, belt(2.262)), (2.252, float(rail(2.25)) - .018)] + [(x, float(rail(x)) - .018) for x in np.linspace(2.2, 1.80, 9)] + [(1.655, 1.165)]
rwin = [(2.375, belt(2.375)), (3.04, belt(3.04)), (3.055, float(rail(3.05)) - .018)] + [(x, float(rail(x)) - .018) for x in np.linspace(3.0, 2.375, 8)]
qwin = [(3.145, belt(3.1) + .012), (3.33, 1.115), (3.47, 1.262), (3.36, float(rail(3.36)) - .022), (3.145, float(rail(3.145)) - .018)]
dlo = [(1.385, .998), (1.9, belt(1.9) - .016), (3.2, belt(3.2) - .016), (3.36, 1.10), (3.52, 1.262), (3.505, 1.30)] + [(x, float(rail(x)) + .004) for x in np.linspace(3.40, 1.77, 18)] + [(1.555, 1.145)]
FD, RD = fromside(poly(fdoor, .018)), fromside(poly(rdoor, .018))
FDg, RDg = fromside(poly(fdoor, .018).offset(GAP)), fromside(poly(rdoor, .018).offset(GAP))
DLO = fromside(poly(dlo, .01))
FW, RW, QW = (fromside(poly(w, .016)) for w in (fwin, rwin, qwin))
GL = shell(.008, .04) - shell(.014, .04)
SKIRT = fromside(poly([(1.18, .10), (3.20, .10), (3.20, .262), (3.05, .300), (1.32, .262), (1.18, .225)], 0))
# ---- Cofano (dall'alto) e portellone (da dietro)
bonnet = [(.155, 0), (.17, .30), (.235, .47), (.36, .60), (.65, .690), (1.0, .742), (1.20, .765), (1.262, .72), (1.17, .40), (1.125, 0)]
bonnet = [(x, y) for x, y in bonnet] + [(x, -y) for x, y in bonnet[-2:0:-1]]
BN = fromtop(poly(bonnet, .01), .72, 1.14) ; BNg = fromtop(poly(bonnet, .01).offset(GAP), .72, 1.14)
gate = [(.0, .70), (.46, .70), (.58, .76), (.655, .88), (.655, 1.05), (.60, 1.20), (.53, 1.345), (.46, 1.50), (0, 1.52)]
gate = gate + [(-y, z) for y, z in gate[-2:0:-1]]
cutg = lambda d: fromfront(poly(gate, .05).offset(d), 3.70, 4.6)
TG, TGg = cutg(0), cutg(GAP)
rscreen = [(0, 1.095), (.50, 1.095), (.555, 1.13), (.50, 1.315), (.44, 1.345), (0, 1.352)]; rscreen = rscreen + [(-y, z) for y, z in rscreen[-2:0:-1]]
RS = fromfront(poly(rscreen, .02), 3.75, 4.6)
wscreen = [(.0, 1.05), (.50, 1.04), (.735, 1.04), (.706, 1.12), (.588, 1.365), (.545, 1.425), (.48, 1.440), (0, 1.455)]; wscreen = wscreen + [(-y, z) for y, z in wscreen[-2:0:-1]]
WS = fromfront(poly(wscreen, .02), .95, 2.02)

# ---- Luci
head = [(-.33, .735), (-.24, .712), (-.02, .728), (.10, .755), (.34, .868), (.26, .876), (.02, .858), (-.22, .822), (-.345, .795)]
HL = slant(poly(head, .008), 38, (.235, .66), .9) ^ box(-.2, .80, .375, 1.1, .6, 1)
taill = smooth([(-.36, .955), (-.10, .93), (.12, .925), (.30, .955), (.335, 1.0), (.20, 1.030), (0, 1.035), (-.30, 1.02)])
def rslant(cs, ang, at, depth):
    return slant(cs, ang, (4.36 - at[0], at[1]), depth).mirror([1, 0, 0]).translate([4.36, 0, 0])
TL = rslant(poly(taill), 42, (4.14, .70), .9) ^ box(3.85, 4.6, .36, 1.1, .8, 1.2)
# ---- Muso: doppio rene, presa bassa, prese laterali
kid = [(.022, .612), (.300, .604), (.352, .640), (.362, .745), (.325, .815), (.09, .838), (.032, .815)]
KD = fromfront(poly(kid, .025), -.2, .45); KDi = fromfront(poly(kid, .025).offset(-.017), -.2, .45)
low = [(0, .300), (.40, .300), (.47, .44), (.43, .485), (0, .485)]; low = low + [(-y, z) for y, z in low[-2:0:-1]]
LG = fromfront(poly(low, .02), -.2, .5); LGi = fromfront(poly(low, .02).offset(-.05), -.2, .5)
SI = slant(poly([(-.19, .300), (.13, .300), (.145, .36), (.105, .56), (.08, .565), (-.19, .36)], .012), 25, (.14, .655), .7) ^ box(-.2, .6, .44, 1.1, .2, .7)
LIP = fromfront(poly([(-.66, .1), (.66, .1), (.60, .262), (-.60, .262)], .01), -.2, .55)
DIF = fromfront(poly([(-.60, .1), (.60, .1), (.66, .30), (.56, .43), (-.56, .43), (-.66, .30)], .02), 4.0, 4.6)
DEEP = shell(.055, .05) - shell(.085, .05)     # fondo scuro dietro le griglie

rest = SH
def take(mask, hole=None):
    global rest
    r = rest ^ mask; rest = rest - (hole if hole is not None else mask); return r
def split(node, piece, side=None):
    """Divide una porta in vernice, cornice nera e vetro."""
    return piece

for side in (1, -1):
    s = (lambda m: m) if side > 0 else mir
    R_ = 'r' if side > 0 else 'l'
    for name, D, Dg, W in (('f', FD, FDg, FW), ('r', RD, RDg, RW)):
        node = 'door_' + name + R_
        d = take(s(D), s(Dg)) - s(W)
        add(node, GLOSS, d ^ s(DLO), True); add(node, PAINT, d - s(DLO), True)
        add('window_' + name + R_, GLASS, (GL ^ s(W.scale([1, 1, 1]))), True)
    q = take(s(QW)); add('body', GLASS, GL ^ s(QW), True)
    add('body', GLOSS, take(s(DLO)), True)
    add('body', TRIM, take(s(SKIRT)), True)
for m in (WS, ): take(m); add('body', GLASS, GL ^ m, True)
b = take(BN ^ box(-1, 1.3, -1, 1, .70, 1.2), BNg)
kn = both(KD)
add('bonnet', PAINT, b, True)
g = take(TG, TGg) - RS; tl = both(TL)
add('boot', GLASS, GL ^ RS, True)
frame = fromfront(poly(rscreen, .02).offset(.03), 3.75, 4.6)
add('boot', GLOSS, g ^ frame, True); g -= frame
add('boot', RED, g ^ tl, True); add('boot', PAINT, g - tl, True)
add('body', RED, take(tl), True)
for m, mt in ((both(HL), LAMP), (LIP, TRIM), (DIF, TRIM), (LG - LGi, TRIM)): add('body', mt, take(m), True)
for m in (both(KDi), LGi, both(SI)): take(m); add('body', MESH, DEEP ^ m, True)
ring = take(kn - both(KDi)); thin = shell(.010, .04)
add('body', CHROME, ring - thin, True); add('body', GLOSS, ring ^ thin)
# Listelli dei reni
bars = M()
for y in np.arange(.058, .35, .032): bars += box(-.1, .4, y, y + .011, .58, .86)
slats = (shell(.012, .05) - shell(.05, .05)) ^ both(bars ^ KDi)
add('body', GLOSS, slats, True)
hs = M()
for z in np.arange(.335, .46, .032): hs += box(-.1, .5, -.5, .5, z, z + .008)
add('body', GLOSS, (shell(.03, .05) - shell(.055, .05)) ^ (hs ^ LGi), True)

add('body', PAINT, rest, True)
# ---- Fari: due occhi con l'anello luminoso, appoggiati alla lente
def onskin(y, z, x0=-.1, x1=1.2):
    for _ in range(50):
        m = (x0 + x1) / 2
        if body(np.array([m]), np.array([y]), np.array([z]))[0] < 0: x1 = m
        else: x0 = m
    return x1
for y, z, rr in ((.470, .775, .036), (.605, .800, .036)):
    x = onskin(y, z); n = -unit(grad(np.array([[x, y, z]])))[0]
    d = np.array([-.94, .34, 0]); az = np.degrees(np.arctan2(d[1], d[0]))
    put = lambda m: m.rotate([0, 90, 0]).rotate([0, 0, az]).translate([x + .006, y, z])
    ring = put(M.cylinder(.010, rr, rr, 40) - M.cylinder(.1, rr - .007, rr - .007, 40).translate([0, 0, -.04]))
    lid = box(-1, 2, -2, 2, z + .012, 2)          # la palpebra taglia l'anello in alto, come sull'auto vera
    add('body', LED, both(ring - lid)); add('body', DARKRIM, both(put(M.sphere(rr - .012, 24).scale([1, 1, .45])) - lid))
# ---- Spoiler, specchi, maniglie, scarichi, pinna
sp = hull(*[M.sphere(.012, 12).translate(p) for p in ((3.80, .50, 1.385), (3.80, -.50, 1.385), (4.02, .46, 1.352), (4.02, -.46, 1.352), (4.035, 0, 1.372), (3.8, 0, 1.412))])
add('boot', PAINT, sp - INN)
fin = hull(M.sphere(.008, 10).translate([3.42, 0, 1.462]), M.sphere(.008, 10).translate([3.62, 0, 1.43]), M.sphere(.008, 10).translate([3.60, 0, 1.485]), M.sphere(.02, 10).translate([3.55, 0, 1.43]))
add('body', PAINT, fin)
for side in (1, -1):
    s = (lambda m: m) if side > 0 else mir
    R_ = 'r' if side > 0 else 'l'
    cap = hull(M.sphere(.068, 28).scale([.9, 1, .95]).translate([1.605, .945, 1.085]), M.sphere(.056, 28).scale([.9, 1, 1]).translate([1.635, 1.055, 1.078]), M.sphere(.05, 24).translate([1.66, .93, 1.055]))
    glass = box(1.668, 1.9, .5, 1.3, .9, 1.3)
    add('door_f' + R_, PAINT, s(cap - glass - box(1, 2, .5, 1.3, .9, 1.040))); add('door_f' + R_, GLOSS, s((cap - glass) ^ box(1, 2, .5, 1.3, .9, 1.040)))
    add('door_f' + R_, CHROME, s(box(1.667, 1.672, .90, 1.08, 1.035, 1.105) ^ cap))
    add('door_f' + R_, GLOSS, s(hull(M.sphere(.016, 12).translate([1.60, .80, 1.02]), M.sphere(.018, 12).translate([1.61, .93, 1.05]), M.sphere(.012, 12).translate([1.67, .80, 1.02]))))
    for n, x0 in (('f', 2.09), ('r', 3.02)):
        pts = [(x0, .928 + .012 * (n == 'r')), (x0 + .17, .934 + .012 * (n == 'r'))]
        yy = [float(plan(x) * prof(z)) for x, z in pts]
        add('door_' + n + R_, PAINT, s(hull(*[M.sphere(.016, 16).scale([1.6, .9, .85]).translate([x, y + .006 + .006 * 0, z]) for (x, z), y in zip(pts, yy)])))
    add('body', CHROME, s((M.cylinder(.16, .047, .047, 40) - M.cylinder(.3, .040, .040, 40).translate([0, 0, -.05])).rotate([0, 90, 0]).translate([4.155, .50, .315])))

# ---- Pianale, abitacolo, vano motore, bagagliaio
inside = shell(.05, .05)
both_arch = both(M.batch_boolean([ycyl(.41, .50, 1.2, c, .365) for c in (AX, RX)], OpType.Add))
floor = (inside ^ box(.1, 4.3, -1, 1, .1, .30)); add('body', CABIN, floor - both_arch)
liner = both(M.batch_boolean([ycyl(.408, .50, .845, c, .365) - ycyl(.394, .53, 1, c, .365) for c in (AX, RX)], OpType.Add)) ^ inside
add('body', TRIM, liner)
add('body', CABIN, (inside ^ box(1.18, 1.25, -1, 1, .28, 1.02)))                       # parafiamma
dash = hull(rbox(1.24, 1.72, -.72, .72, .78, .985, .06), rbox(1.3, 1.62, -.72, .72, .70, .80, .03)) ^ inside
add('body', CABIN, dash)
add('body', GLOSS, rbox(1.60, 1.625, -.14, .20, 1.0, 1.10, .008))                       # schermo
console = rbox(1.6, 2.55, -.13, .13, .28, .62, .04); add('body', CABIN, console)
whl = M.revolve(C.circle(.016, 14).translate([.178, 0]), 40).rotate([0, -66, 0]).translate([1.83, -.37, .96])
add('body', CABIN, whl); add('body', CABIN, hull(M.sphere(.05, 14).translate([1.83, -.37, .955]), M.sphere(.03, 12).translate([1.66, -.37, .90])))
add('body', CABIN, M.batch_boolean([hull(M.sphere(.014, 8).translate([1.83, -.37, .95]), M.sphere(.012, 8).translate(p)) for p in ((1.83, -.20, .955), (1.83, -.54, .955), (1.762, -.37, .80))], OpType.Add))
def seat(x, y, w, h=1.0):
    q = rbox(x, x + .52, y - w, y + w, .40, .58, .06)
    back = hull(rbox(x + .44, x + .58, y - w, y + w, .50, .62, .05), rbox(x + .62, x + .74, y - w * .86, y + w * .86, .98, 1.10, .05))
    hd = rbox(x + .665, x + .765, y - .13, y + .13, 1.13, 1.30, .045)
    return q, back, hd
for y in (-.37, .37):
    for m in seat(1.98, y, .25): add('body', CABIN, m)
q, back, hd = seat(2.82, 0, .60)
add('body', CABIN, q ^ inside); add('body', CABIN, back ^ inside)
for y in (-.38, 0, .38): add('body', CABIN, rbox(3.50, 3.59, y - .12, y + .12, 1.10, 1.24, .04))
add('body', CABIN, (inside ^ box(3.45, 4.33, -.60, .60, .56, .60)))                     # piano di carico
add('body', CABIN, both(inside ^ box(3.5, 4.25, .58, .62, .56, 1.0)))
bay = inside ^ box(.15, 1.2, -.72, .72, .55, .60); add('body', TRIM, bay - both_arch)
add('body', GLOSS, rbox(.50, 1.0, -.30, .30, .60, .865, .05)); add('body', CABIN, rbox(.42, .62, .36, .58, .6, .84, .03)); add('body', CABIN, rbox(.80, 1.10, -.60, -.38, .6, .88, .03))
add('body', CHROME, rbox(.56, .94, -.06, .06, .86, .874, .005))
add('body', TRIM, both(inside ^ box(.25, 1.2, .60, .66, .5, .86)) - both_arch)

# ---- Ruote
def wheel():
    o = []
    tyre = [(.250, -.100), (.305, -.114), (.335, -.104), (.345, -.080), (.345, .080), (.335, .104), (.305, .114), (.250, .102)]
    o.append((TYRE, M.revolve(poly(tyre, .01), 72)))
    rim = [(.240, -.09), (.253, -.095), (.253, .102), (.246, .107), (.236, .096), (.233, .075)]
    o.append((RIM, M.revolve(poly(rim), 72)))
    o.append((DARKRIM, M.revolve(poly([(.228, -.088), (.2405, -.088), (.2335, .0745), (.226, .07)]), 64)))
    o.append((DARKRIM, M.revolve(poly([(.0, -.07), (.226, -.07), (.226, -.05), (0, -.05)]), 48)))
    o.append((TRIM, M.revolve(poly([(.0, -.02), (.165, -.02), (.165, .0), (0, .0)]), 48)))                       # disco
    sp = M(); dk = M()
    for k in range(5):
        a = k * 72
        for sgn in (-1, 1):
            def bar(w0, w1, z0, z1, t):
                return hull(M.cube([.012, w0, t], True).translate([.050, sgn * .016, z0]), M.cube([.012, w1, t], True).translate([.232, sgn * .066, z1])).rotate([0, 0, a])
            sp += bar(.024, .020, .058, .088, .012); dk += bar(.032, .034, .042, .070, .026)
    hub = M.cylinder(.05, .060, .050, 32).translate([0, 0, .015]); cap = M.cylinder(.008, .030, .028, 32).translate([0, 0, .063])
    o += [(RIM, sp + hub), (DARKRIM, dk), (GLOSS, cap)]
    return o
W = wheel()
for c, n in ((AX, 'f'), (RX, 'r')):
    for side in (1, -1):
        for mt, m in W:
            m = m.rotate([-90, 0, 0]).translate([c, .785, R]); add('wheel_' + n + ('r' if side > 0 else 'l'), mt, m if side > 0 else mir(m))
        cal = (M.revolve(poly([(.10, -.045), (.178, -.045), (.178, .03), (.10, .03)]), 48) ^ box(-1, 1, -1, 1, -1, 1).trim_by_plane([1, .0, 0], .07)).rotate([-90, 0, 0]).translate([c, .785, R])
        add('body', CHROME, cal if side > 0 else mir(cal))

# ---- Uscita: vertici con normale; sulla pelle esterna la normale è quella esatta della superficie
order = {}
verts, norms, mats, tris, nodes = [], [], [], [], []
for node, mat, m, skin in parts: order.setdefault(node, []).append((mat, m, skin))
base = 0
for node, l in order.items():
    first = sum(len(t) for t in tris)
    glass = 0
    for mat, m, skin in sorted(l, key=lambda q: (q[0] != GLASS, q[0])):
        m = m.as_original().simplify(.0008 if skin else .0006).calculate_normals(38)
        q = m.to_mesh(); vp = np.array(q.vert_properties, float); t = np.array(q.tri_verts, int)
        p, n = vp[:, :3], unit(vp[:, 3:6]); mt = np.full(len(p), mat)
        fl = np.cross(p[t[:, 1]] - p[t[:, 0]], p[t[:, 2]] - p[t[:, 0]]); ok = np.linalg.norm(fl, axis=1) > 1e-10; t = t[ok]; fl = unit(fl[ok])
        if skin:
            c = p[t].reshape(-1, 3); f0 = np.abs(body(*c.T)).reshape(-1, 3)
            lim = .0035 if mat != GLASS else .02
            outer = (f0 < lim).all(1) if mat != MESH else np.ones(len(t), bool)
            g = unit(grad(c)).reshape(-1, 3, 3); al = (g[:, 0] * fl).sum(1)
            outer &= np.abs(al) > .6
            nn = n[t].copy(); sg = np.sign(al)[:, None, None]; nn[outer] = (g * sg)[outer]
            depth = (f0 > .006).all(1)
            inner = (f0 > .03).all(1) & (mat == PAINT)
            # Vertici separati per faccia, poi riuniti quando posizione e normale coincidono
            mm = np.where(inner, CABIN, mat); mm = np.repeat(mm, 3)
            p2, n2 = c, nn.reshape(-1, 3)
        else:
            p2, n2, mm = p[t].reshape(-1, 3), n[t].reshape(-1, 3), np.repeat(np.full(len(t), mat), 3)
        key = np.concatenate([np.round(p2 * 5000), np.round(unit(n2) * 120), mm[:, None]], 1).astype(int)
        u, inv = np.unique(key, axis=0, return_inverse=True); inv = inv.reshape(-1, 3)
        inv = inv[(inv[:, 0] != inv[:, 1]) & (inv[:, 1] != inv[:, 2]) & (inv[:, 0] != inv[:, 2])]
        verts.append(u[:, :3]); norms.append(u[:, 3:6]); mats.append(u[:, 6]); tris.append(inv + base); base += len(u)
        if mat == GLASS: glass += len(inv)
    nodes.append([node, first, sum(len(t) for t in tris) - first, glass])
V = np.concatenate(verts); N = np.concatenate(norms); MT = np.concatenate(mats); T = np.concatenate(tris)
print('vertici', len(V), 'triangoli', len(T), {k: n for k, _, n, _ in nodes})
buf = V.astype('<i2').tobytes() + np.concatenate([N, MT[:, None]], 1).astype('i1').tobytes() + T.astype('<u4').tobytes()
out = sys.argv[1]
open(out, 'w').write('/* Modello 3D generato da tools/car3d.py: non modificarlo a mano. */\nvar CAR3D_DATA=' + json.dumps({'n': len(V), 't': len(T), 'nodes': nodes, 'b': base64.b64encode(buf).decode()}, separators=(',', ':')) + ';\n')
print('byte', len(buf))

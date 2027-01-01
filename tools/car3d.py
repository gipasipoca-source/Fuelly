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
nose = curve((.13, .085), (.18, .045), (.24, .028), (.36, .014), (.5, .0), (.62, .0), (.74, .008), (.82, .028), (.88, .07), (.95, .2))
tail = curve((.18, 4.22), (.3, 4.31), (.45, 4.35), (.6, 4.355), (.72, 4.335), (.8, 4.30), (.95, 4.295), (1.04, 4.27), (1.1, 4.2), (1.2, 4.1))
deck = curve((0, .80), (.1, .850), (.3, .930), (.6, .993), (.9, 1.032), (1.2, 1.06), (1.7, 1.06), (2.4, 1.07), (3.2, 1.10), (3.8, 1.125), (4.1, 1.12), (4.36, 1.07))
roof = curve((1.5, 1.455), (1.9, 1.455), (2.3, 1.480), (2.7, 1.486), (3.1, 1.474), (3.5, 1.438), (3.62, 1.424), (3.8, 1.399), (4.0, 1.374), (4.2, 1.350))

shelf = curve((.30, 0), (.42, .8), (.50, 1), (.552, 1), (.60, 0), (.7, 0))
def cabin(x, a, z):
    wg = .812 - .40 * (z - 1.0) - .22 * np.clip(z - 1.0, 0, 1) ** 2 - .11 * np.clip((x - 2.7) / 1.3, 0, 2) ** 2 - .05 * np.clip((1.9 - x) / .8, 0, 2) ** 2
    gs = (a - wg) * .92
    gt = z - (roof(x) - .045 * (a / .6) ** 2.4)
    return gs, gt
def body(x, y, z):
    a = np.abs(y)
    w = plan(x) * prof(z)
    w = w + .012 * sum(bump(np.hypot(x - c, z - .36), .44, .07) for c in (AX, RX))            # passaruota
    w = w - .010 * bump(z, .50 + .03 * (x - 2.2), .07) * np.clip((x - 1.1) * 4, 0, 1) * np.clip((3.2 - x) * 4, 0, 1)
    side = a - w
    top = z - (deck(x) - .085 * (a / .87) ** 3.2 + .014 * bump(a, .50 - .14 * (1.2 - x), .07) * np.clip((1.3 - x) * 3, 0, 1))
    front = nose(z) + .035 + .41 * (a / .88) ** 3.2 - .020 * shelf(z) * np.clip(1 - (a / .66) ** 6, 0, 1) - x
    rear = x - (tail(z) + .014 * bump(z, .635, .035) - .20 * (a / .88) ** 4)
    low = smax(smax(side, top * .97, .09), smax(front * .95, rear * .97, .02), .07)
    low = smax(low, (.19 + .0 * np.clip((.5 - x) / .5, 0, 1) + .122 * np.clip((x - 3.76) / .15, 0, 1)) - z, .05)
    gs, gt = cabin(x, a, z)
    gf = (1.10 + (z - 1.03) * 1.90 + .17 * (a / .7) ** 2 - x) / 2.15
    gr = (x - (4.20 - np.maximum(z - 1.08, -.01) * 1.12 - .09 * (a / .6) ** 2)) / 1.5
    top2 = smax(smax(gs, gt, .10), smax(gf, gr, .02), .05)
    top2 = smax(top2, .9 - z, .01)
    return smin(low, top2, .08)
def spoiler(x, y, z):
    """Lo spoiler continua tetto e montanti oltre il lunotto: stessa sezione, quindi nessuno scalino."""
    a = np.abs(y); gs, gt = cabin(x, a, z)
    return smax(smax(smax(smax(gs, gt, .10), 3.60 - x, .02), x - (4.175 - .075 * (a / .48) ** 3), .03), 1.23 - z, .04)
def under(x, y, z, d=0):
    """Sopra il piano inferiore dello spoiler."""
    q = smax(smax(np.abs(y) - .76, z - 1.52, .05), smax(3.50 - x, x - 4.34, .05), .05)
    return smax(smin(roof(x) - .045 * (np.abs(y) / .6) ** 2.4 - .030, 1.334 + 0 * x, .02) + d - z, q, .05)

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

PAINT, GLASS, GLOSS, TRIM, CHROME, TYRE, LAMP, RED, CABIN, MESH, RIM, DARKRIM, LED, SEAL, REDLIT, DARKRED, BLUE, WHITE, LENS = range(19)
parts = []           # (nodo, materiale, solido, liscio?)
def add(node, mat, m, skin=False):
    if not m.is_empty(): parts.append((node, mat, m, skin))

# ---- Passaruota e guscio
arch = M()
for c in (AX, RX): arch += ycyl(.424, .52, 1.2, c, .360)
SH = (OUT - INN) - both(arch)
GAP = .0045
# ---- Linee delle aperture, viste di lato (x, z)
belt = curve((1.4, 1.020), (2.0, 1.032), (2.52, 1.055), (3.1, 1.086), (3.56, 1.156))
rail = curve((1.435, 1.022), (1.593, 1.135), (1.756, 1.241), (1.924, 1.314), (2.1, 1.360), (2.325, 1.391), (2.651, 1.401), (2.978, 1.388), (3.255, 1.354), (3.461, 1.304), (3.552, 1.245))
def patch(pts, r=0, grow=0, out=.25, deep=.25, d=None, hole=None):
    """Blocco che ritaglia dalla carrozzeria il contorno dato da punti della sua superficie, visto lungo la normale media (o lungo d)."""
    p = np.array(pts, float)
    d = unit(unit(grad(p)).mean(0)) if d is None else unit(np.array(d, float))
    t = unit(np.cross([0, 0, 1.], d)); b = np.cross(d, t); o = p.mean(0) - d * deep
    c = poly(np.stack([(p - o) @ t, (p - o) @ b], 1).tolist(), r)
    c2 = c.offset(grow) if grow else c
    if hole is not None: c2 = c2 - c.offset(hole)
    return c2.extrude(out + deep).transform([[t[i], b[i], d[i], o[i]] for i in range(3)])
bl = curve((.3, 2.428), (.43, 2.433), (.712, 2.425), (1.06, 2.495), (1.44, 2.645))
def bline(z0, z1, off, n=12): return [(float(bl(z)) + off, z) for z in np.linspace(z0, z1, n)]
top = lambda a, b, d, n=14: [(x, float(rail(x)) + d) for x in np.linspace(a, b, n)]
fdoor = [(1.411, .322)] + bline(.322, 1.41, 0) + top(2.58, 1.60, -.001) + [(1.43, 1.03), (1.372, .955), (1.377, .746), (1.415, .48)]
rdoor = [(3.085, .327), (3.108, .42), (3.135, .50), (3.175, .595), (3.267, .706), (3.345, .775), (3.378, .84), (3.392, .917), (3.43, 1.0), (3.50, 1.10), (3.50, 1.275)] + top(3.46, 2.66, -.001) + bline(1.41, .322, .0001)
fwin = bline(1.082, 1.362, -.055, 6) + top(2.50, 1.80, -.036) + [(1.735, 1.172), (1.672, float(belt(1.67)) + .026)] + [(x, float(belt(x)) + .024) for x in np.linspace(1.9, 2.40, 5)]
rwin = bline(1.085, 1.36, .070, 6)[::-1] + [(x, float(belt(x)) + .024) for x in np.linspace(2.6, 3.04, 5)] + [(3.075, 1.108), (3.165, float(rail(3.165)) - .034)] + top(3.10, 2.72, -.034, 6)
qwin = [(3.118, 1.113), (3.30, 1.137), (3.440, 1.162), (3.472, 1.20), (3.385, float(rail(3.385)) - .036), (3.205, float(rail(3.205)) - .034)]
dlo = [(x, float(belt(x))) for x in np.linspace(1.435, 3.53, 16)] + [(3.60, 1.178), (3.585, 1.205)] + top(3.552, 1.45, 0, 40)
FD, RD = fromside(poly(fdoor, .018)), fromside(poly(rdoor, .018))
FDg, RDg = fromside(poly(fdoor, .018).offset(GAP)), fromside(poly(rdoor, .018).offset(GAP))
DLO = fromside(poly(dlo, .01))
FW, RW, QW = (fromside(poly(w, .016)) for w in (fwin, rwin, qwin))
GL = shell(.008, .04) - shell(.014, .04)
SKIRT = fromside(poly([(1.375, .10), (3.03, .10), (3.01, .216), (2.93, .276), (2.80, .298), (2.2, .280), (1.60, .274), (1.47, .256), (1.385, .205)]))
# ---- Cofano (dall'alto) e portellone (da dietro)
bonnet = smooth([(.150, 0), (.155, .213), (.176, .41), (.216, .528), (.264, .657), (.356, .735), (.493, .755), (.692, .762), (.988, .752), (1.181, .733), (1.275, .68), (1.245, .58), (1.17, .38), (1.118, 0)], 1)
bonnet = smooth(bonnet + [(x, -y) for x, y in bonnet[-2:0:-1]], 5)
BN = fromtop(poly(bonnet, .01), .72, 1.14) ; BNg = fromtop(poly(bonnet, .01).offset(GAP), .72, 1.14)
half2 = lambda l: l + [(-y, z) for y, z in l[::-1] if y]
gate = [(0, .672), (.30, .680), (.45, .703), (.515, .730), (.565, .772), (.600, .840), (.645, .920), (.640, .990), (.560, 1.083), (.515, 1.131), (.520, 1.20), (.548, 1.318), (.64, 1.322), (.64, 1.50), (0, 1.52)]
gate = gate + [(-y, z) for y, z in gate[-2:0:-1]]
cutg = lambda d: fromfront(poly(gate, .012).offset(d), 3.66, 4.6)
TG, TGg = cutg(0), cutg(GAP)
rscreen = [(0, 1.084), (.233, 1.086), (.40, 1.108), (.474, 1.126), (.578, 1.182), (.597, 1.239), (.578, 1.306), (.60, 1.331), (.3, 1.331), (0, 1.331)]; rscreen = rscreen + [(-y, z) for y, z in rscreen[-2:0:-1]]
RS = fromfront(poly(half2([(0, 1.108), (.25, 1.111), (.41, 1.134), (.475, 1.172), (.455, 1.285), (.40, 1.318), (0, 1.322)]), .02), 3.66, 4.6) ^ hull(box(3.6, 4.5, -1, 1, 1.0, 1.01), box(3.6, 3.96, -1, 1, 1.01, 1.33))
wscreen = [(0, 1.052), (.45, 1.055), (.722, 1.072), (.736, 1.118), (.626, 1.372), (.60, 1.402), (.59, 1.55), (0, 1.55)]; wscreen = wscreen + [(-y, z) for y, z in wscreen[-2:0:-1]]
WTOP = lambda d: fromtop(poly([(.9, -.9)] + [(1.845 + d + .10 * (y / .6) ** 2, y) for y in np.linspace(-.9, .9, 41)] + [(.9, .9)]), .9, 1.6)
WS = fromfront(poly(wscreen, .02), .95, 2.1) ^ WTOP(0)

# ---- Luci
# Faro anteriore. Contorni presi da una foto del faro destro (pixel su 2000) e portati sulla carrozzeria: omografia dal piano della foto a quello del faro.
HD, HO = np.array([-.70300825, .5903345, .39659119]), np.array([.28023077, .67084615, .79730769])
HT = unit(np.cross([0, 0, 1.], HD)); HB = np.cross(HD, HT)
HM = np.array([[.3365996976, -.0492561436, -.0308596427], [.0052937882, -.2852984824, .0002516253], [-.0162979032, .2703126770, 1.]])
def huv(pts):
    q = np.c_[(np.array(pts, float) - [1000, 700]) / 1000, np.ones(len(pts))] @ HM.T; return q[:, :2] / q[:, 2:]
def lamp(pts, r=0, grow=0, hole=None, soft=0):
    """Blocco che ritaglia il contorno dato in pixel della foto, attraverso tutta la profondità del faro."""
    c = poly(huv(smooth(pts, soft) if soft else pts).tolist(), r); c2 = c.offset(grow) if grow else c
    if hole is not None: c2 = c2 - c.offset(hole)
    o = HO - HD * .25
    return c2.extrude(.5).transform([[HT[i], HB[i], HD[i], o[i]] for i in range(3)])
def band(pts, w):
    """Striscia larga w pixel (o una larghezza per punto) lungo una linea."""
    p = np.array(pts, float); t = unit(np.gradient(p, axis=0)); n = np.stack([-t[:, 1], t[:, 0]], 1) * (np.broadcast_to(w, len(p)) / 2)[:, None]
    return [tuple(q) for q in np.concatenate([p + n, (p - n)[::-1]])]
def bend(pts, n=6):
    """Linea aperta morbida che passa dai punti."""
    p = np.array(pts, float); t = np.r_[0, np.cumsum(np.hypot(*np.diff(p, axis=0).T))]; return np.stack([P(t, p[:, k])(np.linspace(0, t[-1], n * len(p))) for k in (0, 1)], 1)
def onlamp(px, deep=0):
    """Punto della carrozzeria (o sotto, di deep) che nella foto sta in px."""
    u, v = huv([px])[0]; q = HO + HT * u + HB * v; k = np.linspace(-.12, .12, 2401); f = body(*(q + k[:, None] * HD).T); return q + HD * (k[np.argmin(np.abs(f + deep))])
HBOX = np.array([(0, .37, .64), (.62, .96, .94)])
def hs(off, h=.011):
    """Carrozzeria rientrata di off, solo attorno al faro destro."""
    c, e = HBOX.mean(0), (HBOX[1] - HBOX[0]) / 2
    return nets(lambda x, y, z: np.maximum(body(x, y, z) + off, np.maximum(np.maximum(np.abs(x - c[0]) - e[0], np.abs(y - c[1]) - e[1]), np.abs(z - c[2]) - e[2])), HBOX[0] - .04, HBOX[1] + .04, h)
head = [(165, 452), (240, 398), (320, 345), (395, 321), (480, 330), (700, 383), (1050, 487), (1400, 612), (1700, 683), (2000, 738), (1985, 768), (1920, 850), (1860, 930), (1812, 982), (1770, 1000), (1300, 1000), (980, 995), (830, 982), (700, 950), (590, 893), (480, 800), (370, 690), (270, 580)]
HL = lamp(head, .010); HLb = lamp(head, .010, grow=.006, hole=0)
tailp = smooth([(3.852, .800, 1.055), (3.875, .74, 1.077), (3.94, .70, 1.086), (4.02, .68, 1.089), (4.186, .602, 1.065), (4.270, .36, 1.004), (4.284, .33, .988), (4.287, .367, .966), (4.279, .477, .926), (4.226, .675, .934), (4.166, .79, .941), (4.093, .859, .962), (3.984, .863, .999), (3.89, .834, 1.034)], 5)
taild = [(4.281, .317, 1.003), (4.263, .421, 1.03), (4.199, .629, 1.052), (4.049, .769, 1.060), (4.144, .792, 1.008), (4.23, .644, .995), (4.264, .534, .976), (4.282, .416, .976)]
TL = patch(tailp, .008)
# ---- Muso: doppio rene, presa bassa, prese laterali
kid = [(0, y, z) for y, z in smooth([(.424, .659), (.416, .695), (.381, .752), (.340, .777), (.28, .784), (.06, .775), (.027, .765), (.018, .735), (.018, .630), (.030, .601), (.07, .590), (.19, .588), (.345, .584), (.386, .595), (.413, .625)], 5)]
FR = (-1, 0, 0)
KD = patch(kid, .012, d=FR); KDi = patch(kid, .012, grow=-.014, d=FR)
half = lambda l: l + [(x, -y, z) for x, y, z in l[::-1]]
LG = patch(half([(.04, .0001, .468), (.066, .442, .464), (.098, .518, .464), (.105, .508, .40), (.116, .487, .33), (.12, .455, .20), (.12, .0001, .20)]), .004, d=FR)
LGi = patch(half([(.04, .0001, .462), (.066, .436, .457), (.067, .396, .392), (.088, .322, .300), (.08, .0001, .290)]), .004, d=FR)
SI = patch(smooth([(.317, .783, .480), (.290, .760, .486), (.262, .728, .462), (.209, .660, .405), (.165, .556, .300), (.20, .61, .292), (.25, .676, .292), (.292, .728, .309), (.332, .777, .351), (.336, .784, .40)], 4), .004)
LIP = fromfront(poly([(-.47, .1), (.47, .1), (.44, .236), (-.44, .236)], .01), -.2, .55)
DIF = fromfront(poly(half2([(0, .452), (.345, .453), (.44, .463), (.53, .491), (.635, .532), (.70, .544), (.95, .546), (.95, .1)]), .006), 3.95, 4.6) ^ fromside(poly([(4.035, .1), (4.075, .285), (4.125, .420), (4.175, .515), (4.24, .60), (4.7, .60), (4.7, .1)], .004), -1.1, 1.1)
# Diffusore: attorno allo scarico (e al suo gemello dall'altra parte) un incavo lucido, in mezzo il pannello opaco con due nervature
POD = lambda d: fromfront(poly([(.385, .2), (.405, .368), (.450, .420), (.520, .450), (.640, .458), (.695, .418), (.730, .320), (.735, .2)], .012).offset(d), 3.95, 4.6)
DEEP = shell(.055, .05) - shell(.085, .05)     # fondo scuro dietro le griglie

rest = SH
def take(mask, hole=None):
    global rest
    r = rest ^ mask; rest = rest - (hole if hole is not None else mask); return r
def split(node, piece, side=None):
    """Divide una porta in vernice, cornice nera e vetro."""
    return piece

cl = curve((1.3, .405), (1.94, .410), (2.423, .423), (2.775, .435), (3.139, .486)); xs = np.linspace(1.3, 3.2, 20)
CREASE = fromside(poly([(x, float(cl(x))) for x in xs] + [(x, float(cl(x)) + .0035) for x in xs[::-1]]))
HND = {n: (x, z, float(plan(x) * prof(z))) for n, x, z in (('f', 2.225, .942), ('r', 3.185, .996))}
for side in (1, -1):
    s = (lambda m: m) if side > 0 else mir
    R_ = 'r' if side > 0 else 'l'
    for name, D, Dg, W in (('f', FD, FDg, FW), ('r', RD, RDg, RW)):
        node = 'door_' + name + R_
        d = take(s(D), s(Dg)) - s(W) - s(CREASE) - s(QW)
        d -= s(M.sphere(1, 40).scale([.062, .022, .036]).translate([HND[name][0], HND[name][2], HND[name][1]]))
        add(node, GLOSS, d ^ s(DLO), True); add(node, PAINT, d - s(DLO), True)
        add('window_' + name + R_, GLASS, (GL ^ s(W.scale([1, 1, 1]))), True)
    add('door_r' + R_, GLASS, GL ^ s(QW), True)
    add('body', GLOSS, take(s(DLO)), True)
    add('body', TRIM, take(s(SKIRT)), True)
WSi = fromfront(poly(wscreen, .02).offset(-.028), .95, 2.1) ^ WTOP(-.035)
add('body', GLOSS, take(WS - WSi), True); take(WSi); add('body', GLASS, GL ^ WSi, True)
# Il cofano finisce lungo il bordo alto dei fari, senza entrarci
NB = box(-1, 1.3, -1, 1, .70, 1.2) - both(lamp(head, .004, grow=.0095))
b = take(BN ^ NB, BNg - both(lamp(head, .004, grow=.006)))
kn = both(KD)
add('bonnet', PAINT, b, True)
LO3, HI3 = (3.55, -.74, 1.16), (4.26, .74, 1.50)
SPA = nets(spoiler, LO3, HI3, .012); SPU = lambda d: nets(lambda x, y, z: under(x, y, z, d), (3.42, -.84, 1.1), (4.42, .84, 1.6), .02)
CUT = box(3.6655, 4.4, -1, 1, 1, 1.6)
SP = SPA ^ SPU(0) ^ CUT; SPB = nets(lambda x, y, z: spoiler(x, y, z) - .004, LO3, HI3, .012) ^ SPU(-.001)
g = take(TG, TGg) - RS - SPB; tl = both(TL)
add('boot', GLASS, GL ^ RS, True)
frame = fromfront(poly(rscreen, .01), 3.66, 4.6)
add('boot', GLOSS, g ^ frame, True); g -= frame
add('body', GLOSS, take(frame - TGg), True)
add('boot', GLOSS, g ^ tl, True); add('boot', PAINT, g - tl, True)
add('body', GLOSS, take(tl), True)
RSKIN = shell(-.0025) - shell(.006); R1 = shell(-.0015) - shell(.006); R2 = shell(-.0035) - shell(.006)
POST = {k: [(x, -y, z) for x, y, z in v] for k, v in {'L': [(3.991, -0.775, 1.063), (4.052, -0.78, 1.06), (4.078, -0.814, 1.036), (4.119, -0.823, 0.999), (4.168, -0.756, 1.014), (4.22, -0.66, 1.005), (4.224, -0.669, 0.98), (4.154, -0.803, 0.963), (4.096, -0.85, 0.98), (4.049, -0.843, 1.017)], 'L2': [(4.251, -0.582, 0.989), (4.285, -0.416, 0.955), (4.281, -0.462, 0.933), (4.257, -0.581, 0.95)], 'rev': [(4.252, -0.525, 1.022), (4.283, -0.374, 0.986), (4.284, -0.405, 0.971), (4.26, -0.534, 0.996)], 'mid': [(4.091, -0.748, 1.066), (4.197, -0.625, 1.054), (4.215, -0.665, 1.013), (4.166, -0.751, 1.022), (4.103, -0.792, 1.044)]}.items()}
MID = patch(tailp, .008, grow=-.010)
for m, mt in ((both(MID), DARKRED), (both(patch(POST['mid'], .006)), RED), (both(patch(smooth(POST['L'], 3), 0)), REDLIT), (both(patch(POST['L2'], .004)), REDLIT), (both(patch(POST['rev'], .003)), RIM)):
    k = {DARKRED: R1, RED: RSKIN}.get(mt, R2); add('boot', mt, (k ^ m) ^ TG, True); add('body', mt, (k ^ m) - TGg, True)
add('body', RED, RSKIN ^ both(patch([(4.189, .825, .532), (4.226, .787, .546), (4.285, .68, .532), (4.285, .68, .508), (4.202, .814, .516)], .003)), True)
pl = half2([(.0, .630), (.30, .624), (.357, .530), (.348, .464), (.277, .424), (0, .421)])
PLT = fromfront(poly(pl, .008), 4.2, 4.6); 
HOLE = ycyl(.053, 0, 1, 0, 0).rotate([0, 0, -90]).translate([3.9, -.55, .362])
take(both(HL))
for m, mt in ((both(HLb), GLOSS), (LG - LGi, TRIM), (LIP, GLOSS)): add('body', mt, take(m), True)
take(HOLE)
add('body', GLOSS, take(both(POD(0)) ^ DIF, both(POD(.002)) ^ DIF), True)
ribs = both(fromfront(poly([(.120, .2), (.124, .2), (.112, .438), (.108, .438)]), 3.95, 4.6) + fromfront(poly([(0, .386), (.394, .386), (.400, .3895), (0, .3895)]), 3.95, 4.6))
take(ribs ^ DIF); add('body', TRIM, take(DIF), True)
add('body', TRIM, take(box(3.40, 4.25, -.76, .76, .1, .325)), True)                       # fondo scuro sotto il paraurti
add('body', TYRE, (shell(.03, .03) - shell(.05, .03)) ^ (ribs + both(POD(.004) - POD(-.002))) ^ DIF)
add('body', GLOSS, both((shell(-.0015) - shell(.006)) ^ patch([(.088, .475, .458), (.078, .425, .445), (.125, .425, .268), (.128, .462, .275)], .003)), True)
SKIN = shell(-.0025) - shell(.006)
SKIN2 = shell(-.0015) - shell(.006)
# ---- Dentro il faro: vetro trasparente, palpebra e lama argento, due occhi con la guida di luce esagonale, freccia, filo cromato in basso
def layer(a, b):
    A, B = (HSS.setdefault(k, None) or HSS.__setitem__(k, hs(k)) or HSS[k] for k in (a, b)); return A - B
HSS = {}
def lampart(mt, m, skin=False):
    m = m ^ HL; add('body', mt, m, skin); add('body', mt, mir(m), skin)
lampart(LENS, layer(.0005, .003), True)
lampart(GLOSS, layer(.003, .070) ^ lamp(head, .004, hole=-.0025))                                 # pareti
lampart(TYRE, layer(.070, .076))                                                                  # fondo
hex1 = [(738, 625), (746, 700), (782, 790), (832, 838), (1078, 798), (1158, 700), (1108, 688)]
hex2 = [(1292, 700), (1306, 765), (1338, 826), (1368, 838), (1548, 804), (1602, 734), (1534, 690)]
eyes = [hex1[:-1] + [(1100, 640), (900, 590)], hex2[:-1] + [(1540, 690), (1400, 672)]]
holes = M.batch_boolean([lamp(e, .004, grow=-.004) for e in eyes], OpType.Add)
lampart(GLOSS, layer(.032, .036) - holes)                                                         # mascherina
lampart(GLOSS, layer(.036, .070) ^ M.batch_boolean([lamp(e, .004, hole=-.006) for e in eyes], OpType.Add))
for l in (hex1, hex2): lampart(LED, layer(.022, .031) ^ lamp(band(l, 27), .0005))
lampart(RIM, layer(.007, .012) ^ lamp([tuple(q) for q in bend([(470, 310), (700, 360), (1050, 465), (1400, 590), (1760, 690)])] + [tuple(q) for q in bend([(1760, 696), (1400, 655), (1100, 622), (870, 590), (720, 545), (610, 470), (540, 410), (440, 372)])], .0005))
lampart(RIM, layer(.008, .014) ^ lamp([(170, 455), (290, 380), (300, 470), (335, 525), (430, 600), (560, 655), (648, 686), (640, 706), (530, 692), (400, 655), (290, 612)], .001))
lampart(GLOSS, layer(.0065, .008) ^ lamp([(470, 640), (560, 668), (625, 692), (540, 682), (470, 664)]))
lampart(RIM, layer(.008, .013) ^ lamp(band(bend([(300, 612), (385, 715), (480, 805), (590, 882), (710, 932), (860, 955), (1200, 962), (1680, 962), (1780, 938), (1850, 880), (1924, 796)]), 17)))
# Riflettori sfaccettati
def gems(pts, r, deep):
    a = lamp(pts, .001); q = np.array(pts, float); u = huv(pts); o = M()
    for i, gx in enumerate(np.arange(u[:, 0].min(), u[:, 0].max() + r, r * 1.5)):
        for gy in np.arange(u[:, 1].min() + (i % 2) * r * .8, u[:, 1].max() + r, r * 1.6):
            p = HO + HT * gx + HB * gy; k = np.linspace(-.12, .12, 601); p = p + HD * k[np.argmin(np.abs(body(*(p + k[:, None] * HD).T) + deep))]
            o += M.sphere(r * 1.25, 6).rotate([30 * i, 20 * i, 15]).translate(list(p))
    return o ^ a
lampart(CHROME, gems([(338, 478), (400, 425), (460, 480), (470, 560), (485, 608), (430, 585), (360, 530)], .0065, .030))
lampart(CHROME, gems([(440, 690), (515, 705), (535, 790), (490, 770)], .0065, .030))
lampart(CHROME, gems([(1682, 708), (1745, 728), (1812, 768), (1780, 800), (1682, 785)], .0055, .030)); lampart(RIM, layer(.024, .030) ^ lamp([(1680, 782), (1778, 798), (1742, 842), (1690, 815)], .001))
for k in range(5): lampart(RIM, layer(.029, .032) ^ lamp([(1800 + 17 * k, 792 + 3 * k), (1808 + 17 * k, 793 + 3 * k), (1782 + 17 * k, 850 - 2 * k), (1774 + 17 * k, 849 - 2 * k)]))
# Gli occhi: lente scura in una cornice satinata, rivolta in avanti
for px, rr in (((945, 716), .029), ((1445, 745), .029)):
    c = onlamp(px, .050); f = lambda m: m.rotate([0, -90, 0]).rotate([0, 0, -14]).translate(list(c))
    lampart(LAMP, f((M.sphere(rr * 1.5, 48).translate([0, 0, -rr * 1.12]) ^ M.cylinder(.06, rr, rr, 48).translate([0, 0, -.02]))))
    lampart(DARKRIM, f(M.revolve(poly([(rr, -.02), (rr + .004, -.02), (rr + .003, .006), (rr, .004)]), 48)))
# Linee di giunzione: passaruota e sportello del carburante
def line(m):
    global rest
    rest = rest - m
for c, rr in ((AX, .488), (RX, .487)):
    line(both(ycyl(rr, .6, 1.2, c, .345, 96) - ycyl(rr - .0035, .5, 1.3, c, .345, 96) - box(0, 5, -2, 2, 0, .30)))
def seam(p, w=.0035): return patch(p + [(x, y, z + w) for x, y, z in p[::-1]], 0)
line(both(seam([(4.09, .862, .968), (4.065, .88, .935), (4.028, .893, .903), (3.90, .90, .852), (3.76, .905, .797)])))
flap = poly([(3.56, .895), (3.74, .890), (3.79, 1.02), (3.60, 1.022)], .02)
line(fromside(flap - flap.offset(-.0035), .5))
for m, mt in ((both(KDi), TYRE), (LGi, MESH), (both(SI), MESH)): take(m); add('body', mt, DEEP ^ m, True)
ring = take(kn - both(KDi)); thin = shell(.012, .025)
add('body', CHROME, ring - thin, True); add('body', GLOSS, ring ^ thin)
# Listelli dei reni
bars = M()
for y in np.linspace(.085, .372, 8):
    k = lambda dy, z: box(-.1, .3, y + dy - .0095, y + dy + .0095, z, z + .001)
    bars += hull(k(-.004, .58), k(.006, .71)) + hull(k(.006, .71), k(-.006, .745)) + hull(k(-.006, .745), k(-.014, .82))
slats = (shell(.008, .025) - shell(.024, .025)) ^ both(bars ^ KDi)
add('body', TRIM, slats, True)
add('body', PAINT, rest, True)
def mirror(x, y, z, inset=0, back=1.690):
    """Calotta dello specchio: bombata davanti, alta verso la portiera e più bassa e raccolta verso l'esterno."""
    t = np.clip((y - .90) / .215, 0, 1.2); top = 1.208 - .012 * t - .046 * t ** 2.2; h = (top - 1.070) / 2; zc = 1.070 + h
    Y = np.abs((y - 1.006) / (.110 - inset)); Z = np.abs((z - zc) / (h - inset)); X = np.clip((1.690 - x) / (.112 - inset), 0, 3)
    f = ((Y ** 3.6 + Z ** 3.0 + X ** 2.5 + 1e-9) ** (1 / 2.9) - 1) * .066
    return smax(smax(f, 1.088 + inset + .006 * t - z, .014), x - back, .010 if inset == 0 else .003)
# ---- Spoiler, specchi, maniglie, scarichi, pinna
BSK = shell(-.0016) - shell(.006)
def badge(p, rr):
    """Stemma a filo: dischi ritagliati da una pelle che segue la carrozzeria. Anello scuro senza scritta, quarti blu e bianchi."""
    d = unit(grad(np.array([p], float)))[0]; u = unit(np.cross([0, 0, 1.], d)); v = np.cross(d, u)     # u a destra e v in alto per chi guarda
    k = lambda m: BSK ^ m.transform([[u[i], v[i], d[i], p[i]] for i in range(3)])
    ring = lambda a, b: k((M.cylinder(.06, rr * a, rr * a, 72) - (M.cylinder(.08, rr * b, rr * b, 72).translate([0, 0, -.01]) if b else M())).translate([0, 0, -.03]))
    q = M.cylinder(.06, rr * .57, rr * .57, 72).translate([0, 0, -.03]); h = M.cube([1, 1, 1])
    a = h.translate([-1, 0, -.5]) + h.translate([0, -1, -.5])
    return (CHROME, ring(1, .95)), (GLOSS, ring(.95, .62)), (CHROME, ring(.62, .57)), (BLUE, k(q ^ a)), (WHITE, k(q - a))
add('boot', PAINT, SP ^ SPU(.004), spoiler); add('boot', GLOSS, SP - SPU(.004))
for node, p, rr in (('body', (.087, 0, .828), .040), ('boot', (4.297, 0, 0.92), .038), ('body', (3.709, .634, 1.245), .036), ('body', (3.709, -.634, 1.245), .036)):
    for mt, m in badge(p, rr): add(node, mt, m, True)
fin = hull(M.sphere(.008, 10).translate([3.42, 0, 1.462]), M.sphere(.008, 10).translate([3.62, 0, 1.43]), M.sphere(.008, 10).translate([3.60, 0, 1.485]), M.sphere(.02, 10).translate([3.55, 0, 1.43]))
add('body', PAINT, fin)
for side in (1, -1):
    s = (lambda m: m) if side > 0 else mir
    R_ = 'r' if side > 0 else 'l'
    dot = lambda x, y, z, q=.030: M.sphere(q, 20).translate([x, y, z])
    if side > 0: CAP, CAPG = [nets(f, (1.54, .88, 1.05), (1.74, 1.15, 1.26), .007) for f in (mirror, lambda x, y, z: mirror(x, y, z, .008, 1.715))]; CAPG = CAPG ^ box(1.684, 1.6912, .5, 1.3, 1, 1.3)
    low_ = hull(box(1.5, 1.8, .86, .861, .9, 1.121), box(1.5, 1.8, 1.16, 1.161, .9, 1.121)); seam_ = low_.translate([0, 0, .0022]) - low_
    sk = (lambda x, y, z: mirror(x, np.abs(y), z))
    add('door_f' + R_, PAINT, s(CAP - low_ - seam_ - CAPG), sk); add('door_f' + R_, GLOSS, s((CAP ^ low_) - CAPG), sk)
    add('door_f' + R_, GLOSS, s(nets(lambda x, y, z: mirror(x, y, z, .003, 1.684), (1.54, .88, 1.05), (1.72, 1.15, 1.26), .007)))
    add('door_f' + R_, CHROME, s(CAPG))
    add('door_f' + R_, GLOSS, s(hull(dot(1.585, .785, 1.052, .019), dot(1.675, .785, 1.050, .017), dot(1.610, .90, 1.092, .019), dot(1.672, .90, 1.092, .017), dot(1.620, .96, 1.108, .016), dot(1.670, .96, 1.108, .015))))
    for n in 'fr':
        x, z, y = HND[n]; yy = lambda dx: float(plan(x + dx) * prof(z))
        add('door_' + n + R_, PAINT, s(hull(M.sphere(.007, 14).translate([x - .122, yy(-.122) + .006, z - .002]), M.sphere(.007, 14).translate([x + .122, yy(.122) + .006, z + .002]),
            M.sphere(1, 24).scale([.055, .010, .016]).translate([x, y + .020, z]), M.sphere(1, 24).scale([.09, .007, .012]).translate([x, y + .014, z]))))
    if side < 0:
        tube = M.revolve(poly([(.0405, 0), (.0405, .150), (.0425, .156), (.0455, .158), (.0475, .154), (.0475, 0)]), 64) ; pipe = lambda m: s(m.rotate([0, 90, 0]).translate([4.155, .55, .362]))
        add('body', CHROME, pipe(tube)); add('body', TYRE, pipe(M.cylinder(.01, .041, .041, 40).translate([0, 0, .06])))

# ---- Pianale, abitacolo, vano motore, bagagliaio
inside = shell(.05, .05)
both_arch = both(M.batch_boolean([ycyl(.426, .50, 1.2, c, .360) for c in (AX, RX)], OpType.Add))
floor = (inside ^ box(.1, 4.3, -1, 1, .1, .30)); add('body', CABIN, floor - both_arch)
liner = both(M.batch_boolean([ycyl(.424, .50, .845, c, .360) - ycyl(.410, .53, 1, c, .360) for c in (AX, RX)], OpType.Add)) ^ inside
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
def cap():
    """Stemma sul coperchio del mozzo, come badge() ma in piano."""
    d = lambda r, z: M.cylinder(z - .0675, r, r, 64).translate([0, 0, .0675]); h = M.cube([1, 1, 1])
    a = h.translate([-1, 0, -.5]) + h.translate([0, -1, -.5]); q = d(.0172, .0690)
    return (CHROME, M.revolve(poly([(.0285, .066), (.0300, .0695), (.0315, .066)]), 64)), (CHROME, d(.0188, .0686) - d(.0172, .08)), (BLUE, q - a), (WHITE, q ^ a)          # wheel() gira poi tutto di 90 gradi


def wheel():
    """Cerchio a cinque doppie razze bicolore: cinque V lucide, tracciate sulla ruota vista di fronte, e razze scure incassate fra una V e l'altra."""
    o = []; Q = .2535
    tyre = [(.250, -.100), (.290, -.114), (.318, -.112), (.337, -.100), (.345, -.078), (.345, -.052), (.338, -.050), (.338, -.042), (.345, -.040), (.345, -.006), (.338, -.004), (.338, .004), (.345, .006), (.345, .040), (.338, .042), (.338, .050),
            (.345, .052), (.345, .078), (.337, .100), (.318, .112), (.300, .1145), (.298, .1125), (.272, .1125), (.270, .1145), (.262, .114), (.250, .104)]
    o.append((TYRE, M.revolve(poly(tyre), 96)))
    o.append((RIM, M.revolve(poly([(.2440, .090), (.2465, .1025), (.2490, .1075), (.2530, .1075), (.2545, .100), (.2545, .085), (.244, .085)]), 120)))
    o.append((DARKRIM, M.revolve(poly([(.226, -.088), (.2535, -.088), (.2535, .088), (.2435, .088), (.236, .040), (.226, .030)]), 96)))
    o.append((GLOSS, M.revolve(poly([(0, -.075), (.226, -.075), (.226, -.055), (0, -.055)]), 48)))
    o.append((CHROME, M.revolve(poly([(.075, -.022), (.170, -.022), (.170, -.004), (.075, -.004)]), 72)))                      # disco
    o.append((DARKRIM, M.cylinder(.06, .078, .074, 48).translate([0, 0, -.03])))
    ang = lambda r, a: np.array([r * np.cos(np.radians(a)), r * np.sin(np.radians(a))])
    P0, K, E = np.array([.192, .030]), ang(.56, 22.6), ang(.975, 24.6)
    def sect(c, d, w, z, t):
        n = np.array([-d[1], d[0]]) / np.linalg.norm(d)
        return [[*((c + n * q * w / 2) * Q), z - h] for q in (-1, 1) for h in (0, t)]
    hp = lambda *l: M.hull_points(np.array(sum(l, []), float))
    sp = M(); dk = []; fd = []
    for k in range(5):
        v = M(); b = M()
        for sg in (1, -1):
            f = lambda c: c * np.array([1, sg])
            a0, a1, a2 = f(P0), f(K), f(E); d1, d2 = a1 - a0, a2 - a1; dm = d1 + d2
            v += hp(sect(a0, d1, .036, .066, .006), sect(a1, dm, .086, .088, .006)) + hp(sect(a1, dm, .086, .088, .006), sect(a2, d2, .040, .0985, .006))
            b += hp(sect(a0, d1, .050, .0615, .040), sect(a1, dm, .096, .0835, .050)) + hp(sect(a1, dm, .096, .0835, .050), sect(a2, d2, .056, .094, .050))
        c0 = P0 * np.array([1, -1])
        v += hp(sect(P0 - [.004, 0], np.array([0, 1.]), .030, .066, .006), sect(c0 - [.004, 0], np.array([0, 1.]), .030, .066, .006))
        b += hp(sect(P0 - [.008, 0], np.array([0, 1.]), .046, .0615, .040), sect(c0 - [.008, 0], np.array([0, 1.]), .046, .0615, .040))
        # Fondo della doppia razza, fra questa V e la prossima
        w0, w1, w2 = [(ang(r, 36 - h), ang(r, 36 + h)) for r, h in ((.18, 22), (.56, 13), (.985, 11))]
        fl = lambda w, z: [[*(q * Q), z - h] for q in w for h in (0, .03)]
        d = hp(fl(w0, .050), fl(w1, .060)) + hp(fl(w1, .060), fl(w2, .066))
        sp += v.rotate([0, 0, 72 * k]); dk.append(b.rotate([0, 0, 72 * k + .01 * k])); fd.append(d.rotate([0, 0, 72 * k]))
    hub = M.cylinder(.060, .050, .043, 48)
    o += [(RIM, sp), *[(DARKRIM, m) for m in dk + fd], (DARKRIM, hub), (GLOSS, M.cylinder(.010, .033, .031, 48).translate([0, 0, .058])), *cap()]
    return [(a, m.rotate([0, 0, 90])) for a, m in o]
W = wheel()
for c, n in ((AX, 'f'), (RX, 'r')):
    for side in (1, -1):
        for mt, m in W:
            m = m.rotate([-90, 0, 0]).translate([c, .785, R]); add('wheel_' + n + ('r' if side > 0 else 'l'), mt if side > 0 else {BLUE: WHITE, WHITE: BLUE}.get(mt, mt), m if side > 0 else mir(m))      # a sinistra i quarti si scambiano, sennò lo stemma è allo specchio
        cal = (M.revolve(poly([(.10, -.045), (.178, -.045), (.178, .03), (.10, .03)]), 48) ^ box(-1, 1, -1, 1, -1, 1).trim_by_plane([1, .0, 0], .07)).rotate([-90, 0, 0]).translate([c, .785, R])
        add('body', DARKRIM, cal if side > 0 else mir(cal))

# ---- Uscita: vertici con normale; sulla pelle esterna la normale è quella esatta della superficie
order = {}
verts, norms, mats, tris, nodes = [], [], [], [], []
for node, mat, m, skin in parts: order.setdefault(node, []).append((mat, m, skin))
base = 0
for node, l in order.items():
    first = sum(len(t) for t in tris)
    glass = 0
    for mat, m, skin in sorted(l, key=lambda q: (q[0] not in (GLASS, LENS), q[0])):
        m = m.as_original().simplify(.0002 if callable(skin) else .0008 if skin else .0006).calculate_normals(38)
        q = m.to_mesh(); vp = np.array(q.vert_properties, float); t = np.array(q.tri_verts, int)
        p, n = vp[:, :3], unit(vp[:, 3:6]); mt = np.full(len(p), mat)
        fl = np.cross(p[t[:, 1]] - p[t[:, 0]], p[t[:, 2]] - p[t[:, 0]]); ok = np.linalg.norm(fl, axis=1) > 1e-10; t = t[ok]; fl = unit(fl[ok])
        if callable(skin) and skin is not body:
            c = p[t].reshape(-1, 3); g = unit(grad(c, skin)).reshape(-1, 3, 3); al = (g.mean(1) * fl).sum(1)
            nn = np.where((al > .5)[:, None, None], g, n[t])
            p2, n2, mm = c, nn.reshape(-1, 3), np.repeat(np.full(len(t), mat), 3)
        elif skin:
            c = p[t].reshape(-1, 3); f0 = np.abs(body(*c.T)).reshape(-1, 3)
            lim = .0035 if mat not in (GLASS, LENS) else .02
            outer = (f0 < lim).all(1) if mat != MESH else np.ones(len(t), bool)
            g = unit(grad(c)).reshape(-1, 3, 3); al = (g[:, 0] * fl).sum(1)
            outer &= np.abs(al) > .6
            nn = n[t].copy(); sg = np.sign(al)[:, None, None]; nn[outer] = (g * sg)[outer]
            depth = (f0 > .006).all(1)
            inner = ((f0 > .03).all(1) | (al < -.3) | ~outer & (f0 > .012).any(1) & (np.abs(al) >= .8)) & (mat == PAINT)
            # Vertici separati per faccia, poi riuniti quando posizione e normale coincidono
            wall = (mat == PAINT) & ~outer & (np.abs(al) < .8) 
            cup = np.zeros(len(t), bool)                                                     # incavo delle maniglie: verniciato
            for hx, hz, hy in HND.values(): cup |= (np.hypot((p[t][..., 0] - hx) / .07, (p[t][..., 2] - hz) / .042) < 1).all(1) & (np.abs(p[t][..., 1]) > hy - .03).all(1)
            inner &= ~cup; wall &= ~cup
            mm = np.where(inner, CABIN, np.where(wall, SEAL, mat)); mm = np.repeat(mm, 3)
            p2, n2 = c, nn.reshape(-1, 3)
        else:
            p2, n2, mm = p[t].reshape(-1, 3), n[t].reshape(-1, 3), np.repeat(np.full(len(t), mat), 3)
        key = np.concatenate([np.round(p2 * 5000), np.round(unit(n2) * 120), mm[:, None]], 1).astype(int)
        u, inv = np.unique(key, axis=0, return_inverse=True); inv = inv.reshape(-1, 3)
        inv = inv[(inv[:, 0] != inv[:, 1]) & (inv[:, 1] != inv[:, 2]) & (inv[:, 0] != inv[:, 2])]
        verts.append(u[:, :3]); norms.append(u[:, 3:6]); mats.append(u[:, 6]); tris.append(inv + base); base += len(u)
        if mat in (GLASS, LENS): glass += len(inv)
    nodes.append([node, first, sum(len(t) for t in tris) - first, glass])
V = np.concatenate(verts); N = np.concatenate(norms); MT = np.concatenate(mats); T = np.concatenate(tris)
print('vertici', len(V), 'triangoli', len(T), {k: n for k, _, n, _ in nodes})
buf = V.astype('<i2').tobytes() + np.concatenate([N, MT[:, None]], 1).astype('i1').tobytes() + T.astype('<u4').tobytes()
out = sys.argv[1]
open(out, 'w').write('/* Modello 3D generato da tools/car3d.py: non modificarlo a mano. */\nvar CAR3D_DATA=' + json.dumps({'n': len(V), 't': len(T), 'nodes': nodes, 'b': base64.b64encode(buf).decode()}, separators=(',', ':')) + ';\n')
print('byte', len(buf))

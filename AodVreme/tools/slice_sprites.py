"""
Seče sličice lika iz 4 lista sprite-ova, poravnava ih po stopalima i izjednačava veličinu lika.

Upotreba:
    python3 tools/slice_sprites.py list1.jpg list2.jpg list3.jpg list4.jpg app/src/main/assets/fighter

Listovi (JPG koje je napravio Gemini):
    1: 5 redova x 4 – osnovna forma sa belom aurom, prelaz u zlatnu, zlatna sa munjama, duga kosa, plava
    2: 5 redova – mirovanje, prelaz u zlatnu, zlatna, dolazak (5), odlazak (5)
    3: 2 reda x 4 – srebrna forma, prelaz plava → srebrna
    4: 3 reda x 4 – prelazi zlatna → munje, munje → duga kosa, duga kosa → plava
Granice redova/kolona ispod važe za tačno te listove; za nove listove ih treba izmeriti ponovo.
Treba: numpy, pillow.
"""
import numpy as np, json, os, sys
from PIL import Image
SHEETS = {1: sys.argv[1], 2: sys.argv[2], 3: sys.argv[3], 4: sys.argv[4]}
# (list, (y0,y1), [granice kolona])  – granice između sličica
def mids(segs, w):
    b = [0]
    for (a0, a1), (c0, c1) in zip(segs, segs[1:]): b.append((a1 + c0) // 2)
    b.append(w); return b
G4 = lambda w: None
ROWS = {
 # list 1: 5 redova x 4
 (1,1): ((0,480),   [(120,310),(486,789),(900,1221),(1315,1650)]),
 (1,2): ((482,980), [(120,311),(448,829),(899,1223),(1313,1651)]),
 (1,3): ((980,1498),[(38,400),(464,818),(889,1244),(1313,1660)]),
 (1,4): ((1498,2005),[(25,407),(450,832),(874,1256),(1296,1677)]),
 (1,5): ((2005,2528),[(21,422),(437,838),(861,1264),(1281,1684)]),
 (2,1): ((60,478),  [(127,324),(577,772),(1033,1227),(1400,1730)]),
 (2,2): ((478,980), [(127,325),(502,840),(962,1296),(1394,1760)]),
 (2,3): ((980,1527),[(42,410),(484,878),(951,1317),(1364,1759)]),
 (2,4): ((1527,1975),None, [0,430,800,1150,1480,1792]),
 (2,5): ((1975,2400),None, [0,420,720,1065,1486,1792]),
 (3,1): ((20,842),  [(142,487),(777,1124),(1411,1758),(2050,2396)]),
 (3,2): ((842,1696),[(27,587),(682,1222),(1413,1752),(2044,2383)]),
 (4,1): ((40,690),  [(65,465),(555,1000),(1156,1433),(1589,1996)]),
 (4,2): ((690,1370),[(63,476),(553,996),(1041,1529),(1593,1995)]),
 (4,3): ((1370,2048),[(50,473),(560,995),(1150,1418),(1560,2002)]),
}
SEQ = {  # ime: (list, red, sličice)
 'idle':      (2,1,[0,1,2,3]),
 'arrive':    (2,4,[0,1,2,3,4]),
 'depart':    (2,5,[0,1,2,3,4]),
 'base':      (1,1,[1,2,3]),
 't_gold':    (1,2,[0,1,2,3]),
 'gold':      (2,3,[0,1,2,3]),
 't_gold2':   (4,1,[0,1,2,3]),
 'gold2':     (1,3,[0,1,2,3]),
 't_gold3':   (4,2,[0,1,2,3]),
 'gold3':     (1,4,[0,1,2,3]),
 't_blue':    (4,3,[0,1,2,3]),
 'blue':      (1,5,[0,1,2,3]),
 't_silver':  (3,2,[0,1,2,3]),
 'silver':    (3,1,[0,1,2,3]),
}
imgs = {k: np.asarray(Image.open(v).convert('RGB')).astype(np.int32) for k, v in SHEETS.items()}
def cells(sheet, row):
    (y0, y1), segs, *rest = ROWS[(sheet, row)]
    w = imgs[sheet].shape[1]
    b = rest[0] if segs is None else mids(segs, w)
    return [imgs[sheet][y0:y1, b[i]:b[i+1]] for i in range(len(b)-1)]
def orange(c):   # tamnoplavi delovi odeće: potkošulja, pojas, narukvice, čizme
    r, g, b = c[..., 0], c[..., 1], c[..., 2]
    return (b > 90) & (b - r > 50) & (b - g > 45) & (r < 110) & (g < 120)
def anchor(c):
    lum = c.max(2); m = lum > 45
    ys, xs = np.nonzero(m)
    o = orange(c); oy, ox = np.nonzero(o)
    if len(ox) > 150:
        ax = (np.percentile(ox, 5) + np.percentile(ox, 95)) / 2
        oh = np.percentile(oy, 98) - np.percentile(oy, 2)
        # stopala: najniži svetli piksel u okolini lika
        near = m[:, max(0, int(ax - oh * 0.8)):int(ax + oh * 0.8)]
        ny = np.nonzero(near.any(1))[0]
        ay = ny.max() if len(ny) else ys.max()
        return ax, ay, oh
    return (xs.min() + xs.max()) / 2, ys.max(), None
TARGET_OH = 120.0     # visina od vrata do čizama u izlaznim pikselima
CW, CH, AX, AY = 256, 260, 128, 252
out_dir = sys.argv[5]; os.makedirs(out_dir, exist_ok=True)
meta = {}
# razmera: lanac poklapanja visine figure (sa aurom) između susednih sekvenci iste forme
def bh(name, k):
    sh, row, idx = SEQ[name]; c = cells(sh, row)[idx[k]]
    ys = np.nonzero((c.max(2) > 45).any(1))[0]; return ys.max() - ys.min() + 1
base_s = TARGET_OH / np.median([anchor(cells(1, 1)[i])[2] for i in (1, 2, 3)])
sc = {'base': base_s, 't_gold': base_s, 'gold2': base_s, 'gold3': base_s, 'blue': base_s}
sc['gold'] = sc['t_gold'] * bh('t_gold', 3) / bh('gold', 0)
sc['idle'] = sc['t_gold'] * bh('t_gold', 0) / bh('idle', 0)
sc['arrive'] = sc['idle'] * bh('idle', 0) / bh('arrive', 4)
sc['depart'] = sc['idle'] * bh('idle', 0) / bh('depart', 0)
for t, prev, nxt in (('t_gold2', 'gold', 'gold2'), ('t_gold3', 'gold2', 'gold3'), ('t_blue', 'gold3', 'blue')):
    sc[t] = (sc[prev] * bh(prev, 0) / bh(t, 0) + sc[nxt] * bh(nxt, 0) / bh(t, 3)) / 2
sc['t_silver'] = sc['blue'] * bh('blue', 0) / bh('t_silver', 0)
sc['silver'] = sc['t_silver'] * bh('t_silver', 3) / bh('silver', 0)
print({k: round(v, 3) for k, v in sc.items()})
for name, (sh, row, idx) in SEQ.items():
    cs = cells(sh, row)
    an = [anchor(cs[i]) for i in idx]
    scale = sc[name]
    # sličice bez lika (bljesak, linije) uzimaju sidro od susedne sa likom u istom redu
    xs_known = [a[0] for a in an if a[2]]; ys_known = [a[1] for a in an if a[2]]
    files = []
    for k, i in enumerate(idx):
        c = cs[i]; ax, ay, oh = an[k]
        if oh is None and xs_known:
            ax = np.median(xs_known); ay = np.median(ys_known)
        im = Image.fromarray(c.astype(np.uint8))
        im = im.resize((max(1, round(im.width * scale)), max(1, round(im.height * scale))), Image.BOX)
        a = np.asarray(im).astype(np.int32)
        lum = a.max(2)
        alpha = np.clip((lum - 22) * 8, 0, 255)
        rgba = np.dstack([a, alpha]).astype(np.uint8)
        canvas = Image.new('RGBA', (CW, CH), (0, 0, 0, 0))
        px, py = round(AX - ax * scale), round(AY - ay * scale)
        canvas.paste(Image.fromarray(rgba, 'RGBA'), (px, py), Image.fromarray(rgba, 'RGBA'))
        fn = '%s_%d.png' % (name, k); canvas.save(os.path.join(out_dir, fn)); files.append(fn)
    meta[name] = len(files)
    print(name, 'scale %.3f' % scale, len(files))

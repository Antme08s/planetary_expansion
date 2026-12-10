"""Rocas de Marte e Ignis (1.0.5), sacadas del atlas de texturas que cedió la autora a Antonio (ore_pack/atlas.png).

Cada textura de 16x16 se muestrea de su casilla del atlas (captura con ~5 px por texel). Marte conserva los colores de la
roca salmón; Ignis recolorea la roca oliva a basalto oscuro y deja las grietas de lava naranjas.
Uso: python3 -I tools/designs/rock_families.py            (escribe tools/designs/rocks/*.png)
     python3 -I tools/designs/rock_families.py --preview <png>
"""
import os
import sys

import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ATLAS = np.asarray(Image.open(os.path.join(HERE, "ore_pack", "atlas.png")).convert("RGB")).astype(float)
CX = [25, 119, 214, 308, 404, 499, 594, 688, 782, 877, 971]
RY = [18, 112, 206, 300, 395, 490, 584, 679, 775, 869, 964]


def tile(c, r, ox=3.5, oy=2.5, size=79.0, inset=0.3):
    x0, y0 = CX[c] + ox, RY[r] + oy
    out = np.zeros((16, 16, 3))
    s = size / 16
    for ty in range(16):
        for tx in range(16):
            xa, ya, h = x0 + (tx + 0.5) * s, y0 + (ty + 0.5) * s, s * (0.5 - inset)
            out[ty, tx] = ATLAS[int(round(ya - h)):int(round(ya + h)) + 1, int(round(xa - h)):int(round(xa + h)) + 1].reshape(-1, 3).mean(0)
    return out


def fix_edge(a):
    """La última columna de la captura arrastra el marco gris de la casilla: se rehace con sus vecinas."""
    a = a.copy()
    a[:, 15] = 0.5 * (a[:, 14] + a[:, 0])
    return a


def smooth(a):
    """Promedio ligero con los vecinos (para las piedras lisas, que en la captura salen con ruido)."""
    p = np.pad(a, ((1, 1), (1, 1), (0, 0)), mode="wrap")
    return 0.5 * a + 0.5 * (p[:-2, 1:-1] + p[2:, 1:-1] + p[1:-1, :-2] + p[1:-1, 2:]) / 4


def seamless(a, w=2):
    """Suaviza los bordes para que el bloque repetido no deje costuras: mezcla cada borde con el contrario."""
    a = a.copy()
    for k in range(w):
        f = 0.5 * (1 - k / w) * 0.8
        a[:, k] = a[:, k] * (1 - f) + a[:, 15 - k] * f
        a[:, 15 - k] = a[:, 15 - k] * (1 - f) + a[:, k] * f
        a[k, :] = a[k, :] * (1 - f) + a[15 - k, :] * f
        a[15 - k, :] = a[15 - k, :] * (1 - f) + a[k, :] * f
    return a


def quant(a, k=7):
    """Reduce a pocos colores (la captura es borrosa): cada texel va al color más cercano de una paleta de k tonos."""
    px = a.reshape(-1, 3)
    r = np.random.RandomState(3)
    c = px[r.choice(len(px), k, replace=False)].copy()
    for _ in range(25):
        l = ((px[:, None] - c[None]) ** 2).sum(-1).argmin(1)
        for q in range(k):
            if (l == q).any():
                c[q] = px[l == q].mean(0)
    l = ((px[:, None] - c[None]) ** 2).sum(-1).argmin(1)
    return c[l].reshape(16, 16, 3)


def to_img(a):
    return Image.fromarray(np.clip(a, 0, 255).astype("uint8"), "RGB")


RAMP_ROCK = [(16, 13, 15), (28, 24, 25), (42, 37, 37), (58, 51, 50), (76, 67, 64)]


def ramp(t, ramp_):
    t = min(1, max(0, t)) * (len(ramp_) - 1)
    i = min(len(ramp_) - 2, int(t))
    f = t - i
    return [ramp_[i][k] * (1 - f) + ramp_[i + 1][k] * f for k in range(3)]


def basalt(a, lo_hi=None, ramp_=RAMP_ROCK):
    """Roca oliva -> basalto oscuro (la luminosidad se conserva para que no pierda relieve)."""
    L = a.mean(-1)
    lo, hi = lo_hi or (np.percentile(L, 8), np.percentile(L, 92))
    out = np.zeros_like(a)
    for y in range(16):
        for x in range(16):
            out[y, x] = ramp((L[y, x] - lo) / max(1, hi - lo), ramp_)
    return out


def lava_crust(a):
    """Grietas de lava naranjas sobre basalto oscuro."""
    out = a.copy()
    R, G, B = a[..., 0], a[..., 1], a[..., 2]
    lava = (R > 140) & (R > B + 60)
    rock_L = a.mean(-1)
    lo, hi = np.percentile(rock_L[~lava], 4), np.percentile(rock_L[~lava], 96)
    for y in range(16):
        for x in range(16):
            if lava[y, x]:
                c = a[y, x]
                out[y, x] = (min(255, c[0] * 1.04), min(255, c[1] * 0.92), c[2] * 0.7)     # un poco más rojizo
            else:
                out[y, x] = ramp((rock_L[y, x] - lo) / max(1, hi - lo), RAMP_ROCK)
    return out


def is_lava(a):
    R, G, B = a[..., 0], a[..., 1], a[..., 2]
    return (R > 150) & (R > B + 70) & (G > 50)


def edge_ring(a, ring):
    """Borde común (1.0.5): el anillo exterior de 1 px pasa a ser siempre el mismo (simétrico: igual en los cuatro lados y
    leído al revés), así dos bloques cualesquiera, con cualquier giro, se tocan con bordes idénticos y no queda el dibujo
    de grietas cortado. El segundo anillo se queda como estaba, salvo si tenía lava pegada al borde (la lava no llega a tocar
    el anillo, que es roca)."""
    a = a.copy()
    for i in range(16):
        a[0, i] = ring[i]
        a[15, i] = ring[i]
        a[i, 0] = ring[i]
        a[i, 15] = ring[i]
    return a


def lava_stubs(a, ring, mask, seed):
    """Entradas de lava irregulares: por cada píxel de lava del anillo la grieta entra 1-3 px con desvíos al azar y tonos al
    azar de la propia lava (distintos en cada corteza; solo el anillo es común). Así el borde sigue la red de grietas del centro
    en lugar de formar celdas redondeadas."""
    rnd = np.random.RandomState(seed)
    a = a.copy()
    lava = a[is_lava(a)]
    Lv = lava.mean(-1)
    lava = lava[(Lv >= np.percentile(Lv, 30)) & (Lv <= np.percentile(Lv, 90))]
    for rot in range(4):
        b = np.rot90(a, rot).copy()
        for c in range(16):
            if not mask[c]:
                continue
            x = c
            depth = rnd.choice([1, 2, 2, 3])
            for d in range(1, depth + 1):
                if rnd.rand() < 0.4:
                    x = min(14, max(1, x + rnd.choice([-1, 1])))
                if is_lava(b[d:d + 1, x:x + 1])[0, 0] or rnd.rand() < 0.85:
                    b[d, x] = lava[rnd.randint(len(lava))]
        a = np.rot90(b, -rot).copy()
    return a


def ring_from(textures, seed=11):
    """Anillo común de 1 px (palindrómico): roca de tonos medios-oscuros de las cortezas con tramos de lava irregulares.
    Devuelve (colores, máscara de lava)."""
    r = np.random.RandomState(seed)
    px = []
    lv = []
    for t in textures:
        m = is_lava(t)
        px.extend(t[~m].tolist())
        lv.extend(t[m].tolist())
    px, lv = np.array(px), np.array(lv)
    Ll = lv.mean(-1)
    lv = lv[(Ll >= np.percentile(Ll, 30)) & (Ll <= np.percentile(Ll, 90))]
    px = px[(px[:, 0] - px[:, 2]) < 35]
    L = px.mean(-1)
    lo, hi = np.percentile(L, 3), np.percentile(L, 55)
    pool = px[(L >= lo) & (L <= hi)]
    half_mask = [bool(c) for c in LAVA_HALF]
    mask = half_mask + half_mask[::-1]
    half = [lv[r.randint(len(lv))] if m else pool[r.randint(len(pool))] for m in half_mask]
    return half + half[::-1], mask


LAVA_HALF = (0, 0, 1, 1, 1, 0, 1, 0)


def synth_seams(a, seed=5):
    """Hace que el bloque encaje consigo mismo: las filas y columnas del borde se rehacen copiando trozos parecidos
    del propio dibujo (el centro no se toca)."""
    rnd = np.random.RandomState(seed)
    S = np.roll(a, (8, 8), axis=(0, 1)).copy()
    band = np.zeros((16, 16), bool)
    band[7:9, :] = True
    band[:, 7:9] = True
    known = ~band
    src_ok = ~band.copy()
    R = 2
    order_n = lambda y, x: sum(known[(y + dy) % 16, (x + dx) % 16] for dy in (-1, 0, 1) for dx in (-1, 0, 1) if dy or dx)
    todo = [(y, x) for y in range(16) for x in range(16) if band[y, x]]
    while todo:
        todo.sort(key=lambda p: -order_n(*p))
        y, x = todo.pop(0)
        best, bq = None, None
        for qy in range(16):
            for qx in range(16):
                if not src_ok[qy, qx]:
                    continue
                ssd, n = 0.0, 0
                for dy in range(-R, R + 1):
                    for dx in range(-R, R + 1):
                        if dy == 0 and dx == 0:
                            continue
                        ty, tx = (y + dy) % 16, (x + dx) % 16
                        sy, sx = (qy + dy) % 16, (qx + dx) % 16
                        if known[ty, tx] and src_ok[sy, sx]:
                            ssd += ((S[ty, tx] - S[sy, sx]) ** 2).sum() * (1.0 / (1 + dy * dy + dx * dx))
                            n += 1
                if n < 4:
                    continue
                score = ssd / n + rnd.rand() * 2
                if best is None or score < best:
                    best, bq = score, (qy, qx)
        if bq is not None:
            S[y, x] = S[bq]
        known[y, x] = True
    return np.roll(S, (-8, -8), axis=(0, 1))


def inpaint_border(a, ring, seed=3, R=2):
    """Pone el anillo común y rellena las dos filas/columnas siguientes copiando trozos del propio centro que encajen con el anillo
    y con lo que ya hay (síntesis por parches): las grietas y piedras del anillo siguen hacia dentro con la misma forma
    irregular que el centro. Los píxeles del centro (3..12) no se tocan."""
    rnd = np.random.RandomState(seed)
    S = a.astype(float).copy()
    known = np.zeros((16, 16), bool)
    known[3:13, 3:13] = True
    for i in range(16):
        for (y, x) in ((0, i), (15, i), (i, 0), (i, 15)):
            S[y, x] = ring[i]
            known[y, x] = True
    src = np.zeros((16, 16), bool)
    src[3 + R:13 - R, 3 + R:13 - R] = True
    unknown = [(y, x) for y in range(16) for x in range(16) if not known[y, x]]
    while unknown:
        def nk(p):
            y, x = p
            return sum(known[y + dy, x + dx] for dy in (-1, 0, 1) for dx in (-1, 0, 1)
                       if 0 <= y + dy < 16 and 0 <= x + dx < 16)
        unknown.sort(key=lambda p: -nk(p))
        y, x = unknown.pop(0)
        best, bq = None, None
        for qy in range(3 + R, 13 - R):
            for qx in range(3 + R, 13 - R):
                ssd, n = 0.0, 0
                for dy in range(-R, R + 1):
                    for dx in range(-R, R + 1):
                        ty, tx = y + dy, x + dx
                        if (dy or dx) and 0 <= ty < 16 and 0 <= tx < 16 and known[ty, tx]:
                            ssd += ((S[ty, tx] - S[qy + dy, qx + dx]) ** 2).sum() / (1 + dy * dy + dx * dx)
                            n += 1
                if n < 3:
                    continue
                sc = ssd / n + rnd.rand() * 30
                if best is None or sc < best:
                    best, bq = sc, (qy, qx)
        if bq is not None:
            S[y, x] = S[bq]
        known[y, x] = True
    return np.clip(S, 0, 255).astype(a.dtype)


LAVA_HALF = (0, 0, 1, 1, 0, 1, 1, 0)
CRUST_EDGES = False


def build():
    out = {}
    # Marte: roca salmón del paquete
    out["martian_rock"] = quant(seamless(fix_edge(tile(6, 3))), 8)
    out["martian_rock_bricks"] = quant(fix_edge(tile(8, 3)), 8)
    # 1.0.5.1: cara de arriba lisa y cara de abajo empedrada, como la arenisca (el lado sigue siendo martian_rock)
    out["martian_rock_top"] = quant(seamless(fix_edge(tile(8, 2))), 8)
    out["martian_rock_bottom"] = quant(seamless(fix_edge(tile(7, 4))), 8)
    out["polished_martian_rock"] = quant(seamless(fix_edge(tile(7, 3))), 7)
    # Ignis: basalto oscuro y corteza de lava (tres variantes)
    out["ignis_rock"] = basalt(quant(seamless(fix_edge(tile(3, 6))), 7))
    out["ignis_rock_bricks"] = basalt(quant(fix_edge(tile(3, 7)), 7))
    out["polished_ignis_rock"] = basalt(quant(seamless(smooth(fix_edge(tile(2, 9)))), 5))
    for i, (c, r) in enumerate(((10, 5), (9, 6), (10, 7))):
        out[f"ignis_crust_{i}"] = lava_crust(quant(seamless(fix_edge(tile(c, r))), 9))
    # bordes (1.0.5): las cortezas comparten anillo exterior; la roca pulida de Ignis encaja consigo misma
    crusts = [f"ignis_crust_{i}" for i in range(3)]
    if CRUST_EDGES:  # desactivado: a Antonio no le convenció el resultado, las cortezas quedan como la extracción original
        ring, mask = ring_from([out[n] for n in crusts])
        for k, n in enumerate(crusts):
            out[n] = inpaint_border(out[n], ring, 3 + k)
    out["polished_ignis_rock"] = synth_seams(out["polished_ignis_rock"])
    return {k: to_img(v) for k, v in out.items()}


def preview(path):
    imgs = build()
    S = 4
    names = list(imgs)
    sheet = Image.new("RGB", (4 * (32 * S + 8), 2 * (32 * S + 24)), (30, 30, 34))
    d = ImageDraw.Draw(sheet)
    for i, n in enumerate(names):
        big = Image.new("RGB", (32, 32))
        for a in (0, 16):
            for b in (0, 16):
                big.paste(imgs[n], (a, b))
        x, y = (i % 4) * (32 * S + 8) + 4, (i // 4) * (32 * S + 24) + 4
        sheet.paste(big.resize((32 * S, 32 * S), Image.NEAREST), (x, y))
        d.text((x, y + 32 * S + 2), n, fill=(220, 220, 220))
    sheet.save(path)


def mixed_preview(path, imgs_old, imgs_new):
    """Cortezas mezcladas con giros al azar (como salen en el juego) y la roca pulida repetida, antes y después."""
    import random
    S = 5
    sheet = Image.new("RGB", (2 * (64 * S + 12) + 8, 2 * (64 * S + 24)), (30, 30, 34))
    d = ImageDraw.Draw(sheet)
    for col, (label, imgs) in enumerate((("antes", imgs_old), ("despues", imgs_new))):
        rnd = random.Random(7)
        big = Image.new("RGB", (64, 64))
        for ty in range(4):
            for tx in range(4):
                t = imgs[f"ignis_crust_{rnd.randrange(3)}"].rotate(90 * rnd.randrange(4))
                big.paste(t, (tx * 16, ty * 16))
        x = 4 + col * (64 * S + 12)
        sheet.paste(big.resize((64 * S, 64 * S), Image.NEAREST), (x, 4))
        d.text((x, 64 * S + 6), "ignis_crust " + label, fill=(220, 220, 220))
        big = Image.new("RGB", (64, 64))
        for ty in range(4):
            for tx in range(4):
                big.paste(imgs["polished_ignis_rock"], (tx * 16, ty * 16))
        sheet.paste(big.resize((64 * S, 64 * S), Image.NEAREST), (x, 64 * S + 24 + 4))
        d.text((x, 2 * 64 * S + 26), "polished_ignis_rock " + label, fill=(220, 220, 220))
    sheet.save(path)


if __name__ == "__main__":
    if len(sys.argv) > 2 and sys.argv[1] == "--mixed":
        new = build()
        old = {n: Image.open(os.path.join(HERE, "rocks", n + ".png")).convert("RGB") for n in new}
        mixed_preview(sys.argv[2], old, new)
    elif len(sys.argv) > 2 and sys.argv[1] == "--preview":
        preview(sys.argv[2])
    else:
        os.makedirs(os.path.join(HERE, "rocks"), exist_ok=True)
        for n, im in build().items():
            im.save(os.path.join(HERE, "rocks", n + ".png"))
        print("ok")

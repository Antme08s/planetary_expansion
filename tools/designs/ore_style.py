"""Menas con otro estilo (1.0.5): vetas grandes, redondeadas y con volumen sobre la piedra de cada planeta.

Referencia: un paquete de texturas que mostró Antonio (menas como manchas gruesas con borde de luz arriba a la
izquierda, sombra abajo a la derecha y un hueco oscuro en la roca alrededor). Aquí no se copia nada de él: las manchas se
generan por código y se pintan con los colores del mineral. La forma de cada mineral sigue la idea de Minecraft:
  chunks  hierro, cobre, oro, zinc, titanio, azufre: manchas gordas y redondas, a veces con granos de otro color
  blobs   carbón: terrones oscuros de borde duro
  ruby    redstone: muchos granos pequeños, juntos, con un punto brillante
  strands lapislázuli: trozos angulosos (bloques achaflanados) con una faceta clara
  gems    diamante: rombos pequeños con un destello blanco
  specks  esmeralda: pocas gemas más grandes y facetadas
Uso: ore(rng, piedra, [color, claro, oscuro], forma) → imagen 16x16.
"""
import math

from PIL import Image

T = 16
LIGHT = (-0.6, -0.8)       # la luz viene de arriba a la izquierda


def _rgb(c):
    return tuple(max(0, min(255, int(v))) for v in c[:3])


def _mix(a, b, k):
    return tuple(a[i] + (b[i] - a[i]) * k for i in range(3))


def _tones(base, light, dark):
    """Cinco tonos, de la sombra al destello."""
    base = tuple(v * 0.94 for v in base)
    return [_rgb(_mix(dark, (0, 0, 0), 0.45)), _rgb(dark), _rgb(base), _rgb(_mix(base, light, 0.55)), _rgb(_mix(base, light, 0.95))]


# parámetros de cada forma: (nº de manchas, radio mínimo, radio máximo, métrica, ruido de borde)
SHAPES = {
    "chunks": dict(n=(5, 6), r=(1.5, 3.0), metric="round", wob=0.13, gap=1.0),
    "blobs": dict(n=(6, 7), r=(1.3, 2.9), metric="mixed", wob=0.18, gap=0.8),
    "ruby": dict(n=(10, 12), r=(0.9, 1.6), metric="round", wob=0.12, gap=0.55, spread=3.4),
    "strands": dict(n=(4, 5), r=(1.5, 2.7), metric="square", wob=0.1, gap=1.0),
    "gems": dict(n=(5, 6), r=(1.4, 2.1), metric="diamond", wob=0.0, gap=1.0),
    "specks": dict(n=(3, 4), r=(1.8, 2.7), metric="diamond", wob=0.0, gap=1.0),
}
ALIAS = {"dots": "ruby"}

# granos de otro color dentro de las manchas (cobre: óxido verdoso)
ACCENT = {(222, 124, 82): ((92, 190, 150), 0.07)}


# Menas del paquete de texturas de Antonio (cedidas por su autora, sin uso): solo las manchas, extraídas a 16x16 de la captura
# (la de mejor resolución) que mandó (tools/designs/ore_pack/*.png, con transparencia). Se pegan tal cual sobre la piedra del planeta; el resto de
# azufre sigue con las manchas generadas arriba (las gemas y la redstone de arriba quedaron de reserva). Redstone, lapislázuli,
# diamante y esmeralda usan la silueta de otras menas del paquete recoloreadas.
import os
PACK_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "ore_pack")
PACK = {(214, 176, 150): "iron", (250, 214, 70): "gold", (222, 124, 82): "copper", (122, 140, 168): "titanium",
        (46, 46, 54): "coal", (170, 190, 180): "zinc",
        (220, 30, 30): "redstone", (90, 230, 220): "diamond", (40, 200, 90): "emerald", (40, 80, 200): "lapis",
        (232, 214, 72): "sulfur"}


def _pack_ore(rng, stone_img, name):
    layer = Image.open(os.path.join(PACK_DIR, name + ".png")).convert("RGBA")
    if rng.random() < 0.5:
        layer = layer.transpose(Image.FLIP_LEFT_RIGHT)
    cells = {(x, y) for y in range(T) for x in range(T) if layer.getpixel((x, y))[3]}
    img = stone_img.copy().convert("RGBA")
    px = img.load()
    for (x, y) in cells:                                    # hueco suave en la roca alrededor de la mancha
        for dx, dy, k in ((0, -1, 0.8), (-1, 0, 0.82), (0, 1, 0.9), (1, 0, 0.9)):
            q = (x + dx, y + dy)
            if q not in cells and 0 <= q[0] < T and 0 <= q[1] < T:
                c = stone_img.getpixel(q)[:3]
                px[q] = (int(c[0] * k), int(c[1] * k), int(c[2] * k), 255)
    for (x, y) in cells:
        px[x, y] = layer.getpixel((x, y))
    return img


def pack_named(rng, stone_img, name):
    """Mena del paquete por nombre (cristal cerúleo, oxilita...)."""
    return _pack_ore(rng, stone_img, name)


def _dist(metric, dx, dy):
    if metric == "diamond":
        return (abs(dx) + abs(dy)) / 1.15
    if metric == "square":
        return max(abs(dx), abs(dy)) * 0.86 + 0.0 * (abs(dx) + abs(dy))
    if metric == "mixed":
        return 0.5 * math.hypot(dx, dy) + 0.38 * max(abs(dx), abs(dy))
    return math.hypot(dx, dy)


def _place(rng, spec):
    """Centros de las manchas: lo bastante separados para que cada una se vea, repartidos por todo el bloque."""
    n = rng.randint(*spec["n"])
    blobs = []
    tries = 0
    while len(blobs) < n and tries < 900:
        tries += 1
        r = rng.uniform(*spec["r"]) if blobs else spec["r"][1] * rng.uniform(0.85, 1.0)
        if spec.get("spread"):                      # granos juntos, en racimo hacia el centro
            cx, cy = rng.gauss(8, spec["spread"]), rng.gauss(8, spec["spread"])
            cx, cy = min(T - r, max(r, cx)), min(T - r, max(r, cy))
        else:
            cx, cy = rng.uniform(r * 0.9, T - r * 0.9), rng.uniform(r * 0.9, T - r * 0.9)
        need = spec["gap"]
        if all(math.hypot(cx - b[0], cy - b[1]) >= (r + b[2]) * 0.9 + need - 0.7 for b in blobs):
            blobs.append((cx, cy, r, rng.random() * 6.28))
    return blobs


# ---- gemas (diamante, esmeralda) y redstone (1.0.5, 2.ª versión): piezas con caras, brillo y borde oscuro ----
# H = destello, L = luz, M = medio, D = sombra
GEM_BIG = [[".HL.", "HLMD", "LMMD", ".DD."],
           ["..HL..", ".HLMD.", "HLMMDD", ".LMDD.", "..DD.."],
           [".HLL.", "HLMMD", "LMMMD", "LMMDD", ".DDD."]]
GEM_SMALL = [[".L.", "LMD", ".D."], [".HL.", "LMMD", ".DD."], ["HL", "MD"]]


def _tones4(base, light, dark):
    h = _rgb(_mix(light, (255, 255, 255), 0.7))
    return {"H": h, "L": _rgb(_mix(base, light, 0.75)), "M": _rgb(base), "D": _rgb(_mix(dark, base, 0.2))}


def _gems(rng, stone_img, colors, big, small):
    img = stone_img.copy().convert("RGBA")
    px = img.load()
    tones = _tones4(*colors)
    occ, placed = set(), []

    def put(tpl):
        if rng.random() < 0.5:
            tpl = [r[::-1] for r in tpl]                    # espejo (la luz cae igual: se reescribe H/L/D abajo)
            tpl = [r.replace("L", "x").replace("D", "L").replace("x", "D") if False else r for r in tpl]
        w, h = len(tpl[0]), len(tpl)
        best = None
        for _ in range(400):
            ox, oy = rng.randint(0, T - w), rng.randint(0, T - h)
            pts = {(ox + dx, oy + dy) for dy, row in enumerate(tpl) for dx, ch in enumerate(row) if ch != "."}
            if any((x + a, y + b) in occ for x, y in pts for a in (-1, 0, 1) for b in (-1, 0, 1)):
                continue
            sc = abs(ox + w / 2 - 8) + abs(oy + h / 2 - 8) + rng.random() * 5
            if best is None or sc < best[0]:
                best = (sc, ox, oy, pts)
        if best is None:
            return
        _, ox, oy, pts = best
        occ.update(pts)
        for dy, row in enumerate(tpl):
            for dx, ch in enumerate(row):
                if ch != ".":
                    placed.append(((ox + dx, oy + dy), ch))

    for tpl in rng.sample(GEM_BIG, min(big, len(GEM_BIG))):
        put(tpl)
    for _ in range(small):
        put(rng.choice(GEM_SMALL))
    cells = {p for p, _ in placed}
    for (x, y) in cells:
        for dx, dy, k in ((0, -1, 0.55), (-1, 0, 0.58), (-1, -1, 0.66), (1, -1, 0.7), (-1, 1, 0.7), (0, 1, 0.74), (1, 0, 0.76), (1, 1, 0.8)):
            q = (x + dx, y + dy)
            if q not in cells and 0 <= q[0] < T and 0 <= q[1] < T:
                c = stone_img.getpixel(q)[:3]
                px[q] = (int(c[0] * k * 0.97), int(c[1] * k), min(255, int(c[2] * k * 1.04)), 255)
    for (p, ch) in placed:
        px[p] = tones[ch] + (255,)
    return img


def _redstone(rng, stone_img, colors):
    """Redstone: terrones rojos con brillo y unos granos que resplandecen."""
    base, light, dark = colors
    img = ore(rng, stone_img, [(214, 30, 30), (255, 96, 76), (130, 8, 8)], "chunks", _inner=True)
    px = img.load()
    glow = [(x, y) for y in range(T) for x in range(T) if px[x, y][0] > 200 and px[x, y][1] > 70]
    rng.shuffle(glow)
    for (x, y) in glow[:5]:
        px[x, y] = (255, 176, 150, 255)
    return img


def ore(rng, stone_img, colors, shape, _inner=False):
    if not _inner and tuple(colors[0]) in PACK:
        return _pack_ore(rng, stone_img, PACK[tuple(colors[0])])
    if not _inner and shape in ("gems", "specks"):
        if shape == "gems":
            return _gems(rng, stone_img, colors, 2, 5)
        return _gems(rng, stone_img, colors, 3, 3)
    if not _inner and shape in ("ruby", "dots"):
        return _redstone(rng, stone_img, colors)
    if tuple(colors[0]) in PACK:
        return _pack_ore(rng, stone_img, PACK[tuple(colors[0])])
    spec = SHAPES.get(ALIAS.get(shape, shape), SHAPES["chunks"])
    base, light, dark = colors
    tones = _tones(base, light, dark)
    accent = ACCENT.get(tuple(base))
    img = stone_img.copy().convert("RGBA")
    px = img.load()
    blobs = _place(rng, spec)
    owner = {}
    for (cx, cy, r, ph) in blobs:
        for y in range(T):
            for x in range(T):
                dx, dy = x + 0.5 - cx, y + 0.5 - cy
                d = _dist(spec["metric"], dx, dy) / r
                if spec["wob"]:
                    d += spec["wob"] * math.sin(math.atan2(dy, dx) * 3 + ph) * min(1.0, d)
                    d += rng.uniform(-0.06, 0.06)
                if d <= 1.0:
                    k = owner.get((x, y))
                    if k is None or d < k[0]:
                        owner[(x, y)] = (d, cx, cy, r)
    cells = set(owner)
    # 1) hueco: la piedra que toca la mancha se oscurece, más arriba/izquierda que abajo/derecha
    soft = 0.5 if sum(base) < 240 else 1.0
    ring = {}
    for (x, y) in cells:
        for dx, dy, k in ((0, -1, 0.55), (-1, 0, 0.58), (-1, -1, 0.66), (1, -1, 0.7), (-1, 1, 0.7),
                          (0, 1, 0.76), (1, 0, 0.78), (1, 1, 0.84)):
            q = (x + dx, y + dy)
            if q not in cells and 0 <= q[0] < T and 0 <= q[1] < T:
                ring[q] = min(1 - (1 - k) * soft, ring.get(q, 1.0))
    for q, f in ring.items():
        c = stone_img.getpixel(q)[:3]
        px[q] = (int(c[0] * f * 0.97), int(c[1] * f), min(255, int(c[2] * f * 1.04)), 255)
    # 2) la mancha, con volumen: luz arriba-izquierda, sombra abajo-derecha y borde inferior más oscuro
    for (x, y), (d, cx, cy, r) in owner.items():
        u, v = (x + 0.5 - cx) / r, (y + 0.5 - cy) / r
        lit = u * LIGHT[0] + v * LIGHT[1]                          # > 0 hacia arriba-izquierda (la luz)
        t = 2.0 + lit * 1.9 + (rng.uniform(-0.28, 0.28) if r > 1.2 else 0)
        if d > 0.74 and lit < -0.15:                               # borde de abajo/derecha
            t -= 0.9
        if spec["metric"] in ("diamond",) and lit > 0.45:           # destello de la gema
            t += 1.2
        idx = max(0, min(4, int(round(t))))
        col = tones[idx]
        if accent and rng.random() < accent[1] and 2 <= idx <= 3:
            col = _rgb(_mix(accent[0], (255, 255, 255), 0.15 * (idx - 2)))
        px[x, y] = col + (255,)
    # 3) un punto de brillo en las manchas grandes
    for (cx, cy, r, _) in blobs:
        if r >= 1.8 or spec["metric"] == "diamond":
            hx, hy = int(cx - r * 0.35), int(cy - r * 0.4)
            if (hx, hy) in cells:
                px[hx, hy] = tones[4] + (255,)
    return img

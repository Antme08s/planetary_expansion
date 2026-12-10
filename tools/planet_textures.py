#!/usr/bin/env python3
"""Genera las texturas fijas de los planetas.

Uso: python3 tools/planet_textures.py [salida] [modo]
  modo "cubo"    (por defecto): una imagen que se pone entera en CADA una de las 6 caras (asi lo pinta Cosmonautics 26.08.307,
                 tanto con forma de cubo como de esfera). Es D4-simetrica en los bordes para que las caras empalmen.
  modo "esfera": mapa equirectangular (sin costura ni pinzamiento en los polos) para cuando Cosmonautics tenga planetas redondos
                 con textura normal. Se guarda en tools/designs/planets_redondo.
Escribe tambien preview_cubos.png / preview_esferas.png / preview_mapas.png para revisarlas.
"""
import os
import sys

import numpy as np
from PIL import Image

W = H = 512  # como las originales de Cosmonautics (cuadradas); 512 mantiene el jar ligero

# ----------------------------------------------------------------------------- esfera y ruido

_v, _u = np.mgrid[0:H, 0:W]
CUBO = False


def set_equirect():
    global LON, LAT, X, Y, Z, P, ABSLAT, POL, CUBO
    CUBO = False
    LON = (_u + 0.5) / W * 2 * np.pi
    LAT = (0.5 - (_v + 0.5) / H) * np.pi
    X = np.cos(LAT) * np.cos(LON)
    Y = np.sin(LAT)
    Z = np.cos(LAT) * np.sin(LON)
    P = np.stack([X, Y, Z], axis=-1)
    ABSLAT = np.abs(LAT) / (np.pi / 2)  # 0 ecuador, 1 polo
    POL = np.abs(Y)


def set_points(v, patchy_poles, swirl=0.0):
    """Pone la rejilla en los puntos v (vectores sin normalizar sobre la esfera) para dibujar una cara de cubo.
    swirl: giro en radianes alrededor del eje Y, solo cerca del polo (|Y| > 0.72, que no se alcanza en las caras laterales),
    para que las tapas tengan remolinos en vez de anillos perfectos sin romper el empalme del borde."""
    global LON, LAT, X, Y, Z, P, ABSLAT, POL, CUBO
    CUBO = True
    P = v / np.linalg.norm(v, axis=-1, keepdims=True)
    if swirl:
        th = swirl * smooth(0.72, 1.0, np.abs(P[..., 1]))
        c, sn = np.cos(th), np.sin(th)
        P = np.stack([P[..., 0] * c + P[..., 2] * sn, P[..., 1], -P[..., 0] * sn + P[..., 2] * c], axis=-1)
    X, Y, Z = P[..., 0], P[..., 1], P[..., 2]
    LON = np.arctan2(Z, X)
    LAT = np.arcsin(np.clip(Y, -1, 1))
    if patchy_poles:
        # sin polos reales en una cara: manchas de escarcha/lagos repartidas con ruido
        n = fbm(P, 2.0, 3, 990)
        ABSLAT = np.clip((n - 0.35) * 2.0, 0, 1)
        POL = np.clip(0.55 + 1.3 * (fbm(P, 1.6, 3, 991) - 0.5), 0, 1)
    else:
        ABSLAT = np.abs(LAT) / (np.pi / 2)
        POL = np.abs(Y)


def set_face(a, b, patchy_poles):
    """Cara lateral vista desde +X (a = horizontal, b = vertical)."""
    set_points(np.stack([np.ones_like(a), b, a], axis=-1), patchy_poles)


def set_cap(u, v, sign):
    """Tapa (arriba sign=+1, abajo sign=-1) vista desde el polo; en el borde coincide con el borde de la cara lateral."""
    set_points(np.stack([u, np.full_like(u, float(sign)), v], axis=-1), False, swirl=3.2 * sign)


set_equirect()


def _hash(ix, iy, iz, seed):
    h = (ix.astype(np.uint32) * np.uint32(374761393)
         + iy.astype(np.uint32) * np.uint32(668265263)
         + iz.astype(np.uint32) * np.uint32(2147483629)
         + np.uint32(seed * 1442695 + 12345))
    h = (h ^ (h >> np.uint32(13))) * np.uint32(1274126177)
    h = h ^ (h >> np.uint32(16))
    return (h & np.uint32(0xFFFFFF)).astype(np.float64) / float(0xFFFFFF)


def vnoise(p, seed=0):
    f = np.floor(p)
    t = p - f
    t = t * t * (3 - 2 * t)
    i = f.astype(np.int64)
    out = 0.0
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                w = (t[..., 0] if dx else 1 - t[..., 0]) * (t[..., 1] if dy else 1 - t[..., 1]) * (t[..., 2] if dz else 1 - t[..., 2])
                out = out + w * _hash(i[..., 0] + dx, i[..., 1] + dy, i[..., 2] + dz, seed)
    return out


def fbm(p, freq, octs=5, seed=0, gain=0.5):
    total, amp, norm = 0.0, 1.0, 0.0
    for o in range(octs):
        total = total + amp * vnoise(p * freq * (2 ** o) + o * 17.3, seed + o)
        norm += amp
        amp *= gain
    return total / norm


def ridged(p, freq, octs=4, seed=0):
    return 1.0 - np.abs(2.0 * fbm(p, freq, octs, seed) - 1.0)


def warp(p, amount, freq=2.0, seed=50):
    d = np.stack([fbm(p, freq, 3, seed + k) - 0.5 for k in range(3)], axis=-1)
    q = p + d * amount
    return q / np.linalg.norm(q, axis=-1, keepdims=True)


def voronoi(p, freq, seed=0):
    """Devuelve (F1, F2, id aleatorio de la celda mas cercana)."""
    q = p * freq
    base = np.floor(q).astype(np.int64)
    f1 = np.full(q.shape[:-1], 9.0)
    f2 = np.full(q.shape[:-1], 9.0)
    cid = np.zeros(q.shape[:-1])
    for dx in (-1, 0, 1):
        for dy in (-1, 0, 1):
            for dz in (-1, 0, 1):
                c = base + np.array([dx, dy, dz])
                fp = np.stack([c[..., 0] + _hash(c[..., 0], c[..., 1], c[..., 2], seed + 1),
                               c[..., 1] + _hash(c[..., 0], c[..., 1], c[..., 2], seed + 2),
                               c[..., 2] + _hash(c[..., 0], c[..., 1], c[..., 2], seed + 3)], axis=-1)
                d = np.linalg.norm(q - fp, axis=-1)
                closer = d < f1
                f2 = np.where(closer, f1, np.minimum(f2, d))
                cid = np.where(closer, _hash(c[..., 0], c[..., 1], c[..., 2], seed + 4), cid)
                f1 = np.where(closer, d, f1)
    return f1, f2, cid


def craters(p, freq, seed=0, density=0.55):
    """Crateres: cuenco oscuro (valor <0) y borde claro (valor >0)."""
    f1, _, cid = voronoi(p, freq, seed)
    present = cid > (1 - density)
    rad = 0.22 + 0.2 * ((cid * 7.31) % 1.0)
    t = f1 / rad
    bowl = np.where(t < 1, 1 - t * t, 0.0)
    rim = np.exp(-(((t - 1.05) / 0.13) ** 2))
    return np.where(present, rim * 0.9 - bowl * 0.9, 0.0)


def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def hexc(s):
    s = s.lstrip("#")
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4))


def ramp(t, stops, levels=None):
    t = np.clip(t, 0, 1)
    if levels:
        t = np.floor(t * levels) / (levels - 1) if levels > 1 else t
        t = np.clip(t, 0, 1)
    pos = [s[0] for s in stops]
    cols = np.array([hexc(s[1]) for s in stops], dtype=np.float64)
    return np.stack([np.interp(t, pos, cols[:, k]) for k in range(3)], axis=-1)


def mix(a, b, m):
    m = np.asarray(m)[..., None]
    return a * (1 - m) + b * m


def color(c):
    return np.broadcast_to(np.array(hexc(c), dtype=np.float64), (H, W, 3)).copy()


# ----------------------------------------------------------------------------- planetas


def bands(freq, warp_amt, seed, turb=0.0):
    """Valor de banda 0..1 segun la latitud con ondulacion; sirve para gigantes gaseosos."""
    q = warp(P, warp_amt, 2.5, seed)
    yy = q[..., 1]
    b = 0.5 + 0.5 * np.sin(yy * freq + 1.3 * np.sin(yy * freq * 0.37 + 2.0) + (fbm(P, 3, 3, seed + 9) - 0.5) * turb)
    return b


def storm(img, lon, lat, rx, ry, base, rim, swirl_seed=5):
    """Tormenta ovalada con espiral."""
    dl = np.arctan2(np.sin(LON - lon), np.cos(LON - lon))
    dx, dy = dl / rx, (LAT - lat) / ry
    d = np.sqrt(dx * dx + dy * dy)
    ang = np.arctan2(dy, dx) + d * 5.0
    sw = 0.5 + 0.5 * np.sin(ang * 2.0 + d * 8.0)
    m = smooth(1.15, 0.85, d)
    halo = smooth(1.7, 1.0, d) * 0.55
    col = mix(color(rim), color(base), sw)
    img = mix(img, color(rim), halo * (1 - m))
    return mix(img, col, m)


def amber():  # estrella
    f1, f2, _ = voronoi(warp(P, 0.25, 3, 11), 9, 3)
    cell = smooth(0.0, 0.85, f1)
    gran = 1 - smooth(0.0, 0.18, f2 - f1)  # bordes entre celdas (intergranulos)
    n = fbm(P, 4, 4, 21)
    t = 0.55 + 0.35 * (1 - cell) - 0.22 * gran + 0.25 * (n - 0.5)
    img = ramp(t, [(0, "#e4571a"), (0.4, "#ff8a28"), (0.7, "#ffb347"), (1, "#ffe08a")], 14)
    spots = smooth(0.74, 0.8, fbm(P, 2.2, 3, 31)) * smooth(0.55, 0.3, ABSLAT)
    img = mix(img, color("#c4410f"), spots * 0.75)
    return img


def aurelia():  # gigante gaseoso naranja/crema, mas turbulento que el de Cosmonautics
    b = bands(26, 0.18, 7, 4.0)
    fine = fbm(warp(P, 0.1, 3, 8) * np.array([1, 7, 1]), 5, 4, 9)
    t = 0.7 * b + 0.3 * fine
    img = ramp(t, [(0, "#7b2d1f"), (0.25, "#b5532d"), (0.5, "#dd8a3c"), (0.75, "#f0b665"), (1, "#fbe3a8")], 16)
    wisps = smooth(0.62, 0.8, fbm(warp(P, 0.35, 3, 12) * np.array([1, 5, 1]), 4, 4, 13))
    img = mix(img, color("#fff1cf"), wisps * 0.35)
    img = storm(img, 0.0 if CUBO else 2.3, -0.2 if CUBO else -0.28, 0.6 if not CUBO else 0.5, 0.2, "#b8402a", "#e6894e")
    img = storm(img, 0.0 if CUBO else 5.1, 0.25 if CUBO else 0.45, 0.22, 0.09, "#f6dca0", "#e5a861")
    pole = smooth(0.82, 1.0, ABSLAT)
    return mix(img, color("#8e5a45"), pole * 0.6)


def saturn():
    b = bands(34, 0.12, 17, 2.0)
    fine = fbm(warp(P, 0.08, 3, 18) * np.array([1, 9, 1]), 4, 3, 19)
    t = 0.65 * b + 0.35 * fine
    img = ramp(t, [(0, "#b18f58"), (0.35, "#cfae72"), (0.65, "#e6cf98"), (1, "#f6ebc4")], 14)
    img = storm(img, 0.0 if CUBO else 4.0, 0.3 if CUBO else 0.5, 0.22, 0.06, "#f8f1d8", "#e9d7a4")
    hexa = smooth(0.84, 0.9, ABSLAT) * smooth(0.97, 0.92, ABSLAT)
    img = mix(img, color("#9b8a62"), hexa * 0.5)
    pole = smooth(0.9, 1.0, ABSLAT)
    return mix(img, color("#8f8a7a"), pole * 0.55)


def titan():  # bruma naranja con lagos de metano en los polos
    q = warp(P, 0.1, 2, 41)
    haze = fbm(q * np.array([1, 3, 1]), 3, 4, 42)
    t = 0.5 + 0.55 * (haze - 0.5) + 0.12 * np.sin(Y * 9)
    img = ramp(t, [(0, "#a06220"), (0.4, "#c88a36"), (0.7, "#dba24a"), (1, "#edc476")], 10)
    lake_n = fbm(warp(P, 0.3, 3, 43), 5, 4, 44)
    lake = smooth(0.0, 1.0, (POL - 0.72) * 5.0) * smooth(0.42, 0.52, lake_n + 0.3 * (POL - 0.72))
    img = mix(img, color("#1f3f45"), lake * 0.9)
    dunes = smooth(0.58, 0.66, fbm(P * np.array([1, 2, 1]), 6, 3, 45)) * smooth(0.4, 0.1, np.abs(Y))
    return mix(img, color("#8a5320"), dunes * 0.55)


def venus():  # nubes arremolinadas amarillo-crema
    q = warp(P, 0.55, 2.2, 61)
    q = warp(q, 0.3, 4.0, 65)
    n = fbm(q * np.array([1, 2.5, 1]), 3, 5, 62)
    t = 0.5 * n + 0.5 * (0.5 + 0.5 * np.sin(q[..., 1] * 14 + 3 * n))
    img = ramp(t, [(0, "#b98a45"), (0.35, "#d9ad62"), (0.65, "#ecd08c"), (1, "#faf0cd")], 14)
    chevron = smooth(0.7, 0.8, fbm(warp(P, 0.5, 2, 66), 3, 4, 67)) * smooth(0.65, 0.3, ABSLAT)
    return mix(img, color("#a0692f"), chevron * 0.4)


def mars():
    n = fbm(warp(P, 0.3, 2.5, 71), 2.6, 5, 72)
    d = fbm(P, 8, 3, 73)
    t = 0.45 + 0.7 * (n - 0.5) + 0.12 * (d - 0.5)
    img = ramp(t, [(0, "#5e2a1b"), (0.3, "#8c3f26"), (0.55, "#b8582f"), (0.8, "#d9854f"), (1, "#eab07a")], 12)
    cr = craters(P, 5, 74, 0.5) + 0.6 * craters(P, 11, 75, 0.45)
    img = img * (1 + 0.28 * cr[..., None])
    # Valles Marineris: cicatriz oscura larga cerca del ecuador
    ridge = ridged(warp(P, 0.35, 3, 76), 2.4, 3, 77)
    valle = smooth(0.78, 0.92, ridge) * smooth(0.4, 0.15, np.abs(Y + 0.05))
    img = mix(img, color("#4b1f14"), valle * 0.8)
    cap_edge = 0.78 + 0.12 * (fbm(P, 6, 3, 78) - 0.5)
    cap = smooth(cap_edge - 0.03, cap_edge + 0.03, ABSLAT)
    return mix(img, color("#f2eeee"), cap)


def ferra():  # desierto oxidado con cañones, chimeneas de hierro y charcas de cobre
    n = fbm(warp(P, 0.3, 2.5, 81), 3, 5, 82)
    t = 0.5 + 0.8 * (n - 0.5)
    img = ramp(t, [(0, "#5a2916"), (0.3, "#8a3d1d"), (0.55, "#c4622f"), (0.8, "#de8545"), (1, "#f0a766")], 12)
    can = smooth(0.8, 0.9, ridged(warp(P, 0.4, 3, 83), 2.8, 4, 84))
    img = mix(img, color("#3c1a10"), can * 0.75)
    iron = smooth(0.66, 0.74, fbm(P, 5, 4, 85))
    img = mix(img, color("#5b3328"), iron * 0.55)
    pool_f1, _, pid = voronoi(P, 13, 86)
    pool = smooth(0.2, 0.12, pool_f1) * (pid > 0.86) * smooth(0.55, 0.62, fbm(P, 3, 2, 87))
    img = mix(img, color("#53b08f"), pool)
    cr = craters(P, 6, 88, 0.35)
    img = img * (1 + 0.2 * cr[..., None])
    return mix(img, color("#d9a27e"), smooth(0.86, 0.97, ABSLAT) * 0.7)


def fulgor():  # cenizas y basalto violeta con vetas de fulgurita luminosas
    n = fbm(warp(P, 0.3, 2.5, 91), 3, 5, 92)
    t = 0.5 + 0.9 * (n - 0.5)
    img = ramp(t, [(0, "#1c1c33"), (0.35, "#2f3150"), (0.6, "#4b4d78"), (0.85, "#7e78a8"), (1, "#a69dc6")], 12)
    ash = smooth(0.58, 0.66, fbm(P, 4, 4, 93))
    img = mix(img, color("#8d86b0"), ash * 0.7)
    vein = smooth(0.9, 0.96, ridged(warp(P, 0.5, 3, 94), 3.2, 3, 95))
    img = mix(img, color("#b9b0f0"), vein * 0.85)
    glow = smooth(0.96, 1.0, ridged(warp(P, 0.5, 3, 94), 3.2, 3, 95))
    img = mix(img, color("#ffffff"), glow * 0.8)
    return img


def ice_world():
    n = fbm(warp(P, 0.25, 2.5, 101), 3, 5, 102)
    t = 0.55 + 0.7 * (n - 0.5)
    img = ramp(t, [(0, "#7fb0dd"), (0.35, "#a9cdee"), (0.65, "#d3e6f6"), (1, "#f4f9fd")], 12)
    crack = smooth(0.86, 0.95, ridged(warp(P, 0.4, 3, 103), 3.5, 3, 104))
    img = mix(img, color("#5b8fc6"), crack * 0.7)
    blue = smooth(0.62, 0.72, fbm(P, 3, 4, 105))
    img = mix(img, color("#8fc0ee"), blue * 0.5)
    cr = craters(P, 6, 106, 0.4)
    img = img * (1 + 0.14 * cr[..., None])
    return mix(img, color("#ffffff"), smooth(0.8, 0.95, ABSLAT) * 0.8)


def ignis():  # corteza volcanica con lagos y grietas de lava
    n = fbm(warp(P, 0.3, 2.5, 111), 3, 5, 112)
    img = ramp(0.3 + 0.7 * (n - 0.5) + 0.2, [(0, "#1a1210"), (0.5, "#2c211d"), (1, "#4a3a32")], 8)
    r = ridged(warp(P, 0.45, 3, 113), 3.4, 4, 114)
    lava = smooth(0.78, 0.93, r)
    core = smooth(0.92, 0.995, r)
    img = mix(img, color("#ff5a14"), lava)
    img = mix(img, color("#ffd24a"), core)
    sea = smooth(0.34, 0.26, fbm(warp(P, 0.3, 2, 115), 2.4, 4, 116))
    img = mix(img, color("#ff7a1c"), sea * 0.95)
    sulfur = smooth(0.66, 0.72, fbm(P, 4, 4, 117)) * (1 - sea)
    img = mix(img, color("#d8c145"), sulfur * 0.6)
    return img


def thalassa():  # cascara de hielo con lineas marrones largas (tipo Europa)
    n = fbm(warp(P, 0.2, 2, 121), 3, 4, 122)
    img = ramp(0.55 + 0.6 * (n - 0.5), [(0, "#b8cfe4"), (0.5, "#dfeaf5"), (1, "#f6fafd")], 10)
    blue = smooth(0.6, 0.7, fbm(P, 2.5, 4, 123))
    img = mix(img, color("#91bfe9"), blue * 0.6)
    li1 = smooth(0.9, 0.97, ridged(warp(P, 0.5, 2.5, 124), 3.0, 2, 125))
    li2 = smooth(0.92, 0.98, ridged(warp(P, 0.6, 3.0, 126), 5.5, 2, 127))
    lin = np.maximum(li1, li2 * 0.8)
    img = mix(img, color("#8f6650"), lin * 0.85)
    chaos = smooth(0.7, 0.78, fbm(warp(P, 0.4, 3, 128), 6, 4, 129))
    img = mix(img, color("#b58a6e"), chaos * 0.45)
    return img


def velo():  # polvo claro con cráteres y campos de cristal cian
    n = fbm(P, 3, 5, 131)
    img = ramp(0.5 + 0.6 * (n - 0.5), [(0, "#c3c5d8"), (0.5, "#e2e3ee"), (1, "#f6f6fb")], 10)
    cr = craters(P, 5, 132, 0.6) + 0.7 * craters(P, 10, 133, 0.5)
    img = img * (1 + 0.22 * cr[..., None])
    f1, _, cid = voronoi(warp(P, 0.25, 3, 134), 7, 135)
    cry = smooth(0.62, 0.5, f1 + 0.3 * fbm(P, 9, 3, 136)) * (cid > 0.55)
    img = mix(img, color("#6fc8f2"), cry * 0.9)
    shine = smooth(0.3, 0.1, f1) * (cid > 0.82)
    return mix(img, color("#d6f4ff"), shine * 0.8)


def shade(field, strength=1.0):
    """Sombreado direccional (luz desde arriba-izquierda) de un campo de altura en espacio de imagen."""
    gy, gx = np.gradient(field)
    return strength * (-(gx + gy)) * 0.5


def moon():
    # sin "mares" grandes: una mancha enorme se repetiria igual en las 6 caras; solo detalle fino
    n = fbm(P, 3, 5, 141)
    fine = fbm(P, 12, 4, 143)
    img = ramp(0.5 + 0.55 * (n - 0.5) + 0.25 * (fine - 0.5), [(0, "#6f7073"), (0.45, "#9b9b9d"), (1, "#c9c9c9")], 14)
    patch = smooth(0.58, 0.68, fbm(warp(P, 0.3, 3, 148), 7, 4, 149))
    img = mix(img, color("#6c6e72"), patch * 0.45)
    cr = craters(P, 4, 145, 0.5) + 0.8 * craters(P, 9, 146, 0.55) + 0.6 * craters(P, 20, 147, 0.55) + 0.4 * craters(P, 40, 150, 0.5)
    img = img * (1 + 0.22 * cr[..., None] + 3.0 * shade(cr)[..., None])
    return img


PLANETS = {
    "amber": amber, "aurelia": aurelia, "saturn": saturn, "titan": titan, "venus": venus, "mars": mars,
    "ferra": ferra, "fulgor": fulgor, "ice_world": ice_world, "ignis": ignis, "thalassa": thalassa,
    "velo": velo, "moon": moon,
}


BANDAS = {"aurelia", "saturn", "venus", "titan"}  # lineas por latitud: caras laterales + tapa de arriba + tapa de abajo propias


def smooth_edge(a, b, only_x):
    e = np.abs(a) if only_x else np.maximum(np.abs(a), np.abs(b))
    return smooth(0.8, 0.985, e)


def render_cubo(name, fn):
    """Planetas D4: una imagen de cara (libre en el centro, simetrica en los bordes) que sirve para las 6 caras.
    Planetas con bandas (BANDAS): atlas de 3 imagenes lado a lado: [caras laterales | tapa de arriba | tapa de abajo].
    Lo parte PlanetCapsMixin; los tres bordes coinciden porque salen de la misma funcion sobre los mismos puntos."""
    a = (_u + 0.5) / W * 2 - 1
    b = 1 - (_v + 0.5) / H * 2
    if name in BANDAS:
        set_face(np.abs(a), b, False)  # reflejada: las 4 caras laterales iguales empalman entre si
        lado = fn()
        uu, vv = np.maximum(np.abs(a), np.abs(b)), np.minimum(np.abs(a), np.abs(b))
        w = smooth_edge(a, b, False)
        tapas = []
        for sign in (+1, -1):
            set_cap(a, b, sign)       # libre: remolinos sin simetria
            libre = fn()
            set_cap(uu, vv, sign)     # plegada: igual en los 4 bordes, coincide con las caras laterales
            tapas.append(mix(libre, fn(), w))
        set_equirect()
        return np.concatenate([lado] + tapas, axis=1)
    set_face(a, b, True)
    libre = fn()
    a2, b2 = np.abs(a), np.abs(b)
    a2, b2 = np.maximum(a2, b2), np.minimum(a2, b2)  # simetria diagonal: los 4 bordes son iguales
    set_face(a2, b2, True)
    plegada = fn()
    out = mix(libre, plegada, smooth_edge(a, b, False))
    set_equirect()
    return out


def cube_preview(tex, size=300, sphere=False):
    """Cubo (o esfera hecha del cubo, como el modo SPHERE de Cosmonautics) visto en isometrico con las 6 caras iguales."""
    ys, xs = np.mgrid[0:size, 0:size]
    sx = (xs + 0.5) / size * 2 - 1
    sy = 1 - (ys + 0.5) / size * 2
    yaw, pitch = np.radians(35), np.radians(28)
    cy, sy_, cp, sp = np.cos(yaw), np.sin(yaw), np.cos(pitch), np.sin(pitch)
    # camara ortografica: rayo en direccion d, origen o
    d = np.array([-sy_ * cp, -sp, -cy * cp])
    right = np.array([cy, 0, -sy_])
    up = np.cross(right, d)
    sc = 1.45
    o = -d * 5 + sx[..., None] * right * sc + sy[..., None] * up * sc
    out = np.zeros((size, size, 3)); out[:] = (10, 12, 22)
    best = np.full((size, size), 1e9)
    for axis in range(3):
        for sign in (-1, 1):
            if abs(d[axis]) < 1e-9:
                continue
            t = (sign - o[..., axis]) / d[axis]
            hit = o + t[..., None] * d
            oth = [k for k in range(3) if k != axis]
            ok = (np.abs(hit[..., oth[0]]) <= 1) & (np.abs(hit[..., oth[1]]) <= 1) & (t > 0) & (t < best)
            if not ok.any():
                continue
            ua, ub = hit[..., oth[0]], hit[..., oth[1]]
            if axis == 1:           # tapas arriba/abajo
                a_, b_ = ua, ub
            else:                   # caras laterales: b = vertical (eje Y)
                a_, b_ = hit[..., 2 if axis == 0 else 0], hit[..., 1]
            u = np.clip(((a_ + 1) / 2 * W).astype(int), 0, W - 1)
            v = np.clip(((1 - (b_ + 1) / 2) * H).astype(int), 0, H - 1)
            if tex.shape[1] == 3 * W:
                kind = 1 if (axis == 1 and sign > 0) else 2 if (axis == 1 and sign < 0) else 0
                col = tex[v, u + kind * W].astype(float)
            else:
                col = tex[v, u].astype(float)
            n = np.zeros(3); n[axis] = sign
            if sphere:
                nrm = hit / np.linalg.norm(hit, axis=-1, keepdims=True)
                lam = nrm @ np.array([-0.45, 0.35, 0.82])
            else:
                lam = np.full((size, size), float(n @ np.array([-0.45, 0.35, 0.82])))
            col = col * np.clip(0.3 + 0.85 * lam, 0.12, 1.1)[..., None]
            out[ok] = col[ok]
            best[ok] = t[ok]
    return np.clip(out, 0, 255).astype(np.uint8)


# ----------------------------------------------------------------------------- vista previa


def sphere_preview(tex, size=300):
    """Esfera ortografica iluminada, mirando al ecuador, para ver como queda."""
    ys, xs = np.mgrid[0:size, 0:size]
    nx = (xs + 0.5) / size * 2 - 1
    ny = 1 - (ys + 0.5) / size * 2
    r2 = nx * nx + ny * ny
    inside = r2 <= 1
    nz = np.sqrt(np.clip(1 - r2, 0, 1))
    tilt = 0.25
    y3 = ny * np.cos(tilt) + nz * np.sin(tilt)
    z3 = nz * np.cos(tilt) - ny * np.sin(tilt)
    lon = np.arctan2(nx, z3) + 0.9
    lat = np.arcsin(np.clip(y3, -1, 1))
    u = ((lon / (2 * np.pi)) % 1.0 * W).astype(int) % W
    v = np.clip(((0.5 - lat / np.pi) * H).astype(int), 0, H - 1)
    col = tex[v, u].astype(np.float64)
    light = np.clip(0.2 + 0.95 * (nx * -0.45 + ny * 0.35 + nz * 0.82), 0.12, 1.1)
    col = col * light[..., None]
    out = np.zeros((size, size, 3))
    out[:] = (10, 12, 22)
    out[inside] = col[inside]
    return np.clip(out, 0, 255).astype(np.uint8)


def main():
    base = os.path.join(os.path.dirname(os.path.abspath(__file__)), "designs")
    modo = sys.argv[2] if len(sys.argv) > 2 else "cubo"
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(base, "planets" if modo == "cubo" else "planets_redondo")
    os.makedirs(out, exist_ok=True)
    imgs = {}
    for name, fn in PLANETS.items():
        img = render_cubo(name, fn) if modo == "cubo" else fn()
        img = np.clip(img, 0, 255).astype(np.uint8)
        imgs[name] = img
        Image.fromarray(img, "RGB").save(os.path.join(out, name + ".png"), optimize=True)
        print(name, os.path.getsize(os.path.join(out, name + ".png")) // 1024, "KB")
    cols = 4
    rows = (len(imgs) + cols - 1) // cols

    def sheet(items, fname, cell):
        sh = Image.new("RGB", (cols * cell, rows * cell), (10, 12, 22))
        for i, im in enumerate(items):
            im = Image.fromarray(im)
            im = im.resize((cell * im.width // im.height, cell), Image.NEAREST) if im.width != im.height else im.resize((cell, cell), Image.NEAREST)
            sh.paste(im.crop((0, 0, cell, cell)) if im.width > cell else im, ((i % cols) * cell, (i // cols) * cell))
        sh.save(os.path.join(out, fname))

    sheet(list(imgs.values()), "preview_mapas.png", 256)
    if modo == "cubo":
        sheet([cube_preview(t) for t in imgs.values()], "preview_cubos.png", 300)
        sheet([cube_preview(t, sphere=True) for t in imgs.values()], "preview_esferas.png", 300)
    else:
        sheet([sphere_preview(t) for t in imgs.values()], "preview_esferas.png", 300)
    print("orden:", list(imgs))


if __name__ == "__main__":
    main()

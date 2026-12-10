"""Modelos 3D del distribuidor de oxígeno y del extractor de oxígeno (1.0.5), hechos con cajas (box_model.py).
Colores de los bloques planos de antes: carcasa gris azulada con cristal cian (distribuidor) y cobre con cristal cian (extractor).
Uso: python3 oxygen_models.py <vista_previa.png>
     python3 oxygen_models.py --export <carpeta>
  (oxygen_distributor_3d_off/on.png + .json, oxygen_distributor_3d_item.json, oxygen_extractor_3d.png + _block/_item.json)"""
import json, math, os, random, sys
from PIL import Image, ImageDraw, ImageFont
from box_model import H, ramp, faces, render, atlas, element, BLOCK_DISPLAY

STEEL = ['162226', '27393e', '3b525a', '53727b', '71939c', '94b6bf', 'bfdce2']
CU = ['4a2616', '6e3a22', '925030', 'b86a40', 'd68a58', 'efaa7a', 'f9cda4']
GLASS_OFF = ['070f13', '0d1a20', '14272f', '1c3a45', '285060', '3a6a7c']
GLASS_ON = ['0b3a4a', '16667e', '2aa0c0', '5cd0ea', '9cecfa', 'dffcff']
STATE = ['off']          # 'off' | 'on' (solo el distribuidor)
MODEL = ['dist']         # 'dist' | 'ext'

DIST = [
    (0, 0, 0, 16, 2, 16, 'base', 0),
    (0, 2, 0, 2.5, 13.5, 2.5, 'post', 0), (13.5, 2, 0, 16, 13.5, 2.5, 'post', 0),
    (0, 2, 13.5, 2.5, 13.5, 16, 'post', 0), (13.5, 2, 13.5, 16, 13.5, 16, 'post', 0),
    (2.5, 2, 2.5, 13.5, 13, 13.5, 'glass', 0),            # depósito de cristal
    (2.2, 4.5, 2.2, 13.8, 5.5, 13.8, 'band', 0), (2.2, 9.5, 2.2, 13.8, 10.5, 13.8, 'band', 0),
    (0, 13.5, 0, 16, 15, 16, 'cap', 0),
    (4.5, 15, 4.5, 11.5, 15.8, 11.5, 'vent', 0), (6.5, 15.8, 6.5, 9.5, 16, 9.5, 'vent', 0),
    (5.5, 2, 13.5, 10.5, 5.2, 15.8, 'gauge', 0),           # manómetro al frente, abajo
    (7, 3.5, 0, 9, 5.5, 2.5, 'pipe', 0),                    # tubo de entrada
]

# Extractor conectable, como un tanque de Create: las piezas de cada cara (ventana, panel, portillo, brida con su cuadrado
# de arriba) se estiran hasta el borde del bloque por los lados donde hay otro extractor, así un conjunto grande se ve
# como una sola máquina. Ejes locales: Y es el eje de giro. Cada tapa tiene 16 variantes (4 vecinos en el plano de la cara).
SIDES = ('south', 'north', 'east', 'west', 'up', 'down')
# vecinos en el plano de cada cara, en el orden de los bits de la máscara
PLANE = {'south': ('west', 'east', 'down', 'up'), 'north': ('west', 'east', 'down', 'up'),
         'east': ('north', 'south', 'down', 'up'), 'west': ('north', 'south', 'down', 'up'),
         'up': ('west', 'east', 'north', 'south'), 'down': ('west', 'east', 'north', 'south')}
_OFF = {'south': (0, 0, 1), 'north': (0, 0, -1), 'east': (1, 0, 0), 'west': (-1, 0, 0), 'up': (0, 1, 0), 'down': (0, -1, 0)}

EXT_BODY = [(2, 2, 2, 14, 14, 14, 'drum', 0)]
EXT_JOIN = {   # cara unida: el tambor cruza el hueco hasta el borde del bloque
    'south': [(2, 2, 14, 14, 14, 16, 'drum', 0)], 'north': [(2, 2, 0, 14, 14, 2, 'drum', 0)],
    'east': [(14, 2, 2, 16, 14, 14, 'drum', 0)], 'west': [(0, 2, 2, 2, 14, 14, 'drum', 0)],
    'up': [(2, 14, 2, 14, 16, 14, 'drum', 0)], 'down': [(2, 0, 2, 14, 2, 14, 'drum', 0)],
}


def ext_cap(face, mask):
    """Piezas de la tapa de una cara libre. mask: bit i = hay vecino en PLANE[face][i]."""
    c = {d for i, d in enumerate(PLANE[face]) if mask >> i & 1}
    tag = '|' + ','.join(sorted(c)) if c else ''
    a, b, lo, hi = PLANE[face]                       # a,b: eje horizontal de la cara; lo,hi: el otro
    A, B, LO, HI = (a in c), (b in c), (lo in c), (hi in c)

    def rng(ca, cb, near, far, ins=0):
        """Extremos de una pieza en un eje: hasta el borde (0 / 16) si hay vecino, si no con su margen."""
        return (0 if ca else near + ins), (16 if cb else far - ins)
    m = lambda name: name + tag
    if face in ('south', 'north'):
        if face == 'south':
            # panel trasero, interior oscuro, marco de 4 barras y cristal fino; el fluido lo dibuja el BlockEntityRenderer en el hueco
            x0, x1 = rng(A, B, 3, 13); y0, y1 = rng(LO, HI, 3, 13)
            g0, g1 = rng(A, B, 3, 13, 1); h0, h1 = rng(LO, HI, 3, 13, 1)
            out = [(x0, y0, 13.5, x1, y1, 14.0, m('plate'), 0), (g0, h0, 14.0, g1, h1, 14.1, m('tank'), 0)]
            for bar in ((x0, y0, 14.0, x1, h0, 14.9), (x0, h1, 14.0, x1, y1, 14.9), (x0, h0, 14.0, g0, h1, 14.9), (g1, h0, 14.0, x1, h1, 14.9)):
                if bar[3] - bar[0] > 0.01 and bar[4] - bar[1] > 0.01: out.append(bar + (m('plate'), 0))
            out.append((g0, h0, 14.7, g1, h1, 14.9, m('window'), 0))
            return out
        x0, x1 = rng(A, B, 4, 12); y0, y1 = rng(LO, HI, 5, 11)
        g0, g1 = rng(A, B, 4, 12, 1); h0, h1 = rng(LO, HI, 5, 11, 1)
        return [(x0, y0, 1.2, x1, y1, 2.5, m('plate'), 0), (g0, h0, 0.8, g1, h1, 1.2, m('vent'), 0)]
    if face in ('east', 'west'):
        z0, z1 = rng(A, B, 5.5, 10.5); y0, y1 = rng(LO, HI, 5.5, 10.5)
        return [(13.5, y0, z0, 14.9, y1, z1, m('plate'), 0)] if face == 'east' else [(1.1, y0, z0, 2.5, y1, z1, m('plate'), 0)]
    x0, x1 = rng(A, B, 0.5, 15.5); z0, z1 = rng(LO, HI, 0.5, 15.5)       # up / down: brida, anillo y cuadrado del eje
    r0, r1 = rng(A, B, 1.5, 14.5); q0, q1 = rng(LO, HI, 1.5, 14.5)
    s0, s1 = rng(A, B, 6.5, 9.5); t0, t1 = rng(LO, HI, 6.5, 9.5)
    if face == 'up':
        return [(x0, 13, z0, x1, 15, z1, m('flange'), 0), (r0, 11.4, q0, r1, 12.6, q1, m('ring'), 0), (s0, 15, t0, s1, 16, t1, m('shaft'), 0)]
    return [(x0, 1, z0, x1, 3, z1, m('flange'), 0), (r0, 3.4, q0, r1, 4.6, q1, m('ring'), 0), (s0, 0, t0, s1, 1, t1, m('shaft'), 0)]


# lista plana para el atlas: cuerpo, rellenos y las 16 variantes de cada tapa; EXT_RANGES[clave] = (inicio, fin)
EXT = list(EXT_BODY)
EXT_RANGES = {'body': (0, len(EXT_BODY))}
for _s in SIDES:
    EXT_RANGES['join_' + _s] = (len(EXT), len(EXT) + len(EXT_JOIN[_s])); EXT += EXT_JOIN[_s]
for _s in SIDES:
    for _m in range(16):
        _e = ext_cap(_s, _m)
        EXT_RANGES[f'cap_{_s}_{_m}'] = (len(EXT), len(EXT) + len(_e)); EXT += _e


def ext_cluster(cells):
    """Elementos de un conjunto de bloques (vista previa); cells = {(x,y,z)}, eje Y en todos."""
    out = []
    for (cx, cy, cz) in cells:
        parts = list(EXT_BODY)
        for sd in SIDES:
            dx, dy, dz = _OFF[sd]
            if (cx + dx, cy + dy, cz + dz) in cells:
                parts += EXT_JOIN[sd]
            else:
                mask = 0
                for i, pd in enumerate(PLANE[sd]):
                    ex, ey, ez = _OFF[pd]
                    if (cx + ex, cy + ey, cz + ez) in cells: mask |= 1 << i
                parts += ext_cap(sd, mask)
        for (x1, y1, z1, x2, y2, z2, mt, r) in parts:
            out.append((x1 + 16 * cx, y1 + 16 * cy, z1 + 16 * cz, x2 + 16 * cx, y2 + 16 * cy, z2 + 16 * cz, mt, r))
    return out


def elements():
    return DIST if MODEL[0] == 'dist' else EXT


def glass_pal():
    return GLASS_ON if STATE[0] == 'on' else GLASS_OFF


def glowing(mat, face):
    return MODEL[0] == 'dist' and STATE[0] == 'on' and mat in ('glass', 'fill')


# lado de la caja (marco local) al que mira cada borde de la textura: (izquierda, derecha, arriba, abajo)
EDGES = {'south': ('west', 'east', 'up', 'down'), 'north': ('east', 'west', 'up', 'down'),
         'east': ('south', 'north', 'up', 'down'), 'west': ('north', 'south', 'up', 'down'),
         'up': ('west', 'east', 'north', 'south'), 'down': ('west', 'east', 'south', 'north')}


def paint(mat, face, w, h, seed):
    mat, _, cflag = mat.partition('|')                       # 'window|west,up' = unido al oeste y arriba: sin borde ahí
    conn = set(cflag.split(',')) if cflag else set()
    eL, eR, eT, eB = EDGES.get(face, (None,) * 4)
    sL, sR, sT, sB = eL in conn, eR in conn, eT in conn, eB in conn
    rnd = random.Random(seed)
    im = Image.new('RGBA', (w, h))
    px = im.load()
    side = face not in ('up', 'down')
    cols = CU if MODEL[0] == 'ext' else STEEL
    G = glass_pal() if MODEL[0] == 'dist' else GLASS_ON

    def metal(c, base=0.55, grad=0.30, noise=0.035):
        for y in range(h):
            for x in range(w):
                t = base + rnd.uniform(-noise, noise)
                if side: t += (0 if (sT or sB) else grad) * (0.5 - y / max(1, h - 1))
                else: t += 0.08 - 0.008 * (x + y)
                if w >= 3 and h >= 2:
                    if (y == 0 and not sT) or (x == 0 and not sL): t += 0.20
                    if (y == h - 1 and not sB) or (x == w - 1 and not sR): t -= 0.24
                px[x, y] = ramp(c, t)

    def bubbles(pal, n=6):
        for _ in range(n):
            x, y = rnd.randrange(w), rnd.randrange(h)
            px[x, y] = H(pal[-1])

    if mat in ('base', 'cap', 'flange'):
        metal(cols)
        if face == 'up' and w >= 12 and h >= 4 and not conn:
            for (x, y) in [(1, 1), (w - 3, 1), (1, h - 3), (w - 3, h - 3)]:
                px[x, y] = H(cols[-1]); px[x + 1, y + 1] = H(cols[0])
        elif side and h >= 2 and mat == 'cap':       # franja de estado
            for x in range(2, w - 2):
                px[x, h // 2] = H(G[4] if STATE[0] == 'on' else G[2])
    elif mat == 'post' or mat == 'ring':
        for y in range(h):
            ao = min(y, h - 1 - y)
            for x in range(w):
                t = (0.80 if x == 0 else 0.45) - (0.22 if ao == 0 else 0.10 if ao == 1 else 0) + rnd.uniform(-0.04, 0.04)
                px[x, y] = ramp(cols, t)
    elif mat == 'drum':
        metal(cols, base=0.52, grad=0.22)
        if side and w >= 6:
            for y in range(2, h - 2, 4):         # remaches
                px[1, y] = H(cols[-1]); px[w - 2, y] = H(cols[-1])
    elif mat == 'band':
        metal(cols, base=0.45, grad=0.15)
    elif mat == 'tank' or (mat == 'window' and MODEL[0] == 'ext') or (mat == 'glass' and MODEL[0] == 'dist'):
        for y in range(h):
            for x in range(w):
                if mat == 'tank':
                    t = 0.18 + 0.22 * (y / max(1, h - 1)) + rnd.uniform(-0.03, 0.03)
                    px[x, y] = ramp(GLASS_OFF, t)
                else:
                    a = 70 if (MODEL[0] == 'ext' or STATE[0] == 'off') else 95
                    t = 0.80 if MODEL[0] == 'ext' or STATE[0] == 'on' else 0.35
                    c = ramp(GLASS_ON if t > 0.5 else GLASS_OFF, t + rnd.uniform(-0.06, 0.06))
                    px[x, y] = c[:3] + (a,)
        if mat != 'tank':
            for _ in range(max(2, w * h // 40)):         # destellos del cristal
                x, y = rnd.randrange(w), rnd.randrange(h)
                px[x, y] = H(G[-1])[:3] + (150,)
    elif mat in ('glass', 'fill', 'window'):
        for y in range(h):
            for x in range(w):
                t = 0.55 + (0 if (sT or sB) else 0.25) * (0.5 - y / max(1, h - 1)) + rnd.uniform(-0.05, 0.05)
                if x == 0 and not sL: t += 0.18
                if x == w - 1 and not sR: t -= 0.14
                px[x, y] = ramp(G, t)
        if side or mat == 'window': bubbles(G, 7)
        if mat == 'window' and face == 'south':      # marco oscuro
            for x in range(w):
                if not sT: px[x, 0] = H(cols[0])
                if not sB: px[x, h - 1] = H(cols[0])
    elif mat == 'vent':
        metal(cols, base=0.35, grad=0.2)
        if face == 'up':
            for y in range(h):
                for x in range(w):
                    px[x, y] = H(cols[1] if (y % 2) else cols[3])
    elif mat == 'gauge':
        metal(cols, base=0.40, grad=0.2)
        if face == 'south':
            cx, cy = (w - 1) / 2, (h - 1) / 2
            for y in range(h):
                for x in range(w):
                    r = math.hypot(x - cx, y - cy)
                    if r < 1.9: px[x, y] = H('e8f4f6')
            px[int(cx), int(cy)] = H('c02818')
            px[max(0, int(cx) - 1), max(0, int(cy) - 1)] = H('c02818')
    elif mat in ('pipe', 'nozzle', 'shaft', 'plate'):
        metal(cols, base=0.50 if mat != 'shaft' else 0.35, grad=0.25)
        if mat == 'nozzle' and face == 'east':
            for y in range(1, h - 1):
                for x in range(1, w - 1): px[x, y] = H(cols[0])
    else:
        metal(cols)
    return im


def export(outdir, ns='planetary_expansion'):
    # distribuidor: apagado y encendido
    MODEL[0] = 'dist'
    models = {}
    for state in ('off', 'on'):
        STATE[0] = state
        E = elements()
        uv = atlas(E, paint, os.path.join(outdir, f'oxygen_distributor_3d_{state}.png'))
        tex = {'t': f'{ns}:block/oxygen_distributor_3d_{state}', 'particle': f'{ns}:block/oxygen_distributor_3d_{state}'}
        models[state] = {'ambientocclusion': False, 'render_type': 'minecraft:translucent', 'textures': tex,
                         'elements': [element(E, uv, i, shade=not (state == 'on' and E[i][6] in ('glass', 'fill')))
                                      for i in range(len(E))]}
    item = dict(models['off']); item['display'] = BLOCK_DISPLAY; item['gui_light'] = 'side'
    for name, obj in (('oxygen_distributor_3d_off', models['off']), ('oxygen_distributor_3d_on', models['on']),
                      ('oxygen_distributor_3d_item', item)):
        with open(os.path.join(outdir, name + '.json'), 'w') as fh: json.dump(obj, fh, indent=1)
    # extractor: un atlas, un modelo por grupo y el blockstate multipart
    MODEL[0] = 'ext'; STATE[0] = 'on'
    E = elements()
    uv = atlas(E, paint, os.path.join(outdir, 'oxygen_extractor_3d.png'), dedupe=True)
    tex = {'t': f'{ns}:block/oxygen_extractor_3d', 'particle': f'{ns}:block/oxygen_extractor_3d'}

    def group(idx):
        d = {'ambientocclusion': False, 'textures': tex, 'elements': [element(E, uv, i) for i in idx]}
        if any(E[i][6].startswith('window') for i in idx): d['render_type'] = 'minecraft:translucent'
        return d
    # La ventana (cristal fino) va en un modelo aparte, translúcido; todo lo demás de la tapa va en la capa sólida. Así el
    # panel oscuro del fondo ya está dibujado cuando el BlockEntityRenderer pinta el fluido translúcido delante y no se
    # pierde por la prueba de profundidad (si no, en conjuntos grandes el fluido se mezcla con lo que haya detrás: los
    # huecos entre tambores y el mundo).
    for key, (lo, hi) in EXT_RANGES.items():
        if key.startswith('cap_south_'):
            assert E[hi - 1][6].startswith('window'), key
            parts = {key: range(lo, hi - 1), 'glass_' + key[4:]: range(hi - 1, hi)}
        else:
            parts = {key: range(lo, hi)}
        for name, idx in parts.items():
            d = group(idx)
            if not name.startswith('glass_'): d.pop('render_type', None)
            with open(os.path.join(outdir, f'oxygen_extractor_{name}.json'), 'w') as fh:
                json.dump(d, fh, indent=1)
    allcaps = [i for sd in SIDES for i in range(*EXT_RANGES[f'cap_{sd}_0'])]
    itm = group(list(range(*EXT_RANGES['body'])) + allcaps)
    itm['display'] = BLOCK_DISPLAY; itm['gui_light'] = 'side'
    with open(os.path.join(outdir, 'oxygen_extractor_item.json'), 'w') as fh:
        json.dump(itm, fh, indent=1)
    with open(os.path.join(outdir, 'oxygen_extractor_blockstate.json'), 'w') as fh:
        json.dump(extractor_blockstate(ns), fh, indent=1)


def extractor_blockstate(ns='planetary_expansion'):
    """Multipart: por eje (y / x / z) y por cara del mundo, la tapa (según los 4 vecinos del plano) o el relleno."""
    def rx(f): return {'up': 'north', 'north': 'down', 'down': 'south', 'south': 'up'}.get(f, f)
    def ry(f): return {'north': 'east', 'east': 'south', 'south': 'west', 'west': 'north'}.get(f, f)

    def world(g, xr, yr):
        for _ in range(xr // 90): g = rx(g)
        for _ in range(yr // 90): g = ry(g)
        return g
    parts = []
    for axis, (xr, yr) in {'y': (0, 0), 'x': (90, 90), 'z': (90, 0)}.items():
        def apply(name):
            d = {'model': f'{ns}:block/oxygen_extractor_{name}'}
            if xr: d['x'] = xr
            if yr: d['y'] = yr
            return d
        parts.append({'when': {'axis': axis}, 'apply': apply('body')})
        for g in SIDES:
            wg = world(g, xr, yr)
            parts.append({'when': {'AND': [{'axis': axis}, {wg: 'true'}]}, 'apply': apply('join_' + g)})
            for mask in range(16):
                cond = [{'axis': axis}, {wg: 'false'}]
                for i, pd in enumerate(PLANE[g]):
                    cond.append({world(pd, xr, yr): 'true' if mask >> i & 1 else 'false'})
                parts.append({'when': {'AND': cond}, 'apply': apply(f'cap_{g}_{mask}')})
                if g == 'south': parts.append({'when': {'AND': cond}, 'apply': apply(f'glass_south_{mask}')})
    return {'multipart': parts}
    MODEL[0] = 'dist'; STATE[0] = 'off'


if __name__ == '__main__':
    if sys.argv[1] == '--export':
        export(sys.argv[2]); sys.exit(0)
    W, Hh, S = 1400, 520, 13
    img = Image.new('RGBA', (W, Hh), (28, 30, 36, 255))
    d = ImageDraw.Draw(img)
    F = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', 16)
    for k, (m, s, label) in enumerate((('dist', 'off', 'Distribuidor apagado'), ('dist', 'on', 'Distribuidor encendido'), ('ext', 'on', 'Extractor'))):
        MODEL[0], STATE[0] = m, s
        render(img, 250 + 450 * k, 400, S, elements() if m == 'dist' else ext_cluster({(0, 0, 0)}), paint, glowing)
        d.text((250 + 450 * k - 70, 470), label, fill=(220, 220, 220, 255), font=F)
    img.save(sys.argv[1])

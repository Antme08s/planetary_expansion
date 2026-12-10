"""Texturas de la oxilita y del extractor de oxígeno (1.0.5), 16x16."""
import io
import os
import random
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
CYAN = [(46, 160, 190), (92, 214, 232), (170, 244, 252), (232, 252, 255)]


def stone(base, seed):
    r = random.Random(seed)
    im = Image.new("RGBA", (16, 16))
    px = im.load()
    for y in range(16):
        for x in range(16):
            d = r.randint(-14, 14)
            px[x, y] = (max(0, min(255, base[0] + d)), max(0, min(255, base[1] + d)), max(0, min(255, base[2] + d)), 255)
    return im


def crystals(im, seed):
    r = random.Random(seed)
    px = im.load()
    spots = [(3, 3), (10, 2), (6, 8), (12, 10), (2, 12), (9, 13)]
    for (cx, cy) in spots:
        h = r.choice([2, 3])
        for dy in range(h):
            for dx in range(2):
                x, y = cx + dx, cy + dy
                if 0 <= x < 16 and 0 <= y < 16:
                    px[x, y] = CYAN[1] + (255,)
        px[cx, cy] = CYAN[3] + (255,)
        if cy + h < 16:
            px[cx + 1, cy + h - 1] = CYAN[0] + (255,)
    return im


def ore(dark):
    """1.0.5: silueta del paquete de Antonio (ore_style) en cian sobre la piedra clara u oscura."""
    import sys
    sys.path.insert(0, HERE)
    import ore_style
    base = (58, 56, 60) if dark else (128, 128, 128)
    return ore_style.pack_named(random.Random(5), stone(base, 7 if dark else 3), "oxylite")


def raw_item():
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    shape = ["....................",
             "......##............",
             ".....#hh#....##.....",
             "....#hhhh#..#hh#....",
             "...#hhhhhh##hhhh#...",
             "...#hhwhhhhhhhhh#...",
             "..#hhhwhhhhhhhhh#...",
             "..#hhhhhhhhhhhhdd#..",
             "..#hhhhhhhhhhhddd#..",
             "...#hhhhhhhhhdddd#..",
             "...#ddhhhhhhddd#....",
             "....#dddddddddd#....",
             ".....##########.....",
             "...................."]
    pal = {"#": (30, 90, 110), "h": CYAN[1], "w": CYAN[3], "d": CYAN[0]}
    for y, row in enumerate(shape):
        for x, c in enumerate(row[:16]):
            if c in pal:
                px[x, y + 1] = pal[c] + (255,)
    return im


def extractor_side():
    im = Image.new("RGBA", (16, 16))
    px = im.load()
    cop = [(120, 70, 44), (168, 100, 62), (206, 134, 86), (84, 48, 32)]
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            px[x, y] = (cop[3] if e == 0 else cop[0] if e == 1 else cop[1]) + (255,)
    for (x, y) in [(2, 2), (13, 2), (2, 13), (13, 13)]:
        px[x, y] = cop[2] + (255,)
    for y in range(5, 11):          # ventana con burbujas
        for x in range(4, 12):
            e = min(x - 4, y - 5, 11 - x, 10 - y)
            px[x, y] = ((26, 52, 62) if e == 0 else (60, 160, 184)) + (255,)
    for (x, y) in [(6, 8), (8, 7), (9, 9), (7, 6)]:
        px[x, y] = CYAN[3] + (255,)
    return im


def extractor_end():
    im = Image.new("RGBA", (16, 16))
    px = im.load()
    cop = [(120, 70, 44), (168, 100, 62), (206, 134, 86), (84, 48, 32)]
    for y in range(16):
        for x in range(16):
            e = min(x, y, 15 - x, 15 - y)
            px[x, y] = (cop[3] if e == 0 else cop[0] if e == 1 else cop[1]) + (255,)
    for y in range(6, 10):          # hueco del eje
        for x in range(6, 10):
            px[x, y] = (40, 30, 26, 255)
    for (x, y) in [(2, 2), (13, 2), (2, 13), (13, 13)]:
        px[x, y] = cop[2] + (255,)
    return im


ALL = {
    "block/oxylite_ore": lambda: ore(False),
    "block/dark_oxylite_ore": lambda: ore(True),
    "item/raw_oxylite": raw_item,
    "block/oxygen_extractor_side": extractor_side,
    "block/oxygen_extractor_end": extractor_end,
}


def png(name):
    buf = io.BytesIO()
    ALL[name]().save(buf, format="PNG")
    return buf.getvalue()


if __name__ == "__main__":
    sheet = Image.new("RGBA", (16 * 5 * 6, 16 * 6), (0, 0, 0, 0))
    for i, n in enumerate(ALL):
        sheet.paste(ALL[n]().resize((96, 96), 0), (i * 96, 0))
    sheet.save("/tmp/oxylite_preview.png")

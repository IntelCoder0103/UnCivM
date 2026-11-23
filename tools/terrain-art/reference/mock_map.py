"""Throwaway spike: render a 19-hex map patch in three script-made ground looks with style-C objects and units.
Usage: python3 mock_map.py <out_dir>"""
import math
import random
import sys
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter

sys.path.insert(0, "/home/intel/Documents/unciv/tools/unit-art")
from unitart.imageops import composite, key_magenta, split_units  # noqa: E402

HERE = Path(__file__).resolve().parent
UNITS = Path("/home/intel/Documents/unciv/android/Images.ModernUnits/TileSets/Modern/Units")
W, H = 160, 140  # flat-top hex, same 8:7 ratio as the game's 64x56 tiles
SS = 4  # supersampling for smooth hex edges
ROME = ((70, 0, 118), (240, 199, 0))
MONGOLIA = ((81, 0, 9), (255, 120, 0))

COLORS = {"Grassland": (118, 172, 72), "Plains": (190, 178, 92), "Desert": (230, 206, 140),
          "Tundra": (150, 164, 132), "Coast": (92, 190, 212), "Ocean": (44, 128, 178)}
WATER = {"Coast", "Ocean"}
SAND, FOAM = (236, 216, 160), (220, 244, 250)

# axial (q, r) -> (terrain, objects, units)
MAP = {
    (-2, 0): ("Ocean", [], []), (-2, 1): ("Ocean", [], []), (-2, 2): ("Coast", [], []),
    (-1, -1): ("Ocean", [], []), (-1, 0): ("Coast", [], []), (-1, 1): ("Coast", [], [("Trireme", ROME)]),
    (-1, 2): ("Grassland", [], []),
    (0, -2): ("Coast", [], []), (0, -1): ("Grassland", ["HILL", "MINE"], []),
    (0, 0): ("Grassland", ["CITY"], [("Warrior", ROME)]), (0, 1): ("Plains", ["FARM"], [("Worker", ROME)]),
    (0, 2): ("Plains", [], [("Settler", ROME), ("Horseman", ROME)]),
    (1, -2): ("Grassland", ["FOREST"], [("Archer", MONGOLIA)]), (1, -1): ("Grassland", ["JUNGLE"], []),
    (1, 0): ("Plains", ["HORSES"], []), (1, 1): ("Desert", [], []),
    (2, -2): ("Tundra", ["MOUNTAIN"], []), (2, -1): ("Plains", [], [("Spearman", MONGOLIA)]), (2, 0): ("Desert", [], []),
}
# fraction of tile width, bottom as fraction of tile height, x centre as fraction
PLACE = {"FOREST": (0.78, 0.86, 0.5), "JUNGLE": (0.80, 0.86, 0.5), "HILL": (0.80, 0.84, 0.5),
         "MOUNTAIN": (0.86, 0.84, 0.5), "CITY": (0.80, 0.84, 0.5), "FARM": (0.46, 0.92, 0.36),
         "MINE": (0.42, 0.90, 0.62), "HORSES": (0.48, 0.86, 0.56)}
NEIGHBOURS = [(0, -1), (1, -1), (1, 0), (0, 1), (-1, 1), (-1, 0)]  # top, top-right, bottom-right, ...


def hex_points(w, h, inset=0.0):
    # flat-top hex filling the w x h box: corners right, bottom-right, bottom-left, left, top-left, top-right
    cx, cy, rx, ry = w / 2, h / 2, w / 2 - inset, h / 2 - inset
    return [(cx + rx, cy), (cx + rx / 2, cy + ry), (cx - rx / 2, cy + ry),
            (cx - rx, cy), (cx - rx / 2, cy - ry), (cx + rx / 2, cy - ry)]


def hex_mask(inset=0.0):
    m = Image.new("L", (W * SS, H * SS), 0)
    ImageDraw.Draw(m).polygon([(x * SS, y * SS) for x, y in hex_points(W, H, inset)], fill=255)
    return m.resize((W, H), Image.LANCZOS)


def edge_points(direction):
    """The two corners of the hex edge facing neighbour `direction` (index into NEIGHBOURS)."""
    pts = hex_points(W, H)  # corners at 0,60,...,300 deg: 0=right, 60=bottom-right, ... (y down)
    corner_pairs = {0: (4, 5), 1: (5, 0), 2: (0, 1), 3: (1, 2), 4: (2, 3), 5: (3, 4)}
    a, b = corner_pairs[direction]
    return pts[a], pts[b]


def noise(seed, scale, amp):
    rnd = random.Random(seed)
    small = Image.new("L", (max(2, W // scale), max(2, H // scale)))
    small.putdata([128 + rnd.randint(-amp, amp) for _ in range(small.width * small.height)])
    return small.resize((W, H), Image.BICUBIC).filter(ImageFilter.GaussianBlur(scale / 3))


def shade(base: Image.Image, n: Image.Image) -> Image.Image:
    """Multiply-like lightness shift by a 0..255 noise image centred at 128."""
    r, g, b, a = base.split()
    f = lambda ch: ImageChops.add(ImageChops.subtract(ch, n.point(lambda v: max(0, 128 - v))),
                                  n.point(lambda v: max(0, v - 128)))
    return Image.merge("RGBA", [f(r), f(g), f(b), a])


def ground(terrain, look, seed):
    tile = Image.new("RGBA", (W, H), COLORS[terrain] + (255,))
    if look == "flat":
        tile = shade(tile, noise(seed, 40, 6))
        rim = hex_mask().filter(ImageFilter.GaussianBlur(0)).point(lambda v: v)
        inner = hex_mask(inset=7).filter(ImageFilter.GaussianBlur(5))
        edge_dark = ImageChops.subtract(rim, inner).point(lambda v: v * 40 // 255)
        tile = Image.composite(Image.new("RGBA", (W, H), (0, 0, 0, 255)), tile, edge_dark)
    elif look == "painted":
        tile = shade(shade(tile, noise(seed, 30, 14)), noise(seed + 7, 6, 8))
        d = ImageDraw.Draw(tile)
        rnd = random.Random(seed)
        c = COLORS[terrain]
        dark, light = tuple(max(0, v - 34) for v in c), tuple(min(255, v + 30) for v in c)
        for _ in range(26):
            x, y = rnd.randint(14, W - 14), rnd.randint(12, H - 12)
            if terrain in WATER:
                d.arc((x - 9, y - 4, x + 9, y + 4), 200, 340, fill=light, width=2)
            elif terrain == "Desert":
                d.arc((x - 12, y - 3, x + 12, y + 5), 190, 350, fill=dark, width=2)
            else:
                for dx in (-3, 0, 3):
                    d.line((x + dx, y, x + dx * 1.6, y - 6), fill=dark if dx else light, width=2)
    elif look == "raised":
        tile = shade(tile, noise(seed, 40, 5))
        light = Image.new("L", (W, H), 0)
        ImageDraw.Draw(light).polygon(hex_points(W, H)[3:] + [hex_points(W, H)[0]], fill=255)  # top half
        bevel = ImageChops.subtract(hex_mask(), hex_mask(inset=8)).filter(ImageFilter.GaussianBlur(1.5))
        top = ImageChops.multiply(bevel, light).point(lambda v: v * 70 // 255)
        bottom = ImageChops.multiply(bevel, ImageChops.invert(light)).point(lambda v: v * 70 // 255)
        tile = Image.composite(Image.new("RGBA", (W, H), (255, 255, 255, 255)), tile, top)
        tile = Image.composite(Image.new("RGBA", (W, H), (0, 0, 0, 255)), tile, bottom)
    return tile


def coast_edges(tile, terrain, q, r):
    d = ImageDraw.Draw(tile)
    for i, (dq, dr) in enumerate(NEIGHBOURS):
        nb = MAP.get((q + dq, r + dr))
        if not nb or (terrain in WATER) == (nb[0] in WATER):
            continue
        a, b = edge_points(i)
        d.line((a, b), fill=FOAM if terrain in WATER else SAND, width=14 if terrain not in WATER else 6)
    return tile


def load_objects():
    names = {"features.png": ["FOREST", "JUNGLE", "HILL", "MOUNTAIN"], "objects.png": ["CITY", "FARM", "MINE", "HORSES"]}
    objects = {}
    for sheet, labels in names.items():
        for label, img in zip(labels, split_units(key_magenta(Image.open(HERE / sheet)))):
            objects[label] = img
    return objects


def unit_sprite(name, civ):
    load = lambda stem: Image.open(UNITS / f"{stem}.png").convert("RGBA") if (UNITS / f"{stem}.png").exists() \
        else Image.new("RGBA", (96, 84))
    s = composite(load(name), load(f"{name}-1"), load(f"{name}-2"), civ[0], civ[1])
    return s.resize((W, round(s.height * W / s.width)), Image.LANCZOS)


def render(look, objects):
    xs = [q * 0.75 * W for q, r in MAP]
    ys = [(r + q / 2) * H for q, r in MAP]
    pad = 60
    canvas = Image.new("RGBA", (int(max(xs) - min(xs) + W + 2 * pad), int(max(ys) - min(ys) + H + 2 * pad)),
                       (36, 40, 44, 255))
    ox, oy = pad - min(xs), pad - min(ys)
    mask = hex_mask(inset=3 if look == "raised" else 0)
    order = sorted(MAP, key=lambda k: (k[1] + k[0] / 2, k[0]))  # paint back (top) to front (bottom)
    for q, r in order:  # ground first so objects of upper tiles can overlap lower tiles' ground
        terrain = MAP[(q, r)][0]
        tile = coast_edges(ground(terrain, look, hash((q, r)) & 0xFFFF), terrain, q, r)
        tile.putalpha(ImageChops.multiply(tile.getchannel("A"), mask))
        canvas.alpha_composite(tile, (int(ox + q * 0.75 * W), int(oy + (r + q / 2) * H)))
    for q, r in order:
        _, objs, units = MAP[(q, r)]
        x0, y0 = int(ox + q * 0.75 * W), int(oy + (r + q / 2) * H)
        for label in objs:
            wf, bottom, cx = PLACE[label]
            o = objects[label]
            o = o.resize((round(W * wf), round(o.height * W * wf / o.width)), Image.LANCZOS)
            canvas.alpha_composite(o, (int(x0 + cx * W - o.width / 2), int(y0 + bottom * H - o.height)))
        for name, civ in units:
            canvas.alpha_composite(unit_sprite(name, civ), (x0, y0))
    return canvas


def main():
    out = Path(sys.argv[1])
    out.mkdir(parents=True, exist_ok=True)
    objects = load_objects()
    for look in ("flat", "painted", "raised"):
        render(look, objects).save(out / f"mock-{look}.png")
        print("wrote", out / f"mock-{look}.png")


if __name__ == "__main__":
    main()

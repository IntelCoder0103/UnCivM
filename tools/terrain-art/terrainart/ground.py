"""Painted ground tiles (the look the owner chose from the mock-up, reference/mock_map.py `painted`)."""
import random

from PIL import Image, ImageChops, ImageDraw, ImageFilter

from terrainart.geometry import TILE, hex_mask

COLORS = {"Grassland": (98, 178, 52), "Plains": (206, 184, 64), "Desert": (230, 206, 140),
          "Tundra": (150, 164, 132), "Snow": (232, 238, 242), "Coast": (92, 190, 212), "Ocean": (44, 128, 178),
          "Lakes": (70, 160, 200), "Mountain": (128, 118, 104)}
WATER = {"Coast", "Ocean", "Lakes"}
VARIANTS = 4
EDGE_CALM = 14  # px from the hex edge where large-scale variation fades out, so variants join seamlessly
SCALE = TILE[0] / 160  # the spike was drawn on 160-px tiles


def _noise(size, seed: int, scale: int, amp: int) -> Image.Image:
    rnd = random.Random(seed)
    w, h = size
    small = Image.new("L", (max(2, w // scale), max(2, h // scale)))
    small.putdata([128 + rnd.randint(-amp, amp) for _ in range(small.width * small.height)])
    return small.resize(size, Image.BICUBIC).filter(ImageFilter.GaussianBlur(scale / 3))


def _shade(base: Image.Image, n: Image.Image) -> Image.Image:
    """Shift lightness by a 0..255 noise image centred at 128."""
    up, down = n.point(lambda v: max(0, v - 128)), n.point(lambda v: max(0, 128 - v))
    r, g, b, a = base.split()
    f = lambda ch: ImageChops.add(ImageChops.subtract(ch, down), up)
    return Image.merge("RGBA", [f(r), f(g), f(b), a])


def _calm(n: Image.Image, inner: Image.Image) -> Image.Image:
    """Fade a noise image to neutral (128) outside `inner`."""
    return Image.composite(n, Image.new("L", n.size, 128), inner)


SUPER = 4  # marks are drawn 4x larger and scaled down, so they get soft anti-aliased edges


def _tuft(d, x, y, rnd, dark, light, k):
    """A few curved grass blades of random height and lean (coordinates already supersampled)."""
    for i in range(rnd.randint(3, 5)):
        lean = rnd.uniform(-0.6, 0.6)
        h = rnd.uniform(6, 11) * k
        bx = x + rnd.uniform(-4, 4) * k
        pts = [(bx + lean * h * t * t, y - h * t) for t in (0, 0.35, 0.7, 1.0)]
        d.line(pts, fill=(light if i % 3 == 0 else dark) + (rnd.randint(150, 215),), width=round(1.3 * SUPER), joint="curve")


def marks_layer(terrain: str, seed: int, inner: Image.Image, size=TILE) -> Image.Image:
    """Painted marks (grass tufts, sand ripples, water arcs, speckles) on a transparent layer."""
    big = Image.new("RGBA", (size[0] * SUPER, size[1] * SUPER), (0, 0, 0, 0))
    d = ImageDraw.Draw(big)
    rnd = random.Random(seed * 7919 + 1)
    c = COLORS[terrain]
    dark, light = tuple(max(0, v - 34) for v in c), tuple(min(255, v + 30) for v in c)
    k = SCALE * SUPER
    placed = 0
    count = 30 if terrain in ("Grassland", "Plains") else 26
    while placed < count:
        x, y = rnd.randint(0, size[0] - 1), rnd.randint(0, size[1] - 1)
        if inner.getpixel((x, y)) < 250:
            continue
        placed += 1
        X, Y = x * SUPER, y * SUPER
        w = rnd.uniform(0.8, 1.25)
        if terrain in WATER:
            d.arc((X - 9 * k * w, Y - 4 * k, X + 9 * k * w, Y + 4 * k), 200, 340, fill=light + (190,), width=round(1.4 * SUPER))
        elif terrain == "Desert":
            d.arc((X - 12 * k * w, Y - 3 * k, X + 12 * k * w, Y + 5 * k), 190, 350, fill=dark + (150,), width=round(1.4 * SUPER))
        elif terrain in ("Tundra", "Snow", "Mountain"):
            r = rnd.uniform(1.0, 2.0) * k
            d.ellipse((X - r, Y - r, X + r, Y + r), fill=(dark if terrain != "Snow" else (200, 210, 220)) + (200,))
        else:
            _tuft(d, X, Y, rnd, dark, light, k)
    return big.resize(size, Image.LANCZOS)


BEVEL = 9              # px width of the soft raised-tile edge
BEVEL_LIGHT, BEVEL_DARK = 0.30, 0.32


def _bevel(tile: Image.Image, size) -> Image.Image:
    """Soft highlight along the upper edges and shadow along the lower ones (light from the top-left, like the
    objects), so neighbouring tiles of the same terrain show their hex border as a gentle ridge."""
    w, h = size
    ring = ImageChops.subtract(hex_mask(size), hex_mask(size, inset=BEVEL)).filter(ImageFilter.GaussianBlur(2))
    grad = Image.new("L", size)
    grad.putdata([max(0, min(255, round(128 + 127 * (0.85 * (h / 2 - y) / (h / 2) + 0.15 * (w / 2 - x) / (w / 2)))))
                  for y in range(h) for x in range(w)])
    light = ImageChops.multiply(ring, grad.point(lambda v: max(0, v - 128) * 2)).point(lambda v: round(v * BEVEL_LIGHT))
    dark = ImageChops.multiply(ring, grad.point(lambda v: max(0, 128 - v) * 2)).point(lambda v: round(v * BEVEL_DARK))
    tile = Image.composite(Image.new("RGBA", size, (255, 255, 240, 255)), tile, light)
    return Image.composite(Image.new("RGBA", size, (20, 24, 16, 255)), tile, dark)


def paint_ground(terrain: str, seed: int, size=TILE) -> Image.Image:
    tile = Image.new("RGBA", size, COLORS[terrain] + (255,))
    inner = hex_mask(size, inset=EDGE_CALM).filter(ImageFilter.GaussianBlur(6))
    tile = _shade(tile, _calm(_noise(size, seed, 30, 14), inner))
    tile = _shade(tile, _noise(size, seed + 7, 6, 8))
    tile.alpha_composite(marks_layer(terrain, seed, hex_mask(size, inset=10), size))
    tile = _bevel(tile, size)
    tile.putalpha(hex_mask(size))
    return tile


def ground_files(terrain: str) -> dict:
    """{"Grassland": img, "Grassland2": img, ...} — the engine picks a variant per tile from <name>2, <name>3, ..."""
    base = sum(map(ord, terrain))
    return {(terrain if i == 1 else f"{terrain}{i}"): paint_ground(terrain, base * 100 + i) for i in range(1, VARIANTS + 1)}

"""Painted ground tiles (the look the owner chose from the mock-up, reference/mock_map.py `painted`)."""
import random

from PIL import Image, ImageChops, ImageDraw, ImageEnhance, ImageFilter

from terrainart.geometry import TILE, hex_mask

COLORS = {"Grassland": (98, 178, 52), "Plains": (206, 184, 64), "Desert": (230, 206, 140),
          "Tundra": (150, 164, 132), "Snow": (232, 238, 242), "Coast": (92, 190, 212), "Ocean": (44, 128, 178),
          "Lakes": (70, 160, 200), "Mountain": (128, 118, 104)}
WATER = {"Coast", "Ocean", "Lakes"}
EDGE_CALM = 9  # px from the hex edge where large-scale variation fades out, so variants join seamlessly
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


LUSH = {"Grassland", "Plains", "Desert", "Tundra"}  # land terrains with bigger, richer painted patches
# Every terrain is shown as a soft lighter/middle/darker patchwork: variant class = index % 3, and the engine's
# variantColoring keeps neighbouring hexes in different classes.
PATCHWORK = False  # painted, joined-up look (2026-12-03): neighbouring hexes share one brightness, no hex blocks
CLASS_BRIGHTNESS = [1.06, 1.0, 0.94]
CLASS_BRIGHTNESS_BY_TERRAIN = {"Snow": [1.0, 0.955, 0.91],  # brightening white would only clip to flat white
                               "Coast": [1.05, 1.0, 0.95], "Ocean": [1.05, 1.0, 0.95], "Lakes": [1.05, 1.0, 0.95]}


def paint_ground(terrain: str, seed: int, size=TILE, grid: bool = True) -> Image.Image:
    tile = Image.new("RGBA", size, COLORS[terrain] + (255,))
    inner = hex_mask(size, inset=EDGE_CALM).filter(ImageFilter.GaussianBlur(5))
    # Joined-up look: small, faint patches. Big patches calmed to a plain rim made every hex read as an outlined
    # cell; small ones read as texture, and the uncalmed fine grain hides where one tile meets the next.
    patch_amp = 9 if terrain in LUSH else 7
    tile = _shade(tile, _calm(_noise(size, seed, 18, patch_amp), inner))
    tile = _shade(tile, _noise(size, seed + 7, 6, 9))
    tile.alpha_composite(marks_layer(terrain, seed, hex_mask(size, inset=10), size))
    tile.putalpha(hex_mask(size))
    if grid:  # the soft dashed grid is part of the ground, half a dash on each side of every edge
        from terrainart.painted import grid_layer
        tile.alpha_composite(grid_layer(terrain in WATER, size))
    return tile


def ground_files(terrain: str, name: str = None) -> dict:
    """{"Grassland": img, "Grassland2": img, ...}: the engine picks one variant per tile from <name>2, <name>3, ...
    Every terrain gets 6 variants: class index % 3 is lighter / middle / darker (2 textures each)."""
    base = sum(map(ord, terrain))
    steps = CLASS_BRIGHTNESS_BY_TERRAIN.get(terrain, CLASS_BRIGHTNESS) if PATCHWORK else [1.0, 1.0, 1.0]
    files = {}
    for i in range(6):
        img = paint_ground(terrain, base * 100 + i + 1)
        alpha = img.getchannel("A")
        img = ImageEnhance.Brightness(img.convert("RGB")).enhance(steps[i % 3]).convert("RGBA")
        img.putalpha(alpha)
        out = name or terrain
        files[out if i == 0 else f"{out}{i + 1}"] = img
    return files

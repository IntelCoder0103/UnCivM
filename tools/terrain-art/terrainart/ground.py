"""Painted ground tiles (the look the owner chose from the mock-up, reference/mock_map.py `painted`)."""
import random

from PIL import Image, ImageChops, ImageDraw, ImageFilter

from terrainart.geometry import TILE, hex_mask

COLORS = {"Grassland": (118, 172, 72), "Plains": (190, 178, 92), "Desert": (230, 206, 140),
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


def _marks(tile: Image.Image, terrain: str, seed: int, inner: Image.Image) -> None:
    d = ImageDraw.Draw(tile)
    rnd = random.Random(seed * 7919 + 1)
    c = COLORS[terrain]
    dark, light = tuple(max(0, v - 34) for v in c), tuple(min(255, v + 30) for v in c)
    s = SCALE
    placed = 0
    while placed < 26:
        x, y = rnd.randint(0, tile.width - 1), rnd.randint(0, tile.height - 1)
        if inner.getpixel((x, y)) < 250:
            continue
        placed += 1
        if terrain in WATER:
            d.arc((x - 9 * s, y - 4 * s, x + 9 * s, y + 4 * s), 200, 340, fill=light, width=2)
        elif terrain == "Desert":
            d.arc((x - 12 * s, y - 3 * s, x + 12 * s, y + 5 * s), 190, 350, fill=dark, width=2)
        elif terrain in ("Tundra", "Snow", "Mountain"):
            d.ellipse((x - 1.5 * s, y - 1.5 * s, x + 1.5 * s, y + 1.5 * s), fill=dark if terrain != "Snow" else (200, 210, 220))
        else:
            for dx in (-3, 0, 3):
                d.line((x + dx * s, y, x + dx * 1.6 * s, y - 6 * s), fill=dark if dx else light, width=2)


def paint_ground(terrain: str, seed: int, size=TILE) -> Image.Image:
    tile = Image.new("RGBA", size, COLORS[terrain] + (255,))
    inner = hex_mask(size, inset=EDGE_CALM).filter(ImageFilter.GaussianBlur(6))
    tile = _shade(tile, _calm(_noise(size, seed, 30, 14), inner))
    tile = _shade(tile, _noise(size, seed + 7, 6, 8))
    _marks(tile, terrain, seed, hex_mask(size, inset=10))
    tile.putalpha(hex_mask(size))
    return tile


def ground_files(terrain: str) -> dict:
    """{"Grassland": img, "Grassland2": img, ...} — the engine picks a variant per tile from <name>2, <name>3, ..."""
    base = sum(map(ord, terrain))
    return {(terrain if i == 1 else f"{terrain}{i}"): paint_ground(terrain, base * 100 + i) for i in range(1, VARIANTS + 1)}

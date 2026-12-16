"""Painted ground tiles (the look the owner chose from the mock-up, reference/mock_map.py `painted`)."""
import random

from PIL import Image, ImageChops, ImageDraw, ImageEnhance, ImageFilter

from terrainart.geometry import TILE, hex_mask

# Design look (terrain 1 mock-up): every ground is a three-tone palette (deep / middle / light) driven by noise,
# instead of one flat colour. Plains are the design's pale khaki wheat (owner 2026-12-03: "make it same"); desert
# keeps apart from them by hue: peach-orange sand, where plains are olive-yellow.
# Grassland and plains are the design renderer's own palettes (terrain_dirs.py PAL). Measuring a few patches of the
# rendered design picked shaded spots and made the grass dull and dark (owner 2026-12-03: "completely looks different").
PALETTE = {"Grassland": ((72, 138, 40), (112, 176, 54), (162, 208, 84)),
           "Plains": ((184, 168, 82), (214, 198, 112), (240, 226, 160)),
           "Desert": ((224, 166, 110), (242, 200, 146), (252, 214, 188)),
           "Tundra": ((112, 126, 98), (148, 160, 128), (186, 194, 164)),
           "Snow": ((198, 210, 224), (230, 236, 244), (250, 252, 255)),
           "Mountain": ((112, 104, 92), (146, 136, 120), (184, 174, 156)),
           "Coast": ((76, 180, 210), (104, 206, 216), (150, 228, 222)),
           "Ocean": ((30, 100, 170), (44, 132, 192), (62, 160, 206)),
           "Lakes": ((48, 128, 190), (64, 160, 200), (104, 200, 206))}
COLORS = {terrain: tones[1] for terrain, tones in PALETTE.items()}  # the middle tone, e.g. water at the shore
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


SUPER = 4  # details are drawn 4x larger and scaled down, so they get soft anti-aliased edges


LUSH = {"Grassland", "Plains", "Desert", "Tundra"}  # land terrains with bigger, richer painted patches
# Every terrain is shown as a soft lighter/middle/darker patchwork: variant class = index % 3, and the engine's
# variantColoring keeps neighbouring hexes in different classes.
PATCHWORK = False  # painted, joined-up look (2026-12-03): neighbouring hexes share one brightness, no hex blocks
CLASS_BRIGHTNESS = [1.06, 1.0, 0.94]
CLASS_BRIGHTNESS_BY_TERRAIN = {"Snow": [1.0, 0.955, 0.91],  # brightening white would only clip to flat white
                               "Coast": [1.05, 1.0, 0.95], "Ocean": [1.05, 1.0, 0.95], "Lakes": [1.05, 1.0, 0.95]}


# The big patches that cross tiles are not in the tiles: a tile must meet its neighbours at the same value, so
# per-tile variation stays small and fine; the engine's landscape light (terrainart/light.py) adds the big ones.
MEDIUM_AMP, FINE_AMP = 0.10, 0.07   # palette steps per unit of noise (the mock-up used 0.06 and 0.07 per tile)


def _vnoise(size, seed: int, cell: float):
    """Smooth value noise with unit spread."""
    import numpy as np
    from scipy import ndimage
    rng = np.random.default_rng(seed)
    w, h = size
    gh, gw = int(h / cell) + 4, int(w / cell) + 4
    z = ndimage.zoom(rng.random((gh, gw)).astype(np.float32), cell, order=3)[:h, :w]
    return (z - z.mean()) / (z.std() + 1e-6)


def _palette(t, colours):
    import numpy as np
    t = np.clip(t, 0, 1)[..., None]
    c0, c1, c2 = (np.array(c, np.float32) for c in colours)
    return np.where(t < 0.5, c0 + (c1 - c0) * (t * 2), c1 + (c2 - c1) * (t * 2 - 1))


def colour(terrain: str) -> tuple:
    """The terrain's typical colour (e.g. water at the shore): its texture's mean in a textured set."""
    from terrainart import textures
    return textures.mean_colour(terrain) if textures.has(terrain) else COLORS[terrain]


def paint_ground(terrain: str, seed: int, size=TILE, grid: bool = True) -> Image.Image:
    import numpy as np
    from terrainart import textures
    if textures.has(terrain):  # Realistic: a window of the Codex texture, no script paint or details
        rgb = textures.calm_edges(textures.crop(terrain, seed, size), textures.mean_colour(terrain), size)
        tile = Image.fromarray(np.dstack([np.clip(rgb, 0, 255), np.full(rgb.shape[:2], 255, np.float32)]).astype(np.uint8), "RGBA")
        tile.putalpha(hex_mask(size))
        if grid:
            from terrainart.painted import grid_layer
            tile.alpha_composite(grid_layer(terrain in WATER, size))
        return tile
    inner = np.asarray(hex_mask(size, inset=EDGE_CALM).filter(ImageFilter.GaussianBlur(5)), np.float32) / 255
    # medium patches calmed near the edge (so variants join), fine grain everywhere (it hides where tiles meet)
    t = 0.5 + MEDIUM_AMP * _vnoise(size, seed, 22 * SCALE) * inner + FINE_AMP * _vnoise(size, seed + 7, 5 * SCALE)
    rgb = _palette(t, PALETTE[terrain])
    tile = Image.fromarray(np.dstack([rgb, np.full(t.shape, 255, np.float32)]).astype(np.uint8), "RGBA")
    tile.alpha_composite(details_layer(terrain, seed, hex_mask(size, inset=10), size))
    tile.putalpha(hex_mask(size))
    if grid:  # the soft dashed grid is part of the ground, half a dash on each side of every edge
        from terrainart.painted import grid_layer
        tile.alpha_composite(grid_layer(terrain in WATER, size))
    return tile


FLOWERS = [(255, 250, 236), (255, 214, 84), (238, 150, 176), (180, 196, 255)]


def details_layer(terrain: str, seed: int, inner: Image.Image, size=TILE) -> Image.Image:
    """The design's painted details, kept inside the hex: grass tufts, flowers and pebbles on grassland; dry
    strokes on plains; ripples on desert; speckles on tundra, snow and mountain ground; wave arcs on water."""
    big = Image.new("RGBA", (size[0] * SUPER, size[1] * SUPER), (0, 0, 0, 0))
    d = ImageDraw.Draw(big)
    rnd = random.Random(seed * 7919 + 1)
    k = SCALE * SUPER * 0.75  # the mock-up's 2x marks on a 150-px hex, at this tile size

    def spots(n, room=inner):
        out = []
        while len(out) < n:
            x, y = rnd.randint(0, size[0] - 1), rnd.randint(0, size[1] - 1)
            if room.getpixel((x, y)) >= 250:
                out.append((x * SUPER, y * SUPER))
        return out

    if terrain == "Grassland":
        for X, Y in spots(65, hex_mask(size, inset=17)):  # the design's tufts, a little larger so they still read
                                                          # at game zoom; deeper in, so the hex edge never cuts one
            c = (58, 112, 30) if rnd.random() < 0.65 else (178, 222, 104)
            s = rnd.uniform(0.8, 1.3) * k * 0.85
            for dx, dy in ((-4, -9), (0, -12), (4, -9)):
                d.line((X, Y, X + dx * s, Y + dy * s), fill=c + (140,), width=round(2.6 * k / 2))
        for X, Y in spots(rnd.randint(1, 3)):
            c = FLOWERS[rnd.randrange(4)]
            for _ in range(rnd.randint(5, 10)):
                px, py = X + rnd.gauss(0, 11 * k / 2), Y + rnd.gauss(0, 7 * k / 2)
                r = 3.1 * k / 2
                d.ellipse((px - r, py - r, px + r, py + r), fill=c + (235,))
                d.ellipse((px - r / 3, py - r / 3, px + r / 3, py + r / 3), fill=(120, 90, 30, 255))
    elif terrain == "Plains":
        for X, Y in spots(70, hex_mask(size, inset=17)):  # the design's dry-grass strokes, easy to see
            c = (238, 222, 150) if rnd.random() < 0.55 else (150, 128, 58)
            s = rnd.uniform(0.8, 1.4) * k * 0.85
            d.line((X, Y, X + 3 * s, Y - 11 * s), fill=c + (150,), width=round(2 * k / 2))
            d.line((X + 4 * k / 2, Y, X + 6 * s, Y - 8 * s), fill=c + (150,), width=round(2 * k / 2))
    elif terrain == "Desert":
        for X, Y in spots(18):
            w = rnd.uniform(10, 16) * k / 2
            d.arc((X - w, Y - w * 0.3, X + w, Y + w * 0.4), 190, 350, fill=(196, 150, 92, 150), width=round(2 * k / 2))
    elif terrain in WATER:
        deep = hex_mask(size, inset=34)  # the whole arc stays inside, so the hex edge never cuts one
        for X, Y in spots(6 if terrain != "Lakes" else 3, deep):
            w = rnd.uniform(26, 40) * k * 0.7
            d.arc((X - w, Y - w * 0.45, X + w, Y + w * 0.45), 200, 340, fill=(255, 255, 255, rnd.randint(70, 120)),
                  width=round(3 * k / 2))
    else:  # tundra, snow, mountain ground: small stones and speckles
        dark = tuple(max(0, v - 40) for v in PALETTE[terrain][0])
        for X, Y in spots(16):
            r = rnd.uniform(1.0, 2.2) * k / 2
            d.ellipse((X - r, Y - r, X + r, Y + r), fill=dark + (190,))
    if terrain in ("Grassland", "Plains"):
        for X, Y in spots(rnd.randint(0, 2)):
            w = rnd.uniform(4, 8) * k / 2
            d.ellipse((X - w, Y - w * 0.6, X + w, Y + w * 0.6), fill=(150, 144, 132, 230))
            d.ellipse((X - w * 0.6, Y - w * 0.55, X + w * 0.3, Y), fill=(198, 192, 180, 230))
    return big.resize(size, Image.LANCZOS)


def _textured_set() -> bool:
    from terrainart import sets
    return sets.active().textures


def ground_files(terrain: str, name: str = None) -> dict:
    """{"Grassland": img, "Grassland2": img, ...}: the engine picks one variant per tile from <name>2, <name>3, ...
    Every terrain gets 6 variants: class index % 3 is lighter / middle / darker (2 textures each).
    Drawn at the set's detail (Realistic: 2x the 1x tile pixels; the engine scales every image to the hex width)."""
    from terrainart import sets
    k = sets.active().detail
    size = (TILE[0] * k, TILE[1] * k)
    base = sum(map(ord, terrain))
    steps = CLASS_BRIGHTNESS_BY_TERRAIN.get(terrain, CLASS_BRIGHTNESS) if PATCHWORK else [1.0, 1.0, 1.0]
    files = {}
    for i in range(6):
        img = paint_ground(terrain, base * 100 + i + 1, size)
        alpha = img.getchannel("A")
        img = ImageEnhance.Brightness(img.convert("RGB")).enhance(steps[i % 3]).convert("RGBA")
        img.putalpha(alpha)
        if name is None and _textured_set():  # Realistic: a few shrubs, rocks and flowers on open ground
            from terrainart import scatter
            layer = scatter.scatter_layer(terrain, base * 100 + i + 1, size=size)
            if layer is not None:
                img.alpha_composite(layer)
        out = name or terrain
        files[out if i == 0 else f"{out}{i + 1}"] = img
    return files

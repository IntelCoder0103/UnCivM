"""The parchment of Modern's text panes (owner's pick, paper look 2 + B): an aged paper tile, a vignette for its
edges, and the header/footer marks - a row of invented glyphs, a round seal, corner marks.

All made by script from fixed seeds, so a rebuild gives the same art. The glyphs are invented strokes on a small grid,
not any real writing system. Sizes are art pixels (the skin draws at half size).
"""
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
from scipy import ndimage

PAPER = (242, 225, 192)   # the sand of the text panes, warmed: the aged parchment of the mock-up
INK = (92, 58, 30)        # faded sepia ink of the marks
BAND_STEP = 52            # one glyph per step along the band
VIGNETTE_EDGE = 0.38      # how much sepia the vignette lays on at its border (mid-edge)
BURNT_RIM = 0.55          # how much the frame's burnt edge lays on right inside the rim


def paper_texture(size: int = 512, seed: int = 3) -> Image.Image:
    """A seamless tile: faint fibres and soft blotches on parchment"""
    rng = np.random.default_rng(seed)
    big = 3 * size
    canvas = Image.new("L", (big, big), 128)
    d = ImageDraw.Draw(canvas)
    margin = 40
    for _ in range(size * size // 140):
        x, y = rng.uniform(margin, big - margin, 2)
        angle, length, bend = rng.uniform(0, np.pi), rng.uniform(10, 36), rng.uniform(-0.4, 0.4)
        pts = [(x + np.cos(angle + bend * t) * length * t, y + np.sin(angle + bend * t) * length * t)
               for t in np.linspace(0, 1, 5)]
        d.line(pts, fill=int(128 + rng.choice([-1, 1]) * rng.uniform(8, 26)), width=2)
    fibres = np.asarray(canvas.filter(ImageFilter.GaussianBlur(0.8)), float) - 128
    # fold the 3x3 canvas into one tile: strokes keep clear of the canvas edge, so the tile wraps without seams
    fibres = fibres.reshape(3, size, 3, size).sum(axis=(0, 2))
    blotches = ndimage.gaussian_filter(rng.standard_normal((size, size)), 40, mode="wrap")
    speckle = ndimage.gaussian_filter(rng.standard_normal((size, size)), 6, mode="wrap")
    factor = (1 + 0.12 * fibres / 128) * (1 + 0.06 * blotches / np.abs(blotches).max()) \
        * (1 + 0.02 * speckle / np.abs(speckle).max())
    rgb = np.clip(np.array(PAPER, float)[None, None, :] * factor[..., None], 0, 255)
    return Image.fromarray(np.dstack([rgb, np.full((size, size), 255.0)]).astype(np.uint8), "RGBA")


def vignette(size: int = 128) -> Image.Image:
    """Burnt, aged edges: sepia growing towards the border (strongest in the corners), clear in the middle.
    Stretched over the whole pane, so bigger panes get wider edges, as in the mock-up."""
    yy, xx = np.mgrid[0:size, 0:size] + 0.5
    dx = np.minimum(xx, size - xx) / size
    dy = np.minimum(yy, size - yy) / size
    edge = np.clip(1 - np.minimum(dx, dy) / 0.22, 0, 1) ** 2
    corner = np.clip(1 - np.hypot(dx, dy) / 0.30, 0, 1) ** 2
    alpha = np.clip(VIGNETTE_EDGE * edge + 0.22 * corner, 0, 0.55) * 255
    rgb = np.broadcast_to(np.array(INK, float), (size, size, 3))
    return Image.fromarray(np.dstack([rgb, alpha]).astype(np.uint8), "RGBA")


def _ink(layer: Image.Image, strength: float, seed: int) -> Image.Image:
    """Marks drawn in white on black `layer` become faded sepia ink: soft edge, uneven"""
    rng = np.random.default_rng(seed)
    a = np.asarray(layer.filter(ImageFilter.GaussianBlur(0.7)), float) / 255
    a *= np.clip(1 + 0.2 * rng.standard_normal(a.shape), 0.6, 1.25)
    alpha = np.clip(a * strength, 0, 1) * 255
    rgb = np.broadcast_to(np.array(INK, float), a.shape + (3,))
    return Image.fromarray(np.dstack([rgb, alpha]).astype(np.uint8), "RGBA")


def _glyph(d, rng, x, y, s):
    """An invented pictograph-like mark in an s x s cell: one or two of stem-with-ticks, ring-with-dot, triangle,
    zigzag, arc-on-stem. Built from shapes, not letters, so it reads as an ancient marker, not any real script."""
    cx, w = x + s / 2, 3
    kinds = rng.choice(5, size=rng.integers(1, 3), replace=False)
    for k in kinds:
        if k == 0:  # stem with ticks
            d.line([(cx, y), (cx, y + s)], fill=255, width=w)
            for t in rng.uniform(0.15, 0.85, rng.integers(1, 4)):
                side = rng.choice([-1, 1])
                d.line([(cx, y + s * t), (cx + side * s * 0.35, y + s * t - s * 0.15)], fill=255, width=w)
        elif k == 1:  # ring with a dot
            r = s * rng.uniform(0.22, 0.32)
            cy = y + s * rng.uniform(0.3, 0.7)
            d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=255, width=w)
            d.ellipse([cx - 2, cy - 2, cx + 2, cy + 2], fill=255)
        elif k == 2:  # triangle
            h = s * rng.uniform(0.45, 0.7)
            top = y + (s - h) / 2
            d.polygon([(cx, top), (cx + h * 0.55, top + h), (cx - h * 0.55, top + h)], outline=255, width=w)
        elif k == 3:  # zigzag
            pts = [(x + s * (0.1 + 0.8 * i / 3), y + s * (0.3 if i % 2 else 0.7)) for i in range(4)]
            d.line(pts, fill=255, width=w)
        else:  # arc on a stem
            d.arc([cx - s * 0.32, y, cx + s * 0.32, y + s * 0.6], 180, 360, fill=255, width=w)
            d.line([(cx, y + s * 0.3), (cx, y + s)], fill=255, width=w)


def glyph_band(steps: int = 15, height: int = 44, seed: int = 5) -> Image.Image:
    """A row of glyphs on a thin rule; repeats seamlessly sideways (only the rule crosses its ends)"""
    rng = np.random.default_rng(seed)
    w = steps * BAND_STEP
    layer = Image.new("L", (w, height), 0)
    d = ImageDraw.Draw(layer)
    d.line([(0, height * 0.62), (w, height * 0.62)], fill=200, width=2)
    for i in range(steps):
        _glyph(d, rng, i * BAND_STEP + 12, 4, 26)
    return _ink(layer, 0.7, seed)


def seal(size: int = 104) -> Image.Image:
    """A round seal: two rings and eight spokes"""
    layer = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(layer)
    c, r = size / 2, size / 2 - 3
    d.ellipse([c - r, c - r, c + r, c + r], outline=255, width=5)
    d.ellipse([c - r + 12, c - r + 12, c + r - 12, c + r - 12], outline=255, width=2)
    for k in range(8):
        a = k * np.pi / 4
        d.line([(c + np.cos(a) * (r - 18), c + np.sin(a) * (r - 18)), (c + np.cos(a) * 7, c + np.sin(a) * 7)],
               fill=255, width=3)
    d.ellipse([c - 4, c - 4, c + 4, c + 4], fill=255)
    return _ink(layer, 0.75, 13)


def corner(size: int = 56) -> Image.Image:
    """A top-left corner mark (two nested L's); the drawable mirrors it for the other corners"""
    layer = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(layer)
    d.line([(2, size - 2), (2, 2), (size - 2, 2)], fill=255, width=4)
    d.line([(14, size * 0.6), (14, 14), (size * 0.6, 14)], fill=255, width=3)
    return _ink(layer, 0.75, 17)

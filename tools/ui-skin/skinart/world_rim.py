"""The realistic world map's border for my lands and my vassals (owner 2026-12-18: "can we have better borders? like
glowing or some other effect?", picked the lit rim, "can we have round corners?"; mock-up
~/Documents/unciv-ui-design/world-realistic/border-rim-round.png). Not painted art: a line round the hexagon with its
corners rounded off and a soft band fading inward from it, drawn white so the game tints it (gold for my capital, rose
for my taken lands, purple for my vassals: OnlineWorldOverlay.drawRealistic). The game draws [band] in the colour and
[line] over it in a lighter one, both stretched over the hex."""
import math
from functools import lru_cache

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

WIDTH = 400                              # the hex's width; its height is width * sqrt(3) / 2 (KingdomLayout)
HEIGHT = round(WIDTH * math.sqrt(3) / 2)
INSET = 0.95                             # OnlineWorldOverlay.borderInset: the border a little inside the hex
ROUND = 0.22                             # each corner cut back this many radii along both sides, joined by a curve
INNER = 0.80                             # where the band has faded (in radii), before softening
LINE_WIDTH = 6                           # px at WIDTH: 3 px on the mock-up's 200 px hex
HIGHLIGHT_WIDTH = 2
BAND_SOFTNESS = 18                       # px of blur on the band's inner edge
BAND_ALPHA = 0.55                        # the band's strongest, next to the line


def outline(k: float) -> list[tuple[float, float]]:
    """The hexagon at [k] radii with rounded corners, as a closed polyline (y down, from the right corner)"""
    r = WIDTH / 2 * k
    cx, cy = WIDTH / 2, HEIGHT / 2
    pts = [(cx + r * math.cos(math.radians(a)), cy + r * math.sin(math.radians(a))) for a in range(0, 360, 60)]
    cut = ROUND * r
    out = []
    for i, corner in enumerate(pts):
        before, after = pts[i - 1], pts[(i + 1) % len(pts)]

        def towards(other):
            d = math.dist(corner, other)
            return corner[0] + (other[0] - corner[0]) * cut / d, corner[1] + (other[1] - corner[1]) * cut / d

        s0, s1 = towards(before), towards(after)
        for step in range(13):
            t = step / 12
            out.append(((1 - t) ** 2 * s0[0] + 2 * (1 - t) * t * corner[0] + t ** 2 * s1[0],
                        (1 - t) ** 2 * s0[1] + 2 * (1 - t) * t * corner[1] + t ** 2 * s1[1]))
    return out


def _mask(k: float) -> np.ndarray:
    img = Image.new("L", (WIDTH, HEIGHT))
    ImageDraw.Draw(img).polygon(outline(k), fill=255)
    return np.asarray(img).astype(float) / 255


def _stroke(width: int) -> np.ndarray:
    img = Image.new("L", (WIDTH, HEIGHT))
    pts = outline(INSET)
    ImageDraw.Draw(img).line(pts + [pts[0]], fill=255, width=width, joint="curve")
    return np.asarray(img).astype(float) / 255


def _white(alpha: np.ndarray) -> Image.Image:
    a = np.zeros((HEIGHT, WIDTH, 4), np.uint8)
    a[..., :3] = 255
    a[..., 3] = np.clip(alpha * 255 + 0.5, 0, 255).astype(np.uint8)
    return Image.fromarray(a, "RGBA")


@lru_cache(maxsize=None)
def _band() -> Image.Image:
    inside = _mask(INSET)
    inner = np.asarray(Image.fromarray((_mask(INNER) * 255).astype(np.uint8))
                       .filter(ImageFilter.GaussianBlur(BAND_SOFTNESS / 2))).astype(float) / 255
    band = np.clip(inside - inner, 0, 1) * BAND_ALPHA * inside     # sharp outside, soft inside
    return _white(np.maximum(band, _stroke(LINE_WIDTH)))


def band() -> Image.Image:
    return _band().copy()


def line() -> Image.Image:
    return _white(_stroke(HIGHLIGHT_WIDTH))

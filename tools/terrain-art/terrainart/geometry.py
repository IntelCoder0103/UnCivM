"""Flat-topped hex geometry matching Unciv tiles (height = 0.875 x width)."""
from PIL import Image, ImageDraw

TILE = (192, 168)
TALL = (192, 192)  # objects rising above the hex; the hex occupies the bottom 168 rows
DIRECTIONS = ["Top", "TopRight", "BottomRight", "Bottom", "BottomLeft", "TopLeft"]
SUPERSAMPLE = 4

# indices into hex_points(): right, bottom-right, bottom-left, left, top-left, top-right
_EDGE = {"Top": (4, 5), "TopRight": (5, 0), "BottomRight": (0, 1),
         "Bottom": (1, 2), "BottomLeft": (2, 3), "TopLeft": (3, 4)}


def hex_points(w: int, h: int, inset: float = 0) -> list:
    cx, cy, rx, ry = w / 2, h / 2, w / 2 - inset, h / 2 - inset
    return [(cx + rx, cy), (cx + rx / 2, cy + ry), (cx - rx / 2, cy + ry),
            (cx - rx, cy), (cx - rx / 2, cy - ry), (cx + rx / 2, cy - ry)]


def hex_mask(size=TILE, inset: float = 0.0) -> Image.Image:
    w, h = size
    big = Image.new("L", (w * SUPERSAMPLE, h * SUPERSAMPLE), 0)
    ImageDraw.Draw(big).polygon([(x * SUPERSAMPLE, y * SUPERSAMPLE) for x, y in hex_points(w, h, inset)], fill=255)
    return big.resize(size, Image.LANCZOS)


def edge_corners(direction: str, size=TILE):
    pts = hex_points(*size)
    a, b = _EDGE[direction]
    return pts[a], pts[b]

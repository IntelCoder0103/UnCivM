"""Edge images (beaches, lake shores, foam, ocean-to-coast blend) and river tiles, drawn along a hex edge."""
from PIL import Image, ImageChops, ImageDraw, ImageFilter

from terrainart.geometry import DIRECTIONS, TILE, edge_corners, hex_mask
from terrainart.ground import COLORS

SAND = (236, 216, 160)
SHORE = (244, 230, 190)
FOAM = (220, 244, 250)


def _band(direction: str, width: int, color, alpha: int = 255, blur: float = 1.5, extend: bool = True) -> Image.Image:
    """A band of `width` px along the inside of one hex edge. With `extend`, the band runs past both corners and
    is clipped by the hex, so it fills the corners and joins the bands of neighbouring edges and tiles."""
    a, b = edge_corners(direction)
    if extend:
        dx, dy = b[0] - a[0], b[1] - a[1]
        length = (dx * dx + dy * dy) ** 0.5
        ux, uy, ext = dx / length, dy / length, width * 3
        a, b = (a[0] - ux * ext, a[1] - uy * ext), (b[0] + ux * ext, b[1] + uy * ext)
    mask = Image.new("L", TILE, 0)
    ImageDraw.Draw(mask).line((a, b), fill=alpha, width=width * 2)
    mask = ImageChops.multiply(mask.filter(ImageFilter.GaussianBlur(blur)), hex_mask())
    img = Image.new("RGBA", TILE, color + (0,))
    img.putalpha(mask)
    return img


def _gradient(direction: str, depth: int, color) -> Image.Image:
    """Colour fading from the edge inwards over `depth` px."""
    img = Image.new("RGBA", TILE, (0, 0, 0, 0))
    for w in range(depth, 0, -3):
        img.alpha_composite(_band(direction, w, color, alpha=round(60 * (1 - w / depth)) + 20, blur=2))
    return img


def _beach(direction: str) -> Image.Image:
    img = _band(direction, 18, SAND)
    img.alpha_composite(_band(direction, 4, (250, 238, 200), alpha=200, blur=1))  # wet sand line at the water
    return img


def edge_files() -> dict:
    files = {}
    for d in DIRECTIONS:
        files[f"Beach-Land-Coast-{d}"] = _beach(d)
        files[f"Beach-Land-Ocean-{d}"] = _beach(d)
        files[f"Shore-Land-Lakes-{d}"] = _band(d, 10, SHORE, alpha=230)
        files[f"Foam-Water-Land-{d}"] = _band(d, 8, FOAM, alpha=200)
        files[f"Blend-Ocean-Coast-{d}"] = _gradient(d, 24, COLORS["Coast"])
    return files


def river_files() -> dict:
    water = COLORS["Lakes"]
    light = tuple(min(255, v + 45) for v in water)
    files = {}
    for d in ("Bottom", "BottomLeft", "BottomRight"):
        img = _band(d, 12, water, extend=False)
        img.alpha_composite(_band(d, 4, light, alpha=180, blur=1, extend=False))
        files[f"River-{d}"] = img
    return files

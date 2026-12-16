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
    """Wavy borders between all land grounds and between coast and ocean, the wavy coast with surf, and lake
    shores, all with the grid. The old straight Beach-*, Foam-Water-Land and Blend-Ocean-Coast pieces are gone."""
    from terrainart.painted import painted_edge_files
    from terrainart.relief import tree_fill_files
    files = painted_edge_files()  # the straight Blend-Ocean-Coast gradient is replaced by wavy Depth-* pieces
    files.update(tree_fill_files())  # trees joining neighbouring forest hexes into one wood
    return files


RIVER_WATER = (52, 128, 170)
RIVER_LIGHT = (120, 190, 225)
RIVER_BANK = (110, 132, 70)
RIVER_MUD = (92, 84, 58)  # textured sets: a muddy bank
RIVER_WIDTH = 13      # water width at the corners, where neighbouring segments join
RIVER_WAVE = 8        # extra width at the meander peaks (zero at both corners)
RIVER_BANK_WIDTH = 5


def _river_shape(direction: str, width_at, extra: float = 0) -> Image.Image:
    """Mask of the area between the hex edge and a wavy inner line `width_at(t) + extra` px inside it.
    t runs 0..1 between the edge's corners and beyond (the shape continues past the corners, clipped by the hex)."""
    a, b = edge_corners(direction)
    dx, dy = b[0] - a[0], b[1] - a[1]
    length = (dx * dx + dy * dy) ** 0.5
    ux, uy = dx / length, dy / length
    cx, cy = TILE[0] / 2, TILE[1] / 2
    mx, my = (a[0] + b[0]) / 2, (a[1] + b[1]) / 2
    nx, ny = cx - mx, cy - my  # inward normal
    nl = (nx * nx + ny * ny) ** 0.5
    nx, ny = nx / nl, ny / nl
    steps = [i / 40 for i in range(-12, 53)]  # t from -0.3 to 1.3
    outer = [(a[0] + ux * length * t - nx * 6, a[1] + uy * length * t - ny * 6) for t in steps]
    inner = [(a[0] + ux * length * t + nx * (width_at(t) + extra), a[1] + uy * length * t + ny * (width_at(t) + extra))
             for t in reversed(steps)]
    mask = Image.new("L", TILE, 0)
    ImageDraw.Draw(mask).polygon(outer + inner, fill=255)
    return ImageChops.multiply(mask.filter(ImageFilter.GaussianBlur(1.2)), hex_mask())


def _river(direction: str) -> Image.Image:
    import math

    def width_at(t: float) -> float:
        if t <= 0 or t >= 1:
            return RIVER_WIDTH
        return RIVER_WIDTH + RIVER_WAVE * math.sin(math.pi * t) * (0.5 + 0.5 * math.sin(4 * math.pi * t))

    from terrainart import textures
    textured = textures.has("Lakes")
    img = Image.new("RGBA", TILE, (0, 0, 0, 0))
    for colour, extra, alpha in ((RIVER_MUD if textured else RIVER_BANK, RIVER_BANK_WIDTH, 170), (RIVER_WATER, 0, 255)):
        layer = Image.new("RGBA", TILE, colour + (0,))
        if textured and colour == RIVER_WATER:  # Realistic: real lake water, no painted highlight
            layer = Image.fromarray(textures.crop_from(textures.swatch("Lakes"), 31).astype("uint8")).convert("RGBA")
        layer.putalpha(_river_shape(direction, width_at, extra).point(lambda v: v * alpha // 255))
        img.alpha_composite(layer)
    if textured:
        return img
    highlight = Image.new("RGBA", TILE, RIVER_LIGHT + (0,))
    centre = ImageChops.subtract(_river_shape(direction, lambda t: width_at(t) * 0.62),
                                 _river_shape(direction, lambda t: width_at(t) * 0.38))
    highlight.putalpha(centre.filter(ImageFilter.GaussianBlur(1.5)).point(lambda v: v * 150 // 255))
    img.alpha_composite(highlight)
    return img


def river_files() -> dict:
    return {f"River-{d}": _river(d) for d in ("Bottom", "BottomLeft", "BottomRight")}

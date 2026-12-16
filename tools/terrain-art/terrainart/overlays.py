"""The 21 map overlays HexaRealm borrows from FantasyHex, redrawn smooth at 2x with the originals' shapes."""
from pathlib import Path

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter

from terrainart.geometry import hex_mask

ARROWS = ["Generic", "UnitAttacked", "UnitHasAttacked", "UnitMoved", "UnitMoving", "UnitTeleported", "UnitWithdrew"]
BORDERS = ["ConcaveConvexInner", "ConcaveConvexOuter", "ConcaveInner", "ConcaveOuter",
           "ConvexConcaveInner", "ConvexConcaveOuter", "ConvexInner", "ConvexOuter"]
OVERLAY_SIZES = {**{f"Arrows/{a}": (200, 120) for a in ARROWS}, **{f"Borders/{b}": (162, 30) for b in BORDERS},
                 "Crosshair": (232, 200), "CrosshatchHexagon": (546, 472), "Hexagon": (554, 480),
                 "Highlight": (568, 424), "Road": (120, 64), "Railroad": (128, 72)}
ROAD, RAIL, SLEEPER = (157, 130, 87), (105, 99, 93), (120, 84, 52)


def _restyle(original: Path, size, white: bool = False) -> Image.Image:
    """The original's alpha shape, upscaled and smoothed, filled with its average colour (or white)."""
    src = Image.open(original).convert("RGBA")
    opaque = [p for p in src.getdata() if p[3] > 0]
    colour = (255, 255, 255) if white else tuple(sum(p[i] for p in opaque) // len(opaque) for i in range(3))
    alpha = src.getchannel("A").resize(size, Image.LANCZOS).filter(ImageFilter.GaussianBlur(1.2))
    alpha = alpha.point(lambda v: max(0, min(255, round((v - 40) * 1.4))))
    out = Image.new("RGBA", size, colour + (0,))
    out.putalpha(alpha)
    return out


OVERLAY_CENTRE = 0.35  # textured sets: tile overlays (reachable tiles, ranges) keep this share in the middle...
OVERLAY_RIM = 0.16     # ...and are solid within this share of the hex height from the edge, so the ground shows


def _hexagon(size) -> Image.Image:
    from terrainart import sets
    out = Image.new("RGBA", size, (255, 255, 255, 0))
    mask = hex_mask(size)
    if sets.active().textures:
        from scipy import ndimage
        m = np.asarray(mask, np.float32) / 255
        depth = ndimage.distance_transform_edt(m > 0.5)
        rim = np.clip(1 - (depth - size[1] * OVERLAY_RIM * 0.4) / (size[1] * OVERLAY_RIM), 0, 1)
        a = m * (OVERLAY_CENTRE + (1 - OVERLAY_CENTRE) * rim)
        mask = Image.fromarray((a * 255).round().astype(np.uint8))
    out.putalpha(mask)
    return out


def _crosshatch(size) -> Image.Image:
    w, h = size
    strokes = Image.new("L", size, 0)
    d = ImageDraw.Draw(strokes)
    for x in range(-h, w, 24):  # 45-degree painted strokes
        d.line((x, h, x + h, 0), fill=140, width=8)
    strokes = ImageChops.multiply(strokes.filter(ImageFilter.GaussianBlur(1.5)), hex_mask(size))
    out = Image.new("RGBA", size, (208, 208, 208, 0))
    out.putalpha(strokes)
    return out


def _road(size) -> Image.Image:
    w, h = size
    out = Image.new("RGBA", size, (0, 0, 0, 0))
    d = ImageDraw.Draw(out)
    d.rounded_rectangle((0, h * 0.22, w - 1, h * 0.78), radius=h * 0.25, fill=ROAD + (235,))
    d.rounded_rectangle((w * 0.04, h * 0.40, w * 0.96, h * 0.60), radius=h * 0.1,
                        fill=tuple(min(255, v + 22) for v in ROAD) + (200,))
    return out.filter(ImageFilter.GaussianBlur(1))


def _railroad(size) -> Image.Image:
    w, h = size
    out = Image.new("RGBA", size, (0, 0, 0, 0))
    d = ImageDraw.Draw(out)
    for x in range(4, w, 16):
        d.rectangle((x, h * 0.18, x + 7, h * 0.82), fill=SLEEPER + (255,))
    for y in (h * 0.32, h * 0.62):
        d.rectangle((0, y, w - 1, y + h * 0.08), fill=RAIL + (255,))
    return out.filter(ImageFilter.GaussianBlur(0.6))


def overlay_files(fantasyhex_dir: Path) -> dict:
    fantasyhex_dir = Path(fantasyhex_dir)
    files = {}
    for name, size in OVERLAY_SIZES.items():
        if name == "Hexagon":
            files[name] = _hexagon(size)
        elif name == "CrosshatchHexagon":
            files[name] = _crosshatch(size)
        elif name == "Road":
            files[name] = _road(size)
        elif name == "Railroad":
            files[name] = _railroad(size)
        else:
            files[name] = _restyle(fantasyhex_dir / f"{name}.png", size, white=name.startswith("Borders/"))
    return files

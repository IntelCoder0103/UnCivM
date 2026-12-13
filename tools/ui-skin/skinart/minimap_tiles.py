"""The minimap's painted terrain (owner 2026-12-11 picked "seamless painted"): Codex painted one hex per terrain
(materials/minimap/painted_tiles.png, 4 x 4 on magenta, each over the shape of the game's OtherIcons/Hexagon). Code
cuts each out and puts it on the same canvas as that hexagon, reaching a little past its edge so neighbouring tiles
overlap and no dark gap shows between them. The game draws them in place of the tinted hexagon (MinimapTerrain.kt)."""
from functools import lru_cache

import numpy as np
from PIL import Image
from scipy import ndimage

from .frames import MATERIALS_DIR, defringe
from .materials import cut_sheet

# owner 2026-12-11: first "seamless painted", then "for minimap, can we have second option (atlas version)": Codex's
# atlas tiles (muted parchment colours, thin ink hex lines, a red-roofed town). The painted ones stay, a switch away
SHEETS = {"painted": MATERIALS_DIR / "minimap/painted_tiles.png", "atlas": MATERIALS_DIR / "minimap/atlas_tiles.png"}
STYLE = "atlas"
SHEET = SHEETS[STYLE]
HEXAGON = MATERIALS_DIR.parents[2] / "android/Images.Icons/OtherIcons/Hexagon.png"
FOLDER = "WorldScreen/Minimap/Terrain"   # MinimapTerrain.FOLDER
NAMES = ("Grassland", "Plains", "Desert", "Tundra", "Snow", "Coast", "Ocean", "Lake", "Hill", "Mountain", "Forest",
         "Jungle", "Marsh", "Ice", "Flood plains", "City")   # the sheet's order, row by row
SIZE = (70, 60)          # the hexagon's 277 x 240, small: the minimap draws tiles only a few pixels wide
BLEED = 6                # hexagon px (of 277) each tile reaches past its edge


def _grid(cols=4, rows=4, margin=40, gap=40, sheet=(1536, 1024)):
    w = (sheet[0] - 2 * margin - gap * (cols - 1)) // cols
    h = (sheet[1] - 2 * margin - gap * (rows - 1)) // rows
    return [(margin + c * (w + gap), margin + r * (h + gap), w, h) for r in range(rows) for c in range(cols)]


def _on_hexagon_canvas(piece: Image.Image, hexagon: Image.Image, size=SIZE) -> Image.Image:
    """The painted hex scaled onto the hexagon's canvas over the hexagon's own shape, its colours carried out past the
    edge (BLEED px) so it covers the seam to the next tile; then made [size] (the world map's tiles use it too)"""
    box = hexagon.getchannel("A").point(lambda v: 255 if v > 127 else 0).getbbox()
    canvas = Image.new("RGBA", hexagon.size, (0, 0, 0, 0))
    canvas.paste(piece.resize((box[2] - box[0], box[3] - box[1]), Image.LANCZOS), box[:2])
    filled = np.asarray(defringe(canvas)).copy()          # every pixel takes the nearest painted colour
    shape = np.asarray(hexagon)[..., 3] > 127
    grown = ndimage.binary_dilation(shape, iterations=BLEED)
    filled[..., 3] = np.where(grown, 255, 0)
    small = np.asarray(defringe(Image.fromarray(filled, "RGBA").resize(size, Image.LANCZOS))).copy()
    small[..., 3] = np.where(small[..., 3] > 127, 255, 0)   # hard edges: tiles a few px wide need no soft rim
    return Image.fromarray(small, "RGBA")


@lru_cache(maxsize=None)
def _cut_all() -> dict:
    hexagon = Image.open(HEXAGON).convert("RGBA")
    boxes = dict(zip(NAMES, _grid()))
    result = cut_sheet(Image.open(SHEET).convert("RGB"), boxes)
    if result.missing:
        raise ValueError(f"no painted hex for {result.missing}")
    return {name: _on_hexagon_canvas(result.pieces[name], hexagon) for name in NAMES}


def tiles() -> dict:
    """{terrain name: tile image}, copies (callers may change them)"""
    return {name: image.copy() for name, image in _cut_all().items()}


def tile(name: str) -> Image.Image:
    return _cut_all()[name].copy()


def border_dash() -> Image.Image:
    """The atlas's dotted territory line (MinimapTerrain.BORDER_DASH): three round dots, white with a dark ink rim, which
    the game stretches along a hex edge (edge x edge/4) and tints in the owner's colour"""
    w, h, scale = 36, 9, 4
    img = Image.new("RGBA", (w * scale, h * scale), (0, 0, 0, 0))
    from PIL import ImageDraw
    d = ImageDraw.Draw(img)
    r = 3.4 * scale
    for cx in (6, 18, 30):
        x, y = cx * scale, h * scale / 2
        d.ellipse((x - r, y - r, x + r, y + r), fill=(40, 28, 18, 255))
        d.ellipse((x - r * 0.62, y - r * 0.62, x + r * 0.62, y + r * 0.62), fill=(255, 255, 255, 255))
    return img.resize((w, h), Image.LANCZOS)


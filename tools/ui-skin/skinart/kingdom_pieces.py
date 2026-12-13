"""The online world map's pieces on the painted land (owner 2026-12-11, look 1 "living kingdom"): Codex painted them
on one sheet (materials/kingdom/pieces.png): three villages for other players' hexes, the player's own castle with a
gold pennant, the name ribbons (dark red for others, gold for the player) and a glowing gold frame along the outline of
the player's hex. Code cuts them out; the game places them (OnlineWorldOverlay.kt)."""
from functools import lru_cache

import numpy as np
from PIL import Image

from .frames import MATERIALS_DIR, defringe
from .techtree import _keyed

SHEET = MATERIALS_DIR / "kingdom/pieces.png"
FOLDER = "OnlineScreen/Kingdom"
# where to look for each piece on the sheet (x, y, w, h): a little wider than its grey box, for the flag and the glow
BOXES = {"Village1": (30, 30, 320, 260), "Village2": (370, 30, 320, 260), "Village3": (710, 30, 320, 260),
         "Castle": (1050, 8, 470, 392)}
WIDTHS = {"Village1": 200, "Village2": 200, "Village3": 200, "Castle": 280}   # px: a hex's width is 277
RIBBON_BOXES = {"ribbon_dark": (30, 320, 640, 160), "ribbon_gold": (30, 490, 640, 160)}
RIBBON_SCALE = 0.32
RIBBON_CAPS = (38, 4, 37, 10)   # the tails and curled ends, the gold edges: never stretched (at RIBBON_SCALE)
FRAME_BOX = (760, 420, 680, 589)   # the template's hexagon outline: the map hexagon's whole 277 x 240 canvas
FRAME_MARGIN = 30                  # sheet px of glow kept outside that canvas on each side (OnlineWorldOverlay)
HEXAGON = (277, 240)


def _magenta_keyed(img: Image.Image) -> Image.Image:
    """[img] with the magenta keyed out (soft, as techtree._keyed) and the fringe's colour taken from the paint"""
    a = np.asarray(img.convert("RGB")).astype(np.float32)
    magenta = np.clip(((a[..., 0] + a[..., 2]) / 2 - a[..., 1] - 60) / 120, 0, 1)
    keyed = Image.fromarray(np.dstack([a, (1 - magenta) * 255]).astype(np.uint8), "RGBA")
    out = np.asarray(defringe(keyed)).copy()
    out[..., 3] = np.asarray(keyed)[..., 3]
    return Image.fromarray(out, "RGBA")


@lru_cache(maxsize=None)
def _piece(name: str) -> Image.Image:
    cut = _keyed(BOXES[name], SHEET)
    clean = np.asarray(defringe(cut)).copy()
    clean[..., 3] = np.asarray(cut)[..., 3]
    piece = Image.fromarray(clean, "RGBA")
    w = WIDTHS[name]
    return piece.resize((w, round(piece.height * w / piece.width)), Image.LANCZOS)


def piece(name: str) -> Image.Image:
    return _piece(name).copy()


def ribbon(kind: str) -> Image.Image:
    cut = _keyed(RIBBON_BOXES[kind], SHEET)
    clean = np.asarray(defringe(cut)).copy()
    clean[..., 3] = np.asarray(cut)[..., 3]
    piece = Image.fromarray(clean, "RGBA")
    small = np.asarray(piece.resize((round(piece.width * RIBBON_SCALE), round(piece.height * RIBBON_SCALE)), Image.LANCZOS)).copy()
    # the few edge pixels the shrink blends from the key's purple: dropped (a gold ribbon has no purple)
    rgb = small[..., :3].astype(int)
    small[(rgb[..., 0] > rgb[..., 1] + 50) & (rgb[..., 2] > rgb[..., 1] + 50), 3] = 0
    return Image.fromarray(small, "RGBA")


@lru_cache(maxsize=None)
def _frame() -> Image.Image:
    x, y, w, h = FRAME_BOX
    m = FRAME_MARGIN
    sheet = Image.open(SHEET).convert("RGB")
    # the glow's margin runs past the sheet's bottom: fill that with the key colour, not PIL's black
    crop = Image.new("RGB", (w + 2 * m, h + 2 * m), (255, 0, 255))
    crop.paste(sheet.crop((x - m, y - m, x + w + m, y + h + m)), (0, 0))
    crop.paste(Image.new("RGB", (w + 2 * m, max(0, y + h + m - sheet.height)), (255, 0, 255)), (0, sheet.height - (y - m)))
    sx, sy = HEXAGON[0] / w, HEXAGON[1] / h
    return _magenta_keyed(crop).resize((round((w + 2 * m) * sx), round((h + 2 * m) * sy)), Image.LANCZOS)


def frame() -> Image.Image:
    """The gold frame on the hexagon's canvas, FRAME_MARGIN (scaled) wider on every side for its glow"""
    return _frame().copy()

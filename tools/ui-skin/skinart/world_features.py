"""The online world's scattered features (owner 2026-12-11 "it looks very repeating.. can we use better more dynamic
background like you generated for mock-up before?"): Codex painted twelve on one magenta sheet
(materials/terrain/features.png, four across, three down). Code cuts them out; the game picks one per hex by the land
there (core/src/com/unciv/ui/screens/online/WorldFeatures.kt)."""
from functools import lru_cache

import numpy as np
from PIL import Image

from .frames import MATERIALS_DIR, defringe
from .techtree import _keyed

SHEET = MATERIALS_DIR / "terrain/features.png"
FOLDER = "OnlineScreen/Feature"
# each look: Codex's sheet, the skin folder the game reads (WorldLook.kt); owner 2026-12-18: the Realistic tileset's own,
# painted natural and realistic
LOOKS = {"": (SHEET, FOLDER),
         "realistic": (MATERIALS_DIR / "terrain-realistic/features-realistic.png", "OnlineScreen/FeatureRealistic")}
# in the sheet's order, row by row
NAMES = ["Peaks", "SnowPeaks", "Crags", "Grove",
         "Woods", "Pines", "SnowPines", "Hills",
         "Dunes", "Mesa", "Oasis", "Rocks"]
CELL = (384, 341)   # the sheet is 1536 x 1024
INSET = 8           # _keyed reads this much around its box: kept inside the cell
WIDTH = 200         # px: a hex is 277 wide


def despill(rgb: np.ndarray) -> np.ndarray:
    """The key's magenta that shows through a painting (Codex, realistic sheet 2026-12-18: between the pines' branches)
    taken out: where red and blue both rise above green, both come down by that much. Reds, browns, blues and greys
    keep their colour (one of red or blue stays at or below green)."""
    a = rgb.astype(np.int16)
    cast = np.clip(np.minimum(a[..., 0], a[..., 2]) - a[..., 1], 0, None)
    a[..., 0] -= cast
    a[..., 2] -= cast
    return a.astype(np.uint8)


@lru_cache(maxsize=None)
def calm_factor() -> float:
    """How much colour strength the realistic grass loses to take its tile's tone (world_terrain): the realistic
    pieces lose as much, so they sit on it as before (owner 2026-12-18 "tone is not fit")"""
    from . import world_terrain as t
    raw = np.clip(t.seamless(t.LOOKS["realistic"][0] / "grass.png"), 0, 255)
    return t._saturation(t.tile_pixels("Grassland")) / t._saturation(raw)


def _calmed(rgb: np.ndarray, factor: float) -> np.ndarray:
    a = rgb.astype(float)
    lum = (a @ np.array([0.299, 0.587, 0.114]))[..., None]
    return np.clip(lum + (a - lum) * factor + 0.5, 0, 255).astype(np.uint8)


@lru_cache(maxsize=None)
def _piece(name: str, look: str = "", calm: bool = True) -> Image.Image:
    i = NAMES.index(name)
    cw, ch = CELL
    box = ((i % 4) * cw + INSET, (i // 4) * ch + INSET, cw - 2 * INSET, ch - 2 * INSET)
    cut = _keyed(box, LOOKS[look][0])
    clean = np.asarray(defringe(cut)).copy()
    clean[..., 3] = np.asarray(cut)[..., 3]
    if look:
        clean[..., :3] = despill(clean[..., :3])
        if calm:
            clean[..., :3] = _calmed(clean[..., :3], calm_factor())
    small = np.asarray(Image.fromarray(clean, "RGBA").resize((WIDTH, round(cut.height * WIDTH / cut.width)), Image.LANCZOS)).copy()
    # the few edge pixels the shrink blends from the key's purple: dropped (no feature is purple)
    rgb = small[..., :3].astype(int)
    small[(rgb[..., 0] > rgb[..., 1] + 50) & (rgb[..., 2] > rgb[..., 1] + 50), 3] = 0
    # a clear pixel all round, so the atlas's filtering never smears an edge
    out = np.zeros((small.shape[0] + 2, small.shape[1], 4), np.uint8)
    out[1:-1] = small
    out[:, 0, 3] = 0
    out[:, -1, 3] = 0
    return Image.fromarray(out, "RGBA")


def piece(name: str, look: str = "", calm: bool = True) -> Image.Image:
    return _piece(name, look, calm).copy()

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
# in the sheet's order, row by row
NAMES = ["Peaks", "SnowPeaks", "Crags", "Grove",
         "Woods", "Pines", "SnowPines", "Hills",
         "Dunes", "Mesa", "Oasis", "Rocks"]
CELL = (384, 341)   # the sheet is 1536 x 1024
INSET = 8           # _keyed reads this much around its box: kept inside the cell
WIDTH = 200         # px: a hex is 277 wide


@lru_cache(maxsize=None)
def _piece(name: str) -> Image.Image:
    i = NAMES.index(name)
    cw, ch = CELL
    box = ((i % 4) * cw + INSET, (i // 4) * ch + INSET, cw - 2 * INSET, ch - 2 * INSET)
    cut = _keyed(box, SHEET)
    clean = np.asarray(defringe(cut)).copy()
    clean[..., 3] = np.asarray(cut)[..., 3]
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


def piece(name: str) -> Image.Image:
    return _piece(name).copy()

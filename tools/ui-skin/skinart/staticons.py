"""The top bar's stat icons in gold, as the owner's picked mock-up (2026-12-11, top bar option 2 "matching design").

The game's book (Science) and mask (Happiness) are silver; the mock-up draws them gold. Nothing is painted here:
each silver icon is recoloured through the gold of the game's own lyre (Culture), light for light and dark for
dark, so the shape, outline and shading stay the game's. Gold and Culture are gold already; Malcontent keeps its
warning copper.
"""
from functools import lru_cache
from pathlib import Path

import numpy as np
from PIL import Image

REPO = Path(__file__).resolve().parents[3]
STAT_ICONS = REPO / "android/Images.Icons/StatIcons"
FOLDER = "WorldScreen/TopBar/Icons"   # the skin's own stat icons (WorldScreenTopBarStats.skinIconFolder)
SILVER = ("Science", "Happiness")
GOLD_SOURCE = "Culture"               # the lyre: its colours, darkest to lightest, are the gold ramp


def original(stat: str) -> Image.Image:
    return Image.open(STAT_ICONS / f"{stat}.png").convert("RGBA")


@lru_cache(maxsize=None)
def _ramp() -> np.ndarray:
    """256 gold colours, by brightness: the lyre's own colours at each brightness rank"""
    a = np.asarray(original(GOLD_SOURCE), float)
    seen = a[..., 3] > 128
    colours = a[..., :3][seen]
    colours = colours[np.argsort(colours.mean(-1), kind="stable")]
    ranks = np.linspace(0, len(colours) - 1, 256).round().astype(int)
    return colours[ranks]


def gold(stat: str) -> Image.Image:
    """[stat]'s icon recoloured: each pixel takes the lyre's colour of the same brightness rank in its own icon"""
    a = np.asarray(original(stat), float)
    seen = a[..., 3] > 0
    lum = a[..., :3].mean(-1)
    order = np.argsort(np.argsort(lum[seen], kind="stable"), kind="stable")
    rank = np.zeros(lum.shape)
    rank[seen] = order / max(1, seen.sum() - 1)
    out = a.copy()
    out[..., :3][seen] = _ramp()[(rank[seen] * 255).round().astype(int)]
    return Image.fromarray(np.clip(out.round(), 0, 255).astype(np.uint8), "RGBA")

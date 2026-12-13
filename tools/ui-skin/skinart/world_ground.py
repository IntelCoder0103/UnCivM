"""The online world map's endless background (owner 2026-12-11: "design and build world-map differently from current
land hex ... just place infinite background, and place hex relatively"). Codex painted one meadow meant to repeat
(materials/kingdom/world_ground.png); code makes its edges meet exactly, by fading its outer band into the same
painting shifted half a tile (whose edges are the painting's own middle, so they run on into each other), and shrinks
it. The game repeats it in every direction under the players' hexes (OnlineKingdomMap.kt)."""
from functools import lru_cache

import numpy as np
from PIL import Image

from .frames import MATERIALS_DIR

# Owner 2026-12-11 "change world map background, redesign using Codex": Codex's three new grounds beside the meadow
SHEETS = {"meadow": MATERIALS_DIR / "kingdom/world_ground.png",
          "atlas": MATERIALS_DIR / "kingdom/world_ground_atlas.png",    # ink sketches on parchment
          "wash": MATERIALS_DIR / "kingdom/world_ground_wash.png",      # soft watercolour meadow
          "fields": MATERIALS_DIR / "kingdom/world_ground_fields.png",  # muted farmland patchwork
          # then "no i mean to re-design old war terrain style background": old war map terrain on aged paper
          "war_ink": MATERIALS_DIR / "kingdom/world_ground_war_ink.png",          # sepia ink campaign map
          "war_tinted": MATERIALS_DIR / "kingdom/world_ground_war_tinted.png",    # hand-tinted field map
          "war_survey": MATERIALS_DIR / "kingdom/world_ground_war_survey.png"}    # engraved contour survey map
# Owner 2026-12-11 picked the war chart mock-up (round-1211/mockup-world-crowd-chart.png), "can you make terrain
# background bit more darker?": the hand-tinted war map, toned to the mock-up's terrain colour (194, 161, 100) and
# 5% darker; the players' paper plots (OnlineWorldOverlay.plotColour) are lighter on top of it
STYLE = "war_tinted"
SHEET = SHEETS[STYLE]
TONE = (184, 153, 95)   # the ground's average colour; None keeps the painting's own
NAME = "OnlineScreen/WorldGround"
SIZE = (1024, 683)   # the painting's 3:2, small enough for the phone; the game sets the size it is drawn at
BAND = 0.12          # of the width and height: the outer band that fades into the shifted painting


def _band_weight(n: int) -> np.ndarray:
    """1 in the middle, easing to 0 at both ends over BAND of [n]"""
    t = np.clip(np.minimum(np.arange(n) + 0.5, n - np.arange(n) - 0.5) / (n * BAND), 0, 1)
    return t * t * (3 - 2 * t)


def seamless(sheet) -> np.ndarray:
    """[sheet] as floats, its outer band faded into itself shifted half a tile, so its edges meet"""
    a = np.asarray(Image.open(sheet).convert("RGB")).astype(np.float32)
    h, w = a.shape[:2]
    shifted = np.roll(a, (h // 2, w // 2), axis=(0, 1))
    weight = np.minimum.outer(_band_weight(h), _band_weight(w))[..., None]
    return a * weight + shifted * (1 - weight)


@lru_cache(maxsize=None)
def _tile() -> Image.Image:
    a = seamless(SHEET)
    if TONE is not None:   # scale each channel so the average lands on TONE: the painting's detail stays as it is
        a = a * (np.array(TONE, np.float32) / a.reshape(-1, 3).mean(0))
    a = np.clip(a + 0.5, 0, 255).astype(np.uint8)
    # shrink it repeated 3x3 and keep the middle copy, so the shrink wraps round the edges instead of clamping there
    w, h = SIZE
    big = Image.fromarray(np.tile(a, (3, 3, 1)), "RGB").resize((3 * w, 3 * h), Image.LANCZOS)
    return big.crop((w, h, 2 * w, 2 * h)).convert("RGBA")


def tile() -> Image.Image:
    return _tile().copy()

"""The online world's natural terrain textures (owner 2026-12-11: "background is natural infinite world terrain including
ocean, forests, rivers, snowy desert and all"; picked the clean-world mock-up, round-1211/mockup-world-near-clean.png).
Codex painted one square texture per kind of terrain (round-1211/art.py terrain_*, copied to materials/terrain/);
code makes each repeat without a seam (world_ground.seamless) and writes it where the game reads it
(android/assets/OnlineTerrain/<kind>.jpg, WorldTerrainLayer.kt), outside the skin atlas so phones can repeat it."""
from pathlib import Path

import numpy as np
from PIL import Image

from .frames import MATERIALS_DIR
from .world_ground import seamless

REPO = Path(__file__).resolve().parents[3]
OUT_DIR = REPO / "android/assets/OnlineTerrain"
SOURCE_DIR = MATERIALS_DIR / "terrain"
# each look: where Codex's paintings are, where the game reads them (WorldLook.kt). Owner 2026-12-18 "keep current world
# map, just change it looks more natural and realistic": the Realistic tileset's own set, painted in the style of
# ~/Documents/unciv-ui-design/world-realistic/world-ground-real.png
LOOKS = {"": (SOURCE_DIR, OUT_DIR),
         "realistic": (MATERIALS_DIR / "terrain-realistic", REPO / "android/assets/OnlineTerrainRealistic")}
# the order of WorldTerrain.Kind, named as WorldTerrainLayer.file names them
KINDS = ["deep_sea", "shallows", "beach", "grass", "forest", "desert", "snow", "mountains"]
SIZE = 1024           # a power of two: phones repeat only those
# owner 2026-12-18 "city images are designed to match for our terrain ... tone is not fit": the realistic look's
# textures take the tone of the Realistic tileset's tile of their kind (the towns were painted on those); the beach,
# which has no tile, loses as much colour strength as the desert
TILES_DIR = REPO / "android/Images.RealisticTerrain/TileSets/Realistic/Tiles"
TILE_OF = {"deep_sea": "Ocean", "shallows": "Coast", "beach": None, "grass": "Grassland", "forest": "Forest",
           "desert": "Desert", "snow": "Snow", "mountains": "MountainGround"}
_LUMA = np.array([0.299, 0.587, 0.114])
QUALITY = 88


def tile_pixels(tile: str) -> np.ndarray:
    """The solid pixels (RGB, N x 3) of the Realistic tileset's tile [tile]"""
    a = np.asarray(Image.open(TILES_DIR / f"{tile}.png").convert("RGBA"))
    return a[..., :3][a[..., 3] > 200]


def _saturation(p: np.ndarray) -> float:
    p = p.reshape(-1, 3).astype(float)
    mx = p.max(1)
    return float(((mx - p.min(1)) / np.maximum(mx, 1e-6)).mean())


def grade(a: np.ndarray, target_sat: float, target_mean: np.ndarray | None) -> np.ndarray:
    """[a] (float RGB) at colour strength [target_sat] round its own brightness, then each channel scaled to
    [target_mean] when given: the painting's pattern kept, its tone the target's"""
    lum = (a @ _LUMA)[..., None]
    out = lum + (a - lum) * (target_sat / max(_saturation(a), 1e-6))
    if target_mean is not None:
        out = out * (target_mean / np.maximum(out.reshape(-1, 3).mean(0), 1e-6))
    return out


def _graded(kind: str, a: np.ndarray) -> np.ndarray:
    tile = TILE_OF[kind]
    if tile is not None:
        t = tile_pixels(tile)
        out = a
        # saturation and mean pull on each other a little: twice gets both close
        for _ in range(2):
            out = grade(np.clip(out, 0, 255), _saturation(t), t.astype(float).mean(0))
        return out
    desert = np.clip(seamless(LOOKS["realistic"][0] / "desert.png"), 0, 255)
    return grade(a, _saturation(a) * _saturation(tile_pixels("Desert")) / _saturation(desert), None)


def texture(kind: str, look: str = "") -> Image.Image:
    a = seamless(LOOKS[look][0] / f"{kind}.png")
    if look == "realistic":
        a = _graded(kind, np.clip(a, 0, 255))
    a = np.clip(a + 0.5, 0, 255).astype(np.uint8)
    h, w = a.shape[:2]
    if (w, h) == (SIZE, SIZE):
        return Image.fromarray(a, "RGB")
    # shrink it repeated 3x3 and keep the middle copy, so the shrink wraps round the edges
    big = Image.fromarray(np.tile(a, (3, 3, 1)), "RGB").resize((3 * SIZE, 3 * SIZE), Image.LANCZOS)
    return big.crop((SIZE, SIZE, 2 * SIZE, 2 * SIZE))


def write_all(out_dir: Path | None = None, look: str = "") -> list[Path]:
    out_dir = out_dir or LOOKS[look][1]
    out_dir.mkdir(parents=True, exist_ok=True)
    written = []
    for kind in KINDS:
        path = out_dir / f"{kind}.jpg"
        texture(kind, look).save(path, quality=QUALITY)
        written.append(path)
    return written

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
# the order of WorldTerrain.Kind, named as WorldTerrainLayer.file names them
KINDS = ["deep_sea", "shallows", "beach", "grass", "forest", "desert", "snow", "mountains"]
SIZE = 1024           # a power of two: phones repeat only those
QUALITY = 88


def texture(kind: str) -> Image.Image:
    a = np.clip(seamless(SOURCE_DIR / f"{kind}.png") + 0.5, 0, 255).astype(np.uint8)
    h, w = a.shape[:2]
    if (w, h) == (SIZE, SIZE):
        return Image.fromarray(a, "RGB")
    # shrink it repeated 3x3 and keep the middle copy, so the shrink wraps round the edges
    big = Image.fromarray(np.tile(a, (3, 3, 1)), "RGB").resize((3 * SIZE, 3 * SIZE), Image.LANCZOS)
    return big.crop((SIZE, SIZE, 2 * SIZE, 2 * SIZE))


def write_all(out_dir: Path = OUT_DIR) -> list[Path]:
    out_dir.mkdir(parents=True, exist_ok=True)
    written = []
    for kind in KINDS:
        path = out_dir / f"{kind}.jpg"
        texture(kind).save(path, quality=QUALITY)
        written.append(path)
    return written

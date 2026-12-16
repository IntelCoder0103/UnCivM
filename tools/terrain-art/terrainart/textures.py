"""Codex-painted ground textures (Realistic tileset): one 3x3 sheet of aerial textures, cut into one swatch per
terrain, flattened so every crop has the same overall brightness (two neighbouring hexes then meet without a visible
step), and cropped per tile variant."""
from functools import lru_cache

import numpy as np
from PIL import Image, ImageFilter

from terrainart.geometry import TILE

ORDER = ["Grassland", "Plains", "Desert", "Tundra", "Snow", "Mountain", "Coast", "Ocean", "Lakes"]
FLAT_RADIUS = 90  # px: only sheet-wide gradients (vignette, light falloff) are removed; mottling stays
CALM_RADIUS = 14  # px: patches larger than this fade to the swatch mean near the hex edge, so crops meet evenly
CALM_EDGE = 14    # px from the hex edge over which that fade happens

REFERENCE = "scale-reference.png"  # crops of the approved mock-up at its own scale, in work/<set>/textures

# v2 (owner 2026-12-15, "it looks far away from mockup"): the mock-up's scale and natural mottling, not a close-up
PROMPT = """Use your image generation tool to create ONE image and save it in the current working directory as ground.png (copy it there if your tool saves elsewhere). Do not create or modify any other files.

It is a sheet of 9 ground textures for a hex-map strategy game, landscape 1536x1024, a 3 x 3 grid of equal rectangles separated by thin straight pure white lines (about 6 px), each texture filling its rectangle completely, edge to edge.
Row 1, left to right: (1) GRASSLAND meadow, (2) PLAINS: dry golden grassland with some bare soil, (3) DESERT sand with gentle dune ripples.
Row 2: (4) TUNDRA: cold brownish-green moss, lichen and low scrub, (5) SNOW field with soft wind texture, (6) MOUNTAIN GROUND: grey rocky scree and gravel.
Row 3: (7) COAST: clear shallow turquoise water over pale sand with a few darker patches of seagrass and rock, (8) OCEAN: deep blue-green open sea with gentle small waves, (9) LAKE: calm fresh water, slightly greener and darker than the coast.

Look and SCALE: exactly the ground in the attached reference (crops of the approved map mock-up), at the SAME scale: seen from high above, so single grass blades are barely visible and the ground reads as a fine, soft natural surface.
Soft natural daylight from the upper left, true-to-life film colours, slightly muted, not brightened, saturated or glowing, not gloomy.
Keep the reference's gentle natural mottling (soft lighter and darker tones a little smaller than a quarter of each rectangle) and its tiny details: on the grassland a few tiny wildflower specks and pebbles, on the plains dry tufts and soil specks.
NO large single objects (no trees, bushes, big rocks, animals, paths, buildings, shorelines, surf or foam), NO strong vignette, NO cloud shadows, NO text or labels, NO hex grid.
"""


def split_sheet(sheet: Image.Image, cols: int = 3, rows: int = 3, inset: int = 12) -> list:
    """Cells of an even grid, left to right then top to bottom, each cut `inset` px inside its bounds (the gutters)."""
    sheet = sheet.convert("RGB")
    w, h = sheet.size
    cells = []
    for r in range(rows):
        for c in range(cols):
            x0, y0 = round(c * w / cols), round(r * h / rows)
            x1, y1 = round((c + 1) * w / cols), round((r + 1) * h / rows)
            cells.append(sheet.crop((x0 + inset, y0 + inset, x1 - inset, y1 - inset)))
    return cells


def flatten(img: Image.Image, radius: float = FLAT_RADIUS) -> Image.Image:
    """Remove brightness and colour changes larger than `radius`, keeping the mean colour and the fine detail."""
    a = np.asarray(img.convert("RGB"), np.float32)
    blur = np.asarray(img.convert("RGB").filter(ImageFilter.GaussianBlur(radius)), np.float32)
    out = a - blur + a.reshape(-1, 3).mean(axis=0)
    return Image.fromarray(np.clip(out, 0, 255).round().astype(np.uint8))


def crop_from(swatch: Image.Image, seed: int, size=TILE) -> np.ndarray:
    """A tile-sized float RGB window of the swatch, placed by `seed` (the same seed gives the same window)."""
    rng = np.random.default_rng(seed)
    w, h = swatch.size
    x = int(rng.integers(0, max(1, w - size[0] + 1)))
    y = int(rng.integers(0, max(1, h - size[1] + 1)))
    return np.asarray(swatch.convert("RGB").crop((x, y, x + size[0], y + size[1])), np.float32)


def calm_edges(rgb: np.ndarray, mean, size=TILE) -> np.ndarray:
    """Patches larger than CALM_RADIUS fade to `mean` near the hex edge; the centre keeps its natural mottling."""
    from terrainart.geometry import hex_mask
    img = Image.fromarray(np.clip(rgb, 0, 255).astype(np.uint8))
    low = np.asarray(img.filter(ImageFilter.GaussianBlur(CALM_RADIUS)), np.float32)
    inner = np.asarray(hex_mask(size, inset=CALM_EDGE).filter(ImageFilter.GaussianBlur(CALM_EDGE / 2)), np.float32) / 255
    return rgb - (1 - inner[..., None]) * (low - np.array(mean, np.float32))


@lru_cache(maxsize=None)
def swatch(terrain: str):
    """The processed swatch of `terrain` for the active set, or None when it has none."""
    from terrainart import sets
    path = sets.active().work / "textures" / f"{terrain}.png"
    if not path.exists():
        return None
    img = Image.open(path).convert("RGB")
    a = np.asarray(img, np.float32)
    mean = a.reshape(-1, 3).mean(axis=0)
    if terrain in CONTRAST:  # the mock-up's stronger sunlight: deeper shade and brighter tops, same mean colour
        a = mean + (a - mean) * CONTRAST[terrain]
    if terrain in TINT:  # match the mock-up's mean colour, keeping the texture's own detail
        a = a * (np.array(TINT[terrain], np.float32) / mean)
    return Image.fromarray(np.clip(a, 0, 255).round().astype(np.uint8))


# texture contrast factors measured against the mock-up (its std of brightness / ours): desert 26/12.6,
# plains 24.2/17.6, grassland about 21/15.7, shallow sea 14.5/12.4, deep sea 14.7/12.3
CONTRAST = {"Desert": 2.1, "Plains": 1.4, "Grassland": 1.35, "Tundra": 1.3, "Snow": 1.15, "Coast": 1.2,
            "Ocean": 1.2, "Lakes": 1.15, "Mountain": 1.2}
TINT = {"Coast": (75, 130, 128)}  # the mock-up's open shallow sea is bluer than the painted swatch


def has(terrain: str) -> bool:
    from terrainart import sets
    return sets.active().textures and swatch(terrain) is not None


def mean_colour(terrain: str) -> tuple:
    return tuple(int(v) for v in np.asarray(swatch(terrain), np.float32).reshape(-1, 3).mean(axis=0).round())


def process_sheet(sheet_path, out_dir) -> list:
    """Cut the Codex sheet into <Terrain>.png swatches (flattened) in out_dir; returns the written paths."""
    from pathlib import Path
    out_dir = Path(out_dir)
    written = []
    for terrain, cell in zip(ORDER, split_sheet(Image.open(sheet_path))):
        path = out_dir / f"{terrain}.png"
        flatten(cell).save(path)
        written.append(path)
    swatch.cache_clear()
    return written

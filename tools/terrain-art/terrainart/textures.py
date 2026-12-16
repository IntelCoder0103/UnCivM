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
    k = size[0] / TILE[0]  # radii are in 1x tile pixels
    img = Image.fromarray(np.clip(rgb, 0, 255).astype(np.uint8))
    low = np.asarray(img.filter(ImageFilter.GaussianBlur(CALM_RADIUS * k)), np.float32)
    inner = np.asarray(hex_mask(size, inset=CALM_EDGE * k).filter(ImageFilter.GaussianBlur(CALM_EDGE * k / 2)),
                       np.float32) / 255
    return rgb - (1 - inner[..., None]) * (low - np.array(mean, np.float32))


def _source(terrain: str):
    """(path, scale) of the texture file of `terrain` in the active set: textures/2x/<T>.png holds twice the pixels
    of textures/<T>.png for the same ground; (None, 1) when there is neither."""
    from terrainart import sets
    folder = sets.active().work / "textures"
    for scale, path in ((2, folder / "2x" / f"{terrain}.png"), (1, folder / f"{terrain}.png")):
        if path.exists():
            return path, scale
    return None, 1


def texture_scale(terrain: str) -> int:
    return _source(terrain)[1]


def swatch(terrain: str):
    """The processed swatch of `terrain` for the active set at its file's own scale, or None when it has none."""
    from terrainart import sets
    return _swatch(sets.active().name, str(sets.active().work), terrain)


@lru_cache(maxsize=None)
def _swatch(set_name: str, work: str, terrain: str):
    path, _ = _source(terrain)
    if path is None:
        return None
    img = Image.open(path).convert("RGB")
    a = np.asarray(img, np.float32)
    mean = a.reshape(-1, 3).mean(axis=0)
    if terrain in CONTRAST:  # the mock-up's stronger sunlight: deeper shade and brighter tops, same mean colour
        a = mean + (a - mean) * CONTRAST[terrain]
    if terrain in TINT:  # match the mock-up's mean colour, keeping the texture's own detail
        a = a * (np.array(TINT[terrain], np.float32) / mean)
    return Image.fromarray(np.clip(a, 0, 255).round().astype(np.uint8))


def sampled(terrain: str, k: float):
    """The swatch at k times the 1x tile pixels (k = 2 for 2x tiles): the same ground at the same physical scale."""
    from terrainart import sets
    return _sampled(sets.active().name, str(sets.active().work), terrain, float(k))


@lru_cache(maxsize=None)
def _sampled(set_name: str, work: str, terrain: str, k: float):
    img = _swatch(set_name, work, terrain)
    f = k / _source(terrain)[1]
    if abs(f - 1) < 1e-6:
        return img
    return img.resize((round(img.width * f), round(img.height * f)), Image.LANCZOS)


def crop(terrain: str, seed: int, size=TILE) -> np.ndarray:
    """A `size` window of the terrain's texture at the scale that size stands for (size[0] / TILE[0] x 1x)."""
    return crop_from(sampled(terrain, size[0] / TILE[0]), seed, size)


def clear_cache():
    _swatch.cache_clear()
    _sampled.cache_clear()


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
    clear_cache()
    return written


# 2x detail (owner 2026-12-16): one Codex texture per terrain at twice the pixels of the approved 1x swatches,
# in work/<set>/textures/2x. The reference is the approved swatch enlarged 2x: same ground, same scale, but soft.
DESCRIBE = {"Grassland": "a GRASSLAND meadow", "Plains": "PLAINS: dry golden grassland with some bare soil",
            "Desert": "DESERT sand with gentle dune ripples",
            "Tundra": "TUNDRA: cold brownish-green moss, lichen and low scrub",
            "Snow": "a SNOW field with soft wind texture", "Mountain": "MOUNTAIN GROUND: grey rocky scree and gravel",
            "Coast": "COAST: clear shallow turquoise water over pale sand with a few darker patches of seagrass and rock",
            "Ocean": "OCEAN: deep blue-green open sea with gentle small waves",
            "Lakes": "a LAKE: calm fresh water, slightly greener and darker than a sea coast"}

PROMPT_2X = """Use your image generation tool to create ONE image and save it in the current working directory as {out} (copy it there if your tool saves elsewhere). Do not create or modify any other files.

It is one ground texture for a hex-map strategy game, landscape 1536x1024, filling the whole image edge to edge: {describe}.
Match the attached reference in kind, colours, light and SCALE: the reference is this same ground already enlarged to the wanted scale, which is why it looks soft. Paint it at exactly that scale (every feature the same size in pixels as in the reference) but crisp and finely detailed, like a sharp high-resolution aerial photograph.
Seen from high above, soft natural daylight from the upper left, true-to-life film colours, slightly muted, not brightened, saturated or glowing, not gloomy. Keep the reference's gentle natural mottling and its tiny details.
NO large single objects (no trees, bushes, big rocks, animals, paths, buildings, shorelines, surf or foam), NO vignette, NO cloud shadows, even brightness over the whole image, NO text or labels, NO hex grid.
"""


def prompt_2x(terrain: str, out: str) -> str:
    return PROMPT_2X.format(out=out, describe=DESCRIBE[terrain])


def reference_2x(one_x_path, out_path):
    """The approved 1x swatch enlarged 2x: the scale reference for the 2x painting."""
    img = Image.open(one_x_path).convert("RGB")
    img.resize((img.width * 2, img.height * 2), Image.LANCZOS).save(out_path)
    return out_path


def process_2x(raw_path, one_x_path, out_path):
    """Flatten the 2x painting (at twice the 1x radius) and give it the approved 1x swatch's mean colour and contrast
    per channel, so the tuned CONTRAST and TINT still fit and the look does not drift."""
    a = np.asarray(flatten(Image.open(raw_path), FLAT_RADIUS * 2), np.float32)
    ref = np.asarray(Image.open(one_x_path).convert("RGB"), np.float32).reshape(-1, 3)
    flat = a.reshape(-1, 3)
    a = (a - flat.mean(0)) / (flat.std(0) + 1e-6) * ref.std(0) + ref.mean(0)
    Image.fromarray(np.clip(a, 0, 255).round().astype(np.uint8)).save(out_path)
    clear_cache()
    return out_path

"""Landscape light pieces for the engine's LandscapeLight layer (core/.../tilegroups/layers/TileLayerLight.kt).

The design's big sunlit and shaded patches run across many tiles, which tile images can't carry. The engine instead
multiplies a world-wide light pattern over the terrain. Pieces store light - 0.5, so mid-grey changes nothing; the
engine fades the light as the map is zoomed out.
The pattern repeats every PERIOD cells across and up and is cut into the brick-shaped cells of the hex lattice: cell
(column, row) is CELL_W wide and CELL_H high, centred at (column * CELL_W, row * CELL_H + half a row if the column
is odd), in TileGroupMap world units with y pointing up. Image row 0 is the top of the cell.

Every piece samples the same periodic field with its edge pixels exactly on the cell borders, so neighbouring pieces
show the same values where they meet and the pattern runs on without seams.
"""
import math

import numpy as np
from PIL import Image
from scipy import ndimage

PERIOD = 8                         # cells across and up before the pattern repeats (must be even)
CELL_W, CELL_H = 60.0, 40.0 * math.sqrt(3)  # TileGroupMap lattice: 1.5 and sqrt(3) x (0.8 x groupSize 50)
PIECE = (49, 57)                   # px; (w-1) and (h-1) even, so odd columns' half-row offset lands on a pixel row
GRID = 1.5                         # field samples per world unit
DESIGN_PX = 3.75                   # mock-up (2x) pixels per world unit: its 300-px hex is 80 units wide
STRENGTH = 0.09                    # colour patches: light factor per unit of noise (preview 0.11 looked smudgy on pale ground in play)
SHADE_K = 1.1                      # gentle hills of light and shade (preview 1.3)
WARM = (1.2, 1.0, 1.5)             # per-channel exponents: blue changes most, red a little more than green. That
                                   # follows the design's palettes: shade deep and saturated (deep green, olive-brown
                                   # plains), sunlight paler (lime, cream). Grey-green shade read as dirt.
RANGE = (0.72, 1.18)               # light factor limits before the tint (higher made sunlit plains glare)
# Textured sets (owner 2026-12-16): big snow fields "looked repeated", so the pattern is twice as long; and from a
# comparison with the mock-up (even, warm sunlight) the owner picked a gentle light: the photographic ground carries
# its own light, and both the old strong patches and a cool blue shade looked worse.
TEXTURED_PERIOD = 16
TEXTURED_TINT = (1.0, 1.0, 1.15)
TEXTURED_STRENGTH = 0.05
TEXTURED_RANGE = (0.88, 1.08)
TEXTURED_SHADE_K = 0.55


def _textured() -> bool:
    from terrainart import sets
    return sets.active().textures


def period() -> int:
    """Cells across and up before the active set's pattern repeats."""
    return TEXTURED_PERIOD if _textured() else PERIOD


def _periodic_noise(shape, cell_px: float, rng) -> np.ndarray:
    """Smooth value noise that wraps around both axes of `shape`, unit spread."""
    h, w = shape
    n_y, n_x = max(2, round(h / cell_px)), max(2, round(w / cell_px))
    lattice = rng.random((n_y, n_x)).astype(np.float32)
    z = ndimage.zoom(lattice, (h / n_y, w / n_x), order=3, mode="grid-wrap", grid_mode=True)[:h, :w]
    return (z - z.mean()) / (z.std() + 1e-6)


def _fbm(shape, cell_px: float, rng, octaves: int = 3, persistence: float = 0.55) -> np.ndarray:
    total, amp, norm = 0.0, 1.0, 0.0
    for i in range(octaves):
        total = total + amp * _periodic_noise(shape, max(2.0, cell_px / 2 ** i), rng)
        norm += amp * amp
        amp *= persistence
    return total / math.sqrt(norm)


def _hillshade(height: np.ndarray, k: float) -> np.ndarray:
    """Light factor of a periodic height field lit from the top left (rows run up the world, so +row = north)."""
    gx = (np.roll(height, -1, axis=1) - np.roll(height, 1, axis=1)) / 2
    gy = -(np.roll(height, -1, axis=0) - np.roll(height, 1, axis=0)) / 2  # image-style y: + is down (south)
    light = np.array([-0.55, -0.75, 0.9]) / np.linalg.norm([-0.55, -0.75, 0.9])
    lam = (-gx * light[0] - gy * light[1] + light[2]) / np.sqrt(gx * gx + gy * gy + 1)
    return np.clip(1 + k * (lam / light[2] - 1), 0.6, 1.32)


def light_field(seed: int = 5) -> np.ndarray:
    """(rows, cols, 3) light factor over one period, about GRID samples per world unit; rows run up the world."""
    n = period()
    shape = (round(n * CELL_H * GRID), round(n * CELL_W * GRID))
    rng = np.random.default_rng(seed)
    design = GRID / DESIGN_PX  # grid px per mock-up px
    patches = 0.65 * _fbm(shape, 260 * design, rng) + 0.35 * _fbm(shape, 70 * design, rng)
    height = (7 * _fbm(shape, 300 * design, rng, 2) + 2 * _fbm(shape, 90 * design, rng, 2)) * design
    textured = _textured()
    strength, shade_k = (TEXTURED_STRENGTH, TEXTURED_SHADE_K) if textured else (STRENGTH, SHADE_K)
    factor = np.clip((1 + strength * patches) * _hillshade(height, shade_k), *(TEXTURED_RANGE if textured else RANGE))
    return np.dstack([factor ** e for e in (TEXTURED_TINT if textured else WARM)]).astype(np.float32)


def cell_origin(column: int, row: int):
    """World (x, y) of the cell's top-left corner."""
    x0 = column * CELL_W - CELL_W / 2
    top = row * CELL_H + (CELL_H / 2 if column % 2 else 0) + CELL_H / 2
    return x0, top


def piece(field: np.ndarray, column: int, row: int) -> Image.Image:
    w, h = PIECE
    x0, top = cell_origin(column, row)
    xs = x0 + CELL_W * np.arange(w) / (w - 1)
    ys = top - CELL_H * np.arange(h) / (h - 1)
    # exact scales, so one period is a whole number of field samples and the pattern wraps without a seam
    n = period()
    sx, sy = field.shape[1] / (n * CELL_W), field.shape[0] / (n * CELL_H)
    cols, rows = np.meshgrid(xs * sx, ys * sy)
    out = np.dstack([ndimage.map_coordinates(field[..., c], [rows, cols], order=1, mode="grid-wrap") for c in range(3)])
    # stored as light - 0.5 (mid-grey = no change); the engine's LightPiece blend turns it back into the light,
    # scaled down as the map is zoomed out
    return Image.fromarray(np.clip((out - 0.5) * 255, 0, 255).round().astype(np.uint8), "RGB").convert("RGBA")


def light_files(seed: int = 5) -> dict:
    """{"LandscapeLight/<column>-<row>": image} for the whole pattern."""
    field = light_field(seed)
    n = period()
    return {f"LandscapeLight/{c}-{r}": piece(field, c, r) for c in range(n) for r in range(n)}

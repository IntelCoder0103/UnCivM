"""Painted, joined-up terrain (owner's pick, 2026-12-03): wavy terrain borders, a wavy coast with surf, and a soft
dashed grid. Everything is an ordinary tileset image: ground tiles and edge images
`<Name>-<OriginFilter>-<NeighbourFilter>-<Direction>` that the engine draws on a tile next to a matching neighbour.

How two tiles agree on one shared edge: each edge image is drawn in its own tile and clipped by its own hexagon,
so a border that wanders across the edge is split in two halves, one per tile. Both halves use the same wave,
measured along the edge in a fixed map order (from the edge's left corner to its right corner), so they meet.

The grid is painted into every ground tile and on top of every edge image (half a dash on each side of the edge),
because the engine draws a tile's edge images in no fixed order; a separate grid image could end up under a beach."""
import math

import numpy as np
from PIL import Image

from terrainart.geometry import SUPERSAMPLE, TILE, edge_corners, hex_mask

GRID_LAND = (48, 48, 48, 38)       # dark gray, see-through (owner: dashed, dark gray; 2026-12-03 "thicker but more transparent")
GRID_WATER = (36, 44, 52, 34)
GRID_HALF = 4.3                    # px of the 8.6-px line on each side of the edge (was 5.8 px)
DASHES = 4                         # dashes per edge, each centred in its quarter
DASH_FILL = 0.68
LAND_SOFT = 16.0                   # px over which one land fades into the next (the design's soft borders; was 5)

SAND = (236, 216, 160)
WET_SAND = (248, 236, 198)
FOAM = (250, 253, 255)

# One wave shape per edge axis, so a horizontal border never looks like a slanted one.
PHASE = {"Top": 0.3, "Bottom": 0.3, "TopRight": 1.9, "BottomLeft": 1.9, "TopLeft": 3.7, "BottomRight": 3.7}


def edge_frame(direction: str, size=TILE, ss: int = SUPERSAMPLE):
    """Per-pixel (s, v) on a supersampled grid: s runs 0..1 from the edge's left corner to its right corner
    (beyond 0 and 1 past the corners); v is the distance from the edge line into this tile, in tile pixels."""
    a, b = sorted(edge_corners(direction, size))
    cx, cy = size[0] / 2, size[1] / 2
    ys, xs = np.mgrid[0:size[1] * ss, 0:size[0] * ss].astype(np.float32)
    xs, ys = (xs + 0.5) / ss, (ys + 0.5) / ss
    ux, uy = b[0] - a[0], b[1] - a[1]
    length = math.hypot(ux, uy)
    ux, uy = ux / length, uy / length
    nx, ny = -uy, ux                                   # one of the two normals; flip it to point inward
    if (cx - a[0]) * nx + (cy - a[1]) * ny < 0:
        nx, ny = -nx, -ny
    s = ((xs - a[0]) * ux + (ys - a[1]) * uy) / length
    v = (xs - a[0]) * nx + (ys - a[1]) * ny
    return s, v


def _env(s):
    """0 at both corners, 1 mid-edge: borders always pass through the hex corners, so edges join up."""
    inside = (s > 0) & (s < 1)
    return np.where(inside, np.maximum(np.sin(np.pi * np.clip(s, 0, 1)), 0) ** 0.7, 0.0)


EDGE_VARIANTS = 3  # border shapes per edge (Name, Name2, Name3); the engine picks one per shared edge, the same
                   # on both tiles, so borders stop repeating one wave on every hex edge and the hexes stop showing


def _shape(s, p, variant: int):
    """Border shape along an edge, about -1..1: 0 = an S-wave, 1 and 2 = the whole edge bulging one way or the other."""
    if variant == 0:
        return (np.sin(2 * np.pi * s + p) + 0.3 * np.sin(4 * np.pi * s + 2 * p + 0.6)) / 1.15
    bulge = (np.maximum(np.sin(np.pi * np.clip(s, 0, 1)), 0) + 0.25 * np.sin(3 * np.pi * s + p)) / 1.1
    return bulge if variant == 1 else -bulge


def border_wave(s, direction: str, amp: float = 22.0, variant: int = 0):
    """Signed offset of a terrain border from the hex edge (px). Positive = into the second tile of the pair."""
    return amp * _env(s) * _shape(s, PHASE[direction], variant)


def coast_wave(s, direction: str, amp: float = 20.0, variant: int = 0):
    """Offset of the coastline into the land tile (px); negative = the beach bulges into the water tile."""
    p = PHASE[direction] + 1.1
    if variant == 0:
        return amp * _env(s) * (np.sin(2 * np.pi * s + p) + 0.45 * np.sin(4 * np.pi * s + p)) / 1.3
    return amp * _env(s) * _shape(s, p, variant)


def _ramp(x, width=1.2):
    """Soft step 0..1 over `width` px, for anti-aliased painted edges."""
    return np.clip(x / width + 0.5, 0, 1)


def _to_image(rgb, alpha, size=TILE, ss: int = SUPERSAMPLE) -> Image.Image:
    """Supersampled float rgb (h,w,3) and alpha (h,w) 0..1 -> RGBA tile, clipped by the hexagon."""
    a = (np.clip(alpha, 0, 1) * 255).astype(np.uint8)
    rgb = np.clip(rgb, 0, 255).astype(np.uint8)
    big = Image.fromarray(np.dstack([rgb, a]), "RGBA")
    img = big.resize(size, Image.LANCZOS)
    hm = hex_mask(size)
    img.putalpha(Image.fromarray((np.asarray(img.getchannel("A"), np.float32) * np.asarray(hm, np.float32) / 255).astype(np.uint8)))
    return img


def _dash_mask(s):
    """1 on the dashes along an edge, 0 between them; symmetric, so both tiles' halves line up."""
    k = s * DASHES
    f = k - np.floor(k)
    on = np.abs(f - 0.5) <= DASH_FILL / 2
    return np.where((s >= 0) & (s <= 1), on, False)


def grid_alpha(direction: str, size=TILE, ss: int = SUPERSAMPLE):
    s, v = edge_frame(direction, size, ss)
    return _dash_mask(s) * _ramp(GRID_HALF - v, 1.0) * (v > -1)


def grid_layer(water: bool, size=TILE) -> Image.Image:
    """All six half-dash edges of one tile, in the land or water gray."""
    col = GRID_WATER if water else GRID_LAND
    from terrainart.geometry import DIRECTIONS
    alpha = sum(grid_alpha(d, size) for d in DIRECTIONS).clip(0, 1) * col[3] / 255
    rgb = np.broadcast_to(np.array(col[:3], np.float32), alpha.shape + (3,))
    return _to_image(rgb, alpha, size)


from functools import lru_cache


@lru_cache(maxsize=None)
def _texture(terrain: str, seed: int, size=TILE, ss: int = SUPERSAMPLE):
    from terrainart.ground import paint_ground
    img = paint_ground(terrain, seed, size, grid=False).resize((size[0] * ss, size[1] * ss), Image.BICUBIC)
    return np.asarray(img.convert("RGB"), np.float32)


def _with_grid(rgb, alpha, direction: str, water: bool, size=TILE):
    """Lay this edge's half of the grid over an edge image, where the image covers the tile."""
    col = GRID_WATER if water else GRID_LAND
    g = grid_alpha(direction, size) * col[3] / 255 * np.clip(alpha, 0, 1)
    rgb = rgb * (1 - g[..., None]) + np.array(col[:3], np.float32) * g[..., None]
    return rgb, alpha


def blend(direction: str, here: str, there: str, seed: int = 7, water: bool = False, variant: int = 0) -> Image.Image:
    """Lobes of `there` terrain painted into a `here` tile along the edge to a `there` neighbour.
    Between coast and ocean the lobes are wider and much softer, so the water just gets deeper."""
    s, v = edge_frame(direction)
    sign = 1 if here > there else -1                   # the alphabetically later terrain gets the positive lobes
    # A continuous cross-fade: where the wave crosses the edge both tiles show 50 %, so nothing has a hard edge.
    depth = sign * border_wave(s, direction, amp=14 if water else 22, variant=variant)
    alpha = _ramp(depth - v, 26.0 if water else LAND_SOFT) * (v > -2)
    rgb, alpha = _with_grid(_texture(there, seed), alpha, direction, water=water)
    return _to_image(rgb, alpha)


def _foam(dist, s, seed: int, ring: bool = True):
    """Surf right at the waterline plus a broken second line further out; `dist` = px into the water."""
    near = _ramp(5.0 - dist, 2.0) * (dist > -1)
    rnd = np.random.default_rng(seed)
    breaks = np.sin(s * 23 + rnd.uniform(0, 6)) + 0.6 * np.sin(s * 51 + rnd.uniform(0, 6))
    if not ring:  # small lakes: a second line out on the water reads like another dashed grid
        return near * 0.9
    outer = _ramp(2.2 - np.abs(dist - 15), 1.0) * (breaks > -0.1) * 0.55
    return np.maximum(near * 0.9, outer)


def _band_width(s, c, direction, base: float = 15):
    b = base + base / 4 * np.sin(5 * np.pi * s + PHASE[direction]) * _env(s)
    return np.maximum(b, -c + 6)


def coastline_land(direction: str, water: str, amp: float = 20, beach: float = 15, ring: bool = True,
                   variant: int = 0) -> Image.Image:
    """On a land tile next to `water` (Coast or Ocean): water bays where the coast bends inland, a sand beach
    along the wavy waterline, surf on the water side, and the grid."""
    from terrainart.ground import COLORS
    s, v = edge_frame(direction)
    c = coast_wave(s, direction, amp, variant)
    band = _band_width(s, c, direction, beach)
    water_a = _ramp(c - v, 1.4) * (c > 0.3)
    sand_a = _ramp(c + band - v, 2.4) * (1 - water_a)
    wet = _ramp(c + 3.5 - v, 1.5) * sand_a
    rgb = np.empty(v.shape + (3,), np.float32)
    rgb[:] = SAND
    rgb = rgb * (1 - wet[..., None]) + np.array(WET_SAND, np.float32) * wet[..., None]
    rgb = rgb * (1 - water_a[..., None]) + np.array(COLORS[water], np.float32) * water_a[..., None]
    f = _foam(c - v, s, seed=len(direction), ring=ring) * water_a
    rgb = rgb * (1 - f[..., None]) + np.array(FOAM, np.float32) * f[..., None]
    alpha = np.maximum(sand_a, water_a)
    rgb, alpha = _with_grid(rgb, alpha, direction, water=False)
    return _to_image(rgb, alpha)


def coastline_water(direction: str, amp: float = 20, ring: bool = True, variant: int = 0) -> Image.Image:
    """On a water tile next to land: the beach where it bulges into the water, then surf, and the grid."""
    s, v = edge_frame(direction)
    c = coast_wave(s, direction, amp, variant)
    into_land = -v                                     # this tile's pixels, measured into the land tile
    sand_a = _ramp(into_land - c, 1.4) * (c < -0.3)
    wet = _ramp(c + 3.5 - into_land, 1.5) * sand_a
    rgb = np.empty(v.shape + (3,), np.float32)
    rgb[:] = SAND
    rgb = rgb * (1 - wet[..., None]) + np.array(WET_SAND, np.float32) * wet[..., None]
    past = np.clip(1 - (np.maximum(-s, s - 1) / 0.25), 0, 1)  # surf runs a little past the corners, then fades
    f = _foam(c - into_land, s, seed=len(direction), ring=ring) * (1 - sand_a) * past
    rgb = rgb * (1 - f[..., None]) + np.array(FOAM, np.float32) * f[..., None]
    alpha = np.maximum(sand_a, f)
    grid = grid_alpha(direction) * GRID_WATER[3] / 255
    rgb = rgb * (1 - grid[..., None]) + np.array(GRID_WATER[:3], np.float32) * grid[..., None]
    alpha = np.maximum(alpha, grid)
    return _to_image(rgb, alpha)


def _simple_band(direction: str, width: float, color, opacity: float, water: bool) -> Image.Image:
    """A straight soft band along one edge (lake shores and lake surf), with the grid on top."""
    s, v = edge_frame(direction)
    past = np.clip(1 - (np.maximum(-s, s - 1) / 0.3), 0, 1)
    alpha = _ramp(width - v, 2.0) * (v > -1) * opacity * past
    rgb = np.empty(v.shape + (3,), np.float32)
    rgb[:] = color
    col = GRID_WATER if water else GRID_LAND
    g = grid_alpha(direction) * col[3] / 255
    rgb = rgb * (1 - g[..., None]) + np.array(col[:3], np.float32) * g[..., None]
    return _to_image(rgb, np.maximum(alpha, g))


LAND = ["Grassland", "Plains", "Desert", "Tundra", "Snow", "Mountain"]  # base terrains; Mountain = its ground
BLEND_PAIRS = [(a, b) for i, a in enumerate(LAND) for b in LAND[i + 1:]]


def painted_edge_files() -> dict:
    from terrainart.geometry import DIRECTIONS
    files = {}
    for d in DIRECTIONS:
        for v in range(EDGE_VARIANTS):
            x = f"{d}{'' if v == 0 else v + 1}"  # Name, Name2, Name3: the engine picks one per shared edge
            for a, b in BLEND_PAIRS:
                files[f"Blend-{a}-{b}-{x}"] = blend(d, a, b, variant=v)
                files[f"Blend-{b}-{a}-{x}"] = blend(d, b, a, variant=v)
            files[f"Depth-Coast-Ocean-{x}"] = blend(d, "Coast", "Ocean", water=True, variant=v)
            files[f"Depth-Ocean-Coast-{x}"] = blend(d, "Ocean", "Coast", water=True, variant=v)
            for w in ("Coast", "Ocean"):
                files[f"Coastline-Land-{w}-{x}"] = coastline_land(d, w, variant=v)
                files[f"Coastline-{w}-Land-{x}"] = coastline_water(d, variant=v)
            files[f"Coastline-Land-Lakes-{x}"] = coastline_land(d, "Lakes", amp=14, beach=8, ring=False, variant=v)
            files[f"Coastline-Lakes-Land-{x}"] = coastline_water(d, amp=14, ring=False, variant=v)
    return files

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


GRID_PALE_LAND = (236, 238, 226, 52)   # textured sets: the mock-up's thin pale solid line
GRID_PALE_WATER = (232, 242, 246, 44)
GRID_PALE_HALF = 1.3


def _textured() -> bool:
    from terrainart import sets
    return sets.active().textures


def beach_width(base: float) -> float:
    """Sand band width on a land tile at the coast; the mock-up's beach is a narrow strip."""
    return base * 0.6 if _textured() else base


def grid_colour(water: bool) -> tuple:
    if _textured():
        return GRID_PALE_WATER if water else GRID_PALE_LAND
    return GRID_WATER if water else GRID_LAND


def grid_alpha(direction: str, size=TILE, ss: int = SUPERSAMPLE):
    s, v = edge_frame(direction, size, ss)
    v = v * TILE[0] / size[0]  # the line's width is in 1x tile pixels, whatever size the tile is drawn at
    if _textured():
        return np.where((s >= 0) & (s <= 1), 1.0, 0.0) * _ramp(GRID_PALE_HALF - v, 0.8) * (v > -1)
    return _dash_mask(s) * _ramp(GRID_HALF - v, 1.0) * (v > -1)


def grid_layer(water: bool, size=TILE) -> Image.Image:
    """All six half-dash edges of one tile, in the land or water gray."""
    col = grid_colour(water)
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


BEACH_LIFT = 1.12  # a textured beach is the desert sand, a little paler
BEACH_COLOUR = (205, 190, 150)  # the mock-up's beach mean


def _sand(shape):
    """Beach colour per supersampled pixel: flat SAND, or the desert texture in a textured set."""
    from terrainart import textures
    if textures.has("Desert"):  # the desert texture's grain, in the mock-up's pale grey-beige beach colour
        tex = _texture("Desert", 3)
        inside = tex.reshape(-1, 3)[tex.reshape(-1, 3).sum(axis=1) > 30]  # not the black outside the hexagon
        tex = tex * (np.array(BEACH_COLOUR, np.float32) / inside.mean(axis=0))
        return np.clip(tex, 0, 255)[:shape[0], :shape[1]]
    rgb = np.empty(shape + (3,), np.float32)
    rgb[:] = SAND
    return rgb


def _wet_share():
    """How far the wet line lightens the sand; textured sets keep only a hint so the beach texture shows."""
    from terrainart import textures
    return 0.35 if textures.has("Desert") else 1.0


def _water(water: str, shape):
    from terrainart import textures
    if textures.has(water):
        return _texture(water, 5)[:shape[0], :shape[1]]
    from terrainart.ground import COLORS
    return np.array(COLORS[water], np.float32)


def _with_grid(rgb, alpha, direction: str, water: bool, size=TILE):
    """Lay this edge's half of the grid over an edge image, where the image covers the tile."""
    col = grid_colour(water)
    g = grid_alpha(direction, size) * col[3] / 255 * np.clip(alpha, 0, 1)
    rgb = rgb * (1 - g[..., None]) + np.array(col[:3], np.float32) * g[..., None]
    return rgb, alpha


WATER_SOFT = 40.0          # px: textured coast-to-ocean fade
WATER_REACH = 10.0         # px the coast colour reaches further into the ocean tile
LAND_SOFT_TEXTURED = 6.0   # px: textured land borders are fairly crisp; the noise makes them look natural
ROUGH = 13.0               # px the noise moves a textured land border either way
DRIFT = 9.0                # px of small drifts and patches right at a textured land border
AXIS = {"Top": 0, "Bottom": 0, "TopRight": 1, "BottomLeft": 1, "TopLeft": 2, "BottomRight": 2}


def land_border(s, u, direction: str, variant: int = 0):
    """Signed px: > 0 where the alphabetically earlier terrain lies, at (s along the edge, u px into the later
    terrain's tile). The border wave plus fractal noise; opposite directions share the noise, so both tiles agree."""
    from terrainart.geometry import TILE
    from terrainart.noise import fbm
    wave = border_wave(s, direction, amp=22.0, variant=variant)
    near = np.clip(np.sin(np.pi * np.clip(s, 0, 1)), 0, 1) ** 0.5  # calm at the corners, where three tiles meet
    x = s * TILE[0] / 2
    seed = 17 + 7 * AXIS[direction] + 3 * variant
    f = wave + ROUGH * fbm(x, u, seed, scale=16.0) * near - u
    # Drifts: small islands of each terrain on the other side, only close to the line.
    return f + DRIFT * fbm(x, u, seed + 1000, scale=5.0, octaves=2) * np.exp(-(f / 10.0) ** 2) * near


def blend(direction: str, here: str, there: str, seed: int = 7, water: bool = False, variant: int = 0) -> Image.Image:
    """Lobes of `there` terrain painted into a `here` tile along the edge to a `there` neighbour.
    Between coast and ocean the lobes are wider and much softer, so the water just gets deeper."""
    s, v = edge_frame(direction)
    sign = 1 if here > there else -1                   # the alphabetically later terrain gets the positive lobes
    if _textured() and water:
        # Realistic: the shallow coast fades into the deep sea over a wide, irregular band
        f = land_border(s, sign * v, direction, variant)
        alpha = _ramp(sign * f + WATER_REACH * sign, WATER_SOFT) * (v > -2)
    elif _textured():
        # Realistic land: a rough line that breaks up in drifts and patches, sharp enough to read as real ground.
        # u = distance into the later terrain's tile, the same physical frame on both sides of the edge.
        f = land_border(s, sign * v, direction, variant)
        alpha = _ramp(sign * f, LAND_SOFT_TEXTURED) * (v > -2)
    else:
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
    if _textured():  # the mock-up: a white broken waterline, and at sea lace-like foam a little offshore
        thin = _ramp(3.0 - dist, 1.4) * (dist > -1) * np.clip(0.75 + 0.3 * breaks, 0.45, 0.95)
        if not ring:  # lakes: only the waterline
            return thin
        from terrainart.noise import fbm
        ridge = np.abs(fbm(s * TILE[0] / 2, dist, seed + 900, scale=6.0, octaves=2))
        lace = _ramp(0.16 - ridge, 0.05) * np.clip(1 - (dist - 3) / LACE_DEPTH, 0, 1) * (dist > 2) * 0.95
        return np.maximum(thin, lace)
    if not ring:  # small lakes: a second line out on the water reads like another dashed grid
        return near * 0.9
    outer = _ramp(2.2 - np.abs(dist - 15), 1.0) * (breaks > -0.1) * 0.55
    return np.maximum(near * 0.9, outer)


def _band_width(s, c, direction, base: float = 15):
    b = base + base / 4 * np.sin(5 * np.pi * s + PHASE[direction]) * _env(s)
    return np.maximum(b, -c + 6)


COAST_ROUGH = 11.0  # px the noise moves a textured shoreline either way
COAST_DETAIL = 4.0  # px of small coves and points along it


LAKE_BULGE = 12.0  # px: a lake side's bulge into the shore tile, times the side's LAKE_SHAPES factor
# Per lake side (edge axis x variant): (bulge factor, skew). Sides differ, so a lake is lopsided, not a circle
# through the hex corners: some sides push far out, some barely, some let a sandy point into the water; skew moves
# the bulge towards one corner (peak at s = 0.5 ** (1 / skew)).
LAKE_SHAPES = ((1.6, 0.6), (0.3, 1.0), (-0.5, 1.4), (1.1, 1.7), (0.6, 0.7), (1.8, 1.2), (-0.3, 0.8), (1.3, 0.55),
               (0.8, 1.5))
LAKE_ROUGH = 6.0   # px of coves along a lake shore
# px each hex corner of a lake is cut in by sand (index = hex_points corner: right, bottom-right, bottom-left, left,
# top-left, top-right), so the shore does not run through the corners; never negative: water may not spill past one.
LAKE_CORNER_IN = (13.0, 5.0, 10.0, 3.0, 15.0, 7.0)
LAKE_CORNER_REACH = 22.0  # px along a side over which a corner's cut fades out


def lake_corner_ends(water_side: str):
    """The hex corner indices at s = 0 and s = 1 of the lake tile's side `water_side` (the lake's own frame)."""
    from terrainart.geometry import _EDGE, hex_points
    pts = hex_points(*TILE)
    a, b = _EDGE[water_side]
    return (a, b) if pts[a][0] <= pts[b][0] else (b, a)
LACE_DEPTH = 22.0  # px offshore over which lace foam thins out
SHALLOW = 85.0     # px offshore over which sandy shallows fade into open water (lakes: a third)
SHALLOW_TINT = (150, 192, 166)  # at 0.6 over the coast water this gives the mock-up's shore water (122,168,151)
SHALLOW_MAX = 0.6
SEABED = (52, 92, 82)           # dark seagrass and rock patches showing through the shallows


def coast_line(s, u, direction: str, amp: float = 20.0, variant: int = 0, lake: bool = False, water_side: str = None):
    """Where the shoreline lies (px into the land tile) at (s along the edge, u px into the land tile): the coast wave,
    plus fractal noise in textured sets. Opposite directions share the noise, so land and water tiles agree.
    Textured lakes get a lopsided outline: each side its own bulge (LAKE_SHAPES) plus coves."""
    if lake and _textured():
        from terrainart.noise import fbm
        k = np.clip(s, 0, 1)
        bulge, skew = LAKE_SHAPES[(AXIS[direction] * EDGE_VARIANTS + variant) % len(LAKE_SHAPES)]
        near = np.sin(np.pi * k)
        seed = 61 + 7 * AXIS[direction] + 3 * variant
        x = s * TILE[0] / 2
        line = (LAKE_BULGE * bulge * np.sin(np.pi * k ** skew)
                + near * (LAKE_ROUGH * fbm(x, u, seed, scale=12.0) + 2.5 * fbm(x, u, seed + 500, scale=4.0, octaves=2)))
        if water_side is not None:  # sandy points cut into the lake at its corners (s, not k: they fade past them)
            length = np.hypot(*np.subtract(*edge_corners(water_side, TILE)))
            first, last = lake_corner_ends(water_side)
            for corner, d in ((first, s), (last, 1 - s)):
                line = line - LAKE_CORNER_IN[corner] * np.exp(-(d * length / LAKE_CORNER_REACH) ** 2)
        return line
    c = coast_wave(s, direction, amp, variant)
    if not _textured():
        return c
    from terrainart.noise import fbm
    near = np.clip(np.sin(np.pi * np.clip(s, 0, 1)), 0, 1) ** 1.5  # eases into the corners: no spike there
    x = s * TILE[0] / 2
    seed = 53 + 7 * AXIS[direction] + 3 * variant
    scale = amp / 20.0  # lakes (amp 14) get calmer shores than the sea
    return c + near * scale * (COAST_ROUGH * fbm(x, u, seed, scale=15.0)
                               + COAST_DETAIL * fbm(x, u, seed + 500, scale=4.0, octaves=2))


def beach_band(s, direction: str, base: float, variant: int = 0):
    """Sand width (px) along the shore: even in Modern, in textured sets wide in places and a thin strip in others."""
    if not _textured():
        return np.full(np.shape(s), base, np.float32)
    from terrainart.noise import fbm
    n = fbm(s * TILE[0] / 2, np.zeros_like(s), 71 + 7 * AXIS[direction] + 3 * variant, scale=12.0)
    return np.maximum(base * (0.25 + 0.95 * (n + 1) / 2), 1.0)


def _shallows(dist, s, u, direction: str, lake: bool):
    """(rgb, alpha) of the light sandy shallows `dist` px offshore, with dark seabed patches; textured sets only.
    Noise is in the shared (s, u) frame, so the land and water tiles of an edge agree."""
    from terrainart.noise import fbm
    x = s * TILE[0] / 2
    seed = 81 + 7 * AXIS[direction]
    width = SHALLOW * (0.33 if lake else 1.0) * (1 + 0.3 * fbm(x, u, seed, scale=20.0))
    alpha = np.clip(1 - dist / width, 0, 1) ** 1.2 * SHALLOW_MAX * (dist > -1)  # waves keep showing through
    rgb = np.empty(np.shape(dist) + (3,), np.float32)
    rgb[:] = SHALLOW_TINT
    patch = np.clip((fbm(x, u, seed + 40, scale=14.0) - 0.3) / 0.35, 0, 1) * np.clip(dist / 8, 0, 1) * 0.4
    rgb = rgb * (1 - patch[..., None]) + np.array(SEABED, np.float32) * patch[..., None]
    return rgb, alpha


def coastline_land(direction: str, water: str, amp: float = 20, beach: float = 15, ring: bool = True,
                   variant: int = 0) -> Image.Image:
    """On a land tile next to `water` (Coast or Ocean): water bays where the coast bends inland, a sand beach
    along the wavy waterline, surf on the water side, and the grid."""
    s, v = edge_frame(direction)
    lake = not ring
    from terrainart.geometry import DIRECTIONS
    water_side = DIRECTIONS[(DIRECTIONS.index(direction) + 3) % 6]  # the lake tile's side facing this tile
    c = coast_line(s, v, direction, amp, variant, lake=lake, water_side=water_side)  # v = px into the land
    band = _band_width(s, c, direction, beach_width(beach))
    if _textured():
        band = np.maximum(beach_band(s, direction, beach_width(beach), variant), -c + 2)
    water_a = _ramp(c - v, 1.4) * (c > 0.3)
    if _textured():  # the grass breaks up into the sand instead of stopping on a line
        from terrainart.noise import fbm
        rough = 4.0 * fbm(s * TILE[0] / 2, v, 91 + 7 * AXIS[direction], scale=5.0, octaves=2)
        sand_a = _ramp(c + band + rough - v, 4.0) * (1 - water_a)
    else:
        sand_a = _ramp(c + band - v, 2.4) * (1 - water_a)
    wet = _ramp(c + 3.5 - v, 1.5) * sand_a
    rgb = _sand(v.shape)
    wet = wet * _wet_share()
    rgb = rgb * (1 - wet[..., None]) + np.array(WET_SAND, np.float32) * wet[..., None]
    sea = _water(water, v.shape)
    if _textured():
        shallow_rgb, shallow_a = _shallows(c - v, s, v, direction, lake)
        sea = sea * (1 - shallow_a[..., None]) + shallow_rgb * shallow_a[..., None]
    rgb = rgb * (1 - water_a[..., None]) + sea * water_a[..., None]
    f = _foam(c - v, s, seed=len(direction), ring=ring) * water_a
    rgb = rgb * (1 - f[..., None]) + np.array(FOAM, np.float32) * f[..., None]
    alpha = np.maximum(sand_a, water_a)
    rgb, alpha = _with_grid(rgb, alpha, direction, water=False)
    return _to_image(rgb, alpha)


def coastline_water(direction: str, amp: float = 20, ring: bool = True, variant: int = 0) -> Image.Image:
    """On a water tile next to land: the beach where it bulges into the water, then surf, and the grid."""
    s, v = edge_frame(direction)
    into_land = -v                                     # this tile's pixels, measured into the land tile
    lake = not ring
    c = coast_line(s, into_land, direction, amp, variant, lake=lake, water_side=direction)
    sand_a = _ramp(into_land - c, 1.4) * (c < -0.3)
    wet = _ramp(c + 3.5 - into_land, 1.5) * sand_a
    rgb = _sand(v.shape)
    wet = wet * _wet_share()
    rgb = rgb * (1 - wet[..., None]) + np.array(WET_SAND, np.float32) * wet[..., None]
    past = np.clip(1 - (np.maximum(-s, s - 1) / 0.25), 0, 1)  # surf runs a little past the corners, then fades
    shallow_a = np.zeros_like(sand_a)
    if _textured():  # the shallows, under the beach and the surf
        shallow_rgb, shallow_a = _shallows(c - into_land, s, into_land, direction, lake)
        shallow_a = shallow_a * (1 - sand_a) * np.clip(1 - (np.maximum(-s, s - 1) / 0.6), 0, 1)
        rgb = rgb * sand_a[..., None] + shallow_rgb * (1 - sand_a[..., None])
    f = _foam(c - into_land, s, seed=len(direction), ring=ring) * (1 - sand_a) * past
    rgb = rgb * (1 - f[..., None]) + np.array(FOAM, np.float32) * f[..., None]
    alpha = np.maximum(np.maximum(sand_a, f), shallow_a)
    col = grid_colour(True)
    grid = grid_alpha(direction) * col[3] / 255
    rgb = rgb * (1 - grid[..., None]) + np.array(col[:3], np.float32) * grid[..., None]
    alpha = np.maximum(alpha, grid)
    return _to_image(rgb, alpha)


def _simple_band(direction: str, width: float, color, opacity: float, water: bool) -> Image.Image:
    """A straight soft band along one edge (lake shores and lake surf), with the grid on top."""
    s, v = edge_frame(direction)
    past = np.clip(1 - (np.maximum(-s, s - 1) / 0.3), 0, 1)
    alpha = _ramp(width - v, 2.0) * (v > -1) * opacity * past
    rgb = np.empty(v.shape + (3,), np.float32)
    rgb[:] = color
    col = grid_colour(water)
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

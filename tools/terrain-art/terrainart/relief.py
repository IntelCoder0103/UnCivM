"""Look 1 relief: soft hills that rise out of the ground and dense forests with soft shadows, as tile images.

The engine draws tiles top row first, and all of one tile's terrain images together. So a tile image may rise above
its hex (it lands in front of the tiles behind it), but nothing may hang past the hex's three lower edges: the tiles
below are drawn later and would cut it off in a straight line. Trees may rise above the hex; everything else here
stays inside it and fades out before the dashed grid line.

Built from the approved cut-outs in work/objects (cut-<name>.png), so no new generated art is needed.
"""
from functools import lru_cache

import numpy as np
from PIL import Image, ImageEnhance
from scipy import ndimage

from terrainart.geometry import TILE, hex_points
from terrainart.painted import GRID_HALF
from terrainart.objects import work_dir
from terrainart.tileset import ON_HILL

FOREST_SIZE = (192, 232)    # trees may rise up to 64 px above the hex
LIGHT = np.array([-0.55, -0.75, 0.9]) / np.linalg.norm([-0.55, -0.75, 0.9])  # from the top left, as in the mockup
SHADOW_SHIFT = (3, 6)       # (down, right) px: the soft shadow falls to the bottom right
SHADOW_BLUR = 3.5
SHADOW_STRENGTH = 0.42
SHADOW_COLOR = (16, 26, 10)
GRID_CLEAR = GRID_HALF + 1.5  # px from the hex border where ground overlays have faded out, so the grid stays visible
LOWER = (0, 1, 2)           # indices of the bottom-right, bottom and bottom-left edges in hex_distances()

# forest image -> (tree cut-outs with weights, forest floor colour)
FORESTS = {"ForestG": ((("ForestG", 0.78), ("ForestT", 0.22)), (40, 92, 30)),
           "ForestT": ((("ForestT", 1.0),), (46, 74, 46)),
           "Jungle": ((("Jungle", 1.0),), (30, 84, 30))}
HILLS = ["HillG", "HillP", "HillD", "HillT", "HillS"]
VARIANTS = 3                # with variantColoring, 3 variants make every pair of neighbours differ


@lru_cache(maxsize=None)
def hex_distances(size=FOREST_SIZE):
    """Signed distance (px, positive inside) of every pixel to each of the six hex edges. The hex fills the bottom
    TILE rows of `size`. Edge order: bottom-right, bottom, bottom-left, top-left, top, top-right."""
    w, h = size
    top = h - TILE[1]
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32) + 0.5
    pts = [np.array((x, y + top)) for x, y in hex_points(*TILE)]
    centre = np.array((w / 2, top + TILE[1] / 2))
    out = []
    for i in range(6):
        a, b = pts[i], pts[(i + 1) % 6]
        n = np.array((a[1] - b[1], b[0] - a[0]))
        n /= np.linalg.norm(n)
        if np.dot(n, centre - a) < 0:
            n = -n
        out.append((xx - a[0]) * n[0] + (yy - a[1]) * n[1])
    return tuple(out)


def inside(size=TILE, clear: float = GRID_CLEAR, soft: float = 6.0):
    """0..1: 1 deeper than clear+soft px inside the hex, 0 within `clear` px of its border."""
    d = np.minimum.reduce(hex_distances(size))
    return np.clip((d - clear) / soft, 0, 1)


def tree_room(size=FOREST_SIZE, margin: float = 1.0, lean: float = 14.0):  # noqa: D401
    """True where a tree pixel may go: at least `margin` px above the three lower edges, at most `lean` px past the
    slanted upper edges, and anywhere above the top edge (trees stand in front of the tiles behind them)."""
    d = hex_distances(size)
    return (np.minimum.reduce([d[i] for i in LOWER]) >= margin) & (d[3] >= -lean) & (d[5] >= -lean)


@lru_cache(maxsize=None)
def _cutout(name: str) -> Image.Image:
    img = Image.open(work_dir() / f"cut-{name}.png").convert("RGBA")
    return img.crop(img.getchannel("A").getbbox())


def _tree(name: str, width: int, flip: bool, bright: float) -> Image.Image:
    src = _cutout(name)
    img = src.resize((width, round(src.height * width / src.width)), Image.LANCZOS)
    if flip:
        img = img.transpose(Image.FLIP_LEFT_RIGHT)
    if abs(bright - 1) > 1e-3:
        alpha = img.getchannel("A")
        img = ImageEnhance.Brightness(img.convert("RGB")).enhance(bright).convert("RGBA")
        img.putalpha(alpha)
    return img


def dome(size=TILE, centre=(0.5, 0.52), radii=(0.47, 0.44)):
    """0..1 height of a soft round hill filling most of the hex (centre and radii as fractions of the hex box)."""
    w, h = size
    top = h - TILE[1]
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32) + 0.5
    r = np.hypot((xx - centre[0] * TILE[0]) / (radii[0] * TILE[0]), (yy - top - centre[1] * TILE[1]) / (radii[1] * TILE[1]))
    t = np.clip(1 - r * r, 0, 1)
    return t * t * (3 - 2 * t)


def _shade(height, k: float):
    """Light factor of a height field lit from the top left (1 = flat ground)."""
    gy, gx = np.gradient(height)
    lam = (-gx * LIGHT[0] - gy * LIGHT[1] + LIGHT[2]) / np.sqrt(gx * gx + gy * gy + 1)
    return np.clip(1 + k * (lam / LIGHT[2] - 1), 0.55, 1.35)


def _floor(size, colour, opacity: float = 0.24):
    alpha = inside(size, clear=GRID_CLEAR + 2, soft=10) * opacity
    rgb = np.broadcast_to(np.array(colour, np.float32), alpha.shape + (3,))
    return Image.fromarray(np.dstack([rgb, alpha[..., None] * 255]).astype(np.uint8), "RGBA")


def _shadow(alpha, size):
    """Soft shadow of the trees' outline, cast to the bottom right and kept inside the hex."""
    blurred = ndimage.gaussian_filter(alpha, SHADOW_BLUR)
    cast = ndimage.shift(blurred, SHADOW_SHIFT, order=1)
    a = np.clip(cast, 0, 1) * SHADOW_STRENGTH * inside(size, clear=1.0, soft=4.0)
    rgb = np.broadcast_to(np.array(SHADOW_COLOR, np.float32), a.shape + (3,))
    return Image.fromarray(np.dstack([rgb, a[..., None] * 255]).astype(np.uint8), "RGBA")


def _spots(rng):
    """Jittered rows of trunk positions (hex-local px), back row first."""
    rows = np.linspace(30, 146, 5)
    for i, y in enumerate(rows):
        off = 18 if i % 2 else 0
        for x in np.arange(96 - 108 + off, 96 + 109, 36):
            yield i, x + rng.normal(0, 5), y + rng.normal(0, 3)


# textured sets: forest image -> (single-tree kinds with weights); Jungle keeps its painted clumps
GROVES = {"ForestG": (("broadleaf", 0.8), ("conifer", 0.2)), "ForestT": (("conifer", 1.0),)}
GROVE_STEP = 24.0           # px between candidate trunks
GROVE_WIDTH = (0.23, 0.34)  # of the tile width: big, full trees as in the mock-up
GROVE_GAPS = -0.3           # noise below this is a clearing: grass shows between the trees


def tree_pool(image: str) -> list:
    """Paths of the single trees a grove of `image` draws from (empty when none are cut)."""
    from terrainart import sets
    from terrainart.trees import tree_files
    if image not in GROVES:
        return []
    folder = sets.active().work / "trees"
    return [p for kind, _ in GROVES[image] for p in tree_files(folder, kind)]


@lru_cache(maxsize=None)
def _single(path: str) -> Image.Image:
    return Image.open(path).convert("RGBA")


def _pick_single(image: str, rng, width: int, flip: bool, bright: float) -> Image.Image:
    from terrainart import sets
    from terrainart.trees import tree_files
    kinds, weights = zip(*GROVES[image])
    kind = rng.choice(kinds, p=np.array(weights) / sum(weights))
    paths = tree_files(sets.active().work / "trees", kind)
    src = _single(str(paths[rng.integers(len(paths))]))
    if kind == "conifer":
        width = int(width * 0.8)  # slim: the same height reads right with a narrower crown
    img = src.resize((width, round(src.height * width / src.width)), Image.LANCZOS)
    if flip:
        img = img.transpose(Image.FLIP_LEFT_RIGHT)
    if abs(bright - 1) > 1e-3:
        alpha = img.getchannel("A")
        img = ImageEnhance.Brightness(img.convert("RGB")).enhance(bright).convert("RGBA")
        img.putalpha(alpha)
    return img


def _grove_spots(rng, seed: int):
    """Jittered trunk positions (hex-local px), back first, with noise clearings."""
    from terrainart.noise import fbm
    rows = np.arange(26, 150, GROVE_STEP * 0.8)
    for i, y in enumerate(rows):
        off = GROVE_STEP / 2 if i % 2 else 0
        for x in np.arange(96 - 110 + off, 96 + 111, GROVE_STEP):
            px, py = x + rng.normal(0, 5), y + rng.normal(0, 4)
            if fbm(px, py, seed, scale=34.0) < GROVE_GAPS:
                continue
            yield i, px, py


def grove(image: str, seed: int, on_hill: bool = False, size=FOREST_SIZE) -> Image.Image:
    """Single trees of varied size and kind, loosely packed, with clearings and one soft shadow under them all."""
    rng = np.random.default_rng(seed)
    w, h = size
    top = h - TILE[1]
    d = np.minimum.reduce(hex_distances(size))
    ok_lower = tree_room(size)
    lift = dome(size) if on_hill else None
    trees = []
    for row, x, y in _grove_spots(rng, seed):
        yi, xi = int(round(y + top)), int(round(x))
        if not (0 <= xi < w and 0 <= yi < h) or d[yi, xi] < 10:
            continue
        if on_hill:
            if rng.random() < 0.35 or lift[yi, xi] < 0.08:
                continue  # sparser, and none on the flat rim, so the hill still shows
            y -= 16 * lift[yi, xi]
        width = int(TILE[0] * rng.uniform(GROVE_WIDTH[0], GROVE_WIDTH[1]))
        bright = rng.uniform(0.92, 1.05) * (0.94 + 0.06 * row / 6)  # back rows a touch darker
        flip = bool(rng.random() < 0.5)
        for _ in range(3):
            tree = _pick_single(image, rng, width, flip, bright)
            x0, y0 = int(round(x - tree.width / 2)), int(round(y + top - tree.height))
            if _fits(tree, x0, y0, ok_lower):
                trees.append((y, tree, x0, y0))
                break
            width = int(width * 0.82)
    layer = Image.new("RGBA", size)
    for _, tree, x0, y0 in sorted(trees, key=lambda t: t[0]):
        layer.alpha_composite(tree, (x0, y0))
    out = Image.new("RGBA", size)
    out.alpha_composite(_shadow(np.asarray(layer.getchannel("A"), np.float32) / 255, size))
    out.alpha_composite(layer)
    return out


def dense_forest(image: str, seed: int, on_hill: bool = False, size=FOREST_SIZE) -> Image.Image:
    """Many small tree clumps packed into the hex over a darker floor, with one soft shadow under them all."""
    if _textured() and tree_pool(image):
        return grove(image, seed, on_hill, size)
    kinds, floor = FORESTS[image]
    names, weights = zip(*kinds)
    rng = np.random.default_rng(seed)
    w, h = size
    top = h - TILE[1]
    d = np.minimum.reduce(hex_distances(size))
    ok_lower = tree_room(size)
    lift = dome(size) if on_hill else None
    trees, taken = [], []
    for row, x, y in _spots(rng):
        yi, xi = int(round(y + top)), int(round(x))
        if not (0 <= xi < w and 0 <= yi < h) or d[yi, xi] < 12:
            continue  # trunk must stand well inside the hex
        if on_hill:
            if rng.random() < 0.3 or lift[yi, xi] < 0.08:
                continue  # sparser, and none on the flat rim, so the hill still shows
            y -= 16 * lift[yi, xi]  # stand on the dome
        if any(abs(x - tx) < 20 and abs(y - ty) < 14 for tx, ty in taken):
            continue
        name = rng.choice(names, p=np.array(weights) / sum(weights))
        width = int(TILE[0] * rng.uniform(0.34, 0.44))
        bright = rng.uniform(0.94, 1.04) * (0.95 + 0.05 * row / 4)  # back rows a touch darker
        flip = bool(rng.random() < 0.5)
        placed = None
        for _ in range(3):  # shrink if it would hang past the lower edges
            tree = _tree(name, width, flip, bright)
            x0, y0 = int(round(x - tree.width / 2)), int(round(y + top - tree.height))
            if _fits(tree, x0, y0, ok_lower):
                placed = (y, tree, x0, y0)
                break
            width = int(width * 0.82)
        if placed is None:
            continue
        trees.append(placed)
        taken.append((x, y))
    layer = Image.new("RGBA", size)
    for _, tree, x0, y0 in sorted(trees, key=lambda t: t[0]):
        layer.alpha_composite(tree, (x0, y0))
    tree_alpha = np.asarray(layer.getchannel("A"), np.float32) / 255
    out = Image.new("RGBA", size)
    if on_hill:
        out.alpha_composite(_floor(size, floor, opacity=0.14))
    else:
        out.alpha_composite(_floor(size, floor))
    out.alpha_composite(_shadow(tree_alpha, size))
    out.alpha_composite(layer)
    return out


def _fits(tree: Image.Image, x0: int, y0: int, ok) -> bool:
    """The whole sprite is on the canvas and its visible pixels stay above the hex's lower edges."""
    h, w = ok.shape
    if x0 < 0 or y0 < 0 or x0 + tree.width > w or y0 + tree.height > h:
        return False
    a = np.asarray(tree.getchannel("A")) > 24
    return bool(ok[y0:y0 + tree.height, x0:x0 + tree.width][a].all())


MOUND_WIDTH = 1.0           # of the tile width: as wide as the design's (the single-object placement used 0.86)
MOUND_BOTTOM = 0.9          # of the hex height
MOUND_FADE = 0.6            # share of the mound's height, from the bottom, that fades into the ground (was 0.42)
MOUND_FADE_TEXTURED = 0.35  # textured sets: a shorter foot that breaks up in patches


def _place_mound(name: str) -> Image.Image:
    src = _cutout(name)
    w = round(TILE[0] * MOUND_WIDTH)
    h = round(src.height * w / src.width)
    out = Image.new("RGBA", TILE)
    bottom = round(TILE[1] * MOUND_BOTTOM)
    out.alpha_composite(src.resize((w, h), Image.LANCZOS), (round((TILE[0] - w) / 2), bottom - h))
    return out


DOME = dict(centre=(0.5, 0.6), radii=(0.40, 0.33))  # under the mound's lower half, well inside the hex
DOME_HEIGHT = 36            # gentle: a darker ring around the mound read as a dish it sits in


def hill_shade(size=TILE) -> Image.Image:
    """Shade of the hill's dome, lit from the top left, as black at alpha (1 - light): drawn over the ground this is an
    exact multiply, so it darkens whatever ground lies under it, border blends included. Only shade, no highlight:
    a lit rim outside the mound reads as a glow."""
    factor = np.minimum(_shade(dome(size, **DOME) * DOME_HEIGHT, 1.0), 1.0)
    alpha = (1 - factor) * inside(size, clear=GRID_CLEAR, soft=28)  # a long fade, so no ring shows
    rgb = np.zeros(alpha.shape + (3,), np.float32)
    return Image.fromarray(np.dstack([rgb, alpha[..., None] * 255]).astype(np.uint8), "RGBA")


def dissolve(fade, seed: int, scale: float = 9.0):
    """0..1 mask that follows `fade` (0..1) in patches instead of turning see-through: where fade is 0.5 about half
    the pixels are solid and half are clear, like rock and grass breaking up into the ground around them."""
    from terrainart.noise import fbm
    h, w = fade.shape
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    threshold = 0.5 + 0.38 * fbm(xx, yy, seed, scale=scale)  # 0.12..0.88: the ends stay clear and solid
    return np.clip((fade - threshold) / 0.08 + 0.5, 0, 1)


def dissolve_edges(img: Image.Image, width: float = 12.0, seed: int = 0) -> Image.Image:
    """The object's outer `width` px break up in patches (realistic features that fade into the ground around them);
    the inside stays solid and nothing grows outside the original outline."""
    a = np.asarray(img.getchannel("A"), np.float32)
    depth = ndimage.distance_transform_edt(a > 24)
    mask = dissolve(np.clip(depth / width, 0, 1), seed=seed, scale=6.0)
    out = img.copy()
    out.putalpha(Image.fromarray(np.clip(a * mask, 0, 255).astype(np.uint8)))
    return out


def _textured() -> bool:
    from terrainart import sets
    return sets.active().textures


def soft_hill(name: str) -> Image.Image:
    """The approved mound, its lower part faded into the ground, over a dome lit from the top left."""
    size = TILE
    mound = _place_mound(name)
    a = np.asarray(mound.getchannel("A"), np.float32)
    x0, y0, x1, y1 = mound.getchannel("A").getbbox()
    yy, xx = np.mgrid[0:size[1], 0:size[0]].astype(np.float32)
    mh, mw = y1 - y0, x1 - x0
    fade = np.clip((y1 - yy) / (mh * MOUND_FADE), 0, 1) ** 1.1
    side = np.clip(1 - (np.abs(xx - (x0 + x1) / 2) / (mw / 2)) ** 4, 0, 1)
    keep = inside(size, clear=GRID_CLEAR, soft=18)  # the sides melt away before the hex edge, never cut along it
    a = ndimage.gaussian_filter(a, 1.2)             # a slightly feathered outline, like the design's soft mounds
    out = Image.new("RGBA", size)
    if _textured():
        # Realistic: no dark dome (on snow it reads as grey fog) and no see-through skirt; the foot breaks up
        # into the ground in patches. The painted mound carries its own light and shade.
        fade = np.clip((y1 - yy) / (mh * MOUND_FADE_TEXTURED), 0, 1)
        mask = dissolve(np.clip(fade * side * keep * 1.15, 0, 1), seed=sum(map(ord, name)))
        mound.putalpha(Image.fromarray(np.clip(a * mask, 0, 255).astype(np.uint8)))
        out.alpha_composite(mound)
        return out
    mound.putalpha(Image.fromarray(np.clip(a * np.maximum(fade * side, 0) * keep, 0, 255).astype(np.uint8)))
    out.alpha_composite(hill_shade(size))
    out.alpha_composite(mound)
    return out


FILL_EDGES = ("Top", "TopLeft", "TopRight")
FILL_KINDS = {"Forest": (("ForestG", 0.5), ("ForestT", 0.5)),  # suits forests on grass and on tundra alike
              "Jungle": (("Jungle", 1.0),)}


def tree_fill(kind: str, direction: str, seed: int = 3, size=FOREST_SIZE) -> Image.Image:
    """Trees standing on one of this tile's upper edges, for an edge image `Trees-<kind>-<kind>-<direction>`: drawn
    when the neighbour there is a forest too, so two forest hexes join into one wood instead of two clumps.

    Only the upper edges: the lower tile draws the trees of each shared edge, behind its own trees and in front of
    the upper tile's, which is the right order; anything on a lower edge would be cut off by the tile below."""
    from terrainart.geometry import edge_corners
    names, weights = zip(*FILL_KINDS[kind])
    rng = np.random.default_rng(seed + FILL_EDGES.index(direction) * 101 + len(kind))
    top = size[1] - TILE[1]
    (ax, ay), (bx, by) = edge_corners(direction)
    ex, ey = bx - ax, by - ay
    nx, ny = -ey, ex
    if nx * (TILE[0] / 2 - ax) + ny * (TILE[1] / 2 - ay) < 0:
        nx, ny = -nx, -ny
    norm = (nx * nx + ny * ny) ** 0.5
    nx, ny = nx / norm, ny / norm
    ok = tree_room(size, lean=40.0)
    trees = []
    single = _textured() and kind == "Forest" and tree_pool("ForestG")  # Realistic: single trees, as in the groves
    count = 7 if single else 5
    for t in np.linspace(0.08 if single else 0.12, 0.92 if single else 0.88, count) + rng.normal(0, 0.03, count):
        inward = rng.uniform(2, 12) if direction == "Top" else rng.uniform(-4, 10)  # straddle the edge
        x, y = ax + t * ex + inward * nx, ay + t * ey + inward * ny + top
        name = rng.choice(names, p=np.array(weights) / sum(weights))
        width = int(TILE[0] * (rng.uniform(0.22, 0.32) if single else rng.uniform(0.30, 0.40)))
        bright, flip = rng.uniform(0.92, 1.0), bool(rng.random() < 0.5)
        for _ in range(4):
            tree = _pick_single(name, rng, width, flip, bright) if single else _tree(name, width, flip, bright)
            x0, y0 = int(round(x - tree.width / 2)), int(round(y - tree.height))
            if _fits(tree, x0, y0, ok):
                trees.append((y, tree, x0, y0))
                break
            width = int(width * 0.85)
    layer = Image.new("RGBA", size)
    for _, tree, x0, y0 in sorted(trees, key=lambda t: t[0]):
        layer.alpha_composite(tree, (x0, y0))
    out = Image.new("RGBA", size)
    out.alpha_composite(_shadow(np.asarray(layer.getchannel("A"), np.float32) / 255, size))
    out.alpha_composite(layer)
    return out


def tree_fill_files() -> dict:
    """{"Trees-Forest-Forest-Top": image, ...}: edge images for the upper edges between two forest (or jungle) hexes."""
    if not all((work_dir() / f"cut-{n}.png").exists() for kind in FILL_KINDS.values() for n, _ in kind):
        return {}
    return {f"Trees-{k}-{k}-{d}": tree_fill(k, d) for k in FILL_KINDS for d in FILL_EDGES}


def relief_files() -> dict:
    """{image name: image} for every hill and forest image this module makes (variants numbered from 2)."""
    files = {}
    for name in HILLS:
        if (work_dir() / f"{name}.png").exists():
            files[name] = soft_hill(name)
    for image in FORESTS:
        if not all((work_dir() / f"cut-{n}.png").exists() for n, _ in FORESTS[image][0]):
            continue
        for v in range(VARIANTS):
            suffix = "" if v == 0 else str(v + 1)
            files[image + suffix] = dense_forest(image, seed=11 + 7 * v)
            files[image + ON_HILL + suffix] = dense_forest(image, seed=101 + 7 * v, on_hill=True)
    return files

"""Small ground details for textured sets (Realistic): the mock-up dots open land with shrubs, rocks, flower clumps
and dry tufts. Codex paints one sheet of them on magenta; this module cuts them apart (trees.cut_tree) and scatters a
few into each ground tile, away from the hex edges so neighbour blends never cut one in half."""
from functools import lru_cache
from pathlib import Path

import numpy as np
from PIL import Image

COLS, ROWS = 6, 4
SHEET = "scatter.png"
# sheet cells; shrubs 1, 2, 4, 5 and the thorny bush 20 have reddish stems that read as purple spots at map size
KINDS = {"shrub": [0, 3], "rock": range(6, 12), "flowers": range(12, 18), "dry": [18, 19, 21, 22, 23]}

# terrain -> ((kind, weight), ...), items per tile (min, max)
MIX = {  # the mock-up: mostly green shrubs and flowers, few rocks; a clean desert; owner 2026-12-16: fewer
    "Grassland": ((("shrub", 0.5), ("flowers", 0.4), ("rock", 0.1)), (2, 4)),
    "Plains": ((("shrub", 0.5), ("dry", 0.4), ("rock", 0.1)), (2, 4)),
    "Desert": ((("dry", 1.0),), (0, 2)),
    "Tundra": ((("rock", 0.4), ("dry", 0.3), ("shrub", 0.3)), (1, 3)),
    "Snow": ((("rock", 1.0),), (0, 1)),  # a single rock dot on every tile read as a grid
}
# kind -> item width as a fraction of the tile (min, max): the mock-up's shrubs are a tenth to a sixth of a hex
SIZES = {"shrub": (0.11, 0.17), "rock": (0.08, 0.14), "flowers": (0.12, 0.18), "dry": (0.10, 0.16)}
EDGE_CLEAR = 20.0  # px from the hex edge kept free, so the grid and most neighbour blends stay clear

PROMPT = """Use your image generation tool to create ONE image and save it in the current working directory as scatter.png (copy it there if your tool saves elsewhere). Do not create or modify any other files.

It is a sheet of 24 separate small ground details for a realistic hex map, landscape 1536x1024, an even grid of 6 columns and 4 rows (cells 256 x 256 px).
Row 1: six different small green bushes and shrubs (round, low, irregular, natural greens).
Row 2: six different grey granite rocks and boulder groups (single boulders, two or three stones together, one flat slab).
Row 3: six different low clumps of wildflowers in grass (purple, white, yellow, mixed) and plain green grass tufts.
Row 4: six different dry details: dry yellow grass tufts, a dry thorny shrub, small tan sandstone stones.
Seen from a high aircraft at 35-45 degrees, exactly like the small shrubs, rocks and flowers dotted over the grass in the attached reference picture: the same photographic style, natural daylight from the upper left, true-to-life colours, slightly muted.
Each item stands alone, centred in its cell, filling about 55% of the cell, with clear space all around: no item touches another item or the cell border.
Background: flat pure magenta #FF00FF everywhere, also in every gap between leaves and stones. NO ground patch under the items, NO cast shadow on the ground, NO grid lines, NO text or labels.
"""


def process_sheet(sheet_path: Path, out_dir: Path) -> list:
    """Cut every item into <out_dir>/scatter-<kind>-<n>.png; returns the written paths."""
    from terrainart.trees import cells, cut_tree
    out_dir = Path(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    parts = cells(Image.open(sheet_path), COLS, ROWS)
    written = []
    for kind, idx in KINDS.items():
        n = 0
        for i in idx:
            item = cut_tree(parts[i])
            if item is None:
                continue
            path = out_dir / f"scatter-{kind}-{n}.png"
            item.save(path)
            written.append(path)
            n += 1
    return written


def item_files(folder: Path, kind: str) -> list:
    return sorted(Path(folder).glob(f"scatter-{kind}-*.png"))


@lru_cache(maxsize=None)
def _item(path: str) -> Image.Image:
    return Image.open(path).convert("RGBA")


SHADOW = (3, 2)       # (right, down) px: a small soft shadow to the lower right, like the light from the upper left
SHADOW_ALPHA = 0.35


def scatter_layer(terrain: str, seed: int, folder: Path = None, size=None):
    """RGBA layer of a few details for one ground tile, or None when the terrain gets none (or none are cut).
    Items keep EDGE_CLEAR px from the hex edges; back items are drawn first."""
    from scipy import ndimage
    from terrainart.geometry import TILE
    from terrainart.relief import hex_distances
    if terrain not in MIX:
        return None
    size = size or TILE
    k = max(1, round(size[0] / TILE[0]))  # distances stay in 1x tile pixels on a k x grid
    shadow_shift = (SHADOW[0] * k, SHADOW[1] * k)
    if folder is None:
        from terrainart import sets
        folder = sets.active().work / "scatter"
    kinds, count = MIX[terrain]
    pools = {k: item_files(folder, k) for k, _ in kinds}
    kinds = [(k, w) for k, w in kinds if pools[k]]
    if not kinds:
        return None
    names, weights = zip(*kinds)
    rng = np.random.default_rng(seed)
    dist = np.minimum.reduce(hex_distances(TILE, k))
    placed, taken = [], []
    for _ in range(int(rng.integers(count[0], count[1] + 1))):
        kind = names[rng.choice(len(names), p=np.array(weights) / sum(weights))]
        src = _item(str(pools[kind][rng.integers(len(pools[kind]))]))
        w = max(4, int(size[0] * rng.uniform(*SIZES[kind])))
        h = max(3, round(src.height * w / src.width))
        for _try in range(30):
            cx, cy = rng.uniform(0, size[0]), rng.uniform(0, size[1])
            x0, y0 = int(cx - w / 2), int(cy - h / 2)
            if x0 < 0 or y0 < 0 or x0 + w + shadow_shift[0] >= size[0] or y0 + h + shadow_shift[1] >= size[1]:
                continue
            if dist[y0:y0 + h + shadow_shift[1], x0:x0 + w + shadow_shift[0]].min() < EDGE_CLEAR:
                continue
            if any(abs(cx - tx) < (w + tw) / 2 and abs(cy - ty) < (h + th) / 2 for tx, ty, tw, th in taken):
                continue
            img = src.resize((w, h), Image.LANCZOS)
            if rng.random() < 0.5:
                img = img.transpose(Image.FLIP_LEFT_RIGHT)
            placed.append((cy + h / 2, img, x0, y0))
            taken.append((cx, cy, w, h))
            break
    layer = Image.new("RGBA", size)
    shadow = np.zeros((size[1], size[0]), np.float32)
    for _, img, x0, y0 in placed:
        a = np.asarray(img.getchannel("A"), np.float32) / 255
        sy, sx = y0 + shadow_shift[1], x0 + shadow_shift[0]
        shadow[sy:sy + a.shape[0], sx:sx + a.shape[1]] += a
    shadow = np.clip(ndimage.gaussian_filter(shadow, 1.5 * k), 0, 1) * SHADOW_ALPHA
    shade = np.zeros((size[1], size[0], 4), np.uint8)
    shade[..., :3] = (20, 26, 12)
    shade[..., 3] = (shadow * 255 * (dist >= EDGE_CLEAR)).astype(np.uint8)
    layer.alpha_composite(Image.fromarray(shade, "RGBA"))
    for _, img, x0, y0 in sorted(placed, key=lambda p: p[0]):
        layer.alpha_composite(img, (x0, y0))
    return layer

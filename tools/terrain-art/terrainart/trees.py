"""Single trees for textured sets (Realistic): Codex paints one sheet of separate trees on magenta, this module cuts
them apart, and relief.py scatters them into loose groves with grass showing between them, like the approved
mock-up, instead of packing copies of one five-tree cut-out into the hex."""
from pathlib import Path

import numpy as np
from PIL import Image
from scipy import ndimage

COLS, ROWS = 6, 3
SHEET = "trees.png"
# sheet cells, left to right then top to bottom; cells 3 and 9 are chestnuts in bloom, whose cream candles read as
# pink speckle at map size, so they are left out
KINDS = {"broadleaf": [i for i in range(0, 12) if i not in (3, 9)], "conifer": range(12, 18)}
MIN_SHARE = 0.02  # a cell whose tree covers less than this share of it is treated as empty

PROMPT = """Use your image generation tool to create ONE image and save it in the current working directory as trees.png (copy it there if your tool saves elsewhere). Do not create or modify any other files.

It is a sheet of 18 separate single trees for a realistic hex map, landscape 1536x1024, laid out as an even grid of 6 columns and 3 rows (cells about 256 x 341 px).
Rows 1 and 2: twelve different broadleaf deciduous trees (oak, beech, maple, chestnut, ash, lime): irregular natural crowns, varied sizes and shapes (some tall, some low and wide, two young small ones), varied natural greens from dark to fresh, a short visible trunk on most.
Row 3: six different conifers (spruce, pine, fir), varied heights, dark natural green.
Seen from a high aircraft at 35-45 degrees, exactly like the trees in the attached reference picture: the same photographic style, the same scale relation and detail, natural daylight from the upper left, true-to-life colours, slightly muted, not saturated or glowing.
Each tree stands alone, centred in its cell, filling about 70% of the cell height, with clear space all around: no tree touches another tree or the cell border.
Background: flat pure magenta #FF00FF everywhere, also in every gap between leaves and branches. NO ground, NO grass, NO cast shadow on the ground, NO grid lines, NO text or labels.
"""


def cells(sheet: Image.Image, cols: int = COLS, rows: int = ROWS) -> list:
    """The grid cells, left to right then top to bottom, as RGBA images of exactly the cell bounds."""
    sheet = sheet.convert("RGBA")
    w, h = sheet.size
    out = []
    for r in range(rows):
        for c in range(cols):
            box = (round(c * w / cols), round(r * h / rows), round((c + 1) * w / cols), round((r + 1) * h / rows))
            out.append(sheet.crop(box))
    return out


def cut_tree(cell: Image.Image):
    """One tree out of its magenta cell: keyed, only the largest connected piece kept (strays from neighbours go),
    cropped to its bounds. None if the cell is empty."""
    from unitart.imageops import key_magenta
    keyed = key_magenta(cell.convert("RGBA"))
    a = np.asarray(keyed.getchannel("A")) > 24
    if a.mean() < MIN_SHARE:
        return None
    labels, n = ndimage.label(ndimage.binary_dilation(a, iterations=3))  # leaves a few px apart are one tree
    sizes = ndimage.sum(a, labels, range(1, n + 1))
    keep = labels == (int(np.argmax(sizes)) + 1)
    arr = np.asarray(keyed).copy()
    arr[..., 3] = np.where(keep, arr[..., 3], 0)
    arr = unpink(arr)
    img = Image.fromarray(arr, "RGBA")
    return img.crop(img.getchannel("A").getbbox())


PINK_CLEAR = 50  # min(r, b) - g above this: magenta seen through the leaves, cleared; below: a mixed edge, despilled


def unpink(arr: np.ndarray, clear=PINK_CLEAR) -> np.ndarray:
    """Natural objects have no pink: clear strongly magenta pixels (above `clear`; None keeps them all), pull the
    magenta out of mixed edges (trunks, where blue is below green, and pale blossoms are left alone)."""
    rgb = arr[..., :3].astype(np.int32)
    m = np.minimum(rgb[..., 0], rgb[..., 2]) - rgb[..., 1]
    out = arr.copy()
    mixed = m > 0
    out[..., 0] = np.where(mixed, rgb[..., 0] - m, rgb[..., 0])
    out[..., 2] = np.where(mixed, rgb[..., 2] - m, rgb[..., 2])
    if clear is not None:
        out[..., 3] = np.where(m > clear, 0, arr[..., 3])
    return out


def process_sheet(sheet_path: Path, out_dir: Path) -> list:
    """Cut every tree of the sheet into <out_dir>/tree-<kind>-<n>.png; returns the written paths."""
    out_dir = Path(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    parts = cells(Image.open(sheet_path))
    written = []
    for kind, idx in KINDS.items():
        n = 0
        for i in idx:
            tree = cut_tree(parts[i])
            if tree is None:
                continue
            path = out_dir / f"tree-{kind}-{n}.png"
            tree.save(path)
            written.append(path)
            n += 1
    return written


def tree_files(folder: Path, kind: str) -> list:
    return sorted(Path(folder).glob(f"tree-{kind}-*.png"))

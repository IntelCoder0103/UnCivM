"""Cut a Codex sheet (pieces on flat magenta) into separate transparent pieces."""
from dataclasses import dataclass, field

import numpy as np
from PIL import Image
from scipy import ndimage

KEY = np.array((255, 0, 255), float)
KEY_DISTANCE = 90      # colour distance from magenta below which a pixel is background
SOFT = 40              # pixels this much further away still fade in, so edges aren't fringed
MIN_BLOB = 64          # blobs smaller than this many pixels are noise


@dataclass
class CutResult:
    pieces: dict = field(default_factory=dict)
    missing: list = field(default_factory=list)
    stray: list = field(default_factory=list)


UNMIX_HUE = 40          # |red - blue| below this, with green well under both, reads as magenta mixed with dark


def key_out(img: Image.Image) -> np.ndarray:
    """RGBA array with magenta made transparent (soft edge), the magenta spill removed from edge pixels, and
    shadows painted over the magenta (magenta mixed with black: red == blue, little green) made see-through black"""
    a = np.asarray(img.convert("RGBA"), float)
    rgb = a[..., :3].copy()
    r, g, b = rgb[..., 0], rgb[..., 1], rgb[..., 2]
    m = np.clip((np.minimum(r, b) - g) / 255, 0, 1) * (np.abs(r - b) < UNMIX_HUE)  # how much of the pixel is magenta
    shadow = (m > 0.05) & (np.maximum(r, b) < 235)  # darker than pure magenta: a shadow (or soft edge) over it
    base_alpha = np.where(shadow, 1 - m, 1.0)
    unmixed = (rgb - m[..., None] * KEY) / np.maximum(1 - m[..., None], 1e-3)
    rgb = np.where(shadow[..., None], np.clip(unmixed, 0, 255), rgb)
    a = np.dstack([rgb, a[..., 3] * base_alpha])
    dist = np.linalg.norm(rgb - KEY, axis=-1)
    alpha = np.where(shadow, a[..., 3] / 255, np.clip((dist - KEY_DISTANCE) / SOFT, 0, 1) * (a[..., 3] / 255))
    # de-spill: magenta raises red and blue above green; pull them down to green where the pixel is part-keyed
    spill = np.clip(1 - alpha, 0, 1)[..., None]
    g = rgb[..., 1:2]
    fixed = rgb.copy()
    fixed[..., 0:1] = rgb[..., 0:1] - spill * np.maximum(0, rgb[..., 0:1] - g)
    fixed[..., 2:3] = rgb[..., 2:3] - spill * np.maximum(0, rgb[..., 2:3] - g)
    return np.dstack([fixed, alpha * 255])


def cut_sheet(sheet: Image.Image, boxes: dict) -> CutResult:
    rgba = key_out(sheet)
    solid = rgba[..., 3] > 127
    labels, count = ndimage.label(solid, structure=np.ones((3, 3)))
    slices = ndimage.find_objects(labels)
    sizes = ndimage.sum(solid, labels, range(1, count + 1))

    owner = {}  # blob index -> box name
    result = CutResult()
    for i, sl in enumerate(slices):
        if sl is None or sizes[i] < MIN_BLOB:
            continue
        y0, y1, x0, x1 = sl[0].start, sl[0].stop, sl[1].start, sl[1].stop
        best, best_overlap = None, 0
        for name, (bx, by, bw, bh) in boxes.items():
            ox = max(0, min(x1, bx + bw) - max(x0, bx))
            oy = max(0, min(y1, by + bh) - max(y0, by))
            if ox * oy > best_overlap:
                best, best_overlap = name, ox * oy
        if best is None:
            result.stray.append((x0, y0, x1 - x0, y1 - y0))
        else:
            owner[i + 1] = best

    for name in boxes:
        ids = [i for i, n in owner.items() if n == name]
        if not ids:
            result.missing.append(name)
            continue
        mask = np.isin(labels, ids)
        ys, xs = np.nonzero(mask)
        y0, y1, x0, x1 = ys.min(), ys.max() + 1, xs.min(), xs.max() + 1
        piece = rgba[y0:y1, x0:x1].copy()
        # keep soft edge pixels of this piece, drop other blobs that reach into its bounding box
        near = ndimage.binary_dilation(mask[y0:y1, x0:x1], iterations=2)
        piece[..., 3] *= near
        result.pieces[name] = Image.fromarray(np.round(piece).astype(np.uint8), "RGBA")
    return result

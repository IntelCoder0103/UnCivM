"""A brushed metal surface on the buttons' face, their border, colour and shape unchanged.

Owner 2026-12-09: "just improve surface on the button? keep its border, color, style, but improve it by adding
scratches or minor texturs or highlight", then picked the brushed surface taken from a real metal photo (canvas S12,
"Brushed (Metal011)"). The photo only gives light and dark detail (materials/surface/brushed.png, see its README);
the button keeps its own colour. The detail repeats every TILE art px, so the game tiles the button's middle
(BandedButtonDrawable, skin key "band") instead of stretching it: a piece is the left end, one band tile and the
right end, the surface running on across all three.

The world screen's top bar gets it too (owner: "remove borders on topbar (only bottom keep), and add such surface on
it"): its pieces lose the metal along the top and the sides and keep the bottom band straight across. Its sand
carries the grain of light wood (owner: "for top bar let's use light wood (wood095)", after "but textures looks
repeating", "or use this"): the whole photo in one tile 320 art px wide (160 on screen), which the game tiles at
its own width (skin key bandCrop).

The buttons are now Codex-painted plates in the relief icons' cast metal, every state its own image (owner: "materials
i want is like this, what you did for icons", "generate with codex", "redesign buttons again with similar way -
various metals", "all art work, use codex"), used as painted; seamless() only blends the middle so it repeats.
"""
import math
from pathlib import Path

import numpy as np
from PIL import Image
from scipy import ndimage
from scipy.ndimage import gaussian_filter

from .frames import FANTASY_PIECE, MATERIALS, MATERIALS_DIR, _STATE_FNS, compose, frame_margins

HEIGHT = 100       # Minimal's button height (50 on screen), so buttons keep their size
CAP = 51           # each end: with the two see-through columns the frame is 104 art px, Minimal's 52 on screen
TILE = 160         # one band tile (80 on screen)
DETAIL_DIR = MATERIALS_DIR / "surface"
DETAIL_SCALE = 32  # the detail images store 128 + 32 x the detail (in standard deviations)
DETAILS = {}       # each kind's detail image; others: brushed, the bars: wood
# Codex art used as painted, in its own states: only its middle made to repeat (seamless)
SEAM = 24          # columns blended so a painted middle repeats and meets its right end
AMOUNT = 0.055     # brightness swing of one standard deviation of detail
SHEEN = 0.16       # the soft light across the top of the face
CALM = 0.45        # how much quieter the surface is behind the label (the middle rows)
INSET = 8          # the face starts ~10 px inside the outline (border and bevel); never closer than this
BAR_KINDS = ("topbar", "topbar_top", "topbar_bottom")
FANTASY_GAP = 80   # see-through columns of a fantasy plate's frame (gap())
BAR_CAP = 1        # the bar's ends: one column each, the bar has no sides any more
BAR_TILE = 320     # one wood tile (160 on screen): the whole photo, at the scale of the preview the owner chose
BAR_HEIGHT = 64    # the wood detail's rows: the tallest bar piece (topbar); the shorter ones take its top rows
WOOD_AMOUNT = 0.05 # brightness swing of one standard deviation of wood grain


def make_detail(colour: Path, roughness: Path, x0: int = 600, y0: int = 300, width: int = 360) -> Image.Image:
    """The detail tile from a seamless metal photo's colour and roughness maps (ambientCG's 1K JPGs): a crop of
    `width` source px whose last columns fade into the ones before its start, so it repeats; its scratches come
    from the roughness (shiny is lighter), its smudges from the colour; resized to TILE x HEIGHT"""
    def lum(path):
        return np.asarray(Image.open(path).convert("L"), float) / 255

    def norm(a):
        a = a - a.mean()
        return a / (a.std() + 1e-9)

    height, overlap = round(width * HEIGHT / TILE), width // 5

    def strip(img):
        src = img[y0:y0 + height, x0 - overlap:x0 + width]
        out = src[:, overlap:].copy()
        t = np.linspace(0, 1, overlap)[None, :]
        out[:, -overlap:] = src[:, width:] * (1 - t) + src[:, :overlap] * t
        return out

    r, c = strip(lum(roughness)), strip(lum(colour))
    scratches = norm(r - gaussian_filter(r, 12, mode="wrap"))
    smudges = norm(gaussian_filter(c, 2, mode="wrap") - gaussian_filter(c, 40, mode="wrap"))
    d = norm(-0.7 * scratches + 0.8 * smudges)
    d = np.asarray(Image.fromarray(np.float32(d)).resize((TILE, HEIGHT), Image.LANCZOS), float)
    d = norm(d)
    return Image.fromarray(np.clip(np.round(128 + DETAIL_SCALE * d), 0, 255).astype(np.uint8), "L")


def make_wood_detail(colour: Path, top: float = 0.6, fine: float = 2.0, coarse: float = 40,
                     squeeze: float = 3.0) -> Image.Image:
    """The bar's wood tile from a seamless wood photo's colour map (ambientCG's 1K JPG): turned so the grain runs
    sideways, the grain between `fine` and `coarse` photo px, the whole photo resized to BAR_TILE wide and `squeeze`
    times flatter (owner's preview: long straight streaks, not round rings), BAR_HEIGHT rows from `top` (a share of
    its height; 0.6: the straightest grain of Wood095, its upper part is wavy figure). The photo repeats by itself, so
    the tile needs no fade"""
    img = np.asarray(Image.open(colour).convert("L"), float) / 255
    if np.abs(np.diff(img, axis=1)).mean() > np.abs(np.diff(img, axis=0)).mean():  # grain runs up and down
        img = img.T.copy()
    img = gaussian_filter(img, fine, mode="wrap") - gaussian_filter(img, coarse, mode="wrap")
    img = np.asarray(Image.fromarray(np.float32(img)).resize((BAR_TILE, round(BAR_TILE / squeeze)), Image.LANCZOS), float)
    start = round(top * img.shape[0])
    d = np.roll(img, -start, axis=0)[:BAR_HEIGHT]
    d = (d - d.mean()) / (d.std() + 1e-9)
    return Image.fromarray(np.clip(np.round(128 + DETAIL_SCALE * d), 0, 255).astype(np.uint8), "L")


def seamless(img: Image.Image, cap: int = CAP, tile: int = TILE) -> Image.Image:
    """A painted piece (left end, `tile` columns, right end) whose middle repeats: the band's last SEAM columns fade
    into the columns before its start, and the right end's first SEAM columns fade in from the band's start, so tile
    after tile and the right end all continue the band. The left end and the rest stay as painted"""
    a = np.asarray(img.convert("RGBA"), float).copy()
    src = a.copy()
    t = np.linspace(0, 1, SEAM + 2)[1:-1][None, :, None]
    end = cap + tile
    a[:, end - SEAM:end] = src[:, end - SEAM:end] * (1 - t) + src[:, cap - SEAM:cap] * t
    a[:, end:end + SEAM] = src[:, cap:cap + SEAM] * (1 - t) + src[:, end:end + SEAM] * t
    return Image.fromarray(np.round(a).astype(np.uint8), "RGBA")


def cast_kind(metal: str) -> str:
    """The material of buttons painted in cast `metal` (frames.CAST_METALS)"""
    return f"cast_{metal}"


def painted(kind: str) -> bool:
    """Codex art used as painted, every state its own image"""
    return kind.startswith(("cast_", "fantasy_"))


def detail_name(kind: str) -> str:
    """The detail image `kind` carries"""
    return "wood" if kind in BAR_KINDS else DETAILS.get(kind, "brushed")


def load_detail(name: str = "brushed") -> np.ndarray:
    """Detail image `name` (rows x one tile), in standard deviations around 0"""
    return (np.asarray(Image.open(DETAIL_DIR / f"{name}.png").convert("L"), float) - 128) / DETAIL_SCALE


def _face_rows(a: np.ndarray) -> tuple:
    """(top, bottom) rows of the face along the middle column: outwards from the middle row until the colour jumps
    (the inner bevel line)"""
    c = a[:, a.shape[1] // 2, :3].mean(-1)
    top = bottom = a.shape[0] // 2
    while top > 0 and abs(c[top - 1] - c[top]) < 9:
        top -= 1
    while bottom < len(c) - 1 and abs(c[bottom + 1] - c[bottom]) < 9:
        bottom += 1
    return top, bottom


def face_mask(img: Image.Image) -> np.ndarray:
    """0..1 per pixel: the flat face inside the inner bevel line. Face rows only, pixels close to their row's middle
    colour and joined to the middle, pulled in by 1 px, so no pixel of the border or bevel ever changes"""
    a = np.asarray(img.convert("RGBA"), float)
    top, bottom = _face_rows(a)
    middle = a[:, a.shape[1] // 2, :3]
    close = (np.abs(a[..., :3] - middle[:, None, :]).max(-1) < 16) & (a[..., 3] > 250)
    close[:top + 1] = False
    close[bottom:] = False
    # and well inside the outline: on steel the chamfers' bevel is close to the face colour
    close &= ndimage.distance_transform_edt(a[..., 3] > 0) >= INSET
    labels, _ = ndimage.label(close)
    keep = labels == labels[a.shape[0] // 2, a.shape[1] // 2]
    keep = ndimage.binary_erosion(keep, iterations=1)
    return gaussian_filter(keep.astype(float), .5) * keep


def _sheen(mask: np.ndarray) -> np.ndarray:
    """Soft light across the top of the face: brightest under the top bevel, gone by the middle"""
    rows = np.where(mask.max(1) > .5)[0]
    top, bottom = rows.min(), rows.max()
    y = (np.arange(mask.shape[0]) - top) / max(1, bottom - top)
    return (np.clip(1 - y / .45, 0, 1) ** 2)[:, None]


def dress(img: Image.Image, detail: np.ndarray | None = None) -> Image.Image:
    """`img` with the surface on its face; the surface starts at column 0 and repeats every TILE columns"""
    d = load_detail() if detail is None else detail
    a = np.asarray(img.convert("RGBA"), float).copy()
    m = face_mask(img)
    reps = math.ceil(a.shape[1] / d.shape[1]) + 1
    tiled = np.tile(d, (math.ceil(a.shape[0] / d.shape[0]), reps))[:a.shape[0], :a.shape[1]]
    y = np.arange(a.shape[0])[:, None] / a.shape[0]
    calm = 1 - CALM * np.exp(-((y - .5) / .16) ** 2)
    rgb = a[..., :3]
    new = rgb * (1 + AMOUNT * tiled * calm)[..., None]
    new = new + (255 - new) * (_sheen(m) * SHEEN)[..., None]
    a[..., :3] = rgb * (1 - m[..., None]) + np.clip(new, 0, 255) * m[..., None]
    return Image.fromarray(np.round(a).astype(np.uint8), "RGBA")


def cap(kind: str) -> int:
    """Width of each end of `kind`'s frame, in art px (a fantasy plate's: its ornamented end, never stretched)"""
    if kind.startswith("fantasy_"):
        return frame_margins(kind)[0]
    return BAR_CAP if kind in BAR_KINDS else CAP


def gap(kind: str) -> int:
    """See-through columns between a frame's ends (the game draws the band there): a fantasy plate's leave room for
    the padding that keeps its label clear of the ornamented ends (a nine-patch's padding must fit inside it)"""
    return FANTASY_GAP if kind.startswith("fantasy_") else 2


def tile(kind: str) -> int:
    """Width of `kind`'s band tile, in art px (a fantasy plate's: its whole painted middle, not resampled)"""
    if kind.startswith("fantasy_"):
        return round(FANTASY_PIECE[0] * MATERIALS[kind].scale) - 2 * cap(kind)
    return BAR_TILE if kind in BAR_KINDS else TILE


def bar_sand_rows(a: np.ndarray) -> int:
    """How many rows from the top of a bar piece (row-uniform, as _bar makes it) are sand: down to where the bottom
    metal band starts (all of them for the stats row, which has none)"""
    col = np.asarray(a, float)[:, a.shape[1] // 2, :3]
    sand = col[0]
    for row in range(len(col)):
        if np.abs(col[row] - sand).max() > 20:
            return row
    return len(col)


def _bar(kind: str, width: int, height: int) -> Image.Image:
    """Today's bar piece with only its bottom metal band: every column takes the middle column's colours (no sides,
    no cut corners), and the metal rows above the sand take the sand's colour"""
    a = np.asarray(compose(kind, (width, height), "normal"), float).copy()
    col = a[:, width // 2].copy()
    # the sand is the flat fill: the longest run of rows of one colour (the metal band's bevel rows are light too)
    same = np.r_[False, np.abs(np.diff(col[:, :3], axis=0)).max(-1) < 3]
    best, start, run_start = 0, 0, 0
    for row in range(len(col)):
        if not same[row]:
            run_start = row
        if row - run_start + 1 > best:
            best, start = row - run_start + 1, run_start
    col[:start] = col[start]
    col[:, 3] = 255
    a[:] = col[:, None, :]
    return Image.fromarray(np.round(a).astype(np.uint8), "RGBA")


def _dress_bar(img: Image.Image) -> Image.Image:
    """The bar's sand with the wood grain, the bottom metal untouched; no sheen, the text sits all over it"""
    d = load_detail("wood")
    a = np.asarray(img.convert("RGBA"), float).copy()
    sand = bar_sand_rows(a)
    reps = math.ceil(a.shape[1] / d.shape[1]) + 1
    tiled = np.tile(d, (math.ceil(a.shape[0] / d.shape[0]), reps))[:sand, :a.shape[1]]
    a[:sand, :, :3] = np.clip(a[:sand, :, :3] * (1 + WOOD_AMOUNT * tiled)[..., None], 0, 255)
    return Image.fromarray(np.round(a).astype(np.uint8), "RGBA")


def piece(kind: str, state: str, height: int = HEIGHT, dressed: bool = True) -> Image.Image:
    """Material `kind` in `state` with the surface: left end, one band tile, right end, `height` art px tall"""
    width = 2 * cap(kind) + tile(kind)
    if kind in BAR_KINDS:
        img = _bar(kind, width, height)
        img = _dress_bar(img) if dressed else img
    else:
        if painted(kind):  # Codex painted each state: no surface or state effects added
            return seamless(compose(kind, (width, height), state), cap(kind), tile(kind))
        img = compose(kind, (width, height), "normal")
        if dressed:
            img = dress(img, load_detail(detail_name(kind)))
    return img if state == "normal" else _STATE_FNS[state](img, frame_margins(kind))


def split(img: Image.Image, cap: int = CAP, tile: int = TILE, gap: int = 2) -> tuple[Image.Image, Image.Image]:
    """(frame, band) of a piece: the frame is the left end, `gap` see-through columns and the right end; the band is
    the `tile` columns right after the left end. The surface repeats every `tile`, so tiles and ends join"""
    a = np.asarray(img.convert("RGBA"))
    w = a.shape[1]
    if w != 2 * cap + tile:
        raise ValueError(f"piece {w} px wide: want two ends and one band tile, {2 * cap + tile}")
    frame = np.zeros((a.shape[0], 2 * cap + gap, 4), np.uint8)
    frame[:, :cap] = a[:, :cap]
    frame[:, cap + gap:] = a[:, cap + tile:]
    return Image.fromarray(frame, "RGBA"), Image.fromarray(a[:, cap:cap + tile].copy(), "RGBA")


def stretch(kind: str, height: int = HEIGHT) -> tuple:
    """The frame's nine-patch stretch margins: the two middle columns, and the border's own top and bottom rows (a
    bar's: none at the top, its metal band at the bottom)"""
    if kind in BAR_KINDS:
        plain = np.asarray(piece(kind, "normal", height, dressed=False))
        return BAR_CAP, 0, BAR_CAP, height - bar_sand_rows(plain)
    _, top, _, bottom = frame_margins(kind)
    return cap(kind), top, cap(kind), bottom


def face_colour(band: Image.Image, text: tuple) -> np.ndarray:
    """The band's colour a label must read on: of the solid pixels behind the label (the middle half of the rows),
    the 80th brightest percent for light text, the 20th for dark text, so it reads on most of the surface too"""
    a = np.asarray(band, float)
    h = a.shape[0]
    face = a[h // 4:3 * h // 4]
    pixels = face[face[..., 3] > 200][:, :3]
    lum = pixels @ np.array([0.299, 0.587, 0.114])
    light_text = float(np.asarray(text, float) @ np.array([0.299, 0.587, 0.114])) > 128
    q = np.percentile(lum, 80 if light_text else 20)
    return pixels[np.argmin(np.abs(lum - q))]

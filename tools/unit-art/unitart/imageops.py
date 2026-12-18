"""Pixel operations: background keying, sheet splitting, civ-colour masks, neutral recolouring."""
import colorsys

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

SLATE = (96, 104, 116)
BRONZE = (196, 160, 92)
BLUE_V, GOLD_V = 0.85, 0.95  # value of the reference team colours #2F5DD8 / #F2C14E


class SheetLayoutError(ValueError):
    """A generated sheet does not contain the expected separable units."""


FRINGE = 3  # px next to the background where anti-aliased magenta blends are un-mixed


SPILL = 6  # px from the background where pink glow is neutralised


def _magentaish(r: int, g: int, b: int) -> bool:
    return min(r, b) - g > 20 and abs(r - b) <= 90  # both red and blue well above green


def key_magenta(img: Image.Image) -> Image.Image:
    """Make the flat #FF00FF background transparent and un-mix anti-aliased magenta fringes.
    Only magenta connected to the sheet's border, enclosed gaps (a magenta-hue patch holding near-pure #FF00FF) and a
    thin fringe next to either are touched, so purple or mauve parts inside an object (grapes, dye pots) stay opaque."""
    img = img.convert("RGBA")
    px = img.load()
    w, h = img.size
    candidates = Image.new("L", img.size, 0)
    cp = candidates.load()
    pure = []  # near-#FF00FF pixels: background even when enclosed by the object (gaps between leaves)
    for y in range(h):
        for x in range(w):
            r, g, b, _ = px[x, y]
            if _magentaish(r, g, b):
                cp[x, y] = 255
                # near-pure, or shaded in a gap of a realistic painting (~190,10,165); dark purple paint (128,0,128) stays
                if (r >= 200 and b >= 200 and g <= 60) or (r >= 160 and b >= 140 and g <= 40):
                    pure.append((x, y))
    for x, y in [(x, 0) for x in range(w)] + [(x, h - 1) for x in range(w)] + \
                [(0, y) for y in range(h)] + [(w - 1, y) for y in range(h)]:
        if cp[x, y] == 255:
            ImageDraw.floodfill(candidates, (x, y), 128)  # background = magenta reachable from the border
    for y in range(h):  # glow on real material (green well up, ~211,106,151) is not gap: despilled below instead
        for x in range(w):
            if cp[x, y] == 255 and px[x, y][1] > 60:
                cp[x, y] = 200
    for x, y in pure:  # an enclosed gap: its whole connected magenta patch, shaded edges included (~120,20,80)
        if cp[x, y] == 255:
            ImageDraw.floodfill(candidates, (x, y), 64)
    gap = [(x, y) for y in range(h) for x in range(w) if cp[x, y] == 64]
    for x, y in gap:
        cp[x, y] = 128
    background = candidates.point(lambda v: 255 if v == 128 else 0)
    zone = background.filter(ImageFilter.MaxFilter(2 * FRINGE + 1)).load()
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[x, y]
            m = min(r, b) - g
            if not zone[x, y] or not _magentaish(r, g, b):
                continue
            t = 1 - m / 255  # estimated foreground coverage
            if t < 0.22:
                px[x, y] = (0, 0, 0, 0)
                continue
            # pixel = t * fg + (1 - t) * magenta  ->  solve for fg
            fr = max(0, min(255, round((r - (1 - t) * 255) / t)))
            fb = max(0, min(255, round((b - (1 - t) * 255) / t)))
            px[x, y] = (min(fr, g + 40), g, min(fb, g + 40), round(a * t))
    for x, y in pure + gap:  # solid background, not a blend: gone entirely (a shaded gap would otherwise stay half pink)
        px[x, y] = (0, 0, 0, 0)
    # despill: magenta glow the painter blurred onto rope or wood beside a gap (~211,106,151) loses its pink cast;
    # only near the background, so purple paint inside an object stays
    near = background.filter(ImageFilter.MaxFilter(2 * SPILL + 1)).load()
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[x, y]
            # near the background even a faint rose cast (~112,64,80) is spill: blue above green is rare in nature
            if a and near[x, y] and (_magentaish(r, g, b) or (min(r, b) - g > 6 and b > g)):
                m = min(r, b) - g
                px[x, y] = (r - m, g, b - m, a)
    return img


BIG_SHARE = 0.10  # a connected shape is a unit if it has >= 10 % of the largest shape's pixels
ATTACH_SHARE = 0.02  # small detached bits join a unit only within 2 % of the sheet width (arrow tips, oar ends)


def _components(solid: Image.Image) -> list:
    """8-connected shapes of a 0/255 mask: list of (pixel_indices, bbox)."""
    w, h = solid.size
    data = bytearray(solid.tobytes())
    shapes = []
    for start in range(w * h):
        if data[start] != 255:
            continue
        data[start] = 1
        stack, pixels = [start], []
        x0, y0, x1, y1 = w, h, 0, 0
        while stack:
            i = stack.pop()
            pixels.append(i)
            x, y = i % w, i // w
            x0, y0, x1, y1 = min(x0, x), min(y0, y), max(x1, x), max(y1, y)
            for dy in (-1, 0, 1):
                ny = y + dy
                if 0 <= ny < h:
                    for dx in (-1, 0, 1):
                        nx = x + dx
                        if 0 <= nx < w:
                            j = ny * w + nx
                            if data[j] == 255:
                                data[j] = 1
                                stack.append(j)
        shapes.append((pixels, (x0, y0, x1 + 1, y1 + 1)))
    return shapes


def _box_gap(a, b) -> int:
    dx = max(a[0] - b[2], b[0] - a[2], 0)
    dy = max(a[1] - b[3], b[1] - a[3], 0)
    return max(dx, dy)


def _union(group) -> tuple:
    boxes = [b for _, b in group]
    return min(b[0] for b in boxes), min(b[1] for b in boxes), max(b[2] for b in boxes), max(b[3] for b in boxes)


def _group_by_row_gaps(shapes: list, count: int) -> list:
    """Objects stand in one row: when there are more large shapes than objects (an object drawn as separate
    pieces, e.g. a tent and a campfire), split the row at the count-1 widest horizontal gaps."""
    ordered = sorted(shapes, key=lambda s: s[1][0])
    if len(ordered) == count:
        return [[s] for s in ordered]
    reach, gaps = ordered[0][1][2], []
    for i in range(1, len(ordered)):
        gaps.append((ordered[i][1][0] - reach, i))
        reach = max(reach, ordered[i][1][2])
    cuts = sorted(i for _, i in sorted(gaps, reverse=True)[:count - 1])
    groups, start = [], 0
    for cut in cuts + [len(ordered)]:
        groups.append(ordered[start:cut])
        start = cut
    return groups


def split_units(sheet: Image.Image, count: int = 4) -> list:
    """Cut a keyed sheet into its `count` units, left to right. Each unit is one large connected shape;
    small detached bits (arrow tips, oar ends) join the nearest unit."""
    sheet = sheet.convert("RGBA")
    solid = sheet.getchannel("A").point(lambda v: 255 if v > 24 else 0)
    shapes = _components(solid)
    if not shapes:
        raise SheetLayoutError(f"found 0 separate units, expected {count}")
    largest = max(len(p) for p, _ in shapes)
    big = [s for s in shapes if len(s[0]) >= BIG_SHARE * largest]
    if len(big) < count:
        raise SheetLayoutError(f"found {len(big)} separate units, expected {count} (units touching, overlapping or missing)")
    groups = _group_by_row_gaps(big, count)
    attach_gap = max(8, round(ATTACH_SHARE * sheet.width))
    for s in shapes:
        if len(s[0]) < BIG_SHARE * largest:
            nearest = min(groups, key=lambda g: _box_gap(_union(g), s[1]))
            if _box_gap(_union(nearest), s[1]) <= attach_gap:  # farther bits are generator specks: dropped
                nearest.append(s)
    groups.sort(key=lambda g: (_union(g)[0] + _union(g)[2]) / 2)
    src, w = sheet.load(), sheet.width
    units = []
    for g in groups:
        x0 = min(b[0] for _, b in g); y0 = min(b[1] for _, b in g)
        x1 = max(b[2] for _, b in g); y1 = max(b[3] for _, b in g)
        out = Image.new("RGBA", (x1 - x0, y1 - y0), (0, 0, 0, 0))
        dst = out.load()
        for pixels, _ in g:
            for i in pixels:
                x, y = i % w, i // w
                dst[x - x0, y - y0] = src[x, y]
        units.append(out)
    return units


# Owner 2026-12-18 circled blotchy team colours: shaded folds of the blue cloth (calm_colour greys them) failed the
# strict test and stayed painted blue under the civ colour. Blue-ish pixels joined to the strict blue now go with it.
GROW_HUE = (190, 265)
GROW_SAT = 0.18   # above bluish steel (~0.13), below the greyed folds of the cloth
CLOSE_STEPS = 2   # fills highlights and specks up to about 4 px inside the cloth
SEED_SHARE = 0.02  # a joined patch is team cloth only if this much of it is true team blue: blue-grey metal (rotor
                   # blades) catches a few blue glints, the cloth's folds are at least ~4 % team blue


def _hsv_of(rgba: np.ndarray):
    rgb = rgba[..., :3].astype(np.float64) / 255
    mx, mn = rgb.max(axis=2), rgb.min(axis=2)
    d = mx - mn
    safe = np.where(d > 0, d, 1)
    r, g, b = rgb[..., 0], rgb[..., 1], rgb[..., 2]
    hue = np.where(mx == r, ((g - b) / safe) % 6, np.where(mx == g, (b - r) / safe + 2, (r - g) / safe + 4)) * 60
    hue = np.where(d > 0, hue, 0)
    sat = np.where(mx > 0, d / np.where(mx > 0, mx, 1), 0)
    return hue, sat, mx


def cut_layers(unit: Image.Image):
    """Split a unit into (base, inner, outer): team gold -> inner (-1), team blue -> outer (-2), rest -> base. The
    outer layer also takes the blue-ish shades joined to the team blue and the small specks inside it, but not
    warm-coloured straps or skin crossing it; each team pixel is a grey of its brightness against the team colour."""
    from scipy import ndimage

    unit = unit.convert("RGBA")
    rgba = np.asarray(unit)
    alpha = rgba[..., 3] > 0
    hue, sat, val = _hsv_of(rgba)
    gold = alpha & (hue >= 38) & (hue <= 56) & (sat > 0.5) & (val > 0.7)
    strict_blue = alpha & (hue >= 205) & (hue <= 250) & (sat > 0.35) & (val > 0.2)
    shades = alpha & ~gold & (hue >= GROW_HUE[0]) & (hue <= GROW_HUE[1]) & (sat > GROW_SAT)
    labels, count = ndimage.label(shades | strict_blue, structure=np.ones((3, 3)))
    sizes = np.bincount(labels.ravel(), minlength=count + 1)
    seeds = np.bincount(labels[strict_blue], minlength=count + 1)
    cloth = (seeds > 0) & (seeds >= SEED_SHARE * sizes)
    cloth[0] = False
    blue = cloth[labels]
    if blue.any():
        closed = ndimage.binary_closing(np.pad(blue, CLOSE_STEPS), structure=np.ones((3, 3)),
                                        iterations=CLOSE_STEPS)[CLOSE_STEPS:-CLOSE_STEPS, CLOSE_STEPS:-CLOSE_STEPS]
        warm = ((hue < 60) | (hue > 330)) & (sat > 0.25)
        blue |= closed & alpha & ~warm
    blue &= alpha & ~gold

    def mask(where, v_ref):
        out = np.zeros_like(rgba)
        grey = np.round(255 * np.minimum(1.0, val / v_ref)).astype(np.uint8)
        out[..., 0] = out[..., 1] = out[..., 2] = np.where(where, grey, 0)
        out[..., 3] = np.where(where, rgba[..., 3], 0)
        return Image.fromarray(out, "RGBA")

    base = rgba.copy()
    base[blue | gold] = 0
    return Image.fromarray(base, "RGBA"), mask(gold, GOLD_V), mask(blue, BLUE_V)


def tint(layer: Image.Image, color) -> Image.Image:
    """Multiply a greyscale layer by a colour, like libGDX's Image.color."""
    r, g, b, a = layer.convert("RGBA").split()
    return Image.merge("RGBA", [r.point(lambda v: v * color[0] // 255), g.point(lambda v: v * color[1] // 255),
                                b.point(lambda v: v * color[2] // 255), a])


def composite(base, inner, outer, outer_color, inner_color) -> Image.Image:
    out = base.copy()
    out.alpha_composite(tint(inner, inner_color))
    out.alpha_composite(tint(outer, outer_color))
    return out


def recolour_neutral(unit: Image.Image) -> Image.Image:
    base, inner, outer = cut_layers(unit)
    return composite(base, inner, outer, SLATE, BRONZE)


def mask_fraction(mask: Image.Image, unit: Image.Image) -> float:
    opaque = sum(1 for a in unit.getchannel("A").getdata() if a > 0)
    covered = sum(1 for a in mask.getchannel("A").getdata() if a > 0)
    return covered / opaque if opaque else 0.0


# Realistic units' colour strength (mean HSV saturation of opaque pixels): the most colourful of batches real-09/10.
# Owner 2026-12-16 found batch 12 "brighter" (it was more colourful) and picked toning it down to this level.
REALISTIC_COLOUR = 0.45
CALM_MIN = 0.25  # never take away more than three quarters of a figure's colour


def _hsv_arrays(img: Image.Image):
    rgba = np.asarray(img.convert("RGBA"), dtype=np.float64)
    hsv = np.asarray(img.convert("RGB").convert("HSV"), dtype=np.float64) / 255.0
    return rgba, hsv[..., 0] * 360, hsv[..., 1], hsv[..., 2]


def _team_mask(hue, sat, val):
    """Pixels cut_layers turns into team colour: the game recolours them, so they are left alone."""
    blue = (hue >= 205) & (hue <= 250) & (sat > 0.35) & (val > 0.2)
    gold = (hue >= 38) & (hue <= 56) & (sat > 0.5) & (val > 0.7)
    return blue | gold


def _strength(rgb, opaque):
    mx, mn = rgb.max(axis=2), rgb.min(axis=2)
    sat = np.where(mx > 0, (mx - mn) / np.maximum(mx, 1e-6), 0.0)
    return float(sat[opaque].mean()) if opaque.any() else 0.0


def colour_strength(img: Image.Image) -> float:
    rgba = np.asarray(img.convert("RGBA"), dtype=np.float64)
    return _strength(rgba[..., :3], rgba[..., 3] > 200)


def calm_colour(img: Image.Image, cap: float = REALISTIC_COLOUR) -> Image.Image:
    """[img] with its colour toward grey (at equal brightness) until its colour strength is [cap], when it is above;
    team-colour pixels keep theirs."""
    rgba, hue, sat, val = _hsv_arrays(img)
    opaque = rgba[..., 3] > 200
    rgb = rgba[..., :3]
    if _strength(rgb, opaque) <= cap:
        return img
    change = (rgba[..., 3] > 0) & ~_team_mask(hue, sat, val)
    grey = (0.2126 * rgb[..., 0] + 0.7152 * rgb[..., 1] + 0.0722 * rgb[..., 2])[..., None]

    def toned(k):
        out = rgb.copy()
        out[change] = (grey + (rgb - grey) * k)[change]
        return np.clip(out, 0, 255)

    lo, hi = CALM_MIN, 1.0
    for _ in range(16):
        mid = (lo + hi) / 2
        if _strength(toned(mid), opaque) > cap:
            hi = mid
        else:
            lo = mid
    rgba[..., :3] = np.round(toned(lo))
    return Image.fromarray(rgba.astype(np.uint8), "RGBA")


EDGE = 4  # px from a figure's outer edge where a rose or pink cast left by the background is looked for
CAST = 15  # how much redder (or pinker) than the figure's solid inside a pixel must be to count as a cast


def _box_sum(arr: np.ndarray, r: int) -> np.ndarray:
    """Sum over the (2r+1)^2 window around each pixel, for a 2D or 3D (H, W, C) array."""
    pad = [(r + 1, r), (r + 1, r)] + [(0, 0)] * (arr.ndim - 2)
    c = np.pad(arr, pad).cumsum(0).cumsum(1)
    k = 2 * r + 1
    return c[k:, k:] - c[:-k, k:] - c[k:, :-k] + c[:-k, :-k]


def _fill_from(rgb, todo, good, radii):
    """rgb with each [todo] pixel set to the mean of the [good] pixels around it (the smallest radius that has some)."""
    out = rgb.copy()
    todo = todo.copy()
    for r in radii:
        if not todo.any():
            break
        count = _box_sum(good.astype(np.float64), r)
        total = _box_sum(rgb * good[..., None], r)
        fill = todo & (count > 0)
        out[fill] = total[fill] / count[fill][:, None]
        todo &= ~fill
    return out


def clean_leftovers(img: Image.Image) -> Image.Image:
    """Realistic cut-outs: hot pink left inside a figure (a blurred gap the keying could not reach) and a rose or pink
    cast near the outer edge take the colour of the clean pixels next to them; alpha stays. Dark purple paint is not
    hot pink, and edge pixels with no solid inside nearby (arrow shafts, bowstrings) are left as they are."""
    rgba = np.asarray(img.convert("RGBA"), dtype=np.float64)
    _, hue, sat, val = _hsv_arrays(img)
    rgb, alpha = rgba[..., :3], rgba[..., 3]
    opaque = alpha > 0
    mask = Image.fromarray((opaque * 255).astype(np.uint8), "L")
    inside = np.asarray(mask.filter(ImageFilter.MinFilter(2 * EDGE + 1))) > 0
    hot = opaque & (hue >= 295) & (hue <= 335) & (sat > 0.55) & (val > 0.6)
    near_hot = np.asarray(Image.fromarray((hot * 255).astype(np.uint8), "L").filter(ImageFilter.MaxFilter(3))) > 0
    magentaish = (np.minimum(rgb[..., 0], rgb[..., 2]) - rgb[..., 1]) > 20
    hot_fix = hot | (near_hot & magentaish & opaque)
    solid = (alpha >= 250) & inside & ~hot_fix
    count = _box_sum(solid.astype(np.float64), EDGE)
    mean = _box_sum(rgb * solid[..., None], EDGE) / np.maximum(count, 1)[..., None]
    red = (rgb[..., 0] - rgb[..., 1]) - (mean[..., 0] - mean[..., 1])
    pink = (rgb[..., 2] - rgb[..., 1]) - (mean[..., 2] - mean[..., 1])
    cast = opaque & ~inside & (count > 0) & ((red > CAST) | (pink > CAST)) & ~hot_fix
    if not (hot_fix.any() or cast.any()):
        return img
    good = (alpha >= 250) & ~hot_fix & ~cast
    out = _fill_from(rgb, hot_fix, good, (3, 6, 12))
    out = _fill_from(out, cast, solid, (EDGE, 2 * EDGE))
    rgba[..., :3] = np.round(out)
    return Image.fromarray(rgba.astype(np.uint8), "RGBA")


# Approved realistic batches 7-15: the darkest 2 % of a figure's brightness is at most 25 (median 18), its darker tenth
# at most 45-48. Figures above that look hazy next to them (owner 2026-12-18).
DARKEST_MAX, DARKEST_TARGET = 25.0, 18.0
DARK_TENTH_MAX, DARK_TENTH_TARGET = 45.0, 40.0


def _luma(rgb):
    return 0.2126 * rgb[..., 0] + 0.7152 * rgb[..., 1] + 0.0722 * rgb[..., 2]


def match_tone(img: Image.Image) -> Image.Image:
    """[img] with lifted (hazy) shadows deepened to the approved batches' range; white stays white and each pixel keeps
    its hue, since its colour is scaled as a whole. Figures whose shadows are already in range are returned as they are."""
    rgba = np.asarray(img.convert("RGBA"), dtype=np.float64)
    rgb, opaque = rgba[..., :3], rgba[..., 3] > 200
    if not opaque.any():
        return img
    lum = _luma(rgb)
    darkest, dark_tenth = np.percentile(lum[opaque], [2, 10])
    if darkest <= DARKEST_MAX and dark_tenth <= DARK_TENTH_MAX:
        return img
    new = lum.copy()
    if darkest > DARKEST_MAX:  # lift the black point back down: whites stay put
        cut = darkest - DARKEST_TARGET
        new = np.clip((new - cut) * 255.0 / (255.0 - cut), 0, 255)
    tenth = np.percentile(new[opaque], 10)
    if tenth > DARK_TENTH_MAX:  # then darken the shadow and middle tones, still keeping white at white
        new = 255.0 * (new / 255.0) ** (np.log(DARK_TENTH_TARGET / 255.0) / np.log(tenth / 255.0))
    scale = np.where(lum > 0, new / np.maximum(lum, 1e-6), 0.0)
    shown = rgba[..., 3] > 0
    rgba[..., :3] = np.where(shown[..., None], np.clip(rgb * scale[..., None], 0, 255), rgb)
    return Image.fromarray(np.round(rgba).astype(np.uint8), "RGBA")

"""Pixel operations: background keying, sheet splitting, civ-colour masks, neutral recolouring."""
import colorsys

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


def cut_layers(unit: Image.Image):
    """Split a unit into (base, inner, outer): team gold -> inner (-1), team blue -> outer (-2), rest -> base."""
    unit = unit.convert("RGBA")
    base = unit.copy()
    inner = Image.new("RGBA", unit.size, (0, 0, 0, 0))
    outer = Image.new("RGBA", unit.size, (0, 0, 0, 0))
    src, b, i1, o2 = unit.load(), base.load(), inner.load(), outer.load()
    for y in range(unit.height):
        for x in range(unit.width):
            r, g, bl, a = src[x, y]
            if a == 0:
                continue
            h, s, v = colorsys.rgb_to_hsv(r / 255, g / 255, bl / 255)
            deg = h * 360
            if 205 <= deg <= 250 and s > 0.35 and v > 0.2:
                grey = round(255 * min(1.0, v / BLUE_V))
                o2[x, y] = (grey, grey, grey, a)
                b[x, y] = (0, 0, 0, 0)
            elif 38 <= deg <= 56 and s > 0.5 and v > 0.7:
                grey = round(255 * min(1.0, v / GOLD_V))
                i1[x, y] = (grey, grey, grey, a)
                b[x, y] = (0, 0, 0, 0)
    return base, inner, outer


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

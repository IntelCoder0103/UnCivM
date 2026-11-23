"""Pixel operations: background keying, sheet splitting, civ-colour masks, neutral recolouring."""
import colorsys

from PIL import Image

SLATE = (96, 104, 116)
BRONZE = (196, 160, 92)
BLUE_V, GOLD_V = 0.85, 0.95  # value of the reference team colours #2F5DD8 / #F2C14E


class SheetLayoutError(ValueError):
    """A generated sheet does not contain the expected separable units."""


def key_magenta(img: Image.Image) -> Image.Image:
    """Make the flat #FF00FF background transparent and un-mix anti-aliased magenta fringes."""
    img = img.convert("RGBA")
    px = img.load()
    for y in range(img.height):
        for x in range(img.width):
            r, g, b, a = px[x, y]
            m = min(r, b) - g  # "magenta-ness": both red and blue well above green
            if m <= 20 or abs(r - b) > 90:
                continue
            t = 1 - m / 255  # estimated foreground coverage
            if t < 0.22:
                px[x, y] = (0, 0, 0, 0)
                continue
            # pixel = t * fg + (1 - t) * magenta  ->  solve for fg
            fr = max(0, min(255, round((r - (1 - t) * 255) / t)))
            fb = max(0, min(255, round((b - (1 - t) * 255) / t)))
            px[x, y] = (min(fr, g + 40), g, min(fb, g + 40), round(a * t))
    return img


MIN_GAP = 12  # empty pixel columns needed between two units; narrower gaps are inside one unit


def split_units(sheet: Image.Image, count: int = 4) -> list:
    """Cut a keyed sheet into its `count` units, left to right, splitting at empty vertical gaps."""
    sheet = sheet.convert("RGBA")
    solid = sheet.getchannel("A").point(lambda v: 255 if v > 24 else 0)
    occupied = [solid.crop((x, 0, x + 1, sheet.height)).getbbox() is not None for x in range(sheet.width)]
    runs, start, last = [], None, None
    for x, filled in enumerate(occupied):
        if not filled:
            continue
        if start is None:
            start = x
        elif x - last - 1 >= MIN_GAP:
            runs.append((start, last + 1))
            start = x
        last = x
    if start is not None:
        runs.append((start, last + 1))
    if len(runs) != count:
        raise SheetLayoutError(f"found {len(runs)} separate units, expected {count} (units touching, overlapping or missing)")
    units = []
    for x0, x1 in runs:
        part = sheet.crop((x0, 0, x1, sheet.height))
        units.append(part.crop(part.getchannel("A").point(lambda v: 255 if v > 24 else 0).getbbox()))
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

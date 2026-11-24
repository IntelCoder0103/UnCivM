"""Neutral-coloured square unit portraits (style D, no base) for UnitPortraits/, and their shared frame."""
from PIL import Image, ImageDraw

from unitart.imageops import recolour_neutral

PORTRAIT_SIZE = 160
MARGIN = 10
FRAME_DARK = (52, 44, 36, 255)
FRAME_GOLD = (214, 190, 140, 255)
FRAME_CREAM = (246, 236, 214, 255)


def make_portrait(unit: Image.Image) -> Image.Image:
    unit = recolour_neutral(unit.convert("RGBA"))
    unit = unit.crop(unit.getchannel("A").getbbox())
    box = PORTRAIT_SIZE - 2 * MARGIN
    k = min(box / unit.width, box / unit.height)
    scaled = unit.resize((max(1, round(unit.width * k)), max(1, round(unit.height * k))), Image.LANCZOS)
    out = Image.new("RGBA", (PORTRAIT_SIZE, PORTRAIT_SIZE), (0, 0, 0, 0))
    out.alpha_composite(scaled, ((PORTRAIT_SIZE - scaled.width) // 2, (PORTRAIT_SIZE - scaled.height) // 2))
    return out


def make_background() -> Image.Image:
    """UnitPortraits/Background: when it exists the game draws each portrait at the full icon size on top of it
    (Portrait.getMainBackground) instead of at 75 % inside a plain white circle."""
    ss = 4
    d = PORTRAIT_SIZE * ss
    rim = round(d * 0.035)
    img = Image.new("RGBA", (d, d), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    for inset, colour in ((0, FRAME_DARK), (rim, FRAME_GOLD), (2 * rim, FRAME_CREAM)):
        draw.ellipse((inset, inset, d - 1 - inset, d - 1 - inset), fill=colour)
    return img.resize((PORTRAIT_SIZE, PORTRAIT_SIZE), Image.LANCZOS)

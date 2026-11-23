"""Neutral-coloured square unit portraits (style D) for UnitPortraits/."""
from PIL import Image

from unitart.imageops import recolour_neutral

PORTRAIT_SIZE = 160
MARGIN = 10


def make_portrait(unit: Image.Image) -> Image.Image:
    unit = recolour_neutral(unit.convert("RGBA"))
    unit = unit.crop(unit.getchannel("A").getbbox())
    box = PORTRAIT_SIZE - 2 * MARGIN
    k = min(box / unit.width, box / unit.height)
    scaled = unit.resize((max(1, round(unit.width * k)), max(1, round(unit.height * k))), Image.LANCZOS)
    out = Image.new("RGBA", (PORTRAIT_SIZE, PORTRAIT_SIZE), (0, 0, 0, 0))
    out.alpha_composite(scaled, ((PORTRAIT_SIZE - scaled.width) // 2, (PORTRAIT_SIZE - scaled.height) // 2))
    return out

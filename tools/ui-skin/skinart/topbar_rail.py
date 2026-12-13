"""The top bar's bottom border, cut from the first (wood) mock-up: owner 2026-12-11, circling it, "can you add this
kind of bottom border to top bar?"

Nothing is painted here. The band keeps its own top (gold line, charcoal) and loses its thin bottom line; under it
goes the wood mock-up's thick gold rail, and on each end that mock-up's round brass ball, which stands a little
above the rail and below the bar, as there.
"""
import numpy as np
from PIL import Image

from .frames import MATERIALS_DIR, defringe

SHEET = MATERIALS_DIR / "topbar/wood_rail_parts.png"   # concepts-topbar.png bar 1, x 12-1523, y 78-97
RAIL_ROWS = (5, 16)        # mock-up rows 83-93: dark edge, bright gold, darker gold, dark edge
RAIL_SAMPLE = (588, 663)   # a plain run of the rail, away from the text and the balls
BALLS = ((10.5, 9.5), (1500.5, 9.5))  # each ball's centre on the sheet (left, right)
BALL_RADIUS = 7.6
BALL_RIM = 0.6             # the outermost ring is half magenta on the sheet: the round mask leaves it out
ZOOM = 2.0                 # rail and balls twice the band's scale: the game stretches the band to about twice the
                           # piece's height, the ends keep theirs - so they come out as thick as in the mock-up
MIDDLE = 40                # the plain run between the balls, stretched in the game
BAND_RAIL_ROWS = 7         # the dark band's own thin rail, at its bottom, which this one replaces


def _disc(size, centre, radius, supersample=4):
    """An anti-aliased round mask, [size] (w, h), soft over its last pixel"""
    w, h = size
    ys, xs = np.mgrid[0:h * supersample, 0:w * supersample]
    cx, cy = centre[0] * supersample, centre[1] * supersample
    inside = ((xs + 0.5 - cx) ** 2 + (ys + 0.5 - cy) ** 2) <= (radius * supersample) ** 2
    return inside.reshape(h, supersample, w, supersample).mean((1, 3))


def _ball(sheet, centre):
    """The brass ball at [centre] on [sheet], ZOOM times bigger, round, its magenta neighbours brass-coloured"""
    sx, sy = centre
    box = (int(sx - BALL_RADIUS) - 1, int(sy - BALL_RADIUS) - 1, int(sx + BALL_RADIUS) + 3, int(sy + BALL_RADIUS) + 3)
    piece = defringe(sheet.crop(box))   # the magenta beside the sheet's balls takes the brass's colour
    size = (round(piece.width * ZOOM), round(piece.height * ZOOM))
    piece = piece.resize(size, Image.LANCZOS)
    a = np.asarray(piece, float).copy()
    a[..., 3] = _disc(size, ((sx - box[0]) * ZOOM, (sy - box[1]) * ZOOM), (BALL_RADIUS - BALL_RIM) * ZOOM) * 255
    return Image.fromarray(a.round().astype(np.uint8), "RGBA"), ((sx - box[0]) * ZOOM, (sy - box[1]) * ZOOM)


def ends() -> int:
    """Columns at each end that hold a ball (the bar's left and right caps, before its scale)"""
    return round(2 * BALL_RADIUS * ZOOM) + 2


def below(band_height: int) -> int:
    """Rows from the top of the ball to the bottom of the piece (the bar's bottom cap, before its scale)"""
    return with_rail_height(band_height) - (band_height - BAND_RAIL_ROWS) + round((RAIL_ROWS[0] - (BALLS[0][1] - BALL_RADIUS)) * ZOOM) + 1


def with_rail_height(band_height: int) -> int:
    r0, r1 = RAIL_ROWS
    return band_height - BAND_RAIL_ROWS + round((max(r1, BALLS[0][1] + BALL_RADIUS + 1) - r0) * ZOOM)


def with_rail(band: Image.Image) -> Image.Image:
    """[band] (the bar piece, keyed, its thin rail at the bottom) on the wood mock-up's rail, with its brass balls"""
    sheet = Image.open(SHEET).convert("RGBA")
    end = ends()
    width = 2 * end + MIDDLE
    top_h = band.height - BAND_RAIL_ROWS
    top = band.crop((0, 0, band.width, top_h)).resize((width, top_h), Image.LANCZOS)
    r0, r1 = RAIL_ROWS
    rail = sheet.crop((RAIL_SAMPLE[0], r0, RAIL_SAMPLE[1], r1))
    canvas = Image.new("RGBA", (width, with_rail_height(band.height)), (0, 0, 0, 0))
    canvas.paste(top, (0, 0))
    radius = BALL_RADIUS * ZOOM
    canvas.paste(rail.resize((round(width - 2 * radius), round((r1 - r0) * ZOOM)), Image.LANCZOS), (round(radius), top_h))
    for centre, x in zip(BALLS, (end / 2, width - end / 2)):
        ball, (bx, by) = _ball(sheet, centre)
        cy = top_h + (centre[1] - r0) * ZOOM
        canvas.alpha_composite(ball, (round(x - bx), round(cy - by)))
    bottom = canvas.getchannel("A").point(lambda v: 255 if v > 40 else 0).getbbox()[3]   # ends where the balls do
    return canvas.crop((0, 0, width, bottom))

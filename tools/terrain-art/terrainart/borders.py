"""Country border pieces drawn from the hexagon itself, with round corners (owner 2026-12-18 on the game map: "current
fine, just add rounded corners + more lighter and transparent"). Used by sets with rounded_borders (Realistic).

The game draws one piece per edge of an owned hex that faces another owner, turned about the hex's centre: the piece's
bottom row lies on the hex's bottom edge and it spans the hex's width (TileLayerBorders, setHexagonSize). Left/right
"Concave" means the land goes on past that corner, "Convex" that it turns there; the game's
left end is the image's right end. Inner = the band (tinted with the
country's outer colour), Outer = the line on the edge (its inner colour). A rounded inner corner bulges past the edge,
so the pieces reach OVERHANG pixels below it; the tileset's borderOverhang tells the game."""
import math

import numpy as np
from PIL import Image
from scipy import ndimage

SCALE = 4                     # the old pieces were 162 px wide; these are drawn 4x for smooth curves
WIDTH = 162 * SCALE
EDGE_Y = 30 * SCALE           # the hex's bottom edge: rows above it are inside the hex
OVERHANG = 12 * SCALE         # rows below the edge, for the round inner corners
HEIGHT = EDGE_Y + OVERHANG
OVERHANG_SHARE = OVERHANG / WIDTH
BAND = 11 * SCALE             # band width inside the edge (was ~16)
LINE = 3.5 * SCALE            # the light line along the edge (was ~5)
BAND_ALPHA = 0.5              # see-through (was solid)
LINE_ALPHA = 0.85
FEATHER = 3 * SCALE           # the band's inner side fades out over this
ROUND = 7 * SCALE             # corner rounding (Gaussian sigma of the mask)

R = WIDTH / 2                 # the hex's corner radius
APOTHEM = R * math.sqrt(3) / 2
PAD = 300                     # room around the piece so the rounding sees each corner's three hexes


def _piece(left_concave: bool, right_concave: bool):
    """(band, line) alpha arrays for one piece, 0..1, in piece pixels (y down)."""
    w, h = WIDTH + 2 * PAD, HEIGHT + 2 * PAD
    here = (PAD + R, PAD + EDGE_Y - APOTHEM)          # this hex
    across = (PAD + R, PAD + EDGE_Y + APOTHEM)        # the neighbour across the edge (not ours)
    left_hex = (PAD + R - 1.5 * R, PAD + EDGE_Y)      # the third hex at each end of the edge
    right_hex = (PAD + R + 1.5 * R, PAD + EDGE_Y)
    ys, xs = np.mgrid[0:h, 0:w] + 0.5  # pixel centres, so left and right ends match

    def in_hex(c):
        dx, dy = np.abs(xs - c[0]), np.abs(ys - c[1])
        return (dy <= APOTHEM) & (math.sqrt(3) * dx + dy <= math.sqrt(3) * R)
    land = in_hex(here)
    # the far sides of this hex and of the side hexes touch other land we don't know; extend ours past them so only
    # this edge's two corners get rounded
    land |= ys <= here[1]
    for c, ours in ((left_hex, left_concave), (right_hex, right_concave)):
        if ours:
            land |= in_hex(c) | ((np.abs(xs - c[0]) <= R) & (ys <= c[1]))
    rounded = ndimage.gaussian_filter(land.astype(float), ROUND) > 0.5
    depth = ndimage.distance_transform_edt(rounded)
    band = np.clip((BAND - depth) / FEATHER + 0.5, 0, 1) * (depth > 0)
    line = np.clip(LINE - depth + 0.5, 0, 1) * (depth > 0)

    # this piece's share: between the lines that split it from its neighbours' pieces at each corner. Where the land
    # turns (convex) the next piece is this hex's own: split through this hex's centre; where it goes on (concave) the
    # next piece is the side hex's: split through the far neighbour's centre, along the edge between the two hexes.
    share = np.ones((h, w), bool)
    for corner_x, concave in ((PAD + R / 2, left_concave), (PAD + 1.5 * R, right_concave)):
        cx, cy = across if concave else here
        corner = (corner_x, PAD + EDGE_Y)
        # side of the line (centre -> corner) the edge's middle is on
        cross = lambda x, y: (corner[0] - cx) * (y - cy) - (corner[1] - cy) * (x - cx)
        middle = cross(PAD + R, PAD + EDGE_Y)
        share &= np.sign(cross(xs, ys)) == np.sign(middle)
    crop = (slice(PAD, PAD + HEIGHT), slice(PAD, PAD + WIDTH))
    return (band * share)[crop], (line * share)[crop]


def _white(a, peak):
    out = Image.new("RGBA", (WIDTH, HEIGHT), (255, 255, 255, 0))
    out.putalpha(Image.fromarray((a * peak * 255).round().astype(np.uint8)))
    return out


def rounded_border_files() -> dict:
    files = {}
    for name, (left, right) in {"Convex": (False, False), "Concave": (True, True),
                                # the game's left end is the image's right (TileMapView.getLeftSharedNeighbor)
                                "ConcaveConvex": (False, True), "ConvexConcave": (True, False)}.items():
        band, line = _piece(left, right)
        files[f"Borders/{name}Inner"] = _white(band, BAND_ALPHA)
        files[f"Borders/{name}Outer"] = _white(line, LINE_ALPHA)
    return files

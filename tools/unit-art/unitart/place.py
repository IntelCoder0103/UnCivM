"""Place a cut-out unit on the 192x168 map-sprite canvas the way the game expects, and write its layer files."""
import math
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter

from unitart.imageops import cut_layers

# 4x HexaRealm, so units stay clean at the map's 4x zoom (owner, 2026-12-15); was 192x168.
# Mostly empty, trimmed by the packer (TexturePacker.settings). The game fits it to the hex by width.
CANVAS = (384, 336)
FOOT_Y = 252   # bottom of the unit's content
RIGHT_X = 376  # military units: right edge
LEFT_X = 8     # civilian units: left edge
LIMITS = {"person": (0.62, 0.41), "ship": (0.57, 0.52), "vehicle": (0.52, 0.61), "mounted": (0.52, 0.61)}
# Realistic units are 1.3x the limits above (owner 2026-12-16 picked mock-up B); painted units stay at 1.
REALISTIC_SIZE = 1.3
# Owner 2026-12-18: riders looked small next to men on foot -> picked +37%; machines too. Height only: the width limit
# stays, so wide machines that already fill the hex do not spill out of it.
REALISTIC_GROW = {"mounted": 1.37, "vehicle": 1.37}
# Owner 2026-12-18: "humans much bigger than other units like riders and cannon compared to city" -> picked 85% for
# people on foot (a rider then stands ~1.35x a man); the whole figure shrinks, riders and machines stay.
REALISTIC_KIND_SIZE = {"person": 0.85}


def realistic_size(kind: str) -> float:
    """The size of a Realistic unit of [kind] (place_sprite's size)."""
    return REALISTIC_SIZE * REALISTIC_KIND_SIZE.get(kind, 1.0)


def canvas_for(size: float, tallest_share: float = None) -> tuple:
    """(width, height, feet y) of the canvas for units [size] x the LIMITS: the width stays (the game fits the picture
    to the hex by width and anchors it at the bottom), so a figure taller than the room above the feet gets a taller
    canvas, its head reaching above the hex; the feet stay as high above the bottom as at size 1."""
    if tallest_share is None:
        tallest_share = max(h for h, _ in LIMITS.values())
    tallest = tallest_share * CANVAS[1] * size
    extra = max(0, math.ceil(tallest) - FOOT_Y)
    return CANVAS[0], CANVAS[1] + extra, FOOT_Y + extra


def place_sprite(unit: Image.Image, kind: str, side: str, size: float = 1.0, grow: float = 1.0) -> Image.Image:
    """[grow] raises only the kind's height limit (see REALISTIC_GROW)."""
    if kind not in LIMITS:
        raise ValueError(f"no map sprite for kind {kind!r}")
    unit = unit.convert("RGBA")
    unit = unit.crop(unit.getchannel("A").getbbox())
    h_max, w_max = LIMITS[kind]
    k = size * min(h_max * grow * CANVAS[1] / unit.height, w_max * CANVAS[0] / unit.width)
    scaled = unit.resize((max(1, round(unit.width * k)), max(1, round(unit.height * k))), Image.LANCZOS)
    width, height, foot_y = canvas_for(size, max(max(h for h, _ in LIMITS.values()), h_max * grow))
    canvas = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    x = RIGHT_X - scaled.width if side == "military" else LEFT_X
    canvas.alpha_composite(scaled, (x, foot_y - scaled.height))
    return canvas


SHADOW_FOOT = 0.15  # the lowest 15 % of a figure is what stands on the ground


def contact_shadow(figure: Image.Image) -> Image.Image:
    """A soft, flat white ellipse on the ground under [figure]'s feet, on the same canvas; the game tints it dark
    (owner 2026-12-18, look 2: units stand out from the trees and resources behind them)."""
    import numpy as np
    solid = np.asarray(figure.convert("RGBA"))[..., 3] > 40
    out = Image.new("RGBA", figure.size, (255, 255, 255, 0))
    if not solid.any():
        return out
    ys = np.nonzero(solid.any(axis=1))[0]
    bottom, top = int(ys.max()), int(ys.min())
    feet = np.nonzero(solid[bottom - int(SHADOW_FOOT * (bottom - top)):bottom + 1].any(axis=0))[0]
    centre = float(feet.min() + feet.max()) / 2
    width = float(feet.max() - feet.min()) * 1.05 + 20
    height = max(14.0, width * 0.22)
    shade = Image.new("L", figure.size, 0)
    ImageDraw.Draw(shade).ellipse((centre - width / 2, bottom - height * 0.55, centre + width / 2, bottom + height * 0.45),
                                  fill=255)
    out.putalpha(shade.filter(ImageFilter.GaussianBlur(height * 0.35)))
    return out


def write_sprite_layers(placed: Image.Image, out_dir: Path, name: str, shadow: bool = False) -> list:
    """Write name.png plus name-1.png / name-2.png when the unit has team colours, and name-shadow.png when [shadow].
    The game only looks for -2 after finding -1, so -1 is written (possibly empty) whenever -2 is."""
    out_dir = Path(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    base, inner, outer = cut_layers(placed)
    has_inner = inner.getchannel("A").getbbox() is not None
    has_outer = outer.getchannel("A").getbbox() is not None
    written = [out_dir / f"{name}.png"]
    base.save(written[0])
    if has_inner or has_outer:
        written.append(out_dir / f"{name}-1.png")
        inner.save(written[-1])
    if has_outer:
        written.append(out_dir / f"{name}-2.png")
        outer.save(written[-1])
    if shadow:
        written.append(out_dir / f"{name}-shadow.png")
        contact_shadow(placed).save(written[-1])
    return written

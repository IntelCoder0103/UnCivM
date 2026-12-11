"""The tech tree's cards and medallions (owner 2026-12-10: "use this frame for tech", the minimap concept M3's date
plate; 2026-12-11 picked mock-up T4FI4 "real metals").

Codex painted one gold card, one big medallion and one small medallion with plain grey fields
(materials/techtree/plate_parts.png, ~/Documents/unciv-ui-design/tech-picker/tp.py paint_plate). Code only cuts them,
re-casts the gold in each state's metal by mapping its light and shade onto that metal's colour ramp, and fills the
field with the blank dark colour.
"""
import numpy as np
from PIL import Image

from .frames import MATERIALS_DIR

SHEET = MATERIALS_DIR / "techtree/plate_parts.png"
BOXES = {"card": (40, 40, 1100, 360), "ring": (40, 560, 400, 400), "small": (520, 600, 320, 320)}

FIELD = (34, 30, 28)        # the blank dark field of every card and medallion
CARD_HEIGHT = 248           # art px; 124 on screen at the skin's 0.5 scale
CARD_CORNER = 120           # art px kept unstretched at each corner: the chamfer and its leaf sprig
RING_SIZE = 216             # the tech's own medallion, 108 on screen
UNLOCK_RING_SIZE = 92       # the unlocked buildings' and units' medallions, 46 on screen

# Each metal as a colour ramp: shadow, dark, body, highlight, glint at these points of the plate's light
STOPS = (0.0, 0.3, 0.55, 0.8, 1.0)
GOLD = [(40, 24, 4), (110, 70, 16), (196, 146, 52), (245, 215, 130), (255, 248, 215)]
STATES = {
    "Researched": GOLD,
    "Researching": [(36, 12, 6), (112, 44, 22), (192, 98, 56), (242, 172, 132), (255, 232, 212)],   # copper
    "Queued": [(8, 12, 30), (24, 40, 88), (58, 86, 156), (132, 162, 214), (206, 222, 248)],          # blued steel
    "Available": [(10, 30, 24), (34, 88, 70), (82, 150, 120), (160, 212, 186), (222, 246, 232)],     # verdigris
    "Locked": [(18, 11, 5), (52, 33, 16), (92, 61, 32), (138, 98, 58), (168, 128, 84)],              # dark bronze
}


def _keyed(box, sheet=None):
    """One painted part of [sheet] (default: the tech plate's), magenta keyed out with a soft edge, cropped to it"""
    x, y, w, h = box
    a = np.asarray(Image.open(sheet or SHEET).convert("RGB").crop((x - 8, y - 8, x + w + 8, y + h + 8))).astype(np.float32)
    magenta = np.clip(((a[..., 0] + a[..., 2]) / 2 - a[..., 1] - 60) / 120, 0, 1)
    part = Image.fromarray(np.dstack([a, (1 - magenta) * 255]).astype(np.uint8), "RGBA")
    return part.crop(part.getchannel("A").point(lambda v: 255 if v > 40 else 0).getbbox())


def _field(a):
    """The plain light grey the game fills: unsaturated, mid-light, opaque"""
    rgb = a[..., :3].astype(np.int16)
    v = rgb.mean(-1)
    return (rgb.max(-1) - rgb.min(-1) < 16) & (v > 150) & (v < 225) & (a[..., 3] > 200)


def _ramp(lum, stops):
    lum = np.clip(lum, 0, 1)
    return np.dstack([np.interp(lum, STOPS, [s[c] for s in stops]) for c in range(3)])


def cast(part: Image.Image, stops) -> Image.Image:
    """[part]'s gold re-cast in the metal [stops], its field filled with FIELD"""
    a = np.asarray(part).astype(np.float32)
    field = _field(a)
    metal = ~field & (a[..., 3] > 0)
    lum = (0.3 * a[..., 0] + 0.59 * a[..., 1] + 0.11 * a[..., 2]) / 255.0
    lo, hi = np.percentile(lum[metal], 2), np.percentile(lum[metal], 99)
    out = a.copy()
    out[..., :3][metal] = _ramp((lum - lo) / (hi - lo), stops)[metal]
    out[..., :3][field] = FIELD
    return Image.fromarray(np.clip(out, 0, 255).astype(np.uint8), "RGBA")


def _compact(img: Image.Image, corner: int, height: int, middle: int = 16) -> Image.Image:
    """The card scaled to [height] with its corners whole and its stretchable middles squeezed to [middle] px, so the
    nine-patch's minimum size stays small"""
    scale = height / img.height
    img = img.resize((round(img.width * scale), height), Image.LANCZOS)
    w, h, c = img.width, img.height, corner
    mid_h = h - 2 * c
    out = Image.new("RGBA", (2 * c + middle, h))
    for sx0, sx1, dx0, dx1 in ((0, c, 0, c), (c, w - c, c, c + middle), (w - c, w, c + middle, 2 * c + middle)):
        for sy0, sy1, dy0, dy1 in ((0, c, 0, c), (c, h - c, c, c + mid_h), (h - c, h, c + mid_h, h)):
            piece = img.crop((sx0, sy0, sx1, sy1)).resize((dx1 - dx0, dy1 - dy0), Image.LANCZOS)
            out.alpha_composite(piece, (dx0, dy0))
    return out


def card(state: str) -> Image.Image:
    return _compact(cast(_keyed(BOXES["card"]), STATES[state]), CARD_CORNER, CARD_HEIGHT)


def card_stretch():
    return (CARD_CORNER, CARD_CORNER, CARD_CORNER, CARD_CORNER)


CARD_PAD = (40, 24, 100, 28)   # the game lays the card's content out itself; this only keeps text off the rim


def ring(state: str) -> Image.Image:
    return cast(_keyed(BOXES["ring"]), STATES[state]).resize((RING_SIZE, RING_SIZE), Image.LANCZOS)


def unlock_ring() -> Image.Image:
    return cast(_keyed(BOXES["small"]), GOLD).resize((UNLOCK_RING_SIZE, UNLOCK_RING_SIZE), Image.LANCZOS)


def plain_images() -> dict:
    out = {f"TechPickerScreen/TechRing/{s}": (lambda s=s: ring(s)) for s in STATES}
    out["TechPickerScreen/UnlockRing"] = unlock_ring
    return out

"""The map screen's bottom-right corner (owner 2026-12-11; ~/Documents/unciv-ui-design/minimap): concept M3 "dark and
gold" for the plates and toggles, with the minimap in concept M1's "cast bronze" frame ("keep M3, and just change
bottom for M1").

The frame is Codex's (materials/minimap/m1_parts.png, painted for M1): thick cast bronze with a rivet in each corner.
Code cuts it and fills its grey field flat. The tile info and date plates are the frames.py material "dark_gold".

The toggles' rings are Codex's small gold medallion (materials/techtree, as the tech tree's unlocks): lit gold with a
soft halo when on, dull dark bronze when off, both on the blank dark field. The icons are today's (a black glyph on a
green disc), recoloured by code: the glyph in gold, the disc dropped.
"""
import numpy as np
from PIL import Image, ImageFilter

from .frames import MATERIALS_DIR, defringe
from .techtree import BOXES as TECH_BOXES, GOLD, STATES, _field, _keyed, cast

SHEET = MATERIALS_DIR / "minimap/m1_parts.png"
BOXES = {"frame": (40, 400, 560, 560)}
LEATHER = (46, 33, 24)       # the frame's dark field, flat (the map covers most of it)
FIELD_ALPHA = 128            # owner 2026-12-14 "fill those black areas to half transparent": the map behind shows through
FRAME_CAPS = (90, 90, 90, 90)            # the frame: the rivet corners whole

ICONS_DIR = MATERIALS_DIR.parents[2] / "android/Images.Icons/TileIcons"
TOGGLES = {name: ICONS_DIR / f"MapOverlayToggle{name}.png"
           for name in ("Movement", "Yields", "WorkedTiles", "Resources", "Improvements")}
GLYPH_GOLD = (236, 196, 96)
TOGGLE_SIZE = 92     # art px; the code draws it at the button's size
HALO = 6             # art px of glow around the lit ring


def frame() -> Image.Image:
    """M1's cast bronze minimap frame, no magenta left on its edge, its grey field flat"""
    keyed = _keyed(BOXES["frame"], SHEET)
    a = np.asarray(defringe(keyed)).copy()
    a[..., 3] = np.asarray(keyed)[..., 3]
    field = _field(a)
    a[..., :3][field] = LEATHER
    a[..., 3][field] = FIELD_ALPHA
    return Image.fromarray(a, "RGBA")


def glyph(name: str) -> Image.Image:
    """The icon's dark glyph alone, in GLYPH_GOLD"""
    a = np.asarray(Image.open(TOGGLES[name]).convert("RGBA")).astype(np.float32)
    lum = 0.3 * a[..., 0] + 0.59 * a[..., 1] + 0.11 * a[..., 2]
    alpha = np.clip((110 - lum) / 80, 0, 1) * a[..., 3]
    out = np.zeros(a.shape, np.uint8)
    out[..., :3] = GLYPH_GOLD
    out[..., 3] = np.round(alpha).astype(np.uint8)
    return Image.fromarray(out, "RGBA")


def _ring(stops, halo: bool) -> Image.Image:
    inner = TOGGLE_SIZE - 2 * HALO
    ring = cast(_keyed(TECH_BOXES["small"]), stops).resize((inner, inner), Image.LANCZOS)
    out = Image.new("RGBA", (TOGGLE_SIZE, TOGGLE_SIZE))
    if halo:
        mask = Image.new("L", out.size, 0)
        mask.paste(ring.getchannel("A"), (HALO, HALO))
        glow = Image.new("RGBA", out.size, (255, 210, 110, 0))
        glow.putalpha(mask.filter(ImageFilter.GaussianBlur(HALO / 2)).point(lambda v: int(v * 0.8)))
        out.alpha_composite(glow)
    out.alpha_composite(ring, (HALO, HALO))
    return out


def toggle_on() -> Image.Image:
    return _ring(GOLD, halo=True)


def toggle_off() -> Image.Image:
    return _ring(STATES["Locked"], halo=False)


def plain_images() -> dict:
    out = {"WorldScreen/Minimap/ToggleOn": toggle_on, "WorldScreen/Minimap/ToggleOff": toggle_off}
    out.update({f"WorldScreen/Minimap/Toggle/{name}": (lambda name=name: glyph(name)) for name in TOGGLES})
    return out

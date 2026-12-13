"""The waiting box (owner 2026-12-11: "improve these kind of loading modal (too big), make redesign frame with Codex",
then mock-up 3, a scroll): Codex's parchment scroll (materials/popup/scroll_parts.png) and its red wax seal, which the
game turns beside the text as a spinner (WaitingPopup.kt). Code only cuts them out."""
import numpy as np
from PIL import Image

from .frames import MATERIALS_DIR, defringe
from .materials import key_out

SHEET = MATERIALS_DIR / "popup/scroll_parts.png"
BOXES = {"scroll": (40, 198, 1012, 301), "seal": (1160, 226, 258, 252)}
SCROLL_SCALE = 0.5                 # the piece 150 art px (~76 px on screen) tall
SCROLL_CAPS = (75, 22, 70, 15)     # art px: the rolled ends whole, the ragged top and bottom edges unstretched
SEAL_SIZE = 96                     # art px; the game draws it at WaitingPopup.sealSize


def _cut(name: str, scale: float = 1.0) -> Image.Image:
    """The part, magenta keyed out (spill removed), its edge pixels recoloured from the solid ones next to them"""
    x, y, w, h = BOXES[name]
    sheet = Image.open(SHEET).convert("RGB").crop((x - 4, y - 4, x + w + 4, y + h + 4))
    keyed = Image.fromarray(np.clip(key_out(sheet), 0, 255).astype(np.uint8), "RGBA")
    keyed = keyed.crop(keyed.getchannel("A").point(lambda v: 255 if v > 40 else 0).getbbox())
    if scale != 1.0:  # resized before the edge is cleaned, so resampling leaves no pink ring
        keyed = defringe(keyed).resize((round(keyed.width * scale), round(keyed.height * scale)), Image.LANCZOS)
    a = np.asarray(defringe(keyed)).copy()
    a[..., 3] = np.asarray(keyed)[..., 3]
    return Image.fromarray(a, "RGBA")


def scroll() -> Image.Image:
    return _cut("scroll", SCROLL_SCALE)


def seal() -> Image.Image:
    piece = _cut("seal")
    side = max(piece.size)
    square = Image.new("RGBA", (side, side), (0, 0, 0, 0))
    square.paste(piece, ((side - piece.width) // 2, (side - piece.height) // 2))
    return square.resize((SEAL_SIZE, SEAL_SIZE), Image.LANCZOS)

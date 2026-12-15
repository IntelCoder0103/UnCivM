"""Place a cut-out unit on the 192x168 map-sprite canvas the way the game expects, and write its layer files."""
from pathlib import Path

from PIL import Image

from unitart.imageops import cut_layers

# 4x HexaRealm, so units stay clean at the map's 4x zoom (owner, 2026-12-15); was 192x168.
# Mostly empty, trimmed by the packer (TexturePacker.settings). The game fits it to the hex by width.
CANVAS = (384, 336)
FOOT_Y = 252   # bottom of the unit's content
RIGHT_X = 376  # military units: right edge
LEFT_X = 8     # civilian units: left edge
LIMITS = {"person": (0.62, 0.41), "ship": (0.57, 0.52), "vehicle": (0.52, 0.61), "mounted": (0.52, 0.61)}


def place_sprite(unit: Image.Image, kind: str, side: str) -> Image.Image:
    if kind not in LIMITS:
        raise ValueError(f"no map sprite for kind {kind!r}")
    unit = unit.convert("RGBA")
    unit = unit.crop(unit.getchannel("A").getbbox())
    h_max, w_max = LIMITS[kind]
    k = min(h_max * CANVAS[1] / unit.height, w_max * CANVAS[0] / unit.width)
    scaled = unit.resize((max(1, round(unit.width * k)), max(1, round(unit.height * k))), Image.LANCZOS)
    canvas = Image.new("RGBA", CANVAS, (0, 0, 0, 0))
    x = RIGHT_X - scaled.width if side == "military" else LEFT_X
    canvas.alpha_composite(scaled, (x, FOOT_Y - scaled.height))
    return canvas


def write_sprite_layers(placed: Image.Image, out_dir: Path, name: str) -> list:
    """Write name.png plus name-1.png / name-2.png when the unit has team colours.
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
    return written

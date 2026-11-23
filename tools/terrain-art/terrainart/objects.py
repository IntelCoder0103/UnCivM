"""Map objects (features, mountains, later resources/improvements/wonders) from Codex sheets in style C."""
import json
from pathlib import Path

from PIL import Image

from terrainart.geometry import TALL, TILE
from terrainart.ground import paint_ground

HERE = Path(__file__).resolve().parents[1]
MANIFEST = HERE / "objects.json"
WORK = HERE / "work/objects"
STYLE_D_TERRAIN = ("painted tabletop wargame terrain piece: soft 3D render, gentle ambient occlusion, satin painted "
                   "finish, natural soft shading, NO black outlines; the object stands directly on the background "
                   "with NO base, plinth or stand under it")
# kind -> (width as a fraction of the tile, bottom as a fraction of the hex height, centre x as a fraction)
PLACE = {"forest": (0.80, 0.86, 0.5), "hill": (0.86, 0.84, 0.5), "small": (0.60, 0.80, 0.5),
         "ice": (0.75, 0.82, 0.5), "fallout": (0.80, 0.84, 0.5), "mountain": (0.86, 0.90, 0.5),
         "resource": (0.45, 0.80, 0.38),  # left of centre, so an improvement fits beside it
         "improvement": (0.50, 0.86, 0.62),  # right of centre, beside a resource
         "city": (0.86, 0.92, 0.5), "wonder": (0.86, 0.92, 0.5)}
TALL_KINDS = {"mountain", "city", "wonder"}  # drawn on the 192x192 canvas, rising above the hex


def load_objects(path: Path = MANIFEST) -> list:
    return json.loads(Path(path).read_text(encoding="utf-8"))


def save_objects(objects: list, path: Path = MANIFEST) -> None:
    lines = ",\n".join("  " + json.dumps(o, ensure_ascii=False) for o in objects)
    Path(path).write_text("[\n" + lines + "\n]\n", encoding="utf-8")


def build_object_prompt(items: list, out_name: str) -> str:
    if len(items) != 4:
        raise ValueError(f"a sheet holds exactly 4 objects, got {len(items)}")
    lines = "\n".join(f"  ({i + 1}) {label}: {look}" for i, (label, look) in enumerate(items))
    return f"""Use your image generation tool to create ONE image of map-object art for a hex-map strategy game.
Save it in the current working directory as {out_name} (copy it there if your tool saves elsewhere).
Do not create or modify any other files.
- Landscape, 1536x1024. Exactly 4 objects in ONE horizontal row, evenly spaced, left to right:
{lines}
- Clear empty background between objects; objects must not touch each other or the image edges.
- Camera: 3/4 top-down view (looking down about 35-45 degrees), all objects on the same baseline.
- Background: perfectly flat solid magenta #FF00FF everywhere; no ground plane except what the object itself is,
  no hex tiles, no shadows on the background, no text. Avoid magenta or pink in the objects.
- No team or flag colours. Natural materials and colours only.
- Style: {STYLE_D_TERRAIN}. You must match the attached reference image's style exactly (soft lighting,
  satin paint, palette), but draw the objects listed above and ignore its round figurine bases.
- Readable when shrunk to about 64 px wide. This is not pixel art. Original designs.
"""


def place_object(img: Image.Image, kind: str) -> Image.Image:
    width_f, bottom_f, cx_f = PLACE[kind]
    size = TALL if kind in TALL_KINDS else TILE
    hex_top = size[1] - TILE[1]  # 24 px on the tall canvas, 0 otherwise
    img = img.convert("RGBA")
    img = img.crop(img.getchannel("A").getbbox())
    bottom = hex_top + round(TILE[1] * bottom_f)
    w = round(TILE[0] * width_f)
    h = round(img.height * w / img.width)
    if h > bottom:  # too tall: shrink so the object still stands on its baseline
        w, h = max(1, round(w * bottom / h)), bottom
    scaled = img.resize((w, h), Image.LANCZOS)
    out = Image.new("RGBA", size, (0, 0, 0, 0))
    out.alpha_composite(scaled, (round(TILE[0] * cx_f - w / 2), bottom - h))
    return out


def compose_mountain(peak: Image.Image, seed: int) -> Image.Image:
    """One Tiles/Mountain image: rocky painted ground hex in the bottom 168 rows plus the peak rising above it."""
    out = Image.new("RGBA", TALL, (0, 0, 0, 0))
    out.alpha_composite(paint_ground("Mountain", seed), (0, TALL[1] - TILE[1]))
    out.alpha_composite(place_object(peak, "mountain"))
    return out


def sheets(phase: int) -> list:
    objs = [o for o in load_objects() if o["phase"] == phase]
    return [objs[i:i + 4] for i in range(0, len(objs), 4)]


def padded(group: list) -> list:
    """A sheet always holds 4 objects; repeat the first ones to fill a short last sheet (extras are ignored)."""
    return (group + group * 4)[:4]


def approved_object_files() -> dict:
    """{image name: placed image} for every approved object whose processed file exists."""
    files = {}
    for o in load_objects():
        path = WORK / f"{o['image']}.png"
        if o["status"] == "approved" and path.exists():
            files[o["image"]] = Image.open(path).convert("RGBA")
    return files

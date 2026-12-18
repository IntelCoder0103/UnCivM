"""Map objects (features, mountains, later resources/improvements/wonders) from Codex sheets in style C."""
import json
from pathlib import Path

from PIL import Image

from terrainart.geometry import TALL, TILE

HERE = Path(__file__).resolve().parents[1]
MANIFEST = HERE / "objects.json"
from terrainart.sets import STYLE_D_TERRAIN  # noqa: E402,F401  (kept importable from here)


def work_dir() -> Path:
    """Sheets, cut-outs and placed objects of the active set."""
    from terrainart import sets
    return sets.active().work / "objects"


def status_key() -> str:
    """Manifest field holding the owner's approval for the active set (Modern keeps the original "status")."""
    from terrainart import sets
    name = sets.active().name
    return "status" if name == "Modern" else f"status-{name}"


def __getattr__(name):  # WORK follows the active set for older callers
    if name == "WORK":
        return work_dir()
    raise AttributeError(name)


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


def build_object_prompt(items: list, out_name: str, style: str = None, reference_line: str = None) -> str:
    """style / reference_line: a sheet's own (e.g. Realistic towns follow the realistic units), else the set's"""
    if len(items) != 4:
        raise ValueError(f"a sheet holds exactly 4 objects, got {len(items)}")
    from terrainart import sets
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
- Style: {style or sets.active().style}. {reference_line or _reference_line()}
- Readable when shrunk to about 64 px wide. This is not pixel art. Original designs.
"""


def look_for(o: dict) -> str:
    """The object's description for the active set: its own "look-<set>" if given; other sets than Modern drop the
    "(RGB about ...)" notes, which pin Modern's flat ground colours."""
    import re
    from terrainart import sets
    name = sets.active().name
    if name == "Modern":
        return o["look"]
    return o.get(f"look-{name}") or re.sub(r"\s*\(RGB about [^)]*\)", "", o["look"])


def _reference_line() -> str:
    from terrainart import sets
    if sets.active().name == "Modern":
        return ("You must match the attached reference image's style exactly (soft lighting,\n  satin paint, palette), "
                "but draw the objects listed above and ignore its round figurine bases.")
    return ("Match the realistic look, light and colours of the trees, rocks, ground and water in the attached\n  "
            "mock-up exactly, but draw only the objects listed above, each alone on the flat magenta.")


def place_object(img: Image.Image, kind: str, place: tuple = None, k: int = 1) -> Image.Image:
    """The cut-out at its kind's width and baseline, laid out in 1x tile pixels and drawn at k x them."""
    width_f, bottom_f, cx_f = place or PLACE[kind]
    size = TALL if kind in TALL_KINDS else TILE
    hex_top = size[1] - TILE[1]  # 24 px on the tall canvas, 0 otherwise
    img = img.convert("RGBA")
    img = img.crop(img.getchannel("A").getbbox())
    bottom = hex_top + round(TILE[1] * bottom_f)
    w = round(TILE[0] * width_f)
    h = round(img.height * w / img.width)
    if h > bottom:  # too tall: shrink so the object still stands on its baseline
        w, h = max(1, round(w * bottom / h)), bottom
    scaled = img.resize((w * k, h * k), Image.LANCZOS)
    out = Image.new("RGBA", (size[0] * k, size[1] * k), (0, 0, 0, 0))
    out.alpha_composite(scaled, (round(TILE[0] * cx_f - w / 2) * k, (bottom - h) * k))
    return out


def sheets(phase: int) -> list:
    objs = [o for o in load_objects() if o["phase"] == phase]
    return [objs[i:i + 4] for i in range(0, len(objs), 4)]


def sheets_for(phase: int, images: list = None) -> list:
    """[(sheet file name, objects)]: the phase's sheets of 4, or one redo sheet of only the named objects (so a few
    objects can be repainted without repainting the approved ones that share their sheet)."""
    if images:
        by_name = {o["image"]: o for o in load_objects() if o["phase"] == phase}
        return [(f"sheet-{phase}-redo.png", [by_name[n] for n in images])]
    return [(f"sheet-{phase}-{i}.png", g) for i, g in enumerate(sheets(phase), start=1)]


def place_for(o: dict) -> tuple:
    """(width, bottom, centre x) fractions for the object in the active set: its kind's, with an optional
    "width-<set>" override."""
    from terrainart import sets
    width, bottom, cx = PLACE[o["kind"]]
    return o.get(f"width-{sets.active().name}", width), bottom, cx


TOWN_FADE = 3  # px (1x) of a town's lower outline that breaks up into the ground (12 ate edge houses)
TOWN_ROSE = (12, 50)  # towns: blue above green by more than this and red by more: a rose key mix, no roof or brick
TOWN_PINK_CLEAR = 25  # towns: min(r, b) - g above this is the key seen through an arch or between leaves -> clear


def clean_cut(cut: Image.Image, o: dict) -> Image.Image:
    """The cut-out with the magenta key's leftovers removed: textured sets pull magenta out of mixed edges (unpink);
    towns first give hot pink gaps and pink edge casts the colour next to them (the units' clean_leftovers), and
    their colour is capped like the realistic units' (calm_colour). Resources are capped too, but keep their
    purple and red goods (grapes, dyes, crabs): no see-through rose."""
    from terrainart import sets
    if not sets.active().textures:
        return cut
    import numpy as np
    from terrainart.trees import unpink
    town = o.get("kind") == "city"
    if town:
        from unitart.imageops import clean_leftovers
        arr = np.asarray(cut.convert("RGBA")).copy()
        rgb = arr[..., :3].astype(np.int32)
        rose = (rgb[..., 2] - rgb[..., 1] > TOWN_ROSE[0]) & (rgb[..., 0] - rgb[..., 1] > TOWN_ROSE[1])
        arr[..., 3] = np.where(rose, 0, arr[..., 3])  # key seen through sunlit arches and leaves: see-through
        cut = clean_leftovers(Image.fromarray(arr, "RGBA"))
    cut = Image.fromarray(unpink(np.asarray(cut.convert("RGBA")), clear=TOWN_PINK_CLEAR if town else None), "RGBA")
    if town or o.get("kind") in ("resource", "improvement", "wonder"):  # as calm as the realistic units (owner
        # 2026-12-16; resources 12-17; improvements and wonders 12-18)
        from unitart.imageops import REALISTIC_COLOUR, calm_colour
        cut = calm_colour(cut, cap=o.get(f"colour-cap-{sets.active().name}", REALISTIC_COLOUR))
    if o.get("kind") == "wonder":
        cut = Image.fromarray(unviolet(np.asarray(cut.convert("RGBA"))), "RGBA")
    return cut


VIOLET_KEEP = 0.3  # share of a violet pixel's blue lead that stays


def unviolet(arr):
    """Natural wonders have no violet: the key left a blue-violet fringe in Krakatoa's water and Mount Fuji's foot
    (owner 2026-12-18). Where blue leads and red is about as strong as green, the blue's lead shrinks to grey; sea and
    sky blue (red well under green) stay."""
    import numpy as np
    rgb = arr[..., :3].astype(np.int32)
    top = np.maximum(rgb[..., 0], rgb[..., 1])
    violet = (rgb[..., 2] > top) & (rgb[..., 0] > rgb[..., 1] - 10)
    out = arr.copy()
    out[..., 2] = np.where(violet, top + (rgb[..., 2] - top) * VIOLET_KEEP, rgb[..., 2]).astype(arr.dtype)
    return out


def finish_edge(placed: Image.Image, o: dict, k: int = 1) -> Image.Image:
    """The placed object with its "edge-<set>" finish: "dissolve" breaks the whole outline up into the ground,
    "dissolve-foot" only its lower part (towns: towers and trees on the back edge stay whole)."""
    from terrainart import sets
    edge = o.get(f"edge-{sets.active().name}")
    if edge not in ("dissolve", "dissolve-foot"):
        return placed
    from terrainart.relief import dissolve_edges
    if edge == "dissolve-foot":  # towns: only soften the outline, houses at the edge keep their walls
        return dissolve_edges(placed, width=TOWN_FADE, seed=len(o["image"]), k=k, foot_only=True)
    return dissolve_edges(placed, seed=len(o["image"]), k=k)


def padded(group: list) -> list:
    """A sheet always holds 4 objects; repeat the first ones to fill a short last sheet (extras are ignored)."""
    return (group + group * 4)[:4]


def approved_object_files(k: int = 1) -> dict:
    """{image name: placed image} for every approved object whose processed file exists; with k > 1 placed again
    from its cut-out at k x the 1x tile pixels (the cut-outs hold more pixels than a 1x tile shows)."""
    from terrainart import sets
    files = {}
    for o in load_objects():
        path = work_dir() / f"{o['image']}.png"
        if o.get(status_key()) != "approved" or not path.exists():
            continue
        placed = Image.open(path).convert("RGBA")
        cut = work_dir() / f"cut-{o['image']}.png"
        if k != 1 and cut.exists():
            placed = finish_edge(place_object(Image.open(cut), o["kind"], place_for(o), k), o, k)
        elif k != 1:
            placed = placed.resize((placed.width * k, placed.height * k), Image.LANCZOS)
        files[o["image"]] = placed
    return files

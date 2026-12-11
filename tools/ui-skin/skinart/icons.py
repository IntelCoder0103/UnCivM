"""Icons: Codex redraws today's everyday icons, 16 at a time, in the chosen concept's icon style.

Each batch gets three images: a template (grey boxes on magenta, one per icon), a guide (today's icons in the same
boxes, so each icon keeps its symbol, shape and colours) and the concept's six sample icons (our own art) for the
style. The sheet is cut per box, and each new icon is fitted to its original's canvas and content box, keeping the
file name. Icons drawn white for code tints must come back near-greyscale; coloured icons keep their hue.
"""
import colorsys
import json
import re
import shutil
from dataclasses import dataclass
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

from skinart.materials import cut_sheet

REPO = Path(__file__).resolve().parents[3]
TOOL = Path(__file__).resolve().parents[1]
ICONS_JSON = TOOL / "icons.json"
WORK = TOOL / "work" / "icons"
ORIGINALS = WORK / "originals"  # today's icons, saved before the first install overwrites them

FOLDERS = {
    "StatIcons": "android/Images.Icons/StatIcons",
    "UnitActionIcons": "android/Images.ConstructionIcons/UnitActionIcons",
    "NotificationIcons": "android/Images.Icons/NotificationIcons",
    "OtherIcons": "android/Images.Icons/OtherIcons",
    "EmojiIcons": "android/Images.Icons/EmojiIcons",  # icons inside text: stat ones reuse the stat icon
}
ORDER = list(FOLDERS)
# shapes the code draws with (discs, hexes, outlines, a 1-px dot, the minimap's corner and camera frame, a diagram
# background) and other projects' logos: not symbols to restyle
EXCLUDED = {("StatIcons", "Circle"), ("OtherIcons", "Circle"), ("OtherIcons", "Hexagon"),
            ("OtherIcons", "HexagonOutline"), ("OtherIcons", "Triangle"), ("OtherIcons", "Pentagon"),
            ("OtherIcons", "Corner"), ("OtherIcons", "Camera"), ("OtherIcons", "whiteDot"),
            ("OtherIcons", "Politics-diagram-bg"), ("OtherIcons", "Discord"), ("OtherIcons", "Github"),
            # painted new in today's look, not redrawn from an original (~/Documents/unciv-ui-design/menu-icons)
            ("OtherIcons", "Offline")}
BATCH_SIZE = 16

WHITE_MAX_SATURATION = 0.12  # mean saturation of a white-role icon's opaque pixels
HUE_TOLERANCE = 25.0         # degrees a colour icon's mean hue may move

SHEET_SIZE = (1024, 1024)
CELL, GAP, MARGIN = 200, 40, 52
GUIDE_BACKGROUND = (58, 52, 46)


@dataclass(frozen=True)
class IconSpec:
    folder: str
    name: str
    role: str  # "white" (drawn white, tinted by code) or "colour"

    @property
    def key(self) -> str:
        return f"{self.folder}/{self.name}"

    @property
    def path(self) -> Path:
        return REPO / FOLDERS[self.folder] / f"{self.name}.png"

    def original(self) -> Image.Image:
        """Today's icon: the saved original, else the game's file - unless that file is already redrawn (listed in
        FULL_COLOUR_JSON), as on a fresh checkout where work/ is empty: then it stops rather than take the metal art
        for today's icon"""
        saved = ORIGINALS / self.folder / f"{self.name}.png"
        if saved.exists():
            return Image.open(saved).convert("RGBA")
        if FULL_COLOUR_JSON.exists() and self.key in json.loads(FULL_COLOUR_JSON.read_text()):
            raise FileNotFoundError(f"{self.key}: today's file is already redrawn and its original is not saved in "
                                    f"{ORIGINALS}; restore it from git (the commit before the icons were installed)")
        return Image.open(self.path).convert("RGBA")


def words(name: str) -> str:
    """'FortifyUntilHealed' -> 'Fortify until healed'"""
    parts = re.findall(r"[A-Z]?[a-z]+|[A-Z]+(?![a-z])|\d+", name.replace("_", " ").replace("-", " "))
    return " ".join([parts[0]] + [p.lower() if not p.isupper() or len(p) == 1 else p for p in parts[1:]]) if parts else name


def _opaque_hsv(img: Image.Image) -> np.ndarray:
    a = np.asarray(img.convert("RGBA"), float) / 255
    rgb = a[..., :3][a[..., 3] > 0.5]
    if len(rgb) == 0:
        return np.zeros((0, 3))
    rgb = rgb[:: max(1, len(rgb) // 4000)]  # a sample is enough for means
    return np.array([colorsys.rgb_to_hsv(*p) for p in rgb])


def _mean_hue(hsv: np.ndarray):
    """Circular mean hue in degrees of the coloured pixels, weighted by saturation; None if there are none"""
    keep = (hsv[:, 1] > 0.25) & (hsv[:, 2] > 0.2)
    if not keep.any():
        return None
    ang = hsv[keep, 0] * 2 * np.pi
    w = hsv[keep, 1]
    return float(np.degrees(np.arctan2((np.sin(ang) * w).sum(), (np.cos(ang) * w).sum())) % 360)


def role_of(original: Image.Image) -> str:
    hsv = _opaque_hsv(original)
    return "colour" if len(hsv) and hsv[:, 1].mean() >= WHITE_MAX_SATURATION else "white"


def role_ok(img: Image.Image, role: str, original: Image.Image) -> bool:
    hsv = _opaque_hsv(img)
    if len(hsv) == 0:
        return False
    if role == "white":
        return float(hsv[:, 1].mean()) < WHITE_MAX_SATURATION
    want, got = _mean_hue(_opaque_hsv(original)), _mean_hue(hsv)
    if want is None or got is None:
        return want is None and got is None
    return abs((got - want + 180) % 360 - 180) <= HUE_TOLERANCE


def fit_like(original: Image.Image, new: Image.Image, fill: float = None) -> Image.Image:
    """new's content, scaled to fit today's content box and centred on it, on a canvas of today's size; with [fill],
    a centred square of that share of the canvas instead"""
    box = original.getchannel("A").getbbox() or (0, 0, *original.size)
    if fill:
        w, h = original.size
        side = fill * min(w, h)
        box = (round((w - side) / 2), round((h - side) / 2), round((w + side) / 2), round((h + side) / 2))
    alpha = new.getchannel("A").point(lambda v: 255 if v > 8 else 0)
    content = new.crop(alpha.getbbox() or (0, 0, *new.size))
    bw, bh = box[2] - box[0], box[3] - box[1]
    scale = min(bw / content.width, bh / content.height)
    size = (max(1, round(content.width * scale)), max(1, round(content.height * scale)))
    content = content.resize(size, Image.LANCZOS)
    out = Image.new("RGBA", original.size, (0, 0, 0, 0))
    cx, cy = (box[0] + box[2]) / 2, (box[1] + box[3]) / 2
    out.alpha_composite(content, (round(cx - size[0] / 2), round(cy - size[1] / 2)))
    return out


GROW = {  # owner, 2026-12-05: these looked small in today's box; they fill this share of the canvas instead
    "UnitActionIcons/Automate": 0.86,
    "OtherIcons/ForwardArrow": 0.92,
}


def fit_icon(key: str, original: Image.Image, new: Image.Image) -> Image.Image:
    """[fit_like], with the share in [GROW] for the icons listed there (by the key of the drawing used)"""
    return fit_like(original, new, GROW.get(key))


COPY_MAX_SHAPE_DIFF = 20  # mean alpha difference (0-255, at 64 px) below which two same-named icons share one drawing


def _same_shape(a: Image.Image, b: Image.Image) -> bool:
    x, y = (np.asarray(i.resize((64, 64)).getchannel("A"), float) for i in (a, b))
    return float(np.abs(x - y).mean()) < COPY_MAX_SHAPE_DIFF


def plan_batches():
    """(batches, copies). Batch 0 is the style round's SAMPLE (already drawn); then every other icon in the four
    folders except EXCLUDED, folder by folder, in even batches of at most BATCH_SIZE. An icon with the same name
    (spaces ignored) and the same shape as one listed earlier is not drawn again: copies maps it to that icon."""
    specs, copies = list(SAMPLE), {}
    by_name = {s.name.replace(" ", "").lower(): s for s in specs}
    for folder in ORDER:
        for p in sorted((REPO / FOLDERS[folder]).glob("*.png"), key=lambda p: p.stem.lower()):
            key = f"{folder}/{p.stem}"
            if (folder, p.stem) in EXCLUDED or key in {s.key for s in SAMPLE}:
                continue
            img = Image.open(p).convert("RGBA")
            twin = by_name.get(p.stem.replace(" ", "").lower())
            if twin is not None and (folder == "EmojiIcons" or _same_shape(twin.original(), img)):
                copies[key] = twin.key
                continue
            spec = IconSpec(folder, p.stem, role_of(img))
            by_name.setdefault(p.stem.replace(" ", "").lower(), spec)
            specs.append(spec)
    rest = specs[len(SAMPLE):]
    n = -(-len(rest) // BATCH_SIZE)
    size = -(-len(rest) // n)
    return [list(SAMPLE)] + [rest[i:i + size] for i in range(0, len(rest), size)], copies


def extend_batches(path: Path = ICONS_JSON) -> list:
    """Add icons the planned list doesn't have yet (a new folder) as new batches at the end, keeping the batches
    already drawn as they are; returns the new keys"""
    data = json.loads(path.read_text())
    listed = {f"{s['folder']}/{s['name']}" for b in data["batches"] for s in b} | set(data.get("copies", {}))
    batches, copies = plan_batches()
    new_copies = {k: v for k, v in copies.items() if k not in listed}
    new = [s for b in batches for s in b if s.key not in listed]
    data.setdefault("copies", {}).update(new_copies)
    for i in range(0, len(new), BATCH_SIZE):
        data["batches"].append([{"folder": s.folder, "name": s.name, "role": s.role} for s in new[i:i + BATCH_SIZE]])
    path.write_text(json.dumps(data, indent=1) + "\n")
    return list(new_copies) + [s.key for s in new]


def write_batches(path: Path = ICONS_JSON) -> None:
    batches, copies = plan_batches()
    data = {"batches": [[{"folder": s.folder, "name": s.name, "role": s.role} for s in b] for b in batches],
            "copies": copies}
    path.write_text(json.dumps(data, indent=1) + "\n")


def load_batches(path: Path = ICONS_JSON) -> list:
    return [[IconSpec(**s) for s in b] for b in json.loads(path.read_text())["batches"]]


def load_copies(path: Path = ICONS_JSON) -> dict:
    """{key of an icon not drawn: key of the drawn icon it reuses}"""
    return json.loads(path.read_text()).get("copies", {})


def sheet_boxes(n: int) -> list:
    return [(MARGIN + (i % 4) * (CELL + GAP), MARGIN + (i // 4) * (CELL + GAP), CELL, CELL) for i in range(n)]


def draw_icon_template(batch: list, template: Path, guide: Path) -> None:
    """The layout template (grey boxes on magenta) and the guide (today's icons in the same boxes)"""
    t = Image.new("RGB", SHEET_SIZE, (255, 0, 255))
    g = Image.new("RGBA", SHEET_SIZE, GUIDE_BACKGROUND + (255,))
    dt, dg = ImageDraw.Draw(t), ImageDraw.Draw(g)
    for spec, (x, y, w, h) in zip(batch, sheet_boxes(len(batch))):
        dt.rectangle((x, y, x + w - 1, y + h - 1), fill=(190, 190, 190))
        dg.rectangle((x, y, x + w - 1, y + h - 1), fill=(84, 76, 68))
        icon = spec.original()
        icon = icon.crop(icon.getchannel("A").getbbox() or (0, 0, *icon.size))
        icon.thumbnail((int(w * 0.8), int(h * 0.8)), Image.LANCZOS)
        if icon.width < w * 0.8 and icon.height < h * 0.8:  # small originals are scaled up too
            f = min(w * 0.8 / icon.width, h * 0.8 / icon.height)
            icon = icon.resize((round(icon.width * f), round(icon.height * f)), Image.LANCZOS)
        g.alpha_composite(icon, (x + (w - icon.width) // 2, y + (h - icon.height) // 2))
    for img, path in ((t, template), (g.convert("RGB"), guide)):
        path.parent.mkdir(parents=True, exist_ok=True)
        img.save(path)


_LIGHT = ("a LIGHT icon: white and pale grey only (#FFFFFF to #C4C4C4), soft grey shading and a gentle highlight, "
          "NO colour at all and no dark outline (the game tints it)")
_COLOUR = ("keep today's colours: the same hues in the same places, and its round disc if it has one; a thin "
           "slightly darker edge of the same hue")


# Owner (2026-12-04): "we don't have to follow current style ... a better icon pack ... modern and gaming, also clear
# in small devices like mobile". Each style draws NEW symbols for the same meanings; stat colours and white roles stay.
ICON_STYLES = {
    "emblem": dict(look="bold game emblems: chunky symbols with a thick dark outline (#2A1A10), bright saturated fills, "
                        "one strong glossy highlight and a little 3D depth, like premium mobile strategy game icons",
                   white="a white and pale grey body inside the same thick dark outline"),
    "forged": dict(look="sharp forged metal: symbols cut like bevelled metal badges with crisp facets, a lit side and a "
                        "shadow side, sharp edges and chamfered corners, matching a sharp bronze-and-sand metal interface",
                   white="polished white-silver facets with a thin dark outline"),
    "flat": dict(look="bold flat modern: solid shapes in two tones (the base colour and a darker shade on one side), "
                      "thick rounded strokes, no gloss and no texture, as clean as possible at small sizes",
                 white="a solid white body with a pale grey shade on one side"),
}

# Owner on round 2: "rather than this kind of style, can we have kind of ancient/metallic style?" - three readings
_ANCIENT = ("like relics from an ancient civilisation; worn but solid, with a bright lit rim along the upper edges and "
            "a dark outline so each silhouette stays sharp on light and dark backgrounds")
ICON_STYLES.update({
    "relief": dict(look="ancient cast-metal relief: each symbol cast in raised relief like an ancient coin or medallion "
                        "emblem, soft rounded bevels, slightly worn high points, " + _ANCIENT,
                   colours="Colours: metals only - warm bronze, old gold, copper and pale silver, with dark patina in the "
                           "recesses; vary the metal between icons (gold for money, copper for production, silver for "
                           "knowledge...) so neighbours are easy to tell apart. No bright paint."),
    "cloisonne": dict(look="ancient gilded metalwork with enamel: each symbol a piece of gold or bronze jewellery-like "
                           "metalwork, with cells of coloured enamel or a small cut gem set into it, " + _ANCIENT,
                      colours="Colours: gold and bronze metal everywhere, plus ONE enamel colour per icon chosen for its "
                              "meaning (green for food, deep blue for science, red for war, violet for culture...), "
                              "deep and slightly muted like old enamel, never neon."),
    "patina": dict(look="ancient forged iron and aged bronze: each symbol hammered from dark iron or bronze, with "
                        "blue-green verdigris in the hollows and bright worn metal on the edges, " + _ANCIENT,
                   colours="Colours: dark iron, aged bronze and verdigris green-blue, with bright worn edges; a little "
                           "old gold leaf may pick out one detail per icon. No bright paint."),
})

# One sample per kind for the style round: stat icons (coloured and white) and white action, notification and menu icons
SAMPLE = [IconSpec("StatIcons", n, r) for n, r in (("Food", "colour"), ("Gold", "colour"), ("Science", "colour"),
          ("Production", "colour"), ("Culture", "colour"), ("Happiness", "colour"), ("Population", "colour"),
          ("Strength", "white"))] + \
         [IconSpec("UnitActionIcons", n, "white") for n in ("Fortify", "Sleep", "Explore", "Upgrade", "FoundCity")] + \
         [IconSpec("NotificationIcons", "NextTurn", "white"), IconSpec("OtherIcons", "Settings", "white"),
          IconSpec("OtherIcons", "Diplomacy", "white")]

from skinart.icon_meanings import MEANINGS  # noqa: E402  (keyed by folder/name)

_COLOUR_NAMES = ((15, "red"), (40, "orange"), (70, "yellow"), (165, "green"), (200, "cyan"), (255, "blue"),
                 (300, "violet"), (345, "pink"), (360, "red"))


def colour_name(original: Image.Image) -> str:
    hue = _mean_hue(_opaque_hsv(original))
    return "grey" if hue is None else next(n for limit, n in _COLOUR_NAMES if hue < limit)


def _styled_line(s: IconSpec, look: dict, free: bool = False) -> str:
    meaning = MEANINGS.get(s.key, words(s.name))
    if free:
        return f'"{words(s.name)}" ({s.key}) means {meaning}'
    if s.role == "white":
        role = (f"a LIGHT icon: {look['white']}; NO colour at all (the game tints it), so only white, greys and the "
                f"dark outline")
    else:
        c = colour_name(s.original())
        role = f"mainly {c}, as today (players know it by its {c} colour)"
    return f'"{words(s.name)}" ({s.key}) means {meaning}: {role}'


def build_icon_prompt(batch: list, style_ref: Path, out_name: str = "icons.png", guide_name: str = "guide.png",
                      style: str = None, free: bool = False, family_ref: str = None) -> str:
    w, h = SHEET_SIZE
    if style is not None:
        return _styled_prompt(batch, ICON_STYLES[style], out_name, guide_name, free, family_ref)
    lines = "\n".join(
        f'- box at x={x}, y={y}, {bw}x{bh} px: "{words(s.name)}" ({s.key}): {_LIGHT if s.role == "white" else _COLOUR}'
        for s, (x, y, bw, bh) in zip(batch, sheet_boxes(len(batch))))
    return f"""Use your image generation tool to create ONE image: a sheet of {len(batch)} icons for a compact hex-map strategy game.
Save the generated image in the current working directory as {out_name} (copy it there if your tool saves elsewhere).
Do not create or modify any other files.

Attached images:
1. The layout template ({w}x{h}): grey boxes on magenta. Paint one icon in place of each box, at the same position,
   the icon filling about 80% of its box. Leave the rest of the image flat magenta.
2. {guide_name}: today's icon for each box, at the same position. Redraw THAT icon: the same symbol, the same overall
   shape and silhouette, the same parts, so players still recognise it at a glance. Only the drawing style changes.
3. {style_ref.name}: the style to draw in: bold clean shapes, soft shading, a gentle glossy highlight on top, crisp
   edges. Draw ONLY the symbol: not the brown disc and bronze ring around these reference symbols (the game adds
   its own disc behind icons).

Icons, top to bottom, left to right:
{lines}

Background: perfectly flat solid magenta #FF00FF everywhere outside the icons. No shadows on the background, no grey
boxes left over. Never use magenta or pink inside an icon (use a violet that is clearly bluer).
No text, letters, numbers or labels anywhere, except where today's icon itself is a letter, number or punctuation mark.
Each icon stays inside its own box with clear magenta around it; an icon may be several separate shapes, all inside its box.
Icons are shown small (20 to 48 px), so shapes are bold and simple, with no fine detail and no thin lines.
All icons must clearly belong to one family. Original design: do not imitate any specific existing game's interface or art.
"""


_FREE = ("Colours: free. Give each icon the colours that suit its meaning best (e.g. warm golds for money, greens "
         "for growth, blues for knowledge, reds for war), rich and saturated, so neighbouring icons are easy to tell apart "
         "by colour alone. Today's colours and look do not matter.")


def _family(ref) -> str:
    if not ref:
        return ""
    return (f"3. {ref}: icons already approved for this pack. Draw the new icons as the same family: the same metals, "
            f"lighting, outline weight, relief depth, size in the box and level of detail. Do not redraw these.\n")


def _styled_prompt(batch: list, look: dict, out_name: str, guide_name: str, free: bool = False,
                   family_ref: str = None) -> str:
    w, h = SHEET_SIZE
    lines = "\n".join(f"- box at x={x}, y={y}, {bw}x{bh} px: {_styled_line(s, look, free)}"
                      for s, (x, y, bw, bh) in zip(batch, sheet_boxes(len(batch))))
    return f"""Use your image generation tool to create ONE image: a sheet of {len(batch)} icons for a modern mobile strategy game
on a hex map. Save the generated image in the current working directory as {out_name} (copy it there if your tool
saves elsewhere). Do not create or modify any other files.

Attached images:
1. The layout template ({w}x{h}): grey boxes on magenta. Paint one icon in place of each box, at the same position,
   the icon filling about 85% of its box. Leave the rest of the image flat magenta.
2. {guide_name}: today's old icons, ONLY to show what each box means. Do not copy them: design a new symbol for each
   meaning, better and more striking than today's.
{_family(family_ref)}
Style for every icon: {look['look']}.
{(look.get("colours", _FREE)) if free else ""}
Icons, top to bottom, left to right:
{lines}

Made for phones: every icon must be instantly clear at 20 px. One strong, simple silhouette per icon, bold shapes,
no thin lines, no small details, no tiny text; strong contrast between the symbol and its outline.
Background: perfectly flat solid magenta #FF00FF everywhere outside the icons. No shadows on the background, no grey
boxes left over. Never use magenta or pink inside an icon (use a violet that is clearly bluer).
No text, letters, numbers or labels anywhere. Each icon stays inside its own box with clear magenta around it.
All icons must clearly belong to one family. Original design: do not imitate any specific existing game's interface or art.
"""


def cut_icons(sheet: Image.Image, batch: list) -> dict:
    """{spec.key: icon on transparent} for every icon in the batch; ValueError naming any box left empty"""
    if sheet.size != SHEET_SIZE:
        sheet = sheet.resize(SHEET_SIZE, Image.LANCZOS)
    boxes = {s.key: box for s, box in zip(batch, sheet_boxes(len(batch)))}
    result = cut_sheet(sheet, boxes)
    if result.missing:
        raise ValueError(f"no icon found in the boxes for {', '.join(result.missing)}")
    return result.pieces


def batch_dir(number: int) -> Path:
    return WORK / f"batch{number:02d}"


def fitted_path(number: int, spec: IconSpec) -> Path:
    return batch_dir(number) / "fitted" / spec.folder / f"{spec.name}.png"


FULL_COLOUR_JSON = REPO / "android/assets/jsons/FullColourIcons.json"


def record_full_colour(keys, path: Path = FULL_COLOUR_JSON) -> None:
    """Add keys to the game's list of redrawn full-colour icons (it skips dark contrast tints on these)"""
    have = set(json.loads(path.read_text())) if path.exists() else set()
    path.write_text(json.dumps(sorted(have | set(keys)), indent=1) + "\n")


FLAT_ROOT = REPO / "android/Images.Icons/FlatIcons"


def flat_path(spec: IconSpec) -> Path:
    """Where today's flat symbol of a redrawn icon stays in the game, as `FlatIcons/<folder>/<name>`, for buttons with a
    label: they show it in the skin's disc (owner, 2026-12-05: on a metal button the raw metal icon doesn't fit)"""
    return FLAT_ROOT / spec.folder / f"{spec.name}.png"


def _is_dark(image: Image.Image) -> bool:
    """Whether [image] is a black glyph: its opaque pixels are dark on average (every channel's mean below 40%) and
    almost none are coloured (Fire, Puppet or WLTKD are dark on average but keep their colours)"""
    pixels = [p for p in image.getdata() if p[3] > 128]
    if not pixels:
        return False
    coloured = sum(1 for p in pixels if max(p[:3]) - min(p[:3]) > 60)
    return coloured < 0.05 * len(pixels) and all(sum(p[i] for p in pixels) / len(pixels) < 0.4 * 255 for i in range(3))


def write_flat_copies(originals: Path = ORIGINALS, dest: Path = FLAT_ROOT) -> list:
    """Copy every saved original except the text icons (never on a button) to [dest]; returns their keys"""
    written = []
    for path in sorted(originals.glob("*/*.png")):
        if path.parent.name == "EmojiIcons":
            continue
        target = dest / path.parent.name / path.name
        target.parent.mkdir(parents=True, exist_ok=True)
        image = Image.open(path).convert("RGBA")
        if _is_dark(image):  # drawn black for today's white disc: white on the skin's dark disc
            image = Image.merge("RGBA", (*Image.new("RGB", image.size, (255, 255, 255)).split(), image.getchannel("A")))
        image.save(target)
        written.append(f"{path.parent.name}/{path.stem}")
    return written


def install(number: int, names=None) -> list:
    """Write a batch's fitted icons (all, or only those named) over today's files, saving each original first, and
    record them as full-colour icons. A copy listed after its twin was cut is fitted from the twin's drawing."""
    done = []
    batch = load_batches()[number]
    in_batch = {s.key for s in batch}
    copies = [IconSpec(*k.split("/", 1), "copy") for k, src in load_copies().items() if src in in_batch]
    for spec in batch + copies:
        if names and spec.name not in names and spec.key not in names:
            continue
        new = fitted_path(number, spec)
        if not new.exists() and spec.role == "copy":
            twin = fitted_path(number, IconSpec(*load_copies()[spec.key].split("/", 1), "copy"))
            if twin.exists():
                new.parent.mkdir(parents=True, exist_ok=True)
                fit_icon(load_copies()[spec.key], spec.original(), Image.open(twin).convert("RGBA")).save(new)
        if not new.exists():
            raise FileNotFoundError(new)
        saved = ORIGINALS / spec.folder / f"{spec.name}.png"
        if not saved.exists():
            saved.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(spec.path, saved)
        shutil.copy2(new, spec.path)
        done.append(spec.key)
    record_full_colour(done)
    write_flat_copies()
    return done


def compare_board(batch: list, new: dict) -> Image.Image:
    """Today's icon and the new one per row: large on dark and on sand, then small (24 px) on a bronze disc as the
    game shows them"""
    row, pad = 120, 10
    cols = [("dark", (42, 32, 24)), ("sand", (230, 211, 179))]
    width = pad + 2 * (2 * (100 + pad)) + 4 * (40 + pad) + 40
    board = Image.new("RGBA", (width, pad + len(batch) * row), (24, 20, 16, 255))
    d = ImageDraw.Draw(board)
    for i, spec in enumerate(batch):
        y = pad + i * row
        icons = [spec.original(), new.get(spec.key)]
        x = pad
        for _, bg in cols:
            for icon in icons:
                d.rectangle((x, y, x + 99, y + 99), fill=bg)
                if icon is not None:
                    big = icon.copy()
                    big.thumbnail((90, 90), Image.LANCZOS)
                    board.alpha_composite(big, (x + (100 - big.width) // 2, y + (100 - big.height) // 2))
                x += 100 + pad
        for icon in icons:
            for tint in ((255, 255, 255), (40, 30, 22)):
                d.ellipse((x, y + 30, x + 39, y + 69), fill=(110, 80, 50) if tint[0] > 100 else (226, 208, 176))
                if icon is not None:
                    small = icon.copy()
                    small.thumbnail((24, 24), Image.LANCZOS)
                    if False:  # full-colour icons are drawn untinted
                        a = np.asarray(small, float)
                        a[..., :3] *= np.array(tint, float) / 255
                        small = Image.fromarray(a.astype(np.uint8), "RGBA")
                    board.alpha_composite(small, (x + (40 - small.width) // 2, y + 30 + (40 - small.height) // 2))
                x += 40 + pad
    return board

"""Nation emblems (owner 2026-12-11: "i like the nation icons like this ... redesign with Codex"): Codex paints them
twelve to a sheet (glossy enamel in the nation's colour, a gold rim, the symbol in raised gold); this cuts each one
out, makes it a round square image and installs it as the nation's portrait, listed as full-colour art so the game
draws it whole with no tinted disc behind it."""
import json
import re
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

from .icons import FULL_COLOUR_JSON, record_full_colour
from .materials import cut_sheet

REPO = Path(__file__).resolve().parents[3]
NATIONS_JSON = REPO / "android/assets/jsons/Civ V - Gods & Kings/Nations.json"
OUT = REPO / "android/Images.NationIcons/NationPortraits"

SHEET = (1536, 1024)
EMBLEM_SIZE = 128   # the biggest the game shows them (nation picker, diplomacy), so smaller uses only shrink
CITY_STATE = "CityState"   # painted with the rest, but city states keep their own look: not installed


def _grid(cols=4, rows=3, margin=40, gap=40):
    w = (SHEET[0] - 2 * margin - gap * (cols - 1)) // cols
    h = (SHEET[1] - 2 * margin - gap * (rows - 1)) // rows
    return [(margin + c * (w + gap), margin + r * (h + gap), w, h) for r in range(rows) for c in range(cols)]


GRID = _grid()


def sheet_names() -> list:
    """The nations in sheet order, twelve per sheet: the major nations as Nations.json lists them, then CityState"""
    data = json.loads(re.sub(r"//.*", "", NATIONS_JSON.read_text()))
    names = [n["name"] for n in data if "cityStateType" not in n and n["name"] != "Spectator"]
    return names + [CITY_STATE]


def _round(piece: Image.Image) -> Image.Image:
    """The piece centred in a square, resized to EMBLEM_SIZE, cut to a clean circle (no magenta fringe at the rim)"""
    side = max(piece.size)
    square = Image.new("RGBA", (side, side), (0, 0, 0, 0))
    square.paste(piece, ((side - piece.width) // 2, (side - piece.height) // 2))
    big = EMBLEM_SIZE * 4
    mask = Image.new("L", (big, big), 0)
    ImageDraw.Draw(mask).ellipse((2, 2, big - 3, big - 3), fill=255)
    mask = mask.resize((EMBLEM_SIZE, EMBLEM_SIZE), Image.LANCZOS)
    out = square.resize((EMBLEM_SIZE, EMBLEM_SIZE), Image.LANCZOS)
    a = np.asarray(out).copy()
    inside = np.asarray(mask) > 0
    a[..., 3] = np.where(inside, np.maximum(a[..., 3], np.asarray(mask)), 0)
    a[..., 3] = np.minimum(a[..., 3], np.asarray(mask))
    return Image.fromarray(a, "RGBA")


def cut(sheet: Image.Image, names: list) -> dict:
    """{name: emblem} for one sheet, its emblems taken in grid order"""
    boxes = {name: box for name, box in zip(names, GRID)}
    result = cut_sheet(sheet.convert("RGB"), boxes)
    if result.missing:
        raise ValueError(f"no emblem found for {result.missing}")
    return {name: _round(result.pieces[name]) for name in names}


def install(pieces: dict, out: Path = OUT, listing: Path = FULL_COLOUR_JSON) -> list:
    """Write the emblems as NationPortraits/<name>.png (city states excepted); returns the keys written"""
    out.mkdir(parents=True, exist_ok=True)
    keys = []
    for name, image in pieces.items():
        if name == CITY_STATE:
            continue
        image.save(out / f"{name}.png")
        keys.append(f"NationPortraits/{name}")
    record_full_colour(keys, listing)
    return keys


def install_sheets(sheets: list) -> list:
    """Cut and install every painted sheet ([sheet 0, sheet 1, ...] paths)"""
    names = sheet_names()
    keys = []
    for i, path in enumerate(sheets):
        keys += install(cut(Image.open(path), names[i * 12:(i + 1) * 12]))
    return keys

"""Skin frames built from the chosen style's Codex pieces ("sharp & metal", tools/ui-skin/materials).

Each piece is a whole frame painted by Codex. The builder cleans it and fits it to the size a slot needs:
- edges: pixels Codex blended with its magenta background take the colour of the nearest solid pixel;
- middle: the part that stretches gets one colour per row (buttons keep their top-to-bottom shade) or one colour
  altogether (windows), so no texture sits behind text and stretching shows no seams;
- states come from the same piece, so they always line up: hover lighter, pressed darker and set in, disabled
  greyed, pale greyscale for code tints.
Sizes are in art pixels: the skin draws the art at half size (ninePatchScale 0.5).
"""
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path

import numpy as np
from PIL import Image
from scipy import ndimage

from .recolour import dim

MATERIALS_DIR = Path(__file__).resolve().parents[1] / "materials"
# the Minimal skin's rounded shape (its nine-patch border stripped), recoloured for plain pills
MINIMAL_ROUNDED = MATERIALS_DIR.parents[2] / "android/Images.Skin/Skins/Minimal/roundedEdgeRectangle.9.png"
# the solid plates' dark brown field (the mock-up's pane), and a pressed button's lighter one
DARK_GOLD_SOLID = {"dark_gold_solid": (40, 29, 20), "dark_gold_button": (40, 29, 20), "dark_gold_button_lit": (78, 58, 36)}
DARK_GOLD_FIELD_ALPHA = 128   # the corner plates' dark field at half opacity, over the map
STATES = ("normal", "hover", "pressed", "disabled", "pale")


@dataclass(frozen=True)
class Material:
    file: str | None          # piece under materials/; None for parts cut by _special()
    caps: tuple               # (left, top, right, bottom) frame margins in the piece's own pixels
    fill: str = "rows"        # rows: each row of the middle one colour; cols: each column; flat: centre one colour; none
    scale: float = 1.0        # piece pixels -> art pixels
    like: str | None = None   # first resized to this material's piece, so a widget's pieces line up
    tone: float = 1.0         # brightness factor, so the labels on it reach 4.5:1 contrast
    rim: float = 1.0          # the caps (frame) drawn this much wider, the middle narrower; the piece keeps its size
    outline: bool = True      # False: a painted piece's dark outline cut away, its bevel is the edge
    dull: tuple | None = None  # (grey, dark) for recolour.dim: the piece greyed that far and darkened, e.g. disabled


_BUTTON_CAPS = (20, 16, 20, 20)   # the design button: chamfered corners, bevel band, bottom lip
_KIND_CAPS = (18, 16, 18, 18)     # the button-kinds sheet, which gives only the faces and rim tints
_KIND_TONES = {"gold": 1.0, "silver": 1.0, "crimson": 1.0,
               "steel": 0.78,    # light text read only 3.9:1 on the painted face
               "emerald": 0.88}  # 4.7:1, too little near the top
_TOPBAR_CAPS = (48, 30, 48, 30)  # the bar piece: the cut corners (24 px) and the metal band (14)
_TOPBAR_RIVET_ROWS = (40, 78)
_TOPBAR_RIVET_COLS = ((16, 45), (15, 42))  # (from, to) columns counted from the piece's left end, then its right end
_TOPBAR_SEAM = 4                   # rows of sand each half keeps to stretch
# owner 2026-12-11, the top bar: Codex's blank bars, one per look the owner tries (mock-ups round-1211/concepts-topbar)
@dataclass(frozen=True)
class BarArt:
    sheet: str      # under materials/
    box: tuple      # (x, y, w, h) of one bar on the sheet
    scale: float    # sheet px -> art px: the piece about 64 art px tall, as the old bar
    caps: tuple     # art px (scaled): the end pieces, the top edge, the bottom line and its lip
    fill: str       # the stretched middle: flat (one colour) or none (stretched along, e.g. wood grain)
    rail: bool = False  # the wood mock-up's thick rail and brass balls in place of its own bottom line (topbar_rail)


TOP_BARS = {
    # option 2, owner 2026-12-11 "matching design": a strip of the mock-up's own band (concepts-topbar.png, bar 2,
    # x 1215-1290 y 353-430, between the stats and the divider): gold line, warm charcoal lit from the top, gold rail
    # owner 2026-12-11, circling the wood mock-up's bottom border: "can you add this kind of bottom border": its rail
    # and brass balls (caps: the balls, and the rail with the ball tops - topbar_rail.ends() and below(), scaled)
    "dark_topbar": BarArt("topbar/dark_mockup_strip.png", (16, 16, 75, 78), 0.85, (28, 4, 28, 29), "none", rail=True),
    # option 1: walnut, bronze corner scrolls kept whole by the caps; stretches only through the stems (sheet rows 90-95)
    "wood_topbar": BarArt("topbar/wood_parts.png", (39, 120, 1457, 170), 0.38, (45, 34, 45, 28), "none"),
}
_CHECK_SCALE = 62 / 109       # 109 px piece -> 62 art px -> 31 px on screen, as Minimal's check box

SAND_BAND_TONE = 0.86          # a header band on the sand panels: darker sand, ink still reads

CAST_METALS = ("whitesilver", "bronze", "gold", "silver", "steel", "emerald", "crimson", "brightsilver", "chromesilver")
MENU_METALS = {"menusteel": "steel"}
# Leaving (close, back, exit, cancel): owner 2026-12-10 "don't use silver button, doesn't look good", then picked L4
# of the mock-ups (~/Documents/unciv-ui-design/leave-buttons): Codex's cast bronze, every state, only darker
LEAVE_TONE = 0.62
# The main menu's fantasy plates (owner 2026-12-10: "make all borders very fantasy", taller buttons, "2a and 3b looks
# good", "try those"): Codex painted every state (~/Documents/unciv-ui-design/cast-buttons/fantasy.py), cut to
# FANTASY_PIECE px; name -> (each ornamented end, the border band at top and bottom) in piece px
FANTASY_PIECE = (642, 176)   # cut at the art size, so nothing here resamples (and rings at) their edges
# darkkey (owner, after mock-ups: "dark plate plus gold key frame recolored to dark", "use K1 border + D0 content
# color"): goldkey's painted frame in gunmetal around darkscroll's painted face, recombined by fantasy.py darkkey
FANTASY_PLATES = {"darkscroll": (110, 37), "goldkey": (92, 39), "darkkey": (92, 39)}
FANTASY_HEIGHT = 176   # art px: 88 on screen, today's menu button is 68   # main menu cuts of a painted metal: {kind name: metal}
CAST_STATES = ("normal", "hover", "pressed", "disabled")  # each painted; other states come from code as before
# Disabled cast buttons (owner 2026-12-13, picked A of the mock-up): the metal's own normal piece, duller and darker,
# instead of Codex's grey disabled piece with its silver rim (owner: no silver). Gold, being light, goes darker still,
# so the same light label reads 4.5:1 on every metal; so do the light silvers
DISABLED_DULL = (0.35, 0.6)
_LIGHT_METALS = {"gold": 0.42, "silver": 0.38}
_MENU_ONLY = ("whitesilver", "brightsilver", "chromesilver")   # the main menu's old silvers keep Codex's own disabled


def _cast_dull(metal: str, state: str):
    if state != "disabled" or metal in _MENU_ONLY:
        return None
    return (DISABLED_DULL[0], _LIGHT_METALS[metal]) if metal in _LIGHT_METALS else DISABLED_DULL


def _cast_file(metal: str, state: str) -> str:
    return f"buttons/cast/{metal}_{'normal' if _cast_dull(metal, state) else state}.png"


MATERIALS: dict[str, Material] = {
    "window": Material("sandmetal/window.png", (48, 48, 48, 48), "flat"),
    "inner": Material("sandmetal/inner.png", (20, 20, 20, 20), "flat"),
    "title": Material("sandmetal/title.png", (40, 24, 40, 24), "flat"),  # the design's title plate (3 header slots)
    "tab": Material("sandmetal/tab.png", (34, 12, 34, 12)),
    "tab_active": Material("sandmetal/tab_active.png", (34, 12, 34, 12), like="tab"),
    "field": Material("sandmetal/field.png", (18, 22, 18, 16)),
    # The world screen's top bar: light sand in a metal frame, its rivets taken out; cut in two for its two rows
    "topbar": Material(None, _TOPBAR_CAPS, "flat"),
    **{kind: Material(None, bar.caps, bar.fill) for kind, bar in TOP_BARS.items()},
    **{f"{kind}_top": Material(None, bar.caps[:3] + (0,), "none") for kind, bar in TOP_BARS.items()},
    **{f"{kind}_bottom": Material(None, (bar.caps[0], 0) + bar.caps[2:], "none") for kind, bar in TOP_BARS.items()},
    "topbar_top": Material(None, _TOPBAR_CAPS[:3] + (0,), "none"),
    "topbar_bottom": Material(None, (_TOPBAR_CAPS[0], 0) + _TOPBAR_CAPS[2:], "none"),
    "dropdown": Material("sandmetal/dropdown.png", (20, 14, 66, 14), scale=0.74),
    "check": Material("sandmetal/check.png", (24, 24, 24, 24), "none", _CHECK_SCALE),
    "check_on": Material("sandmetal/check_on.png", (24, 24, 24, 24), "none", _CHECK_SCALE, like="check"),
    # Owner: "border of buttons is not same as design" - every kind wears the design sheet's button frame
    "bronze": Material("sandmetal/button.png", _BUTTON_CAPS),
    **{kind: Material(None, _BUTTON_CAPS) for kind in _KIND_TONES},
    # the buttons in the relief icons' cast metal, every state painted by Codex (owner 2026-12-09: "redesign buttons
    # again with similar way - various metals", "all art work, use codex"): ~/Documents/unciv-ui-design/cast-buttons/
    # metals.py; 322 x 123 -> 262 x 100 art px; caps: chamfer, outline, bevel. "cast_<metal>@<state>" per state
    # brightsilver is the main menu's: owner 2026-12-10 "border is too thin when it rendered on main screen"
    **{f"cast_{metal}{at}": Material(_cast_file(metal, state), (20, 13, 20, 14), "none", 100 / 123,
                                     rim=1.8 if metal == "brightsilver" else 1.0,
                                     outline=metal != "brightsilver",   # owner: "but why see black outline?"
                                     dull=_cast_dull(metal, state))
       for metal in CAST_METALS for state in CAST_STATES for at in ((f"@{state}",) if state != "normal" else ("", "@normal"))},
    # the dark main menu (owner 2026-12-10: "can we have dark button on the main menu? with white icon and label?"):
    # Codex's painted steel, its rim as wide as the silver menu's; the dark outline kept, it edges the plate on the map
    **{f"cast_{menu}{at}": Material(f"buttons/cast/{metal}_{state}.png", (20, 13, 20, 14), "none", 100 / 123, rim=1.8)
       for menu, metal in MENU_METALS.items() for state in CAST_STATES
       for at in ((f"@{state}",) if state != "normal" else ("", "@normal"))},
    **{f"cast_darkbronze{at}": Material(_cast_file("bronze", state), (20, 13, 20, 14), "none", 100 / 123,
                                        tone=LEAVE_TONE, dull=_cast_dull("bronze", state))
       for state in CAST_STATES for at in ((f"@{state}",) if state != "normal" else ("", "@normal"))},
    **{f"fantasy_{name}{at}": Material(f"buttons/fantasy/{name}_{state}.png", (end, band, end, band), "none",
                                       FANTASY_HEIGHT / FANTASY_PIECE[1])
       for name, (end, band) in FANTASY_PLATES.items() for state in CAST_STATES
       for at in ((f"@{state}",) if state != "normal" else ("", "@normal"))},
    # The Realistic skin's main menu button, white gold (owner 2026-12-18 picked mock-up H; ~/Documents/unciv-ui-design/
    # realistic-skin/whitegold.py): one whole painted picture the game scales to the button, nothing fixed ("we don't
    # need stretch - as all buttons have same ratio")
    "whole_whitegold": Material("buttons/fantasy/whitegold_whole.png", (0, 0, 0, 0), "none"),
    "slider_track": Material(None, (16, 8, 16, 8), scale=0.8),
    "slider_fill": Material(None, (16, 8, 16, 8), scale=0.8),
    "slider_knob": Material(None, (18, 21, 18, 21), "none"),
    "scroll_knob": Material(None, (6, 10, 6, 10), "cols"),
    "plain": Material(None, (2, 2, 2, 2), "none"),  # white, for slots the skin only colours
    # the text panes' frame: the plain pane with a burnt edge inside its rim; the engine tiles the paper inside
    "paper_frame": Material(None, (20, 20, 20, 20), "none"),
    # Owner: "for select option, make it simple" - flat, square, no bevel
    "list_selection": Material(None, (2, 2, 2, 2), "none"),
    "list_background": Material(None, (6, 6, 6, 6), "none"),
    "list_fill": Material(None, (2, 2, 2, 2), "none"),
    "sand": Material(None, (2, 2, 2, 2), "none"),       # the inner panel's sand with its rim cut away
    "sand_band": Material(None, (2, 2, 2, 2), "none"),  # the same sand, darker: a header band without a rim
    # the city's panels (owner 2026-12-10: "ruff boundaries", "textures like wood or paper", picked P1 parchment):
    # Codex's parchment with its torn edge kept whole; the paper inside is tiled by the game (slots.CITY_PAPER_IMAGE)
    "parchment": Material("panels/parchment.png", (48, 48, 48, 48), "none"),
    # the country cards: Codex's golden frame with filigree corners (owner 2026-12-10 picked G1 of four), corners whole
    "nation_card": Material("cards/gold_filigree.png", (84, 72, 84, 72), "none", 0.8),
    "parchment_band": Material(None, (2, 2, 2, 2), "none"),  # its middle, darker: the header band inside a panel
    # the map screen's corner (owner 2026-12-11 "keep M3, and just change bottom for M1"): the plates M3 "dark and
    # gold", the tech cards' gold plate (Codex, materials/techtree), its leaf-sprig corners whole, at a third of the
    # size; the minimap in M1's cast bronze frame (Codex, cut in minimap.py)
    "dark_gold": Material(None, (120, 120, 120, 120), "none", 1 / 3),
    # owner 2026-12-11 "improve neightbors pane like design": the same plate solid and dark brown for the online
    # world's neighbour pane, and smaller (thin rim) for its "Go to" buttons, lit when pressed
    "dark_gold_solid": Material(None, (120, 120, 120, 120), "none", 1 / 3),
    "dark_gold_button": Material(None, (120, 120, 120, 120), "none", 1 / 6),
    "dark_gold_button_lit": Material(None, (120, 120, 120, 120), "none", 1 / 6),
    # Minimal's rounded shape in sand, its corners as round on screen (Minimal draws at 1, this skin at 1/2)
    "pill": Material(None, (19, 19, 20, 21), "none", 2.0),
    "m1_frame": Material(None, (90, 90, 90, 90), "none", 0.33),
    "waiting_scroll": Material(None, (75, 22, 70, 15), "none"),
    "ribbon_dark": Material(None, (38, 4, 37, 10), "none"),   # kingdom_pieces.RIBBON_CAPS
    "ribbon_gold": Material(None, (38, 4, 37, 10), "none"),  # waiting.SCROLL_CAPS; ~76 px tall on screen  # owner: "make frame border thiner" (was 0.55)
}

LIST_HIGHLIGHT = (128, 90, 54)   # the chosen option: a flat bronze bar (light text reads 5:1 on it)
LIST_FILL = (46, 32, 22)         # the open list: dark brown, as the fields
LIST_EDGE = (170, 126, 74)       # its thin bronze edge, 4 art px = 2 px on screen


def frame_margins(kind: str) -> tuple:
    """(left, top, right, bottom) art pixels that never stretch: the nine-patch's corners and edges"""
    m = MATERIALS[kind]
    return tuple(round(round(c * m.rim) * m.scale) for c in m.caps)


def compose(kind: str, size: tuple | None = None, state: str = "normal") -> Image.Image:
    """The frame of material `kind` in `state`, its stretchable middle resampled so the image is `size` (w, h)
    art pixels; None keeps the piece's own size"""
    if kind.startswith(("cast_", "fantasy_")) and "@" not in kind and state in CAST_STATES:  # Codex painted this state
        kind, state = f"{kind}@{state}", "normal"
    img = _prepared(kind)
    if size is not None:
        img = fit_middle(img, frame_margins(kind), size)
    return _STATE_FNS[state](img, frame_margins(kind))


# --- pieces ---------------------------------------------------------------------------------------------------

def defringe(img: Image.Image) -> Image.Image:
    """Pixels that are see-through or purple (magenta blended in) take the colour of the nearest solid pixel"""
    a = np.asarray(img.convert("RGBA"), float).copy()
    r, g, b, al = a[..., 0], a[..., 1], a[..., 2], a[..., 3]
    purple = (r > g + 30) & (b > g + 30)
    solid = (al >= 250) & ~purple
    if not solid.any():
        return img.convert("RGBA")
    _, (iy, ix) = ndimage.distance_transform_edt(~solid, return_indices=True)
    fix = ~solid
    a[..., :3][fix] = a[..., :3][iy[fix], ix[fix]]
    return Image.fromarray(np.round(a).astype(np.uint8), "RGBA")


def solid_outline(img: Image.Image, width: int = 3) -> Image.Image:
    """A Codex-painted piece cut from magenta with an even dark outline: the outer `width` pixels of its shape take the
    outline's own dark ink, fully opaque, and the soft fringe outside fades in that ink. Codex lights the art from the
    upper left, so its left and top outline is thin, and keying out the magenta left it half see-through and pink"""
    a = np.asarray(img.convert("RGBA"), float).copy()
    alpha = np.clip(a[..., 3] * 2, 0, 255)
    inside = alpha >= 128
    ring = inside & ~ndimage.binary_erosion(inside, iterations=width)
    lum = a[..., :3].mean(2)
    dark = ring & (lum < 60) & (a[..., 3] >= 250)
    ink = np.median(a[..., :3][dark], axis=0) if dark.sum() >= 20 else np.array([8.0, 6.0, 6.0])
    ink = np.full(3, ink.mean())   # neutral: the painted edge carries some of the keyed-out magenta
    a[..., :3][ring | ~inside] = ink
    a[..., 3] = np.where(inside, 255, alpha)
    return Image.fromarray(np.round(a).astype(np.uint8), "RGBA")


def without_outline(img: Image.Image, most: int = 6) -> Image.Image:
    """`img` with its dark outline cut away: layer after layer of its shape's edge, while the layer is dark, becomes
    see-through (at most `most` layers), so the painted bevel inside is the edge; then fitted back to the full size"""
    a = np.asarray(img.convert("RGBA"), float).copy()
    lum = a[..., :3].mean(2)
    for _ in range(most):
        inside = a[..., 3] >= 128
        layer = inside & ~ndimage.binary_erosion(inside)
        if not layer.any() or np.median(lum[layer]) >= 60:
            break
        a[..., 3][layer & (lum < 70)] = 0
        a[..., 3][~inside] = 0
    out = Image.fromarray(np.round(a).astype(np.uint8), "RGBA")
    box = out.getchannel("A").point(lambda v: 255 if v >= 128 else 0).getbbox()
    return out.crop(box).resize(img.size, Image.LANCZOS) if box else out


def wider_rim(img: Image.Image, caps: tuple, factor: float) -> Image.Image:
    """`img` with its caps (left, top, right, bottom) resampled `factor` times wider and its middle narrower, same
    size: a nine-slice fit of the painted frame, nothing repainted"""
    w, h = img.size
    l, t, r, b = caps
    nl, nt, nr, nb = (round(c * factor) for c in caps)
    cols = ((0, l, nl), (l, w - r, w - nl - nr), (w - r, w, nr))
    rows = ((0, t, nt), (t, h - b, h - nt - nb), (h - b, h, nb))
    out = Image.new("RGBA", (w, h))
    y = 0
    for y0, y1, nh in rows:
        x = 0
        for x0, x1, nw in cols:
            out.paste(img.crop((x0, y0, x1, y1)).resize((nw, nh), Image.LANCZOS), (x, y))
            x += nw
        y += nh
    return out


def _load(file: str, tone: float = 1.0) -> Image.Image:
    img = defringe(Image.open(MATERIALS_DIR / file))
    if file.startswith("buttons/cast/"):   # Codex's cast metals: their outline evened out, the art inside as painted
        img = solid_outline(img)
    return img if tone == 1.0 else _with_rgb(img, np.asarray(img, float)[..., :3] * tone)


def _scaled(img: Image.Image, scale: float) -> Image.Image:
    if scale == 1.0:
        return img
    return img.resize((max(1, round(img.width * scale)), max(1, round(img.height * scale))), Image.LANCZOS)


def _hjoin(left: Image.Image, right: Image.Image) -> Image.Image:
    out = Image.new("RGBA", (left.width + right.width, left.height))
    out.paste(left, (0, 0))
    out.paste(right, (left.width, 0))
    return out


_SLIDER_ROWS = (7, 40)       # the groove's rows in the slider piece
_KNOB_BOX = (163, 0, 203, 46)


def _special(kind: str) -> Image.Image:
    """Parts cut from a piece: the slider's groove, gold fill and gem knob, and a small bar for scroll knobs"""
    if kind in _KIND_TONES:
        return _framed(kind, "bronze")
    if kind == "dark_gold":  # owner 2026-12-11 "add opacity (i.e 50%) to background": the dark field half see-through
        from .techtree import BOXES, GOLD, _field, _keyed, cast
        part = _keyed(BOXES["card"])
        field = _field(np.asarray(part))
        out = np.asarray(cast(part, GOLD)).copy()
        out[..., 3][field] = DARK_GOLD_FIELD_ALPHA
        return Image.fromarray(out, "RGBA")
    if kind in DARK_GOLD_SOLID:
        from .techtree import BOXES, GOLD, _field, _keyed, cast
        part = _keyed(BOXES["card"])
        field = _field(np.asarray(part))
        out = np.asarray(cast(part, GOLD)).copy()
        out[..., :3][field] = DARK_GOLD_SOLID[kind]
        out[..., 3][field] = 240
        return Image.fromarray(out, "RGBA")
    if kind == "pill":  # owner 2026-12-11 "remove frames on ... small notifications": the plain rounded shape in sand
        from .ninepatch import read_ninepatch
        shape, _, _ = read_ninepatch(MINIMAL_ROUNDED)
        a = np.asarray(shape.convert("RGBA")).copy()
        a[..., :3] = np.asarray(_special("sand"))[0, 0, :3]
        return Image.fromarray(a, "RGBA")
    if kind == "waiting_scroll":
        from . import waiting
        return waiting.scroll()
    if kind == "m1_frame":
        from . import minimap
        return minimap.frame()
    if kind == "list_selection":
        return Image.new("RGBA", (8, 8), LIST_HIGHLIGHT + (255,))
    if kind == "list_fill":
        return Image.new("RGBA", (8, 8), LIST_FILL + (255,))
    if kind == "list_background":
        panel = Image.new("RGBA", (16, 16), LIST_EDGE + (255,))
        panel.paste(Image.new("RGBA", (8, 8), LIST_FILL + (255,)), (4, 4))
        return panel
    if kind == "paper_frame":
        return _paper_frame()
    if kind == "topbar":
        return _topbar()
    if kind in ("ribbon_dark", "ribbon_gold"):
        from .kingdom_pieces import ribbon
        return ribbon(kind)
    if kind in TOP_BARS:
        from .techtree import _keyed
        bar = TOP_BARS[kind]
        keyed = _keyed(bar.box, MATERIALS_DIR / bar.sheet)
        a = np.asarray(defringe(keyed)).copy()
        a[..., 3] = np.asarray(keyed)[..., 3]
        piece = Image.fromarray(a, "RGBA")
        if bar.rail:
            from .topbar_rail import with_rail
            piece = with_rail(piece)
        return piece.resize((round(piece.width * bar.scale), round(piece.height * bar.scale)), Image.LANCZOS)
    if kind.endswith(("_top", "_bottom")) and kind.rsplit("_", 1)[0] in TOP_BARS:  # each row of the bar: its half
        whole = kind.rsplit("_", 1)[0]
        bar = _prepared(whole)
        t, b = TOP_BARS[whole].caps[1], TOP_BARS[whole].caps[3]
        box = ((0, 0, bar.width, t + _TOPBAR_SEAM) if kind.endswith("_top")
               else (0, bar.height - b - _TOPBAR_SEAM, bar.width, bar.height))
        return bar.crop(box)
    if kind in ("topbar_top", "topbar_bottom"):  # each row of the bar: its half of the piece, meeting in sand
        bar = _prepared("topbar")
        t, b = _TOPBAR_CAPS[1], _TOPBAR_CAPS[3]
        box = (0, 0, bar.width, t + _TOPBAR_SEAM) if kind == "topbar_top" else (0, bar.height - b - _TOPBAR_SEAM, bar.width, bar.height)
        return bar.crop(box)
    if kind == "parchment_band":  # the parchment's calm middle, toned like the sand band so the ink still reads
        piece = _load(MATERIALS["parchment"].file)
        w, h = piece.size
        a = np.asarray(piece.crop((w // 2 - 100, h // 2 - 40, w // 2 + 100, h // 2 + 40)).convert("RGBA"), float)
        a[..., :3] *= SAND_BAND_TONE
        return Image.fromarray(np.clip(np.round(a), 0, 255).astype(np.uint8), "RGBA")
    if kind in ("sand", "sand_band"):  # owner: panels "has same border as button" -> the sand alone
        inner = _prepared("inner")
        rgb = np.asarray(inner, float)[inner.height // 2, inner.width // 2, :3]
        if kind == "sand_band":
            rgb = rgb * SAND_BAND_TONE
        return Image.new("RGBA", (8, 8), tuple(int(round(c)) for c in rgb) + (255,))
    if kind == "plain":
        return Image.new("RGBA", (6, 6), (255, 255, 255, 255))
    if kind == "scroll_knob":
        bar = _load("buttons/bronze.png").rotate(90, expand=True)
        return bar.resize((20, round(bar.height * 20 / bar.width)), Image.LANCZOS)
    slider = _load("sandmetal/slider.png")
    top, bottom = _SLIDER_ROWS
    if kind == "slider_track":  # the dark groove right of the knob; its rounded end mirrored for the left end
        right = slider.crop((204, top, slider.width, bottom))
        return _hjoin(right.transpose(Image.FLIP_LEFT_RIGHT), right)
    if kind == "slider_fill":   # the gold fill left of the knob, its end mirrored for the right end
        left = slider.crop((0, top, 150, bottom))
        return _hjoin(left, left.transpose(Image.FLIP_LEFT_RIGHT))
    if kind == "slider_knob":   # the oval gem, with the groove behind it cut away
        knob = np.asarray(slider.crop(_KNOB_BOX), float).copy()
        h, w = knob.shape[:2]
        yy, xx = np.mgrid[0:h, 0:w]
        d = np.sqrt(((xx + 0.5 - w / 2) / (w / 2)) ** 2 + ((yy + 0.5 - h / 2) / (h / 2)) ** 2)
        knob[..., 3] *= np.clip((1 - d) * min(w, h) / 2, 0, 1)
        return Image.fromarray(np.round(knob).astype(np.uint8), "RGBA")
    raise KeyError(kind)


_FILL_DARKER, _FILL_LIGHTER, _FILL_DISTANCE = 45, 10, 60  # how far a pixel may be from the fill and still be fill


def _fill_region(original: np.ndarray, target: np.ndarray, caps: tuple) -> np.ndarray:
    """Pixels close to the fill colour (`target`, per pixel) and connected to the middle: the face, not the rim"""
    l, t, r, b = caps
    h, w = original.shape[:2]
    lum, target_lum = _lum(original[..., :3]), _lum(target[..., :3])
    fill_like = ((original[..., 3] > 200) & (lum >= target_lum - _FILL_DARKER) & (lum <= target_lum + _FILL_LIGHTER)
                 & (np.linalg.norm(original[..., :3] - target[..., :3], axis=-1) < _FILL_DISTANCE))
    labels, _ = ndimage.label(fill_like)
    centre_labels = np.unique(labels[t:h - b, l:w - r])
    return np.isin(labels, centre_labels[centre_labels > 0])


def _face(img: Image.Image, caps: tuple) -> np.ndarray:
    """The face of a button piece: from the centre outwards, up and down while the shade changes smoothly (it stops
    at the bevel's lines), and sideways over pixels close to their row's centre colour, connected to the centre"""
    a = np.asarray(img, float)
    h, w = a.shape[:2]
    cx, cy = w // 2, h // 2
    column = _lum(a[:, cx, :3])
    top, bottom = cy, cy
    while top > 0 and abs(column[top - 1] - column[top]) < _FACE_STEP and a[top - 1, cx, 3] > 200:
        top -= 1
    while bottom < h - 1 and abs(column[bottom + 1] - column[bottom]) < _FACE_STEP and a[bottom + 1, cx, 3] > 200:
        bottom += 1
    near = (a[..., 3] > 200) & (np.linalg.norm(a[..., :3] - a[:, cx:cx + 1, :3], axis=-1) < _FACE_DISTANCE)
    near[:top] = False
    near[bottom + 1:] = False
    labels, _ = ndimage.label(near)
    return labels == labels[cy, cx]


_FACE_STEP, _FACE_DISTANCE = 12, 30


def _framed(kind: str, frame_kind: str) -> Image.Image:
    """The frame of material `frame_kind` (the design's button or tab) with the face of the button-kinds sheet's
    `kind` and its rim tint: the bevel band keeps the design's light and shade, in the kind's rim colour"""
    frame = _prepared(frame_kind)
    f = np.asarray(frame, float).copy()
    f_face = _face(frame, frame_margins(frame_kind))
    source = _calm(_load(f"buttons/{kind}.png", _KIND_TONES[kind]), _KIND_CAPS, "rows")
    s = np.asarray(source, float)
    s_face = _face(source, _KIND_CAPS)
    # face: the kind's top-to-bottom shade, stretched over the design face's rows
    sc, fc = s.shape[1] // 2, f.shape[1] // 2
    s_rows, f_rows = np.nonzero(s_face[:, sc])[0], np.nonzero(f_face[:, fc])[0]
    at = np.linspace(0, len(s_rows) - 1, len(f_rows))
    shade = np.stack([np.interp(at, np.arange(len(s_rows)), s[s_rows, sc, c]) for c in range(3)], axis=-1)
    ys, xs = np.nonzero(f_face)
    row = np.clip(np.searchsorted(f_rows, ys), 0, len(f_rows) - 1)
    f[ys, xs, :3] = shade[row]
    # rim: the design band's brightness in the kind's rim colour
    band = (f[..., 3] > 0) & ~f_face
    rim = np.median(s[(s[..., 3] > 200) & ~s_face][:, :3], axis=0)
    band_lum = np.median(_lum(f[band & (f[..., 3] > 200)][:, :3]))
    f[band, :3] = np.clip(rim[None, :] * (_lum(f[band][:, :3]) / band_lum)[:, None], 0, 255)
    return Image.fromarray(np.round(f).astype(np.uint8), "RGBA")


def _paper_frame() -> Image.Image:
    """The plain pane ("inner") with its sand darkened towards the rim: BURNT_RIM next to the rim, VIGNETTE_EDGE
    from the edge of the caps inwards - where the paper and its vignette (which starts at that strength) take over"""
    from .paper import BURNT_RIM, INK, VIGNETTE_EDGE
    frame = _prepared("inner")
    a = np.asarray(frame, float).copy()
    caps = frame_margins("inner")
    face = _face(frame, caps)
    depth = ndimage.distance_transform_edt(face)
    band = max(1.0, caps[0] - (np.argmax(face[face.shape[0] // 2]) or 1))  # from the rim to the caps' edge
    alpha = VIGNETTE_EDGE + (BURNT_RIM - VIGNETTE_EDGE) * np.clip(1 - depth / band, 0, 1)
    alpha = np.where(face, alpha, 0)[..., None]
    a[..., :3] = a[..., :3] * (1 - alpha) + np.array(INK, float) * alpha
    return Image.fromarray(np.round(a).astype(np.uint8), "RGBA")


def _topbar() -> Image.Image:
    """The bar piece with its two rivets painted over by the sand beside them, row by row"""
    a = np.asarray(_load("sandmetal/topbar.png"), np.uint8).copy()
    top, bottom = _TOPBAR_RIVET_ROWS
    (near, far), (right_near, right_far) = _TOPBAR_RIVET_COLS
    w = a.shape[1]
    a[top:bottom, near:far] = a[top:bottom, far + 2:far + 3]
    a[top:bottom, w - right_far:w - right_near] = a[top:bottom, w - right_far - 3:w - right_far - 2]
    return Image.fromarray(a, "RGBA")


def _calm(img: Image.Image, caps: tuple, mode: str) -> Image.Image:
    """The stretchable middle columns get one colour per row (seamless when stretched); then every fill pixel
    connected to the middle - shading near the rim included, highlights and the rim itself not - takes its row's
    colour (rows) or the middle's single colour (flat), so no band shows where corners meet the middle"""
    if mode == "none":
        return img
    a = np.asarray(img, float).copy()
    if mode == "cols":
        a = a.transpose(1, 0, 2)
        caps = (caps[1], caps[0], caps[3], caps[2])
    l, t, r, b = caps
    h, w = a.shape[:2]
    original = a.copy()
    a[:, l:w - r] = np.median(a[:, l:w - r], axis=1, keepdims=True)
    target = np.broadcast_to(a[:, (l + w - r) // 2][:, None, :], a.shape).copy()
    if mode == "flat":
        target[:] = np.median(original[t:h - b, l:w - r].reshape(-1, 4), axis=0)
    region = _fill_region(original, target, caps)
    a[region] = target[region]
    if mode == "cols":
        a = a.transpose(1, 0, 2)
    return Image.fromarray(np.round(a).astype(np.uint8), "RGBA")


@lru_cache(maxsize=None)
def _prepared(kind: str) -> Image.Image:
    m = MATERIALS[kind]
    if m.file is None:
        img = _special(kind)
    else:
        img = _load(m.file, m.tone)
        if m.dull is not None:
            img = dim(img, *m.dull)
        if not m.outline:
            img = without_outline(img)
        if m.rim != 1.0:
            img = wider_rim(img, m.caps, m.rim)
        if m.like is not None:
            img = img.resize(_load(MATERIALS[m.like].file).size, Image.LANCZOS)
    img = _scaled(img, m.scale)
    return _calm(img, frame_margins(kind), m.fill)


# --- fitting ----------------------------------------------------------------------------------------------------

def _resize_axis(img, before, after, size, axis):
    """img with its middle run (between `before` and `after` pixels) resampled so the axis is `size` long"""
    length = img.size[axis]
    middle = max(2, size - before - after)
    if middle == length - before - after:
        return img
    def box(a, b):
        return (a, 0, b, img.height) if axis == 0 else (0, a, img.width, b)
    head, mid, tail = img.crop(box(0, before)), img.crop(box(before, length - after)), img.crop(box(length - after, length))
    mid = mid.resize((middle, img.height) if axis == 0 else (img.width, middle), Image.LANCZOS)
    out = Image.new("RGBA", (before + middle + after, img.height) if axis == 0 else (img.width, before + middle + after))
    for part, at in ((head, 0), (mid, before), (tail, before + middle)):
        out.paste(part, (at, 0) if axis == 0 else (0, at))
    return out


def fit_middle(img: Image.Image, stretch: tuple, size: tuple) -> Image.Image:
    """Resample the stretchable middle so the image is `size` (w, h); corners and edges stay untouched"""
    l, t, r, b = stretch
    img = _resize_axis(img, l, r, size[0], 0)
    return _resize_axis(img, t, b, size[1], 1)


# --- states -----------------------------------------------------------------------------------------------------

def _with_rgb(img: Image.Image, rgb: np.ndarray) -> Image.Image:
    alpha = np.asarray(img, float)[..., 3:]
    return Image.fromarray(np.dstack([np.clip(np.round(rgb), 0, 255), alpha]).astype(np.uint8), "RGBA")


def _lum(rgb):
    return rgb @ np.array([0.299, 0.587, 0.114])


def _hover(img, caps):
    return _with_rgb(img, np.asarray(img, float)[..., :3] * 1.12)


def _pressed(img, caps):
    """Darker, with a shadow along the inside of the top edge: the button is pushed in"""
    rgb = np.asarray(img, float)[..., :3] * 0.85
    alpha = np.asarray(img, float)[..., 3]
    l, t, r, _ = caps
    lum = _lum(rgb)
    for y, k in zip(range(max(0, t - 4), t), (0.74, 0.82, 0.89, 0.95)):  # darkest right under the top rim
        fill = np.median(lum[y, l:rgb.shape[1] - r]) if rgb.shape[1] > l + r else lum[y].mean()
        shade = (np.abs(lum[y] - fill) < 20) & (alpha[y] > 200)
        rgb[y][shade] *= k
    return _with_rgb(img, rgb)


def _disabled(img, caps):
    return dim(img)


def _pale(img, caps):
    """Greyscale and light (fill at 85 %, rim no darker than 150), for slots the code tints"""
    a = np.asarray(img, float)
    lum = _lum(a[..., :3])
    solid = a[..., 3] > 200
    l, t, r, b = caps
    h, w = lum.shape
    centre = lum[t:h - b, l:w - r][solid[t:h - b, l:w - r]]
    fill = np.median(centre) if centre.size else np.median(lum[solid])
    lo, hi = lum[solid].min(), lum[solid].max()
    below = 150 + (lum - lo) * (217 - 150) / max(fill - lo, 1e-6)
    above = 217 + (lum - fill) * (250 - 217) / max(hi - fill, 1e-6)
    grey = np.clip(np.where(lum <= fill, below, above), 0, 255)
    return _with_rgb(img, np.repeat(grey[..., None], 3, axis=-1))


def _normal(img, caps):
    return img


_STATE_FNS = {"normal": _normal, "hover": _hover, "pressed": _pressed, "disabled": _disabled, "pale": _pale}


def close_plate() -> Image.Image:
    """The close plate: the Leave buttons' dark bronze fitted square (a nine-slice fit, nothing repainted), without an
    X of its own: the game draws its X on top in the skin's iconColor, red on hover. Owner 2026-12-10: "review all
    screens which doesn't have newer button style", then "don't use silver button" - leaving is dark bronze"""
    return compose("cast_darkbronze", (100, 100))


_DISC_SIZE = 192
_RING_WIDTH = 14   # art px of the bronze ring on disc.png (radius 94)


def _radius_map(size: int) -> np.ndarray:
    yy, xx = np.mgrid[0:size, 0:size] + 0.5
    return np.hypot(xx - size / 2, yy - size / 2)


def icon_ring() -> Image.Image:
    """The bronze ring of the design's round button (disc.png), hollow: drawn over a round icon's tinted disc"""
    img = _load("sandmetal/disc.png").resize((_DISC_SIZE, _DISC_SIZE), Image.LANCZOS)
    a = np.asarray(img, float).copy()
    inner = _DISC_SIZE / 2 - _RING_WIDTH
    a[..., 3] *= np.clip(_radius_map(_DISC_SIZE) - inner + 0.5, 0, 1)
    return Image.fromarray(a.round().astype(np.uint8), "RGBA")


def icon_disc() -> Image.Image:
    """A white disc, for the code's tint, reaching 3 px under the ring's inner edge so no gap shows between them"""
    alpha = np.clip(_DISC_SIZE / 2 - _RING_WIDTH + 3 - _radius_map(_DISC_SIZE) + 0.5, 0, 1) * 255
    a = np.full((_DISC_SIZE, _DISC_SIZE, 4), 255, np.uint8)
    a[..., 3] = alpha.round().astype(np.uint8)
    return Image.fromarray(a, "RGBA")


_SHIELD_HEIGHT = 192


def _shield_parts() -> tuple[np.ndarray, np.ndarray]:
    """Codex's blank bronze shield (country screen C2) and the mask of its empty dark middle, found by filling the
    dark from the centre outwards"""
    from PIL import ImageDraw, ImageFilter
    img = _load("cards/shield.png")
    img = img.resize((round(img.width * _SHIELD_HEIGHT / img.height), _SHIELD_HEIGHT), Image.LANCZOS)
    a = np.asarray(img, float)
    dark = ((a[..., :3].mean(2) < 75) & (a[..., 3] > 200)).astype(np.uint8) * 255
    fill = Image.fromarray(dark, "L").copy()   # fromarray shares the array: the fill writes its own copy
    ImageDraw.floodfill(fill, (img.width // 2, img.height // 2), 128)
    middle = Image.fromarray(((np.asarray(fill) == 128) * 255).astype(np.uint8), "L").filter(ImageFilter.MaxFilter(3))
    return a, np.asarray(middle) > 0


def nation_shield() -> Image.Image:
    """The shield's bronze rim, open in the middle: drawn over the nation-coloured field"""
    a, middle = _shield_parts()
    a = a.copy()
    a[middle, 3] = 0
    return Image.fromarray(a.round().astype(np.uint8), "RGBA")


def nation_shield_field() -> Image.Image:
    """A white field the game tints in the nation's colour, reaching 2 px under the rim so no gap shows"""
    from PIL import ImageFilter
    a, middle = _shield_parts()
    grown = np.asarray(Image.fromarray((middle * 255).astype(np.uint8), "L").filter(ImageFilter.MaxFilter(5))) > 0
    out = np.zeros(a.shape, np.uint8)
    out[grown] = (255, 255, 255, 255)
    return Image.fromarray(out, "RGBA")

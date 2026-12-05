"""A sheet of button kinds (metal finishes) in the chosen "sharp & metal" style, for Codex to paint.

Owner: "add some more button kinds.. like gold, silver, bronze, steel, etc to row 15 design".
One row per kind, one column per state; cut into pieces with materials.cut_sheet(sheet, button_boxes()).
"""
from pathlib import Path

from PIL import Image, ImageDraw

from .concept import SHEET_SIZE

BUTTON_STATES = ["normal", "hover", "pressed", "disabled"]

# kind -> (face, edge, use) in the chosen style's palette
BUTTON_KINDS = {
    "gold": ("polished warm gold (from #F2CF6A at the top to #B8862E at the bottom)", "darker gold-bronze (#8A6420)",
             "main and premium actions"),
    "silver": ("bright silver (from #E8ECEF to #A9B1B8)", "darker steel-grey (#6E767E)", "secondary actions"),
    "bronze": ("dark bronze-brown metal (from #6A4E38 to #3A2A1E)", "bright bronze bevel (#C8A874)", "everyday buttons"),
    "steel": ("blue-grey steel (from #8A96A2 to #4E5862)", "dark steel (#343C44)", "neutral and system buttons"),
    "crimson": ("deep crimson enamel (from #B23A30 to #7A2018)", "steel bevel (#9AA2AA)", "risky actions"),
    "emerald": ("emerald green enamel (from #3E9A5A to #22663A)", "bright bronze bevel (#C8A874)", "confirm actions"),
}

_W, _H, _X0, _Y0, _GX, _GY = 330, 96, 40, 40, 40, 66


def button_boxes() -> dict:
    """{'<kind>_<state>': (x, y, w, h)}"""
    return {f"{kind}_{state}": (_X0 + c * (_W + _GX), _Y0 + r * (_H + _GY // 2 + 20), _W, _H)
            for r, kind in enumerate(BUTTON_KINDS) for c, state in enumerate(BUTTON_STATES)}


def draw_button_template(path: Path) -> None:
    img = Image.new("RGB", SHEET_SIZE, (255, 0, 255))
    d = ImageDraw.Draw(img)
    for x, y, w, h in button_boxes().values():
        d.rectangle((x, y, x + w - 1, y + h - 1), fill=(190, 190, 190))
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path)


_STATE_TEXT = {
    "normal": "normal",
    "hover": "hover: the face a little brighter",
    "pressed": "pressed: pushed in, the bottom lip almost gone, a shadow inside along the top",
    "disabled": "disabled: dull and greyed, flat, clearly not clickable",
}


def build_button_prompt(out_name: str) -> str:
    rows = []
    for r, (kind, (face, edge, use)) in enumerate(BUTTON_KINDS.items()):
        y = button_boxes()[f"{kind}_normal"][1]
        rows.append(f"- row {r + 1} (y={y}), {kind} buttons for {use}: {face} face, {edge} edge; four boxes left to "
                    f"right: " + "; ".join(_STATE_TEXT[s] for s in BUTTON_STATES))
    w, h = SHEET_SIZE
    return f"""Use your image generation tool to create ONE image: a sheet of game buttons for a compact hex-map strategy game.
Save the generated image in the current working directory as {out_name} (copy it there if your tool saves elsewhere).
Do not create or modify any other files.

Layout: the attached template shows grey boxes on magenta ({w}x{h} image). Paint one button in place of each box, at the
same position and size. Each row is one kind of button, each column one state:
{chr(10).join(rows)}

Every button: a raised metal plate with CHAMFERED (cut, 45-degree) corners, a crisp bevelled edge with a sharp bright
highlight line along the top, a darker 3D lip along the bottom and a soft shadow underneath; no rounded corners.
Faces calm and even (light text will sit on dark faces, dark text on gold and silver), so they can be stretched.
All rows must clearly belong to one family: same shape, bevel, lip and size; only the material changes.

Background: perfectly flat solid magenta #FF00FF everywhere outside the buttons. No grey boxes left over, and no text,
letters, numbers or labels anywhere.
Original design: do not imitate any specific existing game's interface or art.
"""

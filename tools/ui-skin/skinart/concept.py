"""Concept round: Codex paints one UI style sheet per style onto a fixed layout template.

The template is flat magenta with grey boxes, one per piece; Codex paints each piece in its box. The sheet is cut
into pieces by materials.cut_sheet. The reference the owner gave is described in words only: Codex never sees it,
and no prompt names any existing game.
"""
import subprocess
from pathlib import Path

from PIL import Image, ImageDraw

SHEET_SIZE = (1536, 1024)
MODEL = "gpt-6.1-sol"

# Piece boxes (x, y, w, h) on the sheet
PIECES = {
    "window": (40, 40, 520, 320),
    "title": (600, 40, 560, 96),
    "inner": (600, 170, 320, 190),
    "disc": (960, 170, 190, 190),
    "check": (1190, 40, 110, 110),
    "check_on": (1330, 40, 110, 110),
    "dropdown": (1190, 190, 306, 80),
    "slider": (1190, 300, 306, 60),
    "button": (40, 400, 330, 100),
    "button_hover": (400, 400, 330, 100),
    "button_pressed": (760, 400, 330, 100),
    "button_primary": (1120, 400, 330, 100),
    "tab": (40, 540, 260, 90),
    "tab_active": (330, 540, 260, 90),
    "field": (620, 540, 330, 90),
    "parchment": (1220, 540, 276, 290),
    "topbar": (40, 870, 1120, 110),
    "close": (1220, 860, 120, 120),
    "icon_gold": (40, 680, 150, 150),
    "icon_science": (230, 680, 150, 150),
    "icon_food": (420, 680, 150, 150),
    "icon_production": (610, 680, 150, 150),
    "icon_military": (800, 680, 150, 150),
    "icon_settings": (990, 680, 150, 150),
}

# Three readings of the reference family: dark see-through panels with thin metal rims, round rimmed icon buttons
CONCEPT_STYLES = {
    "navy": dict(fill="deep navy-blue enamel (from #14233A to #1C3352)", rim="polished warm gold (#D8B45A)",
                 accent="clear teal-blue (#2E8FB0)", extra="a quiet, regal look"),
    "teal": dict(fill="deep teal glass (from #0F3B45 to #17525C) that looks slightly translucent",
                 rim="warm bronze and copper (#B97A45)", accent="bright aqua (#3CC4C9)", extra="a cool, glassy look"),
    "goldnavy": dict(fill="warm polished gold enamel (from #F2D27A to #D4A94A) with a soft satin sheen",
                     rim="deep navy-blue (#1C3352) with a fine bright edge", accent="deep navy-blue (#22406A)",
                     extra="navy and gold swapped: gold enamel faces with deep navy rims and navy ornaments; dark navy text will sit on the gold",
                     symbol="deep navy"),
    "brown": dict(fill="smooth dark chocolate-brown enamel (from #2E1D12 to #3E281A)",
                  rim="light tan and pale bronze (#D9B88A)", accent="warm caramel (#C8803A)",
                  extra="shades of brown: dark chocolate panels, caramel-brown buttons (from #A8743F to #7A4E2A), "
                        "light tan rims and cream highlights; smooth enamel and soft leather feel, no wood grain",
                  button="caramel brown (from #A8743F at the top to #7A4E2A at the bottom)", symbol="cream"),
    "sand": dict(fill="soft warm sand (from #E6D3B3 to #D4BD96), smooth matte enamel",
                 rim="sepia brown (#5E4632), thin and fine", accent="clay terracotta (#B5714E)",
                 extra="earthy and light: sand panels, clay buttons, sepia rims and sepia ornaments; dark sepia text "
                       "will sit on the sand; calm, warm, no wood grain",
                 button="clay terracotta-brown (from #C27E58 at the top to #9C5B3C at the bottom)", symbol="cream"),
    "sepia": dict(fill="soft sepia, a muted warm brown-grey (from #6E5747 to #5C4738), smooth matte enamel",
                  rim="pale sand (#DCC7A2), thin and fine", accent="clay terracotta (#B5714E)",
                  extra="earthy and muted like an old sepia photograph: sepia panels, sand rims and ornaments, clay for "
                        "the main action; cream text will sit on the sepia; calm, warm, no wood grain",
                  symbol="cream"),
    "bronze": dict(fill="deep reddish umber brown (from #4A2F21 to #5A3A28), smooth matte enamel",
                   rim="matte khaki bronze (from #A59774 in the light to #7B6746 in the shade), a little wider than a hairline",
                   accent="deep sapphire blue (from #2F6E9E to #1D4A72) with a soft glassy shine",
                   extra="two browns: umber panels framed by khaki-bronze rims and bars, like a bronze instrument; "
                         "the main action button, the active tab and the slider fill in sapphire blue; calm and matte, no wood grain",
                   symbol="cream"),
    "bronzewide": dict(fill="deep reddish umber brown (from #4A2F21 to #5A3A28), smooth matte enamel",
                       rim="matte khaki-bronze band (flat olive-tan, from #A59774 on top to #7B6746 below; about "
                           "one eighth of the piece's height on buttons, a broad frame on windows; NOT shiny gold)",
                       rim_size="wide",
                       accent="deep sapphire blue (from #2F6E9E to #1D4A72) with a soft glassy shine",
                       extra="two browns like a bronze instrument bar: umber faces inside broad matte khaki-bronze frames; "
                             "the main action button, the active tab and the slider fill in sapphire blue; no wood grain",
                       symbol="cream"),
    "khaki": dict(fill="matte khaki bronze (flat olive-tan, from #A59774 at the top to #7B6746 at the bottom)",
                  rim="deep reddish umber brown (#4A2F21) band, about one eighth of the piece's height on buttons and a "
                      "broad frame on windows",
                  rim_size="wide",
                  accent="deep sapphire blue (from #2F6E9E to #1D4A72) with a soft glassy shine",
                  extra="the two browns reversed: khaki-bronze faces inside broad deep umber frames; dark umber text will "
                        "sit on the khaki; the main action button, the active tab and the slider fill in sapphire blue; "
                        "matte, no wood grain",
                  symbol="deep umber"),
    # several colours, each with a role (owner: "just single color can't make UI looks modern", "especially header, and dialog")
    "mixdark": dict(fill="deep teal-navy glass (from #163240 to #1F4555), slightly translucent look",
                    rim="matte khaki bronze (#A59774 to #7B6746)", rim_size="slim",
                    title="a matte khaki-bronze bar (from #A59774 to #7B6746) with a fine dark umber (#4A2F21) edge",
                    inner="darker teal-navy (#10232E)", button="teal-navy (from #24526C at the top to #183A4E at the bottom)",
                    accent="sapphire blue glass (from #2F6E9E to #1D4A72)", disc="sapphire blue glass (from #3A7FB2 to #1D4A72)",
                    selected="warm gold (#E0B85C)", icon_colours=True,
                    extra="several colours with clear roles: khaki-bronze frames and header bands, teal-navy glass panels "
                          "and buttons, sapphire blue round buttons and main action, gold for what is selected, colourful icons"),
    "mixlight": dict(fill="matte khaki bronze (from #B3A57F to #8F7F5A)",
                     rim="deep reddish umber brown (#4A2F21)", rim_size="slim",
                     title="a deep teal-navy bar (from #24526C to #183A4E) with a fine khaki-bronze edge",
                     inner="pale khaki cream (#D8CCAA)", button="teal-navy (from #24526C at the top to #183A4E at the bottom)",
                     accent="sapphire blue glass (from #2F6E9E to #1D4A72)", disc="sapphire blue glass (from #3A7FB2 to #1D4A72)",
                     selected="warm gold (#E0B85C)", icon_colours=True,
                     extra="several colours with clear roles: khaki-bronze panels in umber frames, teal-navy header bands "
                           "and buttons, sapphire blue round buttons and main action, gold for what is selected, colourful icons; "
                           "dark umber text will sit on the khaki"),
    # owner: sand background, but much stronger colours on buttons and everything else
    "sandcool": dict(fill="soft warm sand (from #E6D3B3 to #D4BD96), smooth matte enamel",
                     rim="sepia brown (#5E4632)", rim_size="slim",
                     title="a deep teal bar (from #1F6470 to #164A54) with a fine sepia edge",
                     inner="pale sand cream (#F0E4CC)",
                     button="vivid sapphire blue (from #3A86C4 at the top to #22609A at the bottom)",
                     accent="vivid emerald green (from #4CB060 to #2E8040)",
                     disc="sapphire blue glass (from #3A86C4 to #1D4A72)", selected="warm gold (#F0C050)",
                     icon_colours=True,
                     extra="sand panels with strong colours on everything else: deep teal header bands, sapphire blue "
                           "buttons, emerald green for the main action, gold for what is selected, colourful icons; "
                           "bright and modern, dark sepia text will sit on the sand"),
    "sandwarm": dict(fill="soft warm sand (from #E6D3B3 to #D4BD96), smooth matte enamel",
                     rim="sepia brown (#5E4632)", rim_size="slim",
                     title="a clay red bar (from #B5513A to #8E3A28) with a fine sepia edge",
                     inner="pale sand cream (#F0E4CC)",
                     button="vivid teal (from #2E9A9A at the top to #1E7272 at the bottom)",
                     accent="bright gold-orange (from #F6B23A to #DC8420)",
                     disc="sapphire blue glass (from #3A86C4 to #1D4A72)", selected="warm gold (#F0C050)",
                     icon_colours=True,
                     extra="sand panels with strong warm-and-cool colours: clay red header bands, teal buttons, "
                           "bright gold-orange for the main action, gold for what is selected, colourful icons; "
                           "bright and modern, dark sepia text will sit on the sand"),
    "slate": dict(fill="blue-grey slate (from #26303D to #313E4E)",
                  rim="brass (#C9A24A), with tiny rivets on the large window only", accent="warm amber (#E0A040)",
                  extra="a sturdy, engineered look"),
}

# the khaki-panel version on the owner's sand background, every other role unchanged
CONCEPT_STYLES["sandmix"] = {**CONCEPT_STYLES["mixlight"],
                             "fill": "soft warm sand (from #E6D3B3 to #D4BD96), smooth matte enamel",
                             "inner": "pale sand cream (#F0E4CC)",
                             "extra": "several colours with clear roles: sand panels in umber frames, teal-navy header "
                                      "bands and buttons, sapphire blue round buttons and main action, gold for what is "
                                      "selected, colourful icons; dark umber text will sit on the sand"}

# owner: the sand & clay look, but dark brown instead of clay, and a textured header
CONCEPT_STYLES["sandbrown"] = dict(
    fill="soft warm sand (from #E6D3B3 to #D4BD96), smooth matte enamel",
    rim="dark sepia brown (#4A3426)", rim_size="slim",
    title=("a dark brown bar (from #4E3626 to #3A271B) with a rich texture: tooled leather with a fine embossed "
           "ornamental pattern in slightly lighter brown, and a thin sand-coloured edge; the pattern repeats evenly "
           "from left to right so the bar can be repeated sideways"),
    inner="pale sand cream (#F0E4CC)",
    button="dark brown (from #5A3F2E at the top to #3E2A1E at the bottom), light text will sit on it",
    accent="deep dark brown (#3A261A) with a fine warm gold edge",
    disc="dark brown (from #5A3F2E to #3E2A1E)", selected="light sand (#F2E6CC) with a dark brown underline",
    icon_colours=True,
    extra="two colours: sand panels and dark brown for buttons, tabs, fields and the textured header bands; "
          "the selected tab is light sand; icons keep their own colours; dark text sits on the sand")

# owner: row 13's colours are right, but 'design is too simple ... looks like web page, rather than game'
_CHUNKY = ("chunky and raised like a mobile strategy game button: rounded corners, a darker 3D lip along the bottom edge, "
           "a soft glossy highlight across the top half, a fine light bevel on the upper edge and a soft shadow underneath")
CONCEPT_STYLES["sandgame"] = dict(
    fill="soft warm sand (from #EBD9B8 to #D6BF97), smooth satin enamel",
    rim="dark brown (#4A3426)", rim_size="thick rounded",
    inner="pale sand cream (#F2E7D0), slightly sunken",
    button="dark brown (from #6A4A34 at the top to #3E2A1E at the bottom)",
    accent="dark brown (from #6A4A34 to #3E2A1E) with a warm gold rim (#E0B85C)",
    disc="dark brown (from #6A4A34 to #3E2A1E)",
    tab="light sand (from #F4E9D2 to #E2CDA6), dark brown text will sit on it",
    selected="dark brown (from #6A4A34 to #3E2A1E), light text will sit on it",
    topbar=("light sand (from #F2E4C6 to #DCC6A0) with a thick dark brown (#4A3426) rounded edge, a soft bevel and a "
            "soft shadow underneath; plain, no texture, so dark buttons and icons on it stay clear"),
    close="a domed dark brown (#4A3426 to #2E1F16) disc with a thick sand rim",
    icon_colours=True,
    game={
        "window": "a thick rounded dark brown frame with a raised bevel, a soft inner shadow where the sand meets the frame, "
                  "small round studs at the four corners; a soft drop shadow underneath",
        "inner": "set into the panel with a soft inner shadow along its top edge",
        "button": _CHUNKY, "button_hover": "same 3D shape, a little lighter", "button_pressed": "same shape pushed in: "
                  "the lip almost gone, the shadow inside at the top", "button_primary": _CHUNKY + ", plus the gold rim",
        "tab": "raised like a small 3D button", "tab_active": "raised like a small 3D button, slightly taller",
        "check": "chunky 3D inset box", "check_on": "chunky 3D inset box with a bold glossy check mark",
        "dropdown": "chunky inset field with a separate raised round-cornered arrow button at its right end",
        "slider": "a thick inset track and a big round domed knob with a glossy highlight",
        "disc": "domed like a glossy game button, a thick rim, a bright highlight on top and a soft shadow underneath",
        "field": "chunky inset field with a soft inner shadow",
    },
    extra=("a modern mobile strategy GAME interface, not a flat web page: every piece has depth (raised 3D bevels, "
           "glossy highlights, darker lips, soft drop shadows, thick rounded frames). Colours stay exactly: sand panels, "
           "dark brown buttons, fields and frames, light sand tabs with the selected tab dark brown, a light sand top bar, "
           "icons in their own colours. Keep the faces calm (no patterns behind content) so text stays clear on a phone"))

# owner: "i'd like it feel sthing sharp and metal" - row 14's colours and depth, sharp cut corners, metal frames
_PLATE = ("a raised metal plate with CHAMFERED (cut, 45-degree) corners, a crisp bevelled metal edge with a sharp "
          "bright highlight line along the top, a darker 3D lip along the bottom and a soft shadow underneath; "
          "no rounded corners")
CONCEPT_STYLES["sandmetal"] = dict(
    fill="soft warm sand (from #EBD9B8 to #D6BF97), smooth satin enamel",
    rim="dark bronze metal (from #6A5238 to #3A2C20) with bright bevel highlights (#C8A874)", rim_size="crisp",
    inner="pale sand cream (#F2E7D0), slightly sunken, chamfered corners",
    button="dark bronze-brown metal (from #6A4E38 at the top to #3A2A1E at the bottom), faintly brushed",
    accent="dark bronze-brown metal (from #6A4E38 to #3A2A1E) with a bright gold-bronze edge (#E0B85C)",
    disc="dark brown (from #5E4634 to #3A2A1E)",
    tab="light sand (from #F4E9D2 to #E2CDA6) with angled sides and a thin bronze metal edge",
    selected="dark bronze metal (from #6A4E38 to #3A2A1E) with angled sides, light text will sit on it",
    topbar=("light sand (from #F2E4C6 to #DCC6A0) inside a dark bronze metal frame with CHAMFERED (cut) corners, "
            "crisp bevels and small rivets at the ends; plain, no texture, so dark buttons and icons on it stay clear"),
    close="an octagonal dark bronze metal plate with a crisp bevel",
    icon_colours=True,
    game={
        "window": "a dark bronze METAL frame with CHAMFERED (cut, 45-degree) corners, crisp bevels, a sharp bright edge "
                  "highlight and small rivets at the corners; a soft drop shadow underneath",
        "title": "a metal bar with chamfered ends and crisp bevels",
        "inner": "set into the panel with a crisp bevelled metal edge",
        "button": _PLATE, "button_hover": "same metal plate, a little brighter", "button_pressed": "same plate pushed "
                  "in: the lip almost gone, a shadow inside at the top", "button_primary": _PLATE + ", plus the gold-bronze edge",
        "tab": "a small raised metal plate with angled sides", "tab_active": "a small raised metal plate with angled sides, slightly taller",
        "check": "a square inset box with a crisp metal bevel", "check_on": "the square inset box with a bold sharp check mark",
        "dropdown": "an inset field with chamfered corners, a crisp metal edge and a separate raised metal arrow button",
        "slider": "a thin inset metal track and a faceted metal knob (like a cut gem of bronze)",
        "disc": "inside a heavy bronze METAL ring with a crisp bevel and a sharp highlight; slightly domed face",
        "field": "an inset field with chamfered corners and a crisp metal edge",
        "parchment": "chamfered corners, a thin bronze metal edge",
    },
    extra=("a modern mobile strategy GAME interface that feels SHARP and METAL: cut chamfered corners instead of round "
           "ones, dark bronze metal frames and plates with crisp bevels, bright edge highlights and small rivets. Colours "
           "stay: sand panels, dark bronze-brown buttons and frames, light sand tabs with the selected tab dark, a light "
           "sand top bar, icons in their own colours. Faces stay calm (no patterns behind content) so text is clear on a phone"))

_ICON_COLOURS = {"icon_gold": "golden yellow", "icon_science": "bright blue", "icon_food": "fresh green",
                 "icon_production": "warm orange", "icon_military": "red", "icon_settings": "light grey"}
_ICONS = {"icon_gold": "a coin", "icon_science": "a science flask", "icon_food": "a wheat sheaf",
          "icon_production": "a hammer", "icon_military": "crossed swords", "icon_settings": "a gear"}


def _describe(piece: str, s: dict) -> str:
    fill, rim, accent = s["fill"], s["rim"], s["accent"]
    size = s.get("rim_size", "thin")
    face = s.get("button", fill)  # button, tab and check-box faces
    if piece in _ICONS:
        colour = _ICON_COLOURS[piece] if s.get("icon_colours") else s.get("symbol", "white")
        return f"a round icon button exactly like the empty disc, with ONE simple bold {colour} symbol on it: {_ICONS[piece]}"
    disc = s.get("disc", fill)
    inner = s.get("inner")
    selected = s.get("selected")
    return {
        "window": f"a large window panel: {fill} centre, a {size} {rim} rim, small ornaments in the four corners only",
        "title": (f"a dialog header band: {s['title']} across the full width, for dialog titles and the top bar"
                  if "title" in s else f"a title band: a horizontal banner strip of {rim} with a darker {fill} inlay, for a heading"),
        "inner": (f"an inner content pane: {inner}, a thin soft bevelled edge, no ornaments" if inner else
                  f"an inner content pane: slightly lighter than the window's {fill}, a thin soft bevelled edge, no ornaments"),
        "disc": f"a round icon button: a {disc} disc with a {rim} rim and a soft highlight on its upper half; EMPTY face, no symbol",
        "check": f"an empty check box: a small rounded square with a {rim} rim and a dark face",
        "check_on": "the same check box, checked, with a bold light check mark",
        "dropdown": f"a dropdown field: a dark rounded field with a {size} {rim} rim and a small {rim} down-arrow at its right end; blank face",
        "slider": f"a slider: a thin dark track, its left 60% filled with {accent}, a small round {rim} knob at 60%",
        "button": f"a wide button, normal state: {face} face, {size} {rim} rim, gentle highlight at the top; blank face",
        "button_hover": "the same button, hover state: the face a little brighter",
        "button_pressed": "the same button, pressed state: the face darker and looking pressed in",
        "button_primary": f"the same button shape for the main action: {accent} face, same {rim} rim",
        "tab": f"a tab: {s.get('tab', 'the button material (' + face + ') but flatter')}, rounded top corners, square bottom, {size} {rim} edge",
        "tab_active": (f"the same tab, selected: a {selected} face" if selected else
                       f"the same tab, selected: a brighter face and a {rim} line along its bottom"),
        "field": f"a text input field: a dark inset field with a {size} {rim} rim; blank",
        "topbar": (f"a wide top bar for the main game screen: {s['topbar']}" if "topbar" in s else
                   f"a wide top bar for the main game screen: {fill} with a {size} {rim} edge; plain, no texture"),
        "close": f"a round close button: {s.get('close', disc + ' disc with a ' + rim + ' rim')} and a bold light X",
        "parchment": f"a light parchment pane for text-heavy windows: calm cream paper with a very subtle fibre texture and a {size} {rim} rim",
    }[piece]


def build_sheet_prompt(style: str, out_name: str) -> str:
    if style not in CONCEPT_STYLES:
        raise ValueError(f"unknown style {style!r}")
    s = CONCEPT_STYLES[style]
    order = sorted(PIECES, key=lambda p: (PIECES[p][1], PIECES[p][0]))
    game = s.get("game", {})
    lines = "\n".join(f"- box at x={PIECES[p][0]}, y={PIECES[p][1]}, {PIECES[p][2]}x{PIECES[p][3]} px: {_describe(p, s)}"
                      + (f"; {game[p]}" if p in game else "")
                      for p in order)
    w, h = SHEET_SIZE
    return f"""Use your image generation tool to create ONE image: a UI kit sheet for a compact hex-map strategy game.
Save the generated image in the current working directory as {out_name} (copy it there if your tool saves elsewhere).
Do not create or modify any other files.

Layout: the attached template shows where each piece goes, as grey boxes on magenta. Paint each piece in place of
its box, at the same position and size ({w}x{h} image). Pieces, top to bottom, left to right:
{lines}

Background: perfectly flat solid magenta #FF00FF everywhere outside the pieces. No shadows on the background,
no grey boxes left over, and no text, letters, numbers or labels anywhere.

Style: {s['extra']}. Panels and buttons in {s['fill']}, rims and ornaments in {s['rim']}, accents in {s['accent']}.
The pieces will be shown small (buttons about 50 px tall, check boxes about 30 px), so: rims thin and crisp, centres
calm and even so they can be stretched, a soft subtle bevel, no heavy carving, no clutter. Polished, modern
mobile-strategy-game quality. All pieces must clearly belong to one family.
Original design: do not imitate any specific existing game's interface or art.
"""


def draw_template(path: Path) -> None:
    img = Image.new("RGB", SHEET_SIZE, (255, 0, 255))
    d = ImageDraw.Draw(img)
    for x, y, w, h in PIECES.values():
        d.rectangle((x, y, x + w - 1, y + h - 1), fill=(190, 190, 190))
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path)


def run_codex(prompt: str, template: Path, work_dir: Path, out_name: str, timeout_s: int = 1500,
              extra_images=(), landscape: bool = True) -> Path:
    work_dir = Path(work_dir)
    work_dir.mkdir(parents=True, exist_ok=True)
    cmd = ["codex", "exec", "--model", MODEL, "--sandbox", "workspace-write", "--skip-git-repo-check",
           "-C", str(work_dir), "-i", str(template), *[a for i in extra_images for a in ("-i", str(i))], "--", prompt]
    try:
        result = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout_s)
    except subprocess.TimeoutExpired as e:
        raise RuntimeError(f"codex timed out after {timeout_s}s while generating {work_dir / out_name}") from e
    out = work_dir / out_name
    tail = ((result.stdout or "") + (result.stderr or ""))[-2048:]
    if not out.exists():
        raise RuntimeError(f"codex did not produce {out} (exit {result.returncode}):\n{tail}")
    with Image.open(out) as img:
        if landscape and img.width <= img.height:
            raise RuntimeError(f"{out} is {img.width}x{img.height}, expected a landscape sheet:\n{tail}")
    return out

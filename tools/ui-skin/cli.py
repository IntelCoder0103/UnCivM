"""Modern UI skin tool.

    python3 cli.py build            writes the skin images and its config
    python3 cli.py build-realistic  writes the Realistic skin's own pieces and its config (built on Modern)
    python3 cli.py concept <style>  Codex paints a concept style sheet into work/concept/<style>/<style>.png
    python3 cli.py cut <style>      cuts that sheet into work/concept/<style>/pieces/<piece>.png
    python3 cli.py buttons          Codex paints the button kinds (gold, silver, ...) into work/concept/buttons/
    python3 cli.py cut-buttons      cuts them into work/concept/buttons/pieces/<kind>_<state>.png
    python3 cli.py icons-concept <style>  Codex draws the 16 sample icons in a new style (emblem, forged, flat)
    python3 cli.py icons-concept-free <style>  the same with free colours (owner: "be creative"), into <style>-free/
    python3 cli.py icons-concept-cut <style>  cuts and fits them: work/icons/concept/<style>/fitted/
    python3 cli.py icons <n>        Codex redraws icon batch n (icons.json) into work/icons/batchNN/icons.png
    python3 cli.py icons-cut <n>    cuts and fits it: work/icons/batchNN/fitted/, compare.png, role report
    python3 cli.py icons-install <n> [name ...]  writes the batch's fitted icons (or only those named) over today's
"""
import shutil
import sys
from pathlib import Path

from skinart.build import build, write_config
from skinart.slots import SKIN_NAME

REPO = Path(__file__).resolve().parents[2]
SKIN_DIR = REPO / f"android/Images.Skin/Skins/{SKIN_NAME}"
CONFIG = REPO / f"android/assets/jsons/Skins/{SKIN_NAME}.json"


WORK = Path(__file__).resolve().parent / "work"


def concept(style):
    from skinart.concept import build_sheet_prompt, draw_template, run_codex
    out_dir = WORK / "concept"
    template = out_dir / "template.png"
    draw_template(template)
    print(run_codex(build_sheet_prompt(style, f"{style}.png"), template, out_dir / style, f"{style}.png"))
    return 0


def cut(style):
    from PIL import Image
    from skinart.concept import PIECES, SHEET_SIZE
    from skinart.materials import cut_sheet
    folder = WORK / "concept" / style
    sheet = Image.open(folder / f"{style}.png")
    if sheet.size != SHEET_SIZE:  # boxes are in template coordinates
        sheet = sheet.resize(SHEET_SIZE, Image.LANCZOS)
    result = cut_sheet(sheet, PIECES)
    out = folder / "pieces"
    out.mkdir(parents=True, exist_ok=True)
    for name, img in result.pieces.items():
        img.save(out / f"{name}.png")
    print(f"{style}: {len(result.pieces)} pieces; missing {result.missing}; stray {result.stray}")
    return 0 if not result.missing else 2


def buttons():
    from skinart.buttons import build_button_prompt, draw_button_template
    from skinart.concept import run_codex
    out_dir = WORK / "concept" / "buttons"
    template = out_dir / "template.png"
    draw_button_template(template)
    print(run_codex(build_button_prompt("buttons.png"), template, out_dir, "buttons.png"))
    return 0


def cut_buttons():
    from PIL import Image
    from skinart.buttons import button_boxes
    from skinart.concept import SHEET_SIZE
    from skinart.materials import cut_sheet
    folder = WORK / "concept" / "buttons"
    sheet = Image.open(folder / "buttons.png")
    if sheet.size != SHEET_SIZE:
        sheet = sheet.resize(SHEET_SIZE, Image.LANCZOS)
    result = cut_sheet(sheet, button_boxes())
    (folder / "pieces").mkdir(parents=True, exist_ok=True)
    for name, img in result.pieces.items():
        img.save(folder / "pieces" / f"{name}.png")
    print(f"buttons: {len(result.pieces)} pieces; missing {result.missing}; stray {result.stray}")
    return 0 if not result.missing else 2


STYLE_REF = WORK / "concept" / "sandmetal" / "pieces"
STYLE_ICONS = ["icon_gold", "icon_science", "icon_food", "icon_production", "icon_military", "icon_settings"]


def icon_style_ref(path):
    """The chosen concept's six sample icons in a row: our own art, the style reference for every batch"""
    from PIL import Image
    icons = [Image.open(STYLE_REF / f"{n}.png").convert("RGBA") for n in STYLE_ICONS]
    cell = max(max(i.size) for i in icons) + 16
    strip = Image.new("RGB", (cell * len(icons), cell), (230, 211, 179))
    for k, i in enumerate(icons):
        strip.paste(i, (k * cell + (cell - i.width) // 2, (cell - i.height) // 2), i)
    strip.save(path)
    return path


ICON_STYLE = "relief"  # owner's pick, 2026-12-04


def family_ref(path):
    """The approved batch-0 relief icons on a sand sheet: every later batch draws in the same family"""
    from PIL import Image
    from skinart.icons import fitted_path, load_batches
    icons = [Image.open(fitted_path(0, s)).convert("RGBA") for s in load_batches()[0]]
    cell = 140
    sheet = Image.new("RGB", (cell * 8, cell * 2), (230, 211, 179))
    for k, i in enumerate(icons):
        i = i.crop(i.getchannel("A").getbbox())
        f = 120 / max(i.size)  # small files (50 px) too: every icon at the same size
        i = i.resize((round(i.width * f), round(i.height * f)), Image.LANCZOS)
        sheet.paste(i, ((k % 8) * cell + (cell - i.width) // 2, (k // 8) * cell + (cell - i.height) // 2), i)
    path.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(path)
    return path


def icons(number):
    from skinart.concept import run_codex
    from skinart.icons import batch_dir, build_icon_prompt, draw_icon_template, load_batches
    batch = load_batches()[number]
    out = batch_dir(number)
    template, guide = out / "template.png", out / "guide.png"
    draw_icon_template(batch, template, guide)
    family = family_ref(out / "family.png")
    prompt = build_icon_prompt(batch, guide, style=ICON_STYLE, free=True, family_ref=family.name)
    print(run_codex(prompt, template, out, "icons.png", extra_images=(guide, family), landscape=False))
    return 0


def icons_cut(number):
    """Cut batch n's sheet, fit each icon (and each copy of one) to today's canvas, and draw the review board"""
    from PIL import Image
    from skinart.icons import IconSpec, batch_dir, compare_board, cut_icons, fit_icon, fitted_path, load_batches, load_copies
    batch = load_batches()[number]
    pieces = cut_icons(Image.open(batch_dir(number) / "icons.png"), batch)
    fitted = {}
    copies = [IconSpec(*k.split("/", 1), "copy") for k, src in load_copies().items() if src in pieces]
    for spec in batch + copies:
        src = load_copies().get(spec.key, spec.key)
        img = fit_icon(src, spec.original(), pieces[src])
        path = fitted_path(number, spec)
        path.parent.mkdir(parents=True, exist_ok=True)
        img.save(path)
        fitted[spec.key] = img
    compare_board(batch, fitted).save(batch_dir(number) / "compare.png")
    print(f"batch {number}: {len(batch)} icons cut, {len(copies)} copies")
    return 0


def icons_install(number, names):
    from skinart.icons import install
    done = install(number, names or None)
    print(f"installed {len(done)}: {', '.join(done)}")
    return 0


def main(args):
    if args[:1] == ["icons-concept"] and len(args) == 2:
        return icons_concept(args[1])
    if args[:1] == ["icons-concept-free"] and len(args) == 2:
        return icons_concept(args[1], free=True)
    if args[:1] == ["icons-concept-cut"] and len(args) == 2:
        return icons_concept_cut(args[1])
    if args[:1] == ["icons"] and len(args) == 2:
        return icons(int(args[1]))
    if args[:1] == ["icons-cut"] and len(args) == 2:
        return icons_cut(int(args[1]))
    if args[:1] == ["icons-install"] and len(args) >= 2:
        return icons_install(int(args[1]), args[2:])
    if args[:1] == ["buttons"]:
        return buttons()
    if args[:1] == ["cut-buttons"]:
        return cut_buttons()
    if args[:1] == ["cut"] and len(args) == 2:
        return cut(args[1])
    if args[:1] == ["concept"] and len(args) == 2:
        return concept(args[1])
    if args[:1] == ["build-realistic"]:
        from skinart import realistic
        out = realistic.skin_dir(REPO)
        if out.exists():
            shutil.rmtree(out)  # pieces it no longer redraws must not linger
        files = realistic.build(out, realistic.config_path(REPO))
        print(f"{len(files)} files: {out.relative_to(REPO)}, {realistic.config_path(REPO).relative_to(REPO)}")
        return 0
    if args[:1] != ["build"]:
        print(__doc__)
        return 1
    if SKIN_DIR.exists():
        shutil.rmtree(SKIN_DIR)  # slots removed from SLOTS must not linger
    files = build(SKIN_DIR)
    write_config(CONFIG)
    from skinart import world_terrain   # outside the atlas: the online world's terrain textures, repeated by the game
    files += world_terrain.write_all()
    files += world_terrain.write_all(look="realistic")   # the Realistic tileset's (owner 2026-12-18)
    print(f"{len(files)} slot images in {SKIN_DIR.relative_to(REPO)}, config {CONFIG.relative_to(REPO)}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

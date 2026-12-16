"""Build Codex prompts for 4-unit sheets and run `codex exec` to generate them."""
import subprocess
from pathlib import Path

from PIL import Image

STYLE_C_TEXT = ("bold-outline cel-shaded cartoon: thick dark outlines, slightly chunky/heroic proportions "
                "(bigger heads and hands), two-tone cel shading with a small highlight, saturated colours")
STYLE_D_TEXT = ("painted tabletop board-game miniature figurine: each unit is a sculpted figure standing on a round "
                "dark slate base with a dark slate rim, soft 3D render, gentle ambient occlusion, satin painted finish")
STYLE_N_TEXT = ("painted tabletop board-game miniature figure with NO base, plinth or stand: it stands directly on "
                "the background (a small soft contact shadow is fine), soft 3D render, gentle ambient occlusion, "
                "satin painted finish, no black outlines")
STYLE_R_TEXT = ("realistic and natural, like a still from a live-action historical film (the attached reference is the "
                "game's start screen): real people with natural faces and human proportions, real materials (worn steel, "
                "bronze, leather, wool, wood) with honest reflections, NO base, plinth or stand (a small soft contact "
                "shadow is fine), no cartoon shine, no black outlines. Natural daylight from the upper left with "
                "true-to-life exposure and colour, as in the film still: not brightened, saturated or glowing, and not "
                "gloomy either; faces and team colours keep their real, slightly muted film tones. Machines, ships and vehicles are just as real as the people: a "
                "full-size working object photographed on location, not a scale model, toy or miniature, no 3D-render "
                "or plastic look; weathered, uneven wood with grain, splits and dirt, frayed hemp rope, iron with rust "
                "and wear, sun-faded and stained sailcloth or canvas with soft folds, mud and water marks low down; "
                "team-colour cloth looks like real dyed fabric, not smooth paint")
# N = map sprites in style D without bases; R = realistic, no bases (owner 2026-12-15 trial)
STYLES = {"C": STYLE_C_TEXT, "D": STYLE_D_TEXT, "N": STYLE_N_TEXT, "R": STYLE_R_TEXT}
DEFAULT_MODEL = "gpt-6.1-sol"  # the config default gpt-6.2-sol is not available on this account


def build_prompt(style: str, units: list, out_name: str) -> str:
    if style not in STYLES:
        raise ValueError(f"unknown style {style!r}")
    if len(units) != 4:
        raise ValueError(f"a sheet holds exactly 4 units, got {len(units)}")
    unit_lines = "\n".join(f"  ({i + 1}) {u.name}: {u.look}" for i, u in enumerate(units))
    return f"""Use your image generation tool to create ONE image of game unit art for a hex-map strategy game.
Save the generated image in the current working directory as {out_name} (copy it there if your tool saves elsewhere).
Do not create or modify any other files.

Layout (must be followed exactly):
- Landscape, 1536x1024 if possible.
- Exactly 4 units in ONE horizontal row, evenly spaced, left to right:
{unit_lines}
- Leave clear empty background between units; units must not touch each other or the image edges.
- Camera: 3/4 top-down view (looking down about 35-45 degrees), feet/hull of all units on the same baseline.
- Background: perfectly flat solid magenta #FF00FF everywhere. No floor, scenery, shadows on the background,
  hex tiles, text, labels or borders. Avoid magenta or pink anywhere in the units.
- Facing: Every unit faces RIGHT (toward the right edge of the image, in 3/4 view): people look and aim right,
  horses and animals have their heads on the right, guns and barrels point right, ships and vehicles have their
  bow or front on the right; never toward the left or straight at the viewer.

Team colour: every unit shows its civilization colour on large clear areas (tunic, shield face, sail, flag,
vehicle stripe): royal blue #2F5DD8 with small gold #F2C14E trim. Use that blue and gold ONLY for team areas;
everything else in natural materials (skin, wood, bronze, iron, steel, cloth, olive or grey paint).

Style: {STYLES[style]}.
You must match the attached reference image's style exactly (outline weight, proportions, lighting, palette),
but draw the units listed above, not the ones in the reference.
Must stay readable when shrunk to about 64 px wide: strong silhouettes, chunky shapes, no tiny detail noise.
This is not pixel art. Original designs; do not imitate any specific existing game's characters or art.
""" + ("Ignore the round bases in the reference image: these figures have no base.\n" if style == "N" else "") + (
        "Copy only the reference's realistic look, light and materials, not its scenery or crowd: each unit stands "
        "alone on the flat magenta.\n" if style == "R" else "")


def run_codex(prompt: str, reference: Path, work_dir: Path, out_name: str, model: str = DEFAULT_MODEL,
              timeout_s: int = 1200) -> Path:
    work_dir = Path(work_dir)
    work_dir.mkdir(parents=True, exist_ok=True)
    cmd = ["codex", "exec", "--model", model, "--sandbox", "workspace-write", "--skip-git-repo-check",
           "-C", str(work_dir), "-i", str(reference), "--", prompt]
    try:
        result = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout_s)
    except subprocess.TimeoutExpired as e:
        raise RuntimeError(f"codex timed out after {timeout_s}s while generating {work_dir / out_name}") from e
    out = work_dir / out_name
    tail = ((result.stdout or "") + (result.stderr or ""))[-2048:]
    if not out.exists():
        raise RuntimeError(f"codex did not produce {out} (exit {result.returncode}):\n{tail}")
    with Image.open(out) as img:
        if img.width <= img.height:
            raise RuntimeError(f"{out} is {img.width}x{img.height}, expected a landscape sheet:\n{tail}")
    return out

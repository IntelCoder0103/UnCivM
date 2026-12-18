"""The Realistic UI skin (owner 2026-12-18: "can you add realistic ui-skin, and redraw this main menu skin first?
matching our natural and realistic style?"; picked mock-up H, white gold: "this looks great").

It is the Modern skin with its own pieces on top: its config names Modern as its base (the game's SkinConfig.baseSkin),
so it ships only what it redraws, starting with the main menu's buttons.
"""
import json
from pathlib import Path

from .build import variant, write_slot
from .slots import INK, Recipe

NAME = "Realistic"
BASE = "Modern"

# The white gold menu button is one painted picture (whitegold_whole.png, 715 x 235) that the game scales to each
# button: Play offline and Options get the same size and Play online 1.3 times it, so all keep the painting's shape
# (owner: "we don't need stretch - as all buttons have same ratio"). Measured on the painting:
END_SHARE = 0.10           # each curled end reaches this share of the width into the face
FACE_ROWS = (0.24, 0.815)  # the face between the rims, as shares of the height (measured: rows 59-202 of 248)
MENU_BUTTON_SIZE = (376, 124)   # on screen, the painting's shape: room for the icon and the longest label in the face
# padding in art px (left, top, right, bottom): clear of the ends and the rims, the content centred on the face
# (row 131 of 248: (70 + 248 - 56) / 2)
MENU_BUTTON_PAD = (98, 70, 98, 56)

SLOTS: dict[str, Recipe] = {
    "MainMenuScreen/MenuButton": Recipe("whole_whitegold", pad=MENU_BUTTON_PAD, min_size=MENU_BUTTON_SIZE, text=INK,
                                        icon=INK, frame=True),
}


def skin_dir(repo: Path) -> Path:
    return repo / f"android/Images.Skin/Skins/{NAME}"


def config_path(repo: Path) -> Path:
    return repo / f"android/assets/jsons/Skins/{NAME}.json"


def config() -> dict:
    return {"baseSkin": BASE, "skinVariants": {slot: variant(slot, recipe) for slot, recipe in SLOTS.items()}}


def build(out_dir: Path, config_file: Path) -> list[Path]:
    """Writes this skin's own pieces into out_dir and its config; the paths"""
    written = []
    for slot, recipe in SLOTS.items():
        written += write_slot(slot, recipe, out_dir)
    config_file.parent.mkdir(parents=True, exist_ok=True)
    config_file.write_text(json.dumps(config(), indent=4) + "\n")
    return written + [config_file]

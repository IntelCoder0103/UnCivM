"""Builds the Modern skin's .9.png files and its skin config from SLOTS."""
import json
from pathlib import Path

from . import minimap, surface, techtree
from .frames import compose, frame_margins
from .ninepatch import write_ninepatch
from .slots import COLOUR_SLOTS, NINE_PATCH_SCALE, PAPER_IMAGE, PLAIN_IMAGES, SKIN_KEYS, SLOTS, _art_size


def slot_image(slot: str):
    recipe = SLOTS[slot]
    return compose(recipe.kind, _art_size(recipe.min_size, recipe.scale), recipe.state)


def write_slot(slot: str, recipe, out_dir: Path) -> list[Path]:
    """Writes `slot`'s image to out_dir/<slot>.9.png (and a surfaced button's band to <slot>Band.png); the paths"""
    path = out_dir / f"{slot}.9.png"
    if recipe.surface:
        height = _art_size(recipe.min_size, recipe.scale)[1]
        frame, band = surface.split(surface.piece(recipe.kind, recipe.state, height), surface.cap(recipe.kind),
                                    surface.tile(recipe.kind), surface.gap(recipe.kind))
        write_ninepatch(frame, surface.stretch(recipe.kind, height), recipe.pad, path)
        band_path = out_dir / f"{slot}Band.png"
        band.save(band_path)
        return [path, band_path]
    write_ninepatch(compose(recipe.kind, _art_size(recipe.min_size, recipe.scale), recipe.state),
                    frame_margins(recipe.kind), recipe.pad, path)
    return [path]


def build(out_dir: Path) -> list[Path]:
    """Writes every slot's image to out_dir/<slot>.9.png (and a surfaced button's band to <slot>Band.png) and
    returns the paths"""
    written = []
    for slot, recipe in SLOTS.items():
        written += write_slot(slot, recipe, out_dir)
    for state in techtree.STATES:  # the tech tree's cards, one per state's metal
        path = out_dir / f"TechPickerScreen/TechCard/{state}.9.png"
        write_ninepatch(techtree.card(state), techtree.card_stretch(), techtree.CARD_PAD, path)
        written.append(path)
    for name, make in {**PLAIN_IMAGES, **techtree.plain_images(), **minimap.plain_images()}.items():
        path = out_dir / f"{name}.png"
        path.parent.mkdir(parents=True, exist_ok=True)
        make().save(path)
        written.append(path)
    return written


def paper_colour() -> tuple:
    """The sand of the windows, which text on them must read on"""
    window = compose("window")
    return window.getpixel((window.width // 2, window.height // 2))[:3] + (255,)


def _colour(rgba):
    r, g, b, *a = rgba
    return {"r": round(r / 255, 4), "g": round(g / 255, 4), "b": round(b / 255, 4), "a": round((a[0] if a else 255) / 255, 4)}


def config() -> dict:
    """The skin config (jsons/Skins/Modern.json) as a dict"""
    out = {key: _colour(value) if isinstance(value, tuple) else value for key, value in SKIN_KEYS.items()}
    out["skinColors"] = {name: _colour(value) for name, value in SKIN_KEYS["skinColors"].items()}
    out["paperColor"] = _colour(paper_colour())
    variants = {}
    for slot, recipe in SLOTS.items():
        entry = variant(slot, recipe)
        if entry:
            variants[slot] = entry
    for slot, keys in COLOUR_SLOTS.items():
        variants.setdefault(slot, {}).update({key: _colour(value) for key, value in keys.items()})
    out["skinVariants"] = variants
    return out


def variant(slot: str, recipe) -> dict:
    """`slot`'s entry in a skin config's skinVariants (empty when the recipe needs none)"""
    entry = {}
    if recipe.tint_white:
        entry["tint"] = {"r": 1, "g": 1, "b": 1, "a": 1}
    if recipe.scale is not None:
        entry["scale"] = recipe.scale
    if recipe.text is not None:
        entry["foregroundColor"] = _colour(recipe.text)
    if recipe.icon is not None:
        entry["iconColor"] = _colour(recipe.icon)
    if recipe.ink is not None:
        entry["inkColor"] = _colour(recipe.ink)
    if recipe.paper is True:
        entry["paper"] = PAPER_IMAGE
        entry["vignette"] = PAPER_IMAGE + "Vignette"
    elif recipe.paper:   # its own paper, tiled, without the aged edges
        entry["paper"] = recipe.paper
    if recipe.edges:
        entry["edges"] = recipe.edges
    if recipe.ornament:
        entry["ornament"] = PAPER_IMAGE
    if recipe.surface:
        entry["band"] = slot + "Band"
        if recipe.kind in surface.BAR_KINDS:  # the wide wood: tiled at its own width, the last tile cut off
            entry["bandCrop"] = True
    if recipe.frame:
        entry["frame"] = True
    return entry


def write_config(path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(config(), indent=4) + "\n")

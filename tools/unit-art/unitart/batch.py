"""Turn a batch's generated sheets into game files, and install approved units."""
import shutil
from pathlib import Path

from PIL import Image

from unitart.imageops import cut_layers, key_magenta, mask_fraction, split_units
from unitart.manifest import load_manifest, save_manifest
from unitart.place import place_sprite, write_sprite_layers
from unitart.portrait import make_portrait

MODERN_SUBDIR = Path("Images.ModernUnits/TileSets/Modern/Units")
PORTRAIT_SUBDIR = Path("Images.UnitPortraits/UnitPortraits")
OUTER_WARN = 0.60


def _cutouts(sheet_path: Path) -> list:
    return split_units(key_magenta(Image.open(sheet_path)), count=4)


def process_batch(batch_dir: Path, units: list) -> dict:
    """Write map/<name>*.png (from N.png, style D without bases, else C.png) and portrait/<name>.png (D.png)
    for the 4 units of a batch.
    Returns a list of review warnings per unit name."""
    batch_dir = Path(batch_dir)
    warnings = {u.name: [] for u in units}
    (batch_dir / "cutout").mkdir(exist_ok=True)
    if any(u.map_sprite for u in units):
        map_sheet = batch_dir / "N.png" if (batch_dir / "N.png").exists() else batch_dir / "C.png"
        for u, cut in zip(units, _cutouts(map_sheet)):
            cut.save(batch_dir / "cutout" / f"C-{u.name}.png")
            if not u.map_sprite:
                continue
            placed = place_sprite(cut, u.kind, u.side)
            write_sprite_layers(placed, batch_dir / "map", u.name)
            share = mask_fraction(cut_layers(placed)[2], placed)
            if share > OUTER_WARN:
                warnings[u.name].append(f"outer mask covers {share:.0%} of the unit")
            elif share == 0:
                warnings[u.name].append("no team blue found")
    (batch_dir / "portrait").mkdir(exist_ok=True)
    for u, cut in zip(units, _cutouts(batch_dir / "D.png")):
        cut.save(batch_dir / "cutout" / f"D-{u.name}.png")
        make_portrait(cut).save(batch_dir / "portrait" / f"{u.name}.png")
    return warnings


def approve(batch_dir: Path, names: list, manifest_path: Path, android_dir: Path) -> None:
    """Install approved units' files over their placeholders and mark them approved in the manifest."""
    batch_dir, android_dir = Path(batch_dir), Path(android_dir)
    modern, portraits = android_dir / MODERN_SUBDIR, android_dir / PORTRAIT_SUBDIR
    manifest = load_manifest(manifest_path)
    by_name = {m.name: m for m in manifest}
    for name in names:
        unit = by_name[name]
        if unit.map_sprite:
            modern.mkdir(parents=True, exist_ok=True)
            for stem in (name, f"{name}-1", f"{name}-2"):  # drop the placeholder's layers first
                (modern / f"{stem}.png").unlink(missing_ok=True)
            for stem in (name, f"{name}-1", f"{name}-2"):
                src = batch_dir / "map" / f"{stem}.png"
                if src.exists():
                    shutil.copy2(src, modern / src.name)
            unit.status_c = "approved"
        portraits.mkdir(parents=True, exist_ok=True)
        shutil.copy2(batch_dir / "portrait" / f"{name}.png", portraits / f"{name}.png")
        unit.status_d = "approved"
    save_manifest(manifest, manifest_path)

"""Turn a batch's generated sheets into game files, and install approved units."""
import shutil
from pathlib import Path

from PIL import Image, ImageChops

from unitart.imageops import cut_layers, key_magenta, mask_fraction, split_units
from unitart.manifest import load_manifest, save_manifest
from unitart.place import CANVAS, place_sprite, write_sprite_layers
from unitart.portrait import make_background, make_portrait

MODERN_SUBDIR = Path("Images.ModernUnits/TileSets/Modern/Units")
PORTRAIT_SUBDIR = Path("Images.UnitPortraits/UnitPortraits")
OUTER_WARN = 0.60


def _cutouts(sheet_path: Path) -> list:
    return split_units(key_magenta(Image.open(sheet_path)), count=4)


def process_batch(batch_dir: Path, units: list) -> dict:
    """Write map/<name>*.png (from N.png, style D without bases, else C.png) and portrait/<name>.png (from N.png too,
    so portraits show the map figure without a base; D.png only for batches without N.png) for the 4 units of a batch.
    Returns a list of review warnings per unit name."""
    batch_dir = Path(batch_dir)
    warnings = {u.name: [] for u in units}
    (batch_dir / "cutout").mkdir(exist_ok=True)
    # R = realistic, N = painted figure; both have no bases
    base_less = next((batch_dir / n for n in ("R.png", "N.png") if (batch_dir / n).exists()), None)
    if any(u.map_sprite for u in units):
        map_sheet = base_less or batch_dir / "C.png"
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
    portrait_sheet = base_less or batch_dir / "D.png"
    for u, cut in zip(units, _cutouts(portrait_sheet)):
        cut.save(batch_dir / "cutout" / f"{'D' if portrait_sheet.name == 'D.png' else 'C'}-{u.name}.png")
        make_portrait(cut).save(batch_dir / "portrait" / f"{u.name}.png")
    return warnings


def approve(batch_dir: Path, names: list, manifest_path: Path, android_dir: Path, unit_set: str = "Modern") -> None:
    """Install approved units' files over their placeholders and mark them approved in the manifest. Into a second
    unit set (e.g. "Realistic"), the files go to its own folder and the manifest, which tracks Modern, is untouched."""
    batch_dir, android_dir = Path(batch_dir), Path(android_dir)
    if unit_set == "Modern":
        modern, portraits = android_dir / MODERN_SUBDIR, android_dir / PORTRAIT_SUBDIR
    else:
        own = android_dir / f"Images.{unit_set}Units/TileSets/{unit_set}"
        modern, portraits = own / "Units", own / "UnitPortraits"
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
    if unit_set == "Modern":
        save_manifest(manifest, manifest_path)


def _sprite_alpha(modern: Path, name: str):
    alpha = None
    for stem in (name, f"{name}-1", f"{name}-2"):
        path = modern / f"{stem}.png"
        if path.exists():
            a = Image.open(path).convert("RGBA").getchannel("A")
            alpha = a if alpha is None else ImageChops.lighter(alpha, a)
    return alpha


def _mismatch(a, b) -> int:
    if b.size != a.size:  # installed at an older canvas size
        b = b.resize(a.size, Image.BILINEAR)
    return sum(1 for v in ImageChops.difference(a, b).point(lambda v: 255 if v > 40 else 0).getdata() if v)


def _map_cutouts(work_dir: Path) -> dict:
    """Every map-figure cutout (C-*), across all batches: the N sheet's where there is one, else the C sheet's"""
    cutouts = {}
    for batch in sorted(Path(work_dir).glob("batch-*")):
        for path in (batch / "cutout").glob("C-*.png"):
            cutouts.setdefault(path.stem[2:], []).append(path)
    return cutouts


def _installed_cutout(cutouts: dict, u, installed):
    """The cutout that reproduces the installed map sprite"""
    return min(cutouts[u.name], key=lambda p: _mismatch(place_sprite(Image.open(p), u.kind, u.side).getchannel("A"), installed))


def rebuild_map_sprites(work_dir: Path, units: list, android_dir: Path) -> list:
    """Re-cut installed map sprites at today's CANVAS from the cutout each was made from. Returns the units left
    untouched (no map sprite, or no cutout)."""
    modern = Path(android_dir) / MODERN_SUBDIR
    cutouts = _map_cutouts(work_dir)
    kept = []
    for u in units:
        installed = _sprite_alpha(modern, u.name) if u.map_sprite else None
        if installed is None or u.name not in cutouts:
            kept.append(u.name)
            continue
        best = _installed_cutout(cutouts, u, installed)
        for stem in (u.name, f"{u.name}-1", f"{u.name}-2"):
            (modern / f"{stem}.png").unlink(missing_ok=True)
        write_sprite_layers(place_sprite(Image.open(best), u.kind, u.side), modern, u.name)
    return kept


def rebuild_portraits(work_dir: Path, units: list, android_dir: Path) -> list:
    """Remake installed portraits from the base-less N-sheet cutouts: for each unit, the cutout (across all batches)
    that reproduces its installed map sprite. Writes the shared Background.png. Returns the units left untouched
    (no base-less cutout, e.g. air units)."""
    work_dir, android_dir = Path(work_dir), Path(android_dir)
    modern, portraits = android_dir / MODERN_SUBDIR, android_dir / PORTRAIT_SUBDIR
    portraits.mkdir(parents=True, exist_ok=True)
    make_background().save(portraits / "Background.png")
    cutouts = {}
    for batch in sorted(work_dir.glob("batch-*")):
        if (batch / "N.png").exists():
            for path in (batch / "cutout").glob("C-*.png"):
                cutouts.setdefault(path.stem[2:], []).append(path)
    kept = []
    for u in units:
        installed = _sprite_alpha(modern, u.name) if u.map_sprite else None
        if installed is None or u.name not in cutouts:
            kept.append(u.name)
            continue
        best = _installed_cutout(cutouts, u, installed)
        make_portrait(Image.open(best)).save(portraits / f"{u.name}.png")
    return kept

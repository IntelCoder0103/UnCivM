"""Seed the Modern unit set with today's AbsoluteUnits sprites so undrawn units keep the current look."""
import shutil
from pathlib import Path


def seed_placeholders(manifest: list, src_dir: Path, dst_dir: Path) -> list:
    """Copy <name>.png and its -1/-2 layers for every map-sprite unit. Only exact manifest names are copied,
    so civ/era/Barbarian variants (e.g. "Legion-Rome") never land in the set. Approved art is never overwritten.
    Returns the names that had no source sprite."""
    src_dir, dst_dir = Path(src_dir), Path(dst_dir)
    dst_dir.mkdir(parents=True, exist_ok=True)
    missing = []
    for unit in manifest:
        if not unit.map_sprite or unit.status_c == "approved":
            continue
        if not (src_dir / f"{unit.name}.png").exists():
            missing.append(unit.name)
            continue
        for stem in (unit.name, f"{unit.name}-1", f"{unit.name}-2"):
            src = src_dir / f"{stem}.png"
            if src.exists():
                shutil.copy2(src, dst_dir / src.name)
    return missing

"""Assemble the Modern tileset: layering rules, config file, and file placement in the atlas folder."""
import json
from pathlib import Path

HILL = {"Grassland": "HillG", "Plains": "HillP", "Desert": "HillD", "Tundra": "HillT", "Snow": "HillS"}
FOREST = {"Grassland": "ForestG", "Plains": "ForestG", "Tundra": "ForestT"}
JUNGLE = {"Grassland": "Jungle", "Plains": "Jungle"}
ON_HILL = "H"  # suffix of the forest images for hills: sparser trees standing on the dome, so the hill still shows
ATLAS_DIR = Path("Images.ModernTerrain")  # relative to android/


def rule_variants() -> dict:
    """Terrain-only layer lists; the engine looks these up for "<base>+<features>" and adds resources/improvements."""
    rv = {f"{base}+Hill": [base, hill] for base, hill in HILL.items()}
    for feature, table in (("Forest", FOREST), ("Jungle", JUNGLE)):
        for base, image in table.items():
            rv[f"{base}+{feature}"] = [base, image]
            rv[f"{base}+Hill+{feature}"] = [base, HILL[base], image + ON_HILL]
    rv["Grassland+Marsh"] = ["Grassland", "Marsh"]
    rv["Mountain"] = ["MountainGround", "MountainPeak"]  # ground first: the engine puts edges after the first layer
    for key, layers in list(rv.items()):  # fallout may cover any of these after a nuclear strike
        rv[f"{key}+Fallout"] = layers + ["Fallout"]
    for wonder, base in WONDERS.items():
        rv[f"{base}+{wonder}"] = [GROUND.get(base, base), wonder]
    return rv


# natural wonder -> its base terrain after placement (G&K Terrains.json "turnsInto")
WONDERS = {"Great Barrier Reef": "Coast", "Old Faithful": "Mountain", "El Dorado": "Plains",
           "Fountain of Youth": "Plains", "Grand Mesa": "Mountain", "Mount Fuji": "Mountain", "Krakatoa": "Mountain",
           "Rock of Gibraltar": "Mountain", "Cerro de Potosi": "Mountain", "Barringer Crater": "Mountain",
           "Mount Kailash": "Mountain", "Mount Sinai": "Mountain", "Sri Pada": "Mountain", "Uluru": "Mountain"}
GROUND = {"Mountain": "MountainGround"}  # base terrains whose ground is a separate image from their object

ALIASES = {"Hill": "HillG", "Forest": "ForestG"}  # plain names catch combinations no rule lists (mods, editor)


def alias_files(objects: dict) -> dict:
    """Plain-name copies, numbered variants included (Forest2 = ForestG2), so the engine finds the same variants."""
    out = {}
    for alias, source in ALIASES.items():
        for suffix in [""] + [str(i) for i in range(2, 10)]:
            if source + suffix in objects:
                out[alias + suffix] = objects[source + suffix]
    return out


def write_config(path: Path, fallback: str = "HexaRealm", city_scale: float = 1.0, fade_behind_units: float = 1.0,
                 border_overhang: float = 0.0, engine_settings: dict | None = None) -> None:
    """city_scale above 1: towns are drawn that much bigger and in the engine's layer above all ground, so they reach
    into the tiles around them (owner 2026-12-16, Realistic 1.5). fade_behind_units below 1: a tile's trees and
    resource picture fade to it while a unit stands there (owner 2026-12-18, Realistic 0.35)"""
    from terrainart.light import period
    config = {"useColorAsBaseTerrain": "false", "fallbackTileSet": fallback, "variantColoring": True,
              "landscapeLight": period()}  # the engine's light layer: LandscapeLight/<column>-<row> pieces
    if city_scale != 1.0:
        config["drawnAboveTerrain"] = ["City center"]  # the era and region towns are looked up from this name
        config["tileScales"] = {"City center": city_scale}
    if fade_behind_units != 1.0:
        config["fadeBehindUnits"] = fade_behind_units
    if border_overhang:
        config["borderOverhang"] = border_overhang  # the border pieces reach this share of their width past the edge
    config.update(engine_settings or {})  # the set's own engine settings (TileSet.engine_settings)
    config["ruleVariants"] = rule_variants()
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(config, indent=4) + "\n", encoding="utf-8")


def install(files: dict, subdir: str, root: Path, name: str = "Modern") -> list:
    """Write images to <root>/TileSets/<name>/<subdir>/<image>.png (images may name a sub-folder, e.g. Arrows/X)."""
    base = Path(root) / "TileSets" / name / subdir
    written = []
    for image, img in files.items():
        path = base / f"{image}.png"
        path.parent.mkdir(parents=True, exist_ok=True)
        img.save(path)
        written.append(path)
    return written

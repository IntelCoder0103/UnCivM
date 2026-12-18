"""The tilesets this tool builds. Modern is script-painted ground with tabletop objects; Realistic (owner 2026-12-15)
is Codex-painted aerial ground textures with realistic objects, and falls back to Modern for every image it lacks."""
from dataclasses import dataclass, field
from pathlib import Path

HERE = Path(__file__).resolve().parents[1]
REPO = HERE.parents[1]
ANDROID = REPO / "android"


@dataclass(frozen=True)
class TileSet:
    name: str
    atlas: Path        # android/Images.<X>: packed into its own atlas
    config: Path       # android/assets/jsons/TileSets/<name>.json
    work: Path         # Codex sheets, cut-outs and placed objects (git-ignored)
    fallback: str      # tileset the engine asks for any image this one lacks
    style: str         # object sheet style line
    reference: Path    # image attached to object prompts
    textures: bool     # ground from Codex textures (work/textures/<Terrain>.png) instead of script paint
    units: Path        # unit images for the review map
    detail: int = 1    # ground, hill, forest and object tiles are drawn at this many times the 1x tile pixels
    city_scale: float = 1.0  # towns drawn this much bigger, above all ground (engine drawnAboveTerrain + tileScales)
    fade_behind_units: float = 1.0  # trees and resource pictures fade to this on a tile with a unit (engine fadeBehindUnits)
    rounded_borders: bool = False   # country borders from terrainart.borders (round corners, see-through) instead of
                                    # the restyled FantasyHex pieces (owner 2026-12-18, Realistic)
    # engine settings written into the config as they are (no art step makes them): see test_engine_settings
    engine_settings: dict = field(default_factory=dict)


STYLE_D_TERRAIN = ("painted tabletop wargame terrain piece: soft 3D render, gentle ambient occlusion, satin painted "
                   "finish, natural soft shading, NO black outlines; the object stands directly on the background "
                   "with NO base, plinth or stand under it")
STYLE_R_TERRAIN = ("realistic and natural, like an aerial photograph in soft natural daylight from the upper left: real "
                   "trees, rock, earth, water and ice with true-to-life film colours, slightly muted, not brightened, "
                   "saturated or glowing; no cartoon shine, no black outlines, no 3D-render or toy look; the object "
                   "stands directly on the background with NO base, plinth or stand under it")

SETS = {
    "Modern": TileSet("Modern", ANDROID / "Images.ModernTerrain", ANDROID / "assets/jsons/TileSets/Modern.json",
                      HERE / "work", "HexaRealm", STYLE_D_TERRAIN, REPO / "tools/unit-art/reference/tabletop-mini.png",
                      False, ANDROID / "Images.ModernUnits/TileSets/Modern/Units"),
    "Realistic": TileSet("Realistic", ANDROID / "Images.RealisticTerrain",
                         ANDROID / "assets/jsons/TileSets/Realistic.json", HERE / "work/realistic", "Modern",
                         STYLE_R_TERRAIN, HERE / "work/realistic/textures/reference.png", True,
                         ANDROID / "Images.RealisticUnits/TileSets/Realistic/Units", detail=2, city_scale=1.5,
                         fade_behind_units=0.35, rounded_borders=True,
                         # owner 2026-12-18: resource icons small plain white circles, unit colours lifted on the
                         # realistic figures, the online world map in the realistic look; later the same day
                         # "resource icon too small": 0.5 -> 0.75 (15 px instead of 10)
                         engine_settings={"plainResourceIcons": True, "resourceIconScale": 0.75,
                                          "unitColourLift": 0.3, "realisticWorldMap": True}),
}

_active = SETS["Modern"]


def active() -> TileSet:
    return _active


def use(name: str) -> TileSet:
    global _active
    _active = SETS[name]
    from terrainart import textures
    textures.clear_cache()  # swatches are per set
    return _active

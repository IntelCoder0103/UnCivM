"""Modern tileset pipeline. Run from tools/terrain-art:  python3 cli.py <command> ..."""
import argparse
import sys
from pathlib import Path

import terrainart  # noqa: F401  (puts tools/unit-art on sys.path)

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[1]
ANDROID = REPO / "android"
TERRAINS = ["Grassland", "Plains", "Desert", "Tundra", "Snow", "Coast", "Ocean", "Lakes"]


def _save(files: dict, out: Path) -> int:
    for name, img in files.items():
        path = out / f"{name}.png"
        path.parent.mkdir(parents=True, exist_ok=True)
        img.save(path)
    return len(files)


def cmd_ground(args):
    from terrainart.ground import ground_files
    n = sum(_save(ground_files(t), Path(args.out)) for t in TERRAINS)
    print(f"{n} ground images -> {args.out}")


def cmd_edges(args):
    from terrainart.edges import edge_files, river_files
    n = _save(edge_files(), Path(args.out) / "Edges") + _save(river_files(), Path(args.out) / "Tiles")
    print(f"{n} edge and river images -> {args.out}")


FANTASYHEX = ANDROID / "Images.Tilesets/TileSets/FantasyHex"


def cmd_overlays(args):
    from terrainart.overlays import overlay_files
    n = _save(overlay_files(FANTASYHEX), Path(args.out))
    print(f"{n} overlay images -> {args.out}")


ATLAS_ROOT = ANDROID / "Images.ModernTerrain"
CONFIG = ANDROID / "assets/jsons/TileSets/Modern.json"
MODERN_UNITS = ANDROID / "Images.ModernUnits/TileSets/Modern/Units"


def cmd_build(args):
    from terrainart.edges import edge_files, river_files
    from terrainart.ground import ground_files
    from terrainart.overlays import overlay_files
    from terrainart.tileset import install, write_config
    n = 0
    if args.phase >= 1:
        for t in TERRAINS:
            n += len(install(ground_files(t), "Tiles", ATLAS_ROOT))
        n += len(install(edge_files(), "Edges", ATLAS_ROOT))
        n += len(install(river_files(), "Tiles", ATLAS_ROOT))
        n += len(install(overlay_files(FANTASYHEX), "", ATLAS_ROOT))
    if args.phase >= 2:
        from terrainart.objects import approved_object_files
        n += len(install(approved_object_files(), "Tiles", ATLAS_ROOT))
    write_config(CONFIG)
    print(f"{n} images -> {ATLAS_ROOT}; config -> {CONFIG}")


def cmd_mock(args):
    from terrainart.mockmap import render_mock
    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    render_mock(ATLAS_ROOT / "TileSets/Modern", MODERN_UNITS).save(out)
    print(out)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    g = sub.add_parser("ground", help="render painted ground tiles")
    g.add_argument("--out", default=str(HERE / "work/ground"))
    g.set_defaults(func=cmd_ground)
    e = sub.add_parser("edges", help="render beaches, shores, foam, blends and rivers")
    e.add_argument("--out", default=str(HERE / "work/edges"))
    e.set_defaults(func=cmd_edges)
    o = sub.add_parser("overlays", help="render hexagon, fog, highlight, crosshair, roads, borders, arrows")
    o.add_argument("--out", default=str(HERE / "work/overlays"))
    o.set_defaults(func=cmd_overlays)
    b = sub.add_parser("build", help="write the Modern tileset images and config for phases up to --phase")
    b.add_argument("--phase", type=int, default=1)
    b.set_defaults(func=cmd_build)
    m = sub.add_parser("mock", help="render a review map from the installed Modern tileset")
    m.add_argument("--out", default=str(HERE / "work/mock.png"))
    m.set_defaults(func=cmd_mock)
    args = parser.parse_args(argv)
    args.func(args)


if __name__ == "__main__":
    sys.exit(main())

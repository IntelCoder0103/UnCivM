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
    args = parser.parse_args(argv)
    args.func(args)


if __name__ == "__main__":
    sys.exit(main())

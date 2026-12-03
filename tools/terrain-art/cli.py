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
        edges = edge_files()
        for stale in (ATLAS_ROOT / "TileSets/Modern/Edges").glob("*.png"):  # retired pieces would still be drawn
            if stale.stem not in edges:
                stale.unlink()
        n += len(install(edges, "Edges", ATLAS_ROOT))
        n += len(install(river_files(), "Tiles", ATLAS_ROOT))
        n += len(install(overlay_files(FANTASYHEX), "", ATLAS_ROOT))
        from terrainart.light import light_files
        n += len(install(light_files(), "", ATLAS_ROOT))  # LandscapeLight/<column>-<row>
        n += len(install(ground_files("Mountain", name="MountainGround"), "Tiles", ATLAS_ROOT))
        for stale in ("Mountain", "Mountain2"):  # the old combined ground+peak images, now MountainGround + MountainPeak
            (ATLAS_ROOT / f"TileSets/Modern/Tiles/{stale}.png").unlink(missing_ok=True)
    if args.phase >= 2:
        from terrainart.objects import approved_object_files
        from terrainart.tileset import alias_files
        from terrainart.relief import relief_files
        objects = approved_object_files()
        objects.update(relief_files())  # look 1: soft hills and dense forests replace the single objects
        n += len(install(objects, "Tiles", ATLAS_ROOT))
        n += len(install(alias_files(objects), "Tiles", ATLAS_ROOT))
    write_config(CONFIG)
    print(f"{n} images -> {ATLAS_ROOT}; config -> {CONFIG}")


def cmd_mock(args):
    from terrainart.mockmap import render_mock
    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    render_mock(ATLAS_ROOT / "TileSets/Modern", MODERN_UNITS).save(out)
    print(out)


REFERENCE_D = REPO / "tools/unit-art/reference/tabletop-mini.png"
GROUND_FOR = {"MountainPeak": "Mountain", "MountainPeak2": "Mountain", "ForestG": "Grassland", "ForestT": "Tundra", "Jungle": "Grassland", "Marsh": "Grassland",
              "HillG": "Grassland", "HillP": "Plains", "HillD": "Desert", "HillT": "Tundra", "HillS": "Snow",
              "Oasis": "Desert", "Flood plains": "Desert", "Ice": "Ocean", "Atoll": "Coast", "Fallout": "Plains"}


SEA_RESOURCES = {"Fish", "Whales", "Pearls", "Crab", "Fishing Boats", "Offshore Platform"}


def cmd_objects_generate(args):
    from terrainart.objects import WORK, build_object_prompt, padded, sheets
    from unitart.generate import run_codex
    for i, group in enumerate(sheets(args.phase), start=1):
        name = f"sheet-{args.phase}-{i}.png"
        if args.only and i not in args.only:
            continue
        prompt = build_object_prompt([(o["label"], o["look"]) for o in padded(group)], name)
        print("->", run_codex(prompt, REFERENCE_D, WORK, name), flush=True)


def cmd_objects_process(args):
    from PIL import Image
    from terrainart.geometry import TILE
    from terrainart.ground import paint_ground
    from terrainart.objects import WORK, place_object, sheets
    from unitart.imageops import key_magenta, split_units
    done = []
    for i, group in enumerate(sheets(args.phase), start=1):
        sheet = WORK / f"sheet-{args.phase}-{i}.png"
        if not sheet.exists():
            print("missing", sheet)
            continue
        try:
            cuts = split_units(key_magenta(Image.open(sheet)))
        except Exception as e:  # one bad sheet must not stop the others; regenerate it with --only
            print(f"sheet {i} ({', '.join(o['image'] for o in group)}): {e}")
            continue
        for o, cut in zip(group, cuts):
            cut.save(WORK / f"cut-{o['image']}.png")
            placed = place_object(cut, o["kind"])
            placed.save(WORK / f"{o['image']}.png")
            done.append((o, placed))
    cell = (TILE[0] + 16, 192 + 40)
    review = Image.new("RGBA", (cell[0] * 4 + 16, cell[1] * ((len(done) + 3) // 4) + 16), (238, 235, 228, 255))
    from PIL import ImageDraw
    d = ImageDraw.Draw(review)
    for n, (o, placed) in enumerate(done):
        x, y = 16 + (n % 4) * cell[0], 16 + (n // 4) * cell[1]
        tile = Image.new("RGBA", (TILE[0], 192), (0, 0, 0, 0))
        ground = GROUND_FOR.get(o["image"]) or ("Coast" if o["image"] in SEA_RESOURCES else
                                                 "Grassland" if o["kind"] in ("resource", "improvement", "small", "city", "wonder") else None)
        if ground:
            tile.alpha_composite(paint_ground(ground, 7), (0, 24))
        tile.alpha_composite(placed, (0, 192 - placed.height))
        review.alpha_composite(tile, (x, y))
        d.text((x, y + 196), f"{o['image']} ({o['status']})", fill=(31, 29, 26, 255))
    out = WORK / f"review-phase{args.phase}.png"
    review.save(out)
    print(len(done), "objects ->", out)


def cmd_objects_approve(args):
    from terrainart.objects import load_objects, save_objects
    objs = load_objects()
    names = [o["image"] for o in objs if o["phase"] == args.phase] if args.images == "all" \
        else [n.strip() for n in args.images.split(",")]
    for o in objs:
        if o["image"] in names:
            o["status"] = "approved"
    save_objects(objs)
    print("approved:", ", ".join(names))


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
    og = sub.add_parser("objects-generate", help="generate the Codex object sheets of one phase")
    og.add_argument("--phase", type=int, required=True)
    og.add_argument("--only", type=lambda s: [int(x) for x in s.split(",")], default=None, help="sheet numbers, e.g. 2,4")
    og.set_defaults(func=cmd_objects_generate)
    op = sub.add_parser("objects-process", help="cut out and place a phase's objects, write the review sheet")
    op.add_argument("--phase", type=int, required=True)
    op.set_defaults(func=cmd_objects_process)
    oa = sub.add_parser("objects-approve", help="mark objects approved in objects.json")
    oa.add_argument("--phase", type=int, required=True)
    oa.add_argument("--images", required=True, help='comma-separated image names, or "all"')
    oa.set_defaults(func=cmd_objects_approve)
    args = parser.parse_args(argv)
    args.func(args)


if __name__ == "__main__":
    sys.exit(main())

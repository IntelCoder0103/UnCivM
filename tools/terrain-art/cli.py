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


def _set():
    from terrainart import sets
    return sets.active()


def cmd_build(args):
    from terrainart.edges import edge_files, river_files
    from terrainart.ground import ground_files
    from terrainart.overlays import overlay_files
    from terrainart.tileset import install as _install, write_config
    ts = _set()
    ATLAS_ROOT, CONFIG = ts.atlas, ts.config

    def install(files, subdir, root):
        return _install(files, subdir, root, name=ts.name)
    n = 0
    if args.phase >= 1:
        for t in TERRAINS:
            n += len(install(ground_files(t), "Tiles", ATLAS_ROOT))
        edges = edge_files()
        for stale in (ATLAS_ROOT / f"TileSets/{ts.name}/Edges").glob("*.png"):  # retired pieces would still be drawn
            if stale.stem not in edges:
                stale.unlink()
        n += len(install(edges, "Edges", ATLAS_ROOT))
        n += len(install(river_files(), "Tiles", ATLAS_ROOT))
        n += len(install(overlay_files(FANTASYHEX), "", ATLAS_ROOT))
        if ts.rounded_borders:
            from terrainart.borders import rounded_border_files
            n += len(install(rounded_border_files(), "", ATLAS_ROOT))  # replaces the restyled border pieces
        from terrainart.light import light_files
        n += len(install(light_files(), "", ATLAS_ROOT))  # LandscapeLight/<column>-<row>
        n += len(install(ground_files("Mountain", name="MountainGround"), "Tiles", ATLAS_ROOT))
        for stale in ("Mountain", "Mountain2"):  # the old combined ground+peak images, now MountainGround + MountainPeak
            (ATLAS_ROOT / f"TileSets/{ts.name}/Tiles/{stale}.png").unlink(missing_ok=True)
    if args.phase >= 2:
        from terrainart.objects import approved_object_files
        from terrainart.tileset import alias_files
        from terrainart.relief import relief_files
        objects = approved_object_files(k=ts.detail)  # Realistic: 2x pixels (the engine fits every image to the hex)
        objects.update(relief_files(k=ts.detail))  # look 1: soft hills and dense forests replace the single objects
        n += len(install(objects, "Tiles", ATLAS_ROOT))
        n += len(install(alias_files(objects), "Tiles", ATLAS_ROOT))
        from terrainart.towns import town_copies
        n += len(install(town_copies(objects), "Tiles", ATLAS_ROOT))  # each region's later-era and the plain towns
    from terrainart.borders import OVERHANG_SHARE
    write_config(CONFIG, fallback=ts.fallback, city_scale=ts.city_scale, fade_behind_units=ts.fade_behind_units,
                 border_overhang=OVERHANG_SHARE if ts.rounded_borders else 0.0, engine_settings=ts.engine_settings)
    print(f"{n} images -> {ATLAS_ROOT}; config -> {CONFIG}")


def cmd_borders(args):
    from terrainart.borders import rounded_border_files
    from terrainart.tileset import install
    ts = _set()
    if not ts.rounded_borders:
        raise SystemExit(f"{ts.name} keeps the restyled border pieces")
    n = len(install(rounded_border_files(), "", ts.atlas, name=ts.name))
    print(f"{n} rounded border pieces -> {ts.atlas}/TileSets/{ts.name}/Borders (config: borderOverhang)")


def cmd_mock(args):
    from terrainart.mockmap import render_mock
    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    render_mock(_set().atlas / f"TileSets/{_set().name}", _set().units).save(out)
    print(out)


GROUND_FOR = {"MountainPeak": "Mountain", "MountainPeak2": "Mountain", "ForestG": "Grassland", "ForestT": "Tundra", "Jungle": "Grassland", "Marsh": "Grassland",
              "HillG": "Grassland", "HillP": "Plains", "HillD": "Desert", "HillT": "Tundra", "HillS": "Snow",
              "Oasis": "Desert", "Flood plains": "Desert", "Ice": "Ocean", "Atoll": "Coast", "Fallout": "Plains"}


SEA_RESOURCES = {"Fish", "Whales", "Pearls", "Crab", "Fishing Boats", "Offshore Platform"}


def cmd_objects_generate(args):
    from terrainart.objects import WORK, build_object_prompt, look_for, padded, sheets_for
    from unitart.generate import run_codex
    for i, (name, group) in enumerate(sheets_for(args.phase, args.images), start=1):
        if args.only and i not in args.only:
            continue
        own = group[0]  # a sheet may follow its own look (Realistic towns: the realistic units' reference and words)
        key = _set().name
        prompt = build_object_prompt([(o["label"], look_for(o)) for o in padded(group)], name,
                                     style=own.get(f"style-{key}"), reference_line=own.get(f"reference-line-{key}"))
        from terrainart.sets import REPO
        reference = REPO / own[f"reference-{key}"] if f"reference-{key}" in own else _set().reference
        print("->", run_codex(prompt, reference, WORK, name), flush=True)


def cmd_objects_process(args):
    from PIL import Image
    from terrainart.geometry import TILE
    from terrainart.ground import paint_ground
    from terrainart.objects import WORK, clean_cut, finish_edge, place_for, place_object, sheets_for, status_key
    from unitart.imageops import key_magenta, split_units
    done = []
    for i, (name, group) in enumerate(sheets_for(args.phase, args.images), start=1):
        if getattr(args, "only", None) and i not in args.only:  # re-cutting every sheet would undo --images redos
            continue
        sheet = WORK / name
        if not sheet.exists():
            print("missing", sheet)
            continue
        try:
            cuts = split_units(key_magenta(Image.open(sheet)))
        except Exception as e:  # one bad sheet must not stop the others; regenerate it with --only
            print(f"sheet {i} ({', '.join(o['image'] for o in group)}): {e}")
            continue
        for o, cut in zip(group, cuts):
            cut = clean_cut(cut, o)  # Realistic: no magenta left in cracks and gaps (ice, reeds, town trees)
            cut.save(WORK / f"cut-{o['image']}.png")
            placed = finish_edge(place_object(cut, o["kind"], place_for(o)), o)  # fades into the ground in patches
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
        d.text((x, y + 196), f"{o['image']} ({o.get(status_key(), 'new')})", fill=(31, 29, 26, 255))
    out = WORK / f"review-phase{args.phase}{'-redo' if args.images else ''}.png"
    review.save(out)
    print(len(done), "objects ->", out)


def cmd_textures_generate(args):
    from terrainart.textures import PROMPT, REFERENCE
    from unitart.generate import run_codex
    out = _set().work / "textures"
    reference = out / REFERENCE if (out / REFERENCE).exists() else _set().reference
    print("->", run_codex(PROMPT, reference, out, "ground.png"), flush=True)


def cmd_textures_process(args):
    from terrainart.textures import process_sheet
    out = _set().work / "textures"
    for path in process_sheet(out / "ground.png", out):
        print(path)


def _terrains_2x(args):
    from terrainart.textures import ORDER
    return [t for t in ORDER if not args.only or t in args.only.split(",")]


def cmd_textures2x_generate(args):
    """Codex, one job at a time: textures/2x/raw-<T>.png per terrain, from the approved 1x swatch enlarged 2x."""
    from terrainart.textures import prompt_2x, reference_2x
    from unitart.generate import run_codex
    one = _set().work / "textures"
    out = one / "2x"
    out.mkdir(parents=True, exist_ok=True)
    for terrain in _terrains_2x(args):
        ref = reference_2x(one / f"{terrain}.png", out / f"ref-{terrain}.png")
        print("->", run_codex(prompt_2x(terrain, f"raw-{terrain}.png"), ref, out, f"raw-{terrain}.png"), flush=True)


def cmd_textures2x_process(args):
    from terrainart.textures import process_2x
    one = _set().work / "textures"
    for terrain in _terrains_2x(args):
        raw = one / "2x" / f"raw-{terrain}.png"
        if raw.exists():
            print(process_2x(raw, one / f"{terrain}.png", one / "2x" / f"{terrain}.png"))
        else:
            print("missing", raw)


def cmd_trees_generate(args):
    from terrainart.trees import PROMPT, SHEET
    from unitart.generate import run_codex
    print("->", run_codex(PROMPT, _set().reference, _set().work / "trees", SHEET), flush=True)


def cmd_trees_process(args):
    from terrainart.trees import SHEET, process_sheet
    out = _set().work / "trees"
    for path in process_sheet(out / SHEET, out):
        print(path)


def cmd_scatter_generate(args):
    from terrainart.scatter import PROMPT, SHEET
    from unitart.generate import run_codex
    print("->", run_codex(PROMPT, _set().reference, _set().work / "scatter", SHEET), flush=True)


def cmd_scatter_process(args):
    from terrainart.scatter import SHEET, process_sheet
    out = _set().work / "scatter"
    for path in process_sheet(out / SHEET, out):
        print(path)


def cmd_objects_approve(args):
    from terrainart.objects import load_objects, save_objects, status_key
    objs = load_objects()
    names = [o["image"] for o in objs if o["phase"] == args.phase] if args.images == "all" \
        else [n.strip() for n in args.images.split(",")]
    for o in objs:
        if o["image"] in names:
            o[status_key()] = "approved"
    save_objects(objs)
    print("approved:", ", ".join(names))


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--set", default="Modern", choices=["Modern", "Realistic"], help="tileset to build")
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
    bo = sub.add_parser("borders", help="write only the rounded country border pieces (--set Realistic)")
    bo.set_defaults(func=cmd_borders)
    m = sub.add_parser("mock", help="render a review map from the installed Modern tileset")
    m.add_argument("--out", default=str(HERE / "work/mock.png"))
    m.set_defaults(func=cmd_mock)
    og = sub.add_parser("objects-generate", help="generate the Codex object sheets of one phase")
    og.add_argument("--phase", type=int, required=True)
    og.add_argument("--images", type=lambda s: [x.strip() for x in s.split(",")], default=None,
                    help="repaint only these objects on one redo sheet, e.g. 'Oasis,Ice'")
    og.add_argument("--only", type=lambda s: [int(x) for x in s.split(",")], default=None, help="sheet numbers, e.g. 2,4")
    og.set_defaults(func=cmd_objects_generate)
    op = sub.add_parser("objects-process", help="cut out and place a phase's objects, write the review sheet")
    op.add_argument("--phase", type=int, required=True)
    op.add_argument("--only", type=lambda s: [int(x) for x in s.split(",")], default=None, help="sheet numbers, e.g. 2,4")
    op.add_argument("--images", type=lambda s: [x.strip() for x in s.split(",")], default=None,
                    help="process only the redo sheet of these objects")
    op.set_defaults(func=cmd_objects_process)
    oa = sub.add_parser("objects-approve", help="mark objects approved in objects.json")
    oa.add_argument("--phase", type=int, required=True)
    oa.add_argument("--images", required=True, help='comma-separated image names, or "all"')
    oa.set_defaults(func=cmd_objects_approve)
    tx = sub.add_parser("textures-generate", help="Codex: the 3x3 sheet of ground textures (textured sets)")
    tx.set_defaults(func=cmd_textures_generate)
    tp = sub.add_parser("textures-process", help="cut the texture sheet into flattened <Terrain>.png swatches")
    tp.set_defaults(func=cmd_textures_process)
    t2 = sub.add_parser("textures2x-generate", help="Codex: one 2x ground texture per terrain (textured sets)")
    t2.add_argument("--only", help="comma-separated terrains (default: all)")
    t2.set_defaults(func=cmd_textures2x_generate)
    t2p = sub.add_parser("textures2x-process", help="flatten the 2x textures and match them to the 1x swatches")
    t2p.add_argument("--only", help="comma-separated terrains (default: all)")
    t2p.set_defaults(func=cmd_textures2x_process)
    tg = sub.add_parser("trees-generate", help="Codex: the sheet of single trees (textured sets)")
    tg.set_defaults(func=cmd_trees_generate)
    tp = sub.add_parser("trees-process", help="cut the tree sheet into tree-<kind>-<n>.png")
    tp.set_defaults(func=cmd_trees_process)
    sg = sub.add_parser("scatter-generate", help="Codex: the sheet of small shrubs, rocks and flowers (textured sets)")
    sg.set_defaults(func=cmd_scatter_generate)
    sp = sub.add_parser("scatter-process", help="cut the scatter sheet into scatter-<kind>-<n>.png")
    sp.set_defaults(func=cmd_scatter_process)
    args = parser.parse_args(argv)
    from terrainart import sets
    sets.use(args.set)
    args.func(args)


if __name__ == "__main__":
    sys.exit(main())

"""Unit-art pipeline entry point. Run from tools/unit-art:  python3 cli.py <command> ..."""
import argparse
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[1]
ANDROID = REPO / "android"
MANIFEST = HERE / "units.json"
GK_UNITS = ANDROID / "assets/jsons/Civ V - Gods & Kings/Units.json"


def cmd_manifest(args):
    from unitart.manifest import build_manifest, load_manifest, load_ruleset_units, save_manifest
    fresh = build_manifest(load_ruleset_units(GK_UNITS))
    if MANIFEST.exists():  # keep hand-written looks and statuses
        old = {m.name: m for m in load_manifest(MANIFEST)}
        for m in fresh:
            if m.name in old:
                m.look, m.status_c, m.status_d = old[m.name].look, old[m.name].status_c, old[m.name].status_d
    save_manifest(fresh, MANIFEST)
    print(f"{len(fresh)} units -> {MANIFEST}")


ABSOLUTE_UNITS = ANDROID / "Images.AbsoluteUnits/TileSets/AbsoluteUnits/Units"
MODERN_UNITS = ANDROID / "Images.ModernUnits/TileSets/Modern/Units"
PORTRAITS = ANDROID / "Images.UnitPortraits/UnitPortraits"


def cmd_seed(args):
    from unitart.manifest import load_manifest
    from unitart.seed import seed_placeholders
    missing = seed_placeholders(load_manifest(MANIFEST), ABSOLUTE_UNITS, MODERN_UNITS)
    count = len([p for p in MODERN_UNITS.glob("*.png") if not p.stem.endswith(("-1", "-2"))])
    print(f"{count} base sprites in {MODERN_UNITS}; no source sprite for: {missing or 'none'}")


WORK = HERE / "work"
REFERENCES = {"C": HERE / "reference/cel-cartoon.png", "D": HERE / "reference/tabletop-mini.png",
              "N": HERE / "reference/tabletop-mini.png", "R": HERE / "reference/realistic.png"}


def batch_dir(batch: str) -> Path:
    return WORK / f"batch-{batch}"


def units_by_name(names: str) -> list:
    from unitart.manifest import load_manifest
    manifest = {m.name: m for m in load_manifest(MANIFEST)}
    wanted = [n.strip() for n in names.split(",") if n.strip()]
    unknown = [n for n in wanted if n not in manifest]
    if unknown:
        raise SystemExit(f"not in units.json: {unknown}")
    return [manifest[n] for n in wanted]


def cmd_generate(args):
    from unitart.generate import build_prompt, run_codex
    units = units_by_name(args.units)
    out_dir = batch_dir(args.batch)
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "units.txt").write_text(",".join(u.name for u in units) + "\n", encoding="utf-8")
    for style in args.styles:
        name = f"{style}.png"
        print(f"generating {out_dir / name} ...", flush=True)
        print("  ->", run_codex(build_prompt(style, units, name), REFERENCES[style], out_dir, name))


def batch_units(batch: str) -> list:
    return units_by_name((batch_dir(batch) / "units.txt").read_text(encoding="utf-8"))


def cmd_process(args):
    import json
    from unitart.batch import process_batch
    warnings = process_batch(batch_dir(args.batch), batch_units(args.batch))
    (batch_dir(args.batch) / "warnings.json").write_text(json.dumps(warnings, indent=2), encoding="utf-8")
    for name, ws in warnings.items():
        print(f"{name}: {'; '.join(ws) or 'ok'}")


def cmd_review(args):
    import json
    from unitart.review import contact_sheet
    wfile = batch_dir(args.batch) / "warnings.json"
    warnings = json.loads(wfile.read_text(encoding="utf-8")) if wfile.exists() else {}
    print(contact_sheet(batch_dir(args.batch), batch_units(args.batch), ANDROID, warnings))


def cmd_approve(args):
    from unitart.batch import approve
    units = batch_units(args.batch)
    names = [u.name for u in units] if args.units == "all" else [u.name for u in units_by_name(args.units)]
    approve(batch_dir(args.batch), names, MANIFEST, ANDROID, args.set)
    print("approved:", ", ".join(names))


def cmd_portraits(args):
    from unitart.batch import rebuild_portraits
    from unitart.manifest import load_manifest
    kept = rebuild_portraits(WORK, load_manifest(MANIFEST), ANDROID)
    print(f"portraits rebuilt from base-less figures; unchanged: {', '.join(kept) or 'none'}")


def cmd_mapsprites(args):
    from unitart.batch import rebuild_map_sprites
    from unitart.manifest import load_manifest
    kept = rebuild_map_sprites(Path(args.work) if args.work else WORK, load_manifest(MANIFEST), ANDROID)
    print(f"map sprites re-cut at today's size; unchanged: {', '.join(kept) or 'none'}")


def cmd_regrow(args):
    from unitart.batch import regrow_realistic
    from unitart.manifest import load_manifest
    names = regrow_realistic(WORK, load_manifest(MANIFEST), ANDROID / "Images.RealisticUnits/TileSets/Realistic/Units")
    print(f"riders, machines and people on foot re-cut at their size: {len(names)} ({', '.join(names)})")


def cmd_recut(args):
    from unitart.batch import recut_realistic
    from unitart.manifest import load_manifest
    names = recut_realistic(WORK, load_manifest(MANIFEST), ANDROID / "Images.RealisticUnits/TileSets/Realistic/Units")
    print(f"Realistic units re-cut (layers, size, shadow): {len(names)}")


def cmd_shadows(args):
    from unitart.batch import make_shadows
    names = make_shadows(ANDROID / f"Images.{args.set}Units/TileSets/{args.set}/Units")
    print(f"shadows made for {len(names)} units")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    sub.add_parser("manifest", help="(re)build units.json from the Gods & Kings ruleset").set_defaults(func=cmd_manifest)
    sub.add_parser("seed", help="copy AbsoluteUnits placeholders into the Modern unit set").set_defaults(func=cmd_seed)
    g = sub.add_parser("generate", help="generate the C and D sheets for one batch of 4 units with Codex")
    g.add_argument("--batch", required=True)
    g.add_argument("--units", required=True, help='comma-separated, e.g. "Warrior,Scout,Archer,Spearman"')
    g.add_argument("--styles", default="ND", help="letters of C (cartoon map), N (style D map, no base), D (portrait), R (realistic, no base); "
                   "default ND")
    g.set_defaults(func=cmd_generate)
    for name, func, text in (("process", cmd_process, "cut out, place and make portraits for a batch"),
                             ("review", cmd_review, "write the batch's review.png contact sheet")):
        p = sub.add_parser(name, help=text)
        p.add_argument("--batch", required=True)
        p.set_defaults(func=func)
    a = sub.add_parser("approve", help="install approved units into the game folders")
    a.add_argument("--batch", required=True)
    a.add_argument("--units", required=True, help='comma-separated names, or "all"')
    a.add_argument("--set", default="Modern", help='unit set to install into: Modern (default) or e.g. Realistic')
    a.set_defaults(func=cmd_approve)
    sub.add_parser("portraits", help="remake installed portraits from the base-less map figures, plus their frame"
                   ).set_defaults(func=cmd_portraits)
    m = sub.add_parser("mapsprites", help="re-cut installed map sprites at today's canvas size from their cutouts")
    m.add_argument("--work", help="the work folder holding the batches (default: ./work)")
    m.set_defaults(func=cmd_mapsprites)
    s = sub.add_parser("shadows", help="(re)make the ground shadow under every unit installed in a unit set")
    s.add_argument("--set", default="Realistic")
    s.set_defaults(func=cmd_shadows)
    s = sub.add_parser("recut", help="re-cut every installed Realistic unit from its cutout (after cut_layers changes)")
    s.set_defaults(func=cmd_recut)
    s = sub.add_parser("regrow", help="re-cut installed Realistic riders, machines and people on foot at their size")
    s.set_defaults(func=cmd_regrow)
    args = parser.parse_args(argv)
    args.func(args)


if __name__ == "__main__":
    sys.exit(main())

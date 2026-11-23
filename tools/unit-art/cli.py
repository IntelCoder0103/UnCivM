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


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    sub.add_parser("manifest", help="(re)build units.json from the Gods & Kings ruleset").set_defaults(func=cmd_manifest)
    args = parser.parse_args(argv)
    args.func(args)


if __name__ == "__main__":
    sys.exit(main())

# Unit art pipeline

Makes the `Modern` unit set (style C map sprites) and `UnitPortraits` (style D) from Codex-generated sheets.
Design: `docs/superpowers/specs/2026-11-23-modern-unit-art-design.md`. Needs Python 3 + Pillow and the Codex CLI.

Run everything from this folder. One batch = 4 units from `units.json`:

    python3 cli.py generate --batch 01 --units "Warrior,Scout,Archer,Spearman"   # work/batch-01/C.png, D.png
    python3 cli.py process  --batch 01        # cut-outs, 96x84 sprites + tint masks, 160x160 portraits
    python3 cli.py portraits                  # remake installed portraits from the base-less figures + frame
    python3 cli.py review   --batch 01        # work/batch-01/review.png for the owner
    python3 cli.py approve  --batch 01 --units "Warrior,Archer"   # or --units all

Then start the desktop game (`./gradlew desktop:run` from the repo root) to repack the atlases and check in game.
Rejected units: add the owner's note to their `look` in `units.json` and generate them again in a new batch.
`python3 cli.py seed` re-copies AbsoluteUnits placeholders for units not approved yet.
Tests: `python3 -m unittest discover -s tests`.

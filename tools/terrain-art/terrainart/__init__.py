"""Modern tileset art: script-made ground, edges, rivers, overlays; Codex-made objects via tools/unit-art."""
import sys
from pathlib import Path

_UNIT_ART = Path(__file__).resolve().parents[2] / "unit-art"
if str(_UNIT_ART) not in sys.path:
    sys.path.insert(0, str(_UNIT_ART))

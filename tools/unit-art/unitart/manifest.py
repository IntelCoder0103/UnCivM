"""Unit manifest: which units need art, what kind they are, and their production status."""
import json
import re
from dataclasses import asdict, dataclass
from pathlib import Path

KIND_BY_UNIT_TYPE = {
    "Archery": "person", "Gunpowder": "person", "Ranged Gunpowder": "person", "Sword": "person",
    "Scout": "person", "Civilian": "person",
    "Mounted": "mounted",
    "Melee Water": "ship", "Ranged Water": "ship", "Submarine": "ship", "Aircraft Carrier": "ship",
    "Civilian Water": "ship",
    "Armored": "vehicle", "Siege": "vehicle", "Helicopter": "vehicle",
    "Fighter": "air", "Bomber": "air", "Atomic Bomber": "air", "Missile": "air",
}
KIND_OVERRIDES = {
    "Chariot Archer": "mounted", "War Chariot": "mounted", "Camel Archer": "mounted", "Horse Archer": "mounted",
    "Keshik": "mounted", "War Elephant": "mounted", "Khan": "mounted", "Settler": "mounted",
    "Battering Ram": "vehicle", "Siege Tower": "vehicle",
    "Anti-Tank Gun": "vehicle", "Anti-Aircraft Gun": "vehicle", "Mechanized Infantry": "vehicle", "Mobile SAM": "vehicle",
    "SS Booster": "vehicle", "SS Cockpit": "vehicle", "SS Engine": "vehicle", "SS Stasis Chamber": "vehicle",
    "Cargo Ship": "ship",
}
EMBARKED = [("EmbarkedUnit-Military", "person", "military"), ("EmbarkedUnit-Civilian", "ship", "civilian")]


@dataclass
class RulesetUnit:
    name: str
    unit_type: str
    strength: int
    ranged_strength: int


@dataclass
class ManifestUnit:
    name: str
    kind: str
    side: str
    map_sprite: bool
    look: str
    status_c: str
    status_d: str


def _lenient_json(text: str):
    """Parse Unciv's JSON: strips // and /* */ comments outside strings and trailing commas."""
    out, i, n, in_str = [], 0, len(text), False
    while i < n:
        c = text[i]
        if in_str:
            out.append(c)
            if c == "\\":
                out.append(text[i + 1]); i += 1
            elif c == '"':
                in_str = False
        elif c == '"':
            in_str = True; out.append(c)
        elif text.startswith("//", i):
            while i < n and text[i] != "\n":
                i += 1
            continue
        elif text.startswith("/*", i):
            i = text.index("*/", i) + 2
            continue
        else:
            out.append(c)
        i += 1
    return json.loads(re.sub(r",(\s*[}\]])", r"\1", "".join(out)))


def load_ruleset_units(path: Path) -> list:
    return [RulesetUnit(u["name"], u.get("unitType", ""), int(u.get("strength", 0)), int(u.get("rangedStrength", 0)))
            for u in _lenient_json(Path(path).read_text(encoding="utf-8"))]


def kind_for(unit: RulesetUnit) -> str:
    return KIND_OVERRIDES.get(unit.name) or KIND_BY_UNIT_TYPE.get(unit.unit_type, "person")


def side_for(unit: RulesetUnit) -> str:
    return "civilian" if unit.strength == 0 and unit.ranged_strength == 0 else "military"


def build_manifest(units: list) -> list:
    manifest = []
    for u in units:
        kind = kind_for(u)
        manifest.append(ManifestUnit(u.name, kind, side_for(u), kind != "air", "", "placeholder", "placeholder"))
    for name, kind, side in EMBARKED:
        manifest.append(ManifestUnit(name, kind, side, True, "", "placeholder", "placeholder"))
    return manifest


def load_manifest(path: Path) -> list:
    return [ManifestUnit(**d) for d in json.loads(Path(path).read_text(encoding="utf-8"))]


def save_manifest(units: list, path: Path) -> None:
    data = [asdict(u) for u in sorted(units, key=lambda m: m.name)]
    Path(path).write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

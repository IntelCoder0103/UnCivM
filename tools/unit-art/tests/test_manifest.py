import tempfile
import unittest
from pathlib import Path

from unitart.manifest import (build_manifest, kind_for, load_manifest, load_ruleset_units, save_manifest,
                              side_for)

REPO = Path(__file__).resolve().parents[3]
GK_UNITS = REPO / "android/assets/jsons/Civ V - Gods & Kings/Units.json"


class ManifestTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.units = load_ruleset_units(GK_UNITS)
        cls.by_name = {u.name: u for u in cls.units}

    def test_load_ruleset_units_gk_count(self):
        self.assertEqual(len(self.units), 127)
        self.assertIn("Hwach'a", self.by_name)
        self.assertIn("Chu-Ko-Nu", self.by_name)

    def test_kind_and_side_rules(self):
        expect = {
            "Warrior": ("person", "military"),
            "Settler": ("mounted", "civilian"),  # leads a pack mule: wide, sized like a rider
            "Work Boats": ("ship", "civilian"),
            "Knight": ("mounted", "military"),
            "Chariot Archer": ("mounted", "military"),
            "Battering Ram": ("vehicle", "military"),
            "Tank": ("vehicle", "military"),
            "Camel Archer": ("mounted", "military"),
            "Khan": ("mounted", "civilian"),
            "Mechanized Infantry": ("vehicle", "military"),
            "Anti-Tank Gun": ("vehicle", "military"),
        }
        for name, (kind, side) in expect.items():
            u = self.by_name[name]
            self.assertEqual((kind_for(u), side_for(u)), (kind, side), name)
        self.assertEqual(kind_for(self.by_name["Fighter"]), "air")
        fighter = next(m for m in build_manifest(self.units) if m.name == "Fighter")
        self.assertFalse(fighter.map_sprite)

    def test_build_manifest_counts(self):
        manifest = build_manifest(self.units)
        self.assertEqual(len(manifest), 129)
        self.assertEqual(sum(m.map_sprite for m in manifest), 118)
        names = {m.name for m in manifest}
        self.assertIn("EmbarkedUnit-Military", names)
        self.assertIn("EmbarkedUnit-Civilian", names)
        self.assertTrue(all(m.status_c == "placeholder" and m.status_d == "placeholder" for m in manifest))

    def test_manifest_roundtrip(self):
        manifest = build_manifest(self.units)
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "units.json"
            save_manifest(manifest, path)
            self.assertEqual(load_manifest(path), sorted(manifest, key=lambda m: m.name))


if __name__ == "__main__":
    unittest.main()

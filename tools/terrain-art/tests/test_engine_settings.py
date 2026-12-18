import json
import tempfile
import unittest
from pathlib import Path


class EngineSettingsTest(unittest.TestCase):
    """The tileset config's engine settings that no art step makes (set by hand earlier: the plain resource icons at
    half size 2026-12-18, the unit colour lift, the realistic online world map) are part of the set, so rebuilding
    the config keeps them (a rebuild on 2026-12-18 dropped all four)"""

    def test_the_realistic_set_names_its_engine_settings(self):
        from terrainart.sets import SETS
        self.assertEqual({"plainResourceIcons": True, "resourceIconScale": 0.75, "unitColourLift": 0.3,
                          "realisticWorldMap": True}, SETS["Realistic"].engine_settings)
        self.assertEqual({}, SETS["Modern"].engine_settings)

    def test_the_config_keeps_them(self):
        from terrainart.sets import SETS
        from terrainart.tileset import write_config
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "T.json"
            write_config(path, fallback="Modern", engine_settings=SETS["Realistic"].engine_settings)
            written = json.loads(path.read_text())
            for key, value in SETS["Realistic"].engine_settings.items():
                self.assertEqual(value, written[key], key)
            self.assertIn("ruleVariants", written)


if __name__ == "__main__":
    unittest.main()

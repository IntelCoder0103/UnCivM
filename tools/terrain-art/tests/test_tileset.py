import json
import tempfile
import unittest
from pathlib import Path

from PIL import Image

from terrainart.tileset import FOREST, HILL, JUNGLE, install, rule_variants, write_config


class TilesetTest(unittest.TestCase):
    def test_rule_variants_examples(self):
        rv = rule_variants()
        self.assertEqual(rv["Tundra+Hill+Forest"], ["Tundra", "HillT", "ForestT"])
        self.assertEqual(rv["Desert+Hill"], ["Desert", "HillD"])
        self.assertEqual(rv["Grassland+Marsh"], ["Grassland", "Marsh"])

    def test_rule_variants_cover_all_hill_feature_combos(self):
        rv = rule_variants()
        for base in HILL:
            self.assertIn(f"{base}+Hill", rv)
        for feature, table in (("Forest", FOREST), ("Jungle", JUNGLE)):
            for base in table:
                self.assertIn(f"{base}+{feature}", rv)
                self.assertIn(f"{base}+Hill+{feature}", rv)
        for key, layers in rv.items():
            self.assertEqual(layers[0], key.split("+")[0], key)

    def test_write_config(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "Modern.json"
            write_config(path)
            data = json.loads(path.read_text())
            self.assertEqual(data["fallbackTileSet"], "HexaRealm")
            self.assertEqual(data["useColorAsBaseTerrain"], "false")
            self.assertEqual(data["ruleVariants"], rule_variants())

    def test_install_paths(self):
        img = Image.new("RGBA", (4, 4))
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            self.assertEqual(install({"Hexagon": img}, "", root), [root / "TileSets/Modern/Hexagon.png"])
            self.assertEqual(install({"Grassland2": img}, "Tiles", root), [root / "TileSets/Modern/Tiles/Grassland2.png"])
            self.assertEqual(install({"Arrows/UnitMoved": img}, "", root), [root / "TileSets/Modern/Arrows/UnitMoved.png"])
            self.assertTrue((root / "TileSets/Modern/Arrows/UnitMoved.png").exists())


class MockMapTest(unittest.TestCase):
    def test_render_mock_from_installed_files(self):
        from terrainart.ground import ground_files
        from terrainart.mockmap import MAP, render_mock
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            for terrain in {t for t, *_ in MAP.values()} - {"Mountain"}:
                install(ground_files(terrain), "Tiles", root)
            img = render_mock(root / "TileSets/Modern", units_dir=None)
            self.assertEqual(len(MAP), 37)
            self.assertGreater(img.width, 1000)
            self.assertEqual(img.getpixel((img.width // 2, img.height // 2))[3], 255)


if __name__ == "__main__":
    unittest.main()

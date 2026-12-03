import json
import tempfile
import unittest
from pathlib import Path

from PIL import Image

from terrainart.tileset import FOREST, HILL, JUNGLE, WONDERS, alias_files, install, rule_variants, write_config


class TilesetTest(unittest.TestCase):
    def test_rule_variants_examples(self):
        rv = rule_variants()
        self.assertEqual(rv["Tundra+Hill+Forest"], ["Tundra", "HillT", "ForestTH"])  # sparser trees on the dome
        self.assertEqual(rv["Plains+Hill+Jungle"], ["Plains", "HillP", "JungleH"])
        self.assertEqual(rv["Grassland+Forest"], ["Grassland", "ForestG"])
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
        from terrainart.tileset import GROUND
        for key, layers in rv.items():
            base = key.split("+")[0]
            self.assertEqual(layers[0], GROUND.get(base, base), key)

    def test_rule_variants_cover_fallout_on_features(self):
        # fallout can land on hills and forests after a nuclear strike; it must not drop or pixelate those layers
        rv = rule_variants()
        self.assertEqual(rv["Grassland+Hill+Fallout"], ["Grassland", "HillG", "Fallout"])
        self.assertEqual(rv["Tundra+Hill+Forest+Fallout"], ["Tundra", "HillT", "ForestTH", "Fallout"])
        self.assertEqual(rv["Plains+Jungle+Fallout"], ["Plains", "Jungle", "Fallout"])

    def test_mountain_and_wonders_put_ground_first_so_edges_go_under_them(self):
        # the engine draws edges right after the first layer of a rule: ground first, peak/wonder after
        rv = rule_variants()
        self.assertEqual(rv["Mountain"], ["MountainGround", "MountainPeak"])
        self.assertEqual(rv["Mountain+Mount Fuji"], ["MountainGround", "Mount Fuji"])
        self.assertEqual(rv["Coast+Great Barrier Reef"], ["Coast", "Great Barrier Reef"])
        self.assertEqual(rv["Plains+El Dorado"], ["Plains", "El Dorado"])
        self.assertEqual(sum(1 for k in rv if "+" in k and k.split("+")[1] in WONDERS), 14)

    def test_alias_files_give_plain_hill_and_forest(self):
        # plain "Hill"/"Forest" images catch any combination no rule lists (mods, map editor)
        objs = {"HillG": "hill-image", "ForestG": "forest-image", "ForestG2": "f2", "ForestG3": "f3", "Jungle": "j"}
        self.assertEqual(alias_files(objs), {"Hill": "hill-image", "Forest": "forest-image", "Forest2": "f2", "Forest3": "f3"})

    def test_write_config(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "Modern.json"
            write_config(path)
            data = json.loads(path.read_text())
            self.assertEqual(data["fallbackTileSet"], "HexaRealm")
            self.assertEqual(data["useColorAsBaseTerrain"], "false")
            self.assertIs(data["variantColoring"], True)
            from terrainart.light import PERIOD
            self.assertEqual(data["landscapeLight"], PERIOD)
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
    def test_variant_for_keeps_neighbours_in_different_classes(self):
        from terrainart.mockmap import NEIGHBOUR, variant_for
        for q in range(-3, 4):
            for r in range(-3, 4):
                for dq, dr in NEIGHBOUR.values():
                    self.assertNotEqual(variant_for(q, r, 6) % 3, variant_for(q + dq, r + dr, 6) % 3)
        self.assertIn(variant_for(1, 2, 4), range(4))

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


    def test_units_are_drawn_above_all_terrain(self):
        # like the game, units sit in a layer above every tile's ground: a lower neighbour must not cover them
        from terrainart.geometry import TILE
        from terrainart.ground import ground_files
        from terrainart.mockmap import MAP, render_mock
        W, H = TILE
        with tempfile.TemporaryDirectory() as d:
            root, units = Path(d) / "atlas", Path(d) / "units"
            for terrain in {t for t, *_ in MAP.values()} - {"Mountain"}:
                install(ground_files(terrain), "Tiles", root)
            units.mkdir()
            Image.new("RGBA", TILE, (255, 0, 0, 255)).save(units / "Warrior.png")  # Warrior stands on (0, -1)
            img = render_mock(root / "TileSets/Modern", units_dir=units)
            minx = min(q * 0.75 * W for q, r in MAP)
            miny = min((r + q / 2) * H for q, r in MAP)
            x = int(0 - minx + 60) + 180  # inside the bottom-right neighbour's hex
            y = int(-H - miny + 60) + 150
            self.assertEqual(img.getpixel((x, y))[:3], (255, 0, 0))


if __name__ == "__main__":
    unittest.main()

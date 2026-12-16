"""2x detail (owner 2026-12-16: "Hills, forests, ground 2x"): Realistic ground, hill, forest and object tiles are drawn
at twice the pixels; borders, rivers and overlays stay at the 1x size. The engine scales every image to the hex width,
so sizes may mix; what must not change is the layout, which stays in 1x tile pixels."""
import dataclasses
import tempfile
import unittest
from pathlib import Path

import numpy as np
from PIL import Image

from terrainart import sets, textures
from terrainart.geometry import TILE

TILE2 = (TILE[0] * 2, TILE[1] * 2)


def _down(img, size):
    return np.asarray(img.resize(size, Image.LANCZOS), np.float32)


class DetailSettingTest(unittest.TestCase):
    def tearDown(self):
        sets.use("Modern")

    def test_realistic_draws_at_twice_the_pixels_modern_does_not(self):
        self.assertEqual(sets.SETS["Modern"].detail, 1)
        self.assertEqual(sets.SETS["Realistic"].detail, 2)


class TextureScaleTest(unittest.TestCase):
    """Texture files carry their own scale: work/<set>/textures/<T>.png is 1x, textures/2x/<T>.png twice the pixels.
    Any crop size samples the same ground at the same physical scale."""

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        work = Path(self.tmp.name)
        (work / "textures" / "2x").mkdir(parents=True)
        rng = np.random.default_rng(1)
        Image.fromarray(rng.integers(0, 255, (300, 480, 3), dtype=np.uint8)).save(work / "textures" / "Plains.png")
        Image.fromarray(rng.integers(0, 255, (700, 1000, 3), dtype=np.uint8)).save(work / "textures" / "2x" / "Desert.png")
        fake = dataclasses.replace(sets.SETS["Realistic"], name="Fake", work=work)
        sets._active = fake
        textures.clear_cache()

    def tearDown(self):
        sets.use("Modern")
        textures.clear_cache()
        self.tmp.cleanup()

    def test_a_1x_texture_is_enlarged_for_2x_tiles(self):
        self.assertEqual(textures.texture_scale("Plains"), 1)
        self.assertEqual(textures.sampled("Plains", 1).size, (480, 300))
        self.assertEqual(textures.sampled("Plains", 2).size, (960, 600))

    def test_a_2x_texture_is_halved_for_1x_borders(self):
        self.assertEqual(textures.texture_scale("Desert"), 2)
        self.assertEqual(textures.sampled("Desert", 2).size, (1000, 700))
        self.assertEqual(textures.sampled("Desert", 1).size, (500, 350))

    def test_crop_takes_the_tile_size_it_is_asked_for(self):
        self.assertEqual(textures.crop("Desert", 5, TILE).shape, (TILE[1], TILE[0], 3))
        self.assertEqual(textures.crop("Desert", 5, TILE2).shape, (TILE2[1], TILE2[0], 3))


class Texture2xProcessTest(unittest.TestCase):
    def test_2x_texture_takes_the_approved_colour_and_contrast(self):
        rng = np.random.default_rng(3)
        one = np.clip(rng.normal((150, 120, 80), 12, (300, 480, 3)), 0, 255).astype(np.uint8)
        yy = np.linspace(0, 1, 1000)[None, :, None]
        raw = np.clip(rng.normal((90, 140, 60), 30, (700, 1000, 3)) + 60 * yy, 0, 255).astype(np.uint8)  # a vignette
        with tempfile.TemporaryDirectory() as d:
            Image.fromarray(one).save(Path(d) / "one.png")
            Image.fromarray(raw).save(Path(d) / "raw.png")
            out = textures.process_2x(Path(d) / "raw.png", Path(d) / "one.png", Path(d) / "out.png")
            a = np.asarray(Image.open(out), np.float32)
        ref = np.asarray(textures.flatten(Image.fromarray(one)), np.float32)
        self.assertLess(np.abs(a.reshape(-1, 3).mean(0) - ref.reshape(-1, 3).mean(0)).max(), 2)
        self.assertLess(np.abs(a.reshape(-1, 3).std(0) - ref.reshape(-1, 3).std(0)).max(), 2)
        left, right = a[:, :200].mean(), a[:, -200:].mean()
        self.assertLess(abs(left - right), 6)  # the wide gradient is gone

    def test_every_terrain_has_a_2x_prompt(self):
        for terrain in textures.ORDER:
            prompt = textures.prompt_2x(terrain, f"raw-{terrain}.png")
            self.assertIn(f"raw-{terrain}.png", prompt)
            self.assertIn("1536x1024", prompt)
            self.assertNotIn("{", prompt)


class RealisticDetailTest(unittest.TestCase):
    def setUp(self):
        sets.use("Realistic")
        if not textures.has("Grassland"):
            self.skipTest("no Realistic swatches")

    def tearDown(self):
        sets.use("Modern")

    def test_ground_tiles_are_2x_and_borders_stay_1x(self):
        from terrainart.ground import ground_files
        from terrainart.painted import blend
        self.assertEqual(ground_files("Plains")["Plains"].size, TILE2)
        self.assertEqual(ground_files("Mountain", name="MountainGround")["MountainGround"].size, TILE2)
        self.assertEqual(blend("Top", "Grassland", "Plains").size, TILE)

    def test_grid_line_keeps_its_width_on_a_2x_tile(self):
        from terrainart.painted import grid_layer
        def rows(img):  # rows of the top edge's grid line at mid-edge
            col = np.asarray(img.getchannel("A"), np.float32)[: img.height // 2, img.width // 2]
            return int((col > col.max() / 2).sum())
        one, two = rows(grid_layer(False, TILE)), rows(grid_layer(False, TILE2))
        self.assertGreater(one, 0)
        self.assertTrue(2 * one - 2 <= two <= 2 * one + 2, (one, two))

    def test_2x_hill_is_the_1x_hill_with_more_pixels(self):
        from terrainart.relief import soft_hill
        one, two = soft_hill("HillG"), soft_hill("HillG", k=2)
        self.assertEqual(two.size, TILE2)
        diff = np.abs(_down(two, TILE)[..., 3] - np.asarray(one, np.float32)[..., 3]).mean()
        self.assertLess(diff, 6, diff)  # same outline, same broken-up foot

    def test_2x_grove_keeps_the_same_trees_in_the_same_places(self):
        from terrainart.relief import FOREST_SIZE, dense_forest
        one, two = dense_forest("ForestG", 11), dense_forest("ForestG", 11, k=2)
        self.assertEqual(two.size, (FOREST_SIZE[0] * 2, FOREST_SIZE[1] * 2))
        diff = np.abs(_down(two, FOREST_SIZE)[..., 3] - np.asarray(one, np.float32)[..., 3]).mean()
        self.assertLess(diff, 6, diff)

    def test_2x_objects_are_placed_like_1x(self):
        from terrainart.objects import approved_object_files
        one, two = approved_object_files(), approved_object_files(k=2)
        self.assertEqual(sorted(one), sorted(two))
        for name in one:
            self.assertEqual(two[name].size, (one[name].width * 2, one[name].height * 2), name)
            diff = np.abs(_down(two[name], one[name].size)[..., 3] - np.asarray(one[name], np.float32)[..., 3]).mean()
            self.assertLess(diff, 8, (name, diff))

    def test_scatter_on_2x_ground_keeps_clear_of_the_edges(self):
        from terrainart.relief import hex_distances
        from terrainart.scatter import EDGE_CLEAR, scatter_layer
        layer = scatter_layer("Grassland", 5, size=TILE2)
        if layer is None:
            self.skipTest("no scatter cut")
        a = np.asarray(layer.getchannel("A"), np.float32)
        dist = np.minimum.reduce(hex_distances(TILE, 2))   # 1x px on the 2x grid
        self.assertEqual(dist.shape, a.shape)
        self.assertEqual(a[dist < EDGE_CLEAR - 4].max(), 0)
        self.assertGreater((a > 128).mean(), 0.003)


if __name__ == "__main__":
    unittest.main()



class RealisticLightTest(unittest.TestCase):
    """Owner 2026-12-16 circled big snow fields: "can we use multiple ice and snow tiles so they doesn't look repeated?"
    The landscape light repeated every 8 tiles, and its warm-tinted shade turned white snow a dirty green-grey."""

    def tearDown(self):
        sets.use("Modern")

    def test_realistic_light_repeats_every_16_tiles_modern_keeps_8(self):
        from terrainart import light
        self.assertEqual(light.period(), 8)
        sets.use("Realistic")
        self.assertEqual(light.period(), 16)
        self.assertEqual(len(light.light_files()), 16 * 16)

    def test_realistic_config_names_the_longer_pattern(self):
        import json
        from terrainart.tileset import write_config
        sets.use("Realistic")
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "Realistic.json"
            write_config(path, fallback="Modern")
            self.assertEqual(json.loads(path.read_text())["landscapeLight"], 16)

    def test_realistic_light_is_gentle_like_the_mock_up(self):
        """Owner picked "4 gentle warm" from a comparison with the mock-up (its sunlight is even; the cool shade and
        the old strong patches both looked worse)."""
        from terrainart.light import light_field
        sets.use("Realistic")
        f = light_field()
        self.assertGreater(f.min(), 0.85)
        self.assertLess(f.max(), 1.11)
        self.assertLess(abs(float(f.mean()) - 1.0), 0.03)
        self.assertGreater(float(f[..., 1].std()), 0.01)  # still a faint variation, not flat

    def test_snow_has_at_most_one_small_rock(self):
        from terrainart.scatter import MIX
        self.assertLessEqual(MIX["Snow"][1][1], 1)

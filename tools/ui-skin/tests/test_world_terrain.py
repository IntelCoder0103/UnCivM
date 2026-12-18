import tempfile
import unittest
from pathlib import Path

import numpy as np
from PIL import Image

from skinart import world_terrain


class WorldTerrainTexturesTest(unittest.TestCase):
    """Owner 2026-12-11 picked the natural world ("background is natural infinite world terrain including ocean,
    forests, rivers, snowy desert and all"): one seamless Codex texture per kind of terrain, which the game repeats and
    blends (WorldTerrainLayer.kt)"""

    def test_one_texture_per_kind_in_the_games_order_and_names(self):
        # WorldTerrain.Kind: DeepSea, Shallows, Beach, Grass, Forest, Desert, Snow, Mountains -> WorldTerrainLayer.file
        self.assertEqual(["deep_sea", "shallows", "beach", "grass", "forest", "desert", "snow", "mountains"],
                         world_terrain.KINDS)

    def test_each_repeats_without_a_seam_at_a_phone_friendly_size(self):
        for look, kind in [(look, kind) for look in world_terrain.LOOKS for kind in world_terrain.KINDS]:
            img = world_terrain.texture(kind, look)
            self.assertEqual((1024, 1024), img.size)                  # a power of two: phones repeat only those
            a = np.asarray(img.convert("RGB")).astype(float)
            # a seam is a step bigger than any between neighbouring rows (columns) in the painting's untouched middle
            # fifth (5% allowed; a real seam is a hard break, two to three times a step). Not their average: the faded
            # border band is smoother than the painting, and Codex's fine texture
            # makes neighbouring steps swing by 15% (beach: 6.1 to 7.1); a 2x2 tiling showed no seam (2026-12-11)
            n = a.shape[0]
            middle = slice(2 * n // 5, 3 * n // 5)
            steps_x = np.abs(np.diff(a[:, middle], axis=1)).mean(axis=(0, 2))
            steps_y = np.abs(np.diff(a[middle], axis=0)).mean(axis=(1, 2))
            self.assertLessEqual(np.abs(a[:, 0] - a[:, -1]).mean(), steps_x.max() * 1.05, (look, kind))
            self.assertLessEqual(np.abs(a[0] - a[-1]).mean(), steps_y.max() * 1.05, (look, kind))

    def test_written_where_the_game_reads_them(self):
        self.assertEqual("android/assets/OnlineTerrain", world_terrain.OUT_DIR.relative_to(world_terrain.REPO).as_posix())
        with tempfile.TemporaryDirectory() as d:
            written = world_terrain.write_all(Path(d))
            self.assertEqual([f"{k}.jpg" for k in world_terrain.KINDS], [p.name for p in written])
            self.assertEqual((1024, 1024), Image.open(written[0]).size)


class RealisticTerrainTest(unittest.TestCase):
    def test_the_realistic_look_written_where_the_game_reads_it(self):
        # owner 2026-12-18 "keep current world map, just change it looks more natural and realistic" (Realistic tileset;
        # WorldLook.Realistic.terrainFolder)
        self.assertEqual("android/assets/OnlineTerrainRealistic",
                         world_terrain.LOOKS["realistic"][1].relative_to(world_terrain.REPO).as_posix())
        self.assertEqual("terrain-realistic", world_terrain.LOOKS["realistic"][0].name)
        with tempfile.TemporaryDirectory() as d:
            written = world_terrain.write_all(Path(d), look="realistic")
            self.assertEqual([f"{k}.jpg" for k in world_terrain.KINDS], [p.name for p in written])
            # its own paintings, not the painted look's
            self.assertFalse(np.array_equal(np.asarray(Image.open(written[3]).convert("RGB")),
                                            np.asarray(world_terrain.texture("grass"))))


class RealisticToneTest(unittest.TestCase):
    """Owner 2026-12-18 "city images are designed to match for our terrain, and i feel like tone is not fit with new
    worldmap terrain": each realistic texture is graded to the Realistic tileset's tile of its kind (the towns were
    painted on those): the tile's colour strength and mean colour, Codex's pattern kept"""

    @staticmethod
    def stats(pixels):
        p = pixels.reshape(-1, 3).astype(float) / 255
        mx = p.max(1)
        return p.mean(0) * 255, ((mx - p.min(1)) / np.maximum(mx, 1e-6)).mean()

    def test_each_kind_takes_its_tiles_tone(self):
        for kind, tile in world_terrain.TILE_OF.items():
            if tile is None:
                continue
            mean, sat = self.stats(np.asarray(world_terrain.texture(kind, "realistic")))
            tmean, tsat = self.stats(world_terrain.tile_pixels(tile))
            self.assertAlmostEqual(tsat, sat, delta=0.03, msg=kind)
            self.assertLess(np.abs(mean - tmean).max(), 8, (kind, mean.round(), tmean.round()))

    def test_the_beach_calms_like_the_desert(self):
        # no beach tile: it loses as much colour strength as the desert does
        raw = self.stats(np.asarray(Image.open(world_terrain.LOOKS["realistic"][0] / "beach.png").convert("RGB")))[1]
        desert_raw = self.stats(np.asarray(Image.open(world_terrain.LOOKS["realistic"][0] / "desert.png").convert("RGB")))[1]
        desert_tile = self.stats(world_terrain.tile_pixels("Desert"))[1]
        graded = self.stats(np.asarray(world_terrain.texture("beach", "realistic")))[1]
        self.assertAlmostEqual(raw * desert_tile / desert_raw, graded, delta=0.03)

    def test_the_painted_look_is_left_as_it_was(self):
        # its mean colours before the realistic look was graded (2026-12-18)
        before = {"deep_sea": [3.363, 63.554, 95.427], "shallows": [45.474, 181.985, 148.611],
                  "beach": [243.056, 191.041, 116.479], "grass": [101.372, 127.018, 14.119],
                  "forest": [67.789, 104.993, 8.424], "desert": [234.198, 160.272, 67.691],
                  "snow": [213.131, 221.359, 234.825], "mountains": [137.819, 127.646, 122.069]}
        for kind, mean in before.items():
            np.testing.assert_allclose(np.asarray(world_terrain.texture(kind)).reshape(-1, 3).mean(0), mean, atol=0.01)

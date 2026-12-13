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
        for kind in world_terrain.KINDS:
            img = world_terrain.texture(kind)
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
            self.assertLessEqual(np.abs(a[:, 0] - a[:, -1]).mean(), steps_x.max() * 1.05, kind)
            self.assertLessEqual(np.abs(a[0] - a[-1]).mean(), steps_y.max() * 1.05, kind)

    def test_written_where_the_game_reads_them(self):
        self.assertEqual("android/assets/OnlineTerrain", world_terrain.OUT_DIR.relative_to(world_terrain.REPO).as_posix())
        with tempfile.TemporaryDirectory() as d:
            written = world_terrain.write_all(Path(d))
            self.assertEqual([f"{k}.jpg" for k in world_terrain.KINDS], [p.name for p in written])
            self.assertEqual((1024, 1024), Image.open(written[0]).size)

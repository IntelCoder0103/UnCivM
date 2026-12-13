import unittest

import numpy as np

from skinart import world_features as f
from skinart.slots import PLAIN_IMAGES


class WorldFeaturesTest(unittest.TestCase):
    """Owner 2026-12-11 "it looks very repeating.. can we use better more dynamic background like you generated for
    mock-up before?": Codex's peaks, forests, hills, dunes and oasis, cut from one sheet for the world to scatter"""

    def test_each_feature_is_cut_out_clean(self):
        self.assertEqual(12, len(f.NAMES))
        for name in f.NAMES:
            img = f.piece(name)
            self.assertEqual(f.WIDTH, img.width, name)
            a = np.asarray(img).astype(int)
            for corner in (a[0, 0], a[0, -1], a[-1, 0], a[-1, -1]):
                self.assertEqual(0, corner[3], name)                     # cut out, not a box
            self.assertGreater((a[..., 3] > 200).mean(), 0.25, name)     # mostly the painting
            purple = (a[..., 0] > a[..., 1] + 50) & (a[..., 2] > a[..., 1] + 50) & (a[..., 3] > 60)
            self.assertLess(int(purple.sum()), a.shape[0] * a.shape[1] * 0.002, name)
            self.assertIn(f"{f.FOLDER}/{name}", PLAIN_IMAGES, name)

    def test_the_sheet_order(self):
        # the game picks by name (WorldFeatures.kt): a snowy peak must be the white one, a pine wood green
        snowy = np.asarray(f.piece("SnowPeaks")).astype(int)
        bare = np.asarray(f.piece("Peaks")).astype(int)
        pines = np.asarray(f.piece("Pines")).astype(int)
        dunes = np.asarray(f.piece("Dunes")).astype(int)
        def mean(a):
            return a[a[..., 3] > 200][:, :3].mean(0)
        self.assertGreater(mean(snowy)[2], mean(bare)[2] + 40)           # whiter and bluer than the bare peaks
        self.assertGreater(mean(pines)[1], mean(pines)[0] + 20)          # green
        self.assertGreater(mean(dunes)[0], mean(dunes)[2] + 60)          # sand


if __name__ == "__main__":
    unittest.main()

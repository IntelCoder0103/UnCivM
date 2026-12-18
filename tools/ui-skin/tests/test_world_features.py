import unittest

import numpy as np

from skinart import world_features as f
from skinart.slots import PLAIN_IMAGES


class WorldFeaturesTest(unittest.TestCase):
    """Owner 2026-12-11 "it looks very repeating.. can we use better more dynamic background like you generated for
    mock-up before?": Codex's peaks, forests, hills, dunes and oasis, cut from one sheet for the world to scatter"""

    def test_each_feature_is_cut_out_clean(self):
        self.assertEqual(12, len(f.NAMES))
        for look, name in [(look, name) for look in f.LOOKS for name in f.NAMES]:
            img = f.piece(name, look)
            self.assertEqual(f.WIDTH, img.width, name)
            a = np.asarray(img).astype(int)
            for corner in (a[0, 0], a[0, -1], a[-1, 0], a[-1, -1]):
                self.assertEqual(0, corner[3], name)                     # cut out, not a box
            self.assertGreater((a[..., 3] > 200).mean(), 0.25, name)     # mostly the painting
            purple = (a[..., 0] > a[..., 1] + 50) & (a[..., 2] > a[..., 1] + 50) & (a[..., 3] > 60)
            self.assertLess(int(purple.sum()), a.shape[0] * a.shape[1] * 0.002, name)
            self.assertIn(f"{f.LOOKS[look][1]}/{name}", PLAIN_IMAGES, name)

    def test_the_realistic_look_has_its_own_sheet_and_folder(self):
        # owner 2026-12-18 "change it looks more natural and realistic" (WorldLook.Realistic.featureFolder)
        self.assertEqual("OnlineScreen/Feature", f.LOOKS[""][1])
        self.assertEqual("OnlineScreen/FeatureRealistic", f.LOOKS["realistic"][1])
        self.assertEqual("features-realistic.png", f.LOOKS["realistic"][0].name)

    def test_no_magenta_shows_through_the_realistic_pieces(self):
        # Codex let the key's magenta show between branches (2026-12-18): pinkish pines; red and blue both above green
        # is that cast (no real colour of a tree, rock, sand or water has it strongly)
        for name in f.NAMES:
            a = np.asarray(f.piece(name, "realistic")).astype(int)
            solid = a[a[..., 3] > 200]
            cast = np.minimum(solid[:, 0], solid[:, 2]) - solid[:, 1]
            self.assertLess(float((cast > 12).mean()), 0.01, name)

    def test_the_realistic_pieces_calm_like_the_grass(self):
        # owner 2026-12-18 "tone is not fit": they lose as much colour strength as the grass does (world_terrain)
        from skinart import world_terrain as t
        def sat(a):
            p = a[a[..., 3] > 200][:, :3].astype(float)
            mx = p.max(1)
            return ((mx - p.min(1)) / np.maximum(mx, 1e-6)).mean()
        factor = f.calm_factor()
        raw_grass = np.clip(t.seamless(t.LOOKS["realistic"][0] / "grass.png"), 0, 255)
        self.assertAlmostEqual(t._saturation(t.tile_pixels("Grassland")) / t._saturation(raw_grass), factor, delta=0.01)
        self.assertLess(factor, 0.95)
        for name in f.NAMES:
            raw = sat(np.asarray(f.piece(name, "realistic", calm=False)).astype(int))
            calm = sat(np.asarray(f.piece(name, "realistic")).astype(int))
            self.assertAlmostEqual(raw * factor, calm, delta=0.03, msg=name)

    def test_the_sheet_order(self):
        # the game picks by name (WorldFeatures.kt): a snowy peak must be the white one, a pine wood green
        def mean(a):
            return a[a[..., 3] > 200][:, :3].mean(0)
        for look in f.LOOKS:
            snowy = np.asarray(f.piece("SnowPeaks", look)).astype(int)
            bare = np.asarray(f.piece("Peaks", look)).astype(int)
            pines = np.asarray(f.piece("Pines", look)).astype(int)
            dunes = np.asarray(f.piece("Dunes", look)).astype(int)
            self.assertGreater(mean(snowy)[2], mean(bare)[2] + 40, look)     # whiter and bluer than the bare peaks
            # green next to the sand (the realistic conifers are a dark olive, green about level with red)
            self.assertGreater(mean(pines)[1] - mean(pines)[0], mean(dunes)[1] - mean(dunes)[0] + 30, look)
            self.assertGreater(mean(pines)[1], mean(pines)[2] + 10, look)
            self.assertGreater(mean(dunes)[0], mean(dunes)[2] + 60, look)    # sand


if __name__ == "__main__":
    unittest.main()

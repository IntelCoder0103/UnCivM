import unittest

import numpy as np

from skinart.paper import BAND_STEP, INK, corner, glyph_band, paper_texture, seal, vignette


def _a(img):
    return np.asarray(img.convert("RGBA"), float)


def _lum(a):
    return a[..., :3] @ np.array([0.299, 0.587, 0.114])


class PaperTest(unittest.TestCase):
    """Owner's pick: aged parchment (paper look 2) with rows of invented glyphs, a round seal and corner marks"""

    def test_paper_tiles_without_seams(self):
        a = _lum(_a(paper_texture()))
        inner = np.abs(np.diff(a, axis=1)).mean()
        self.assertLess(np.abs(a[:, 0] - a[:, -1]).mean(), inner * 1.5)  # left meets right like any two columns
        self.assertLess(np.abs(a[0] - a[-1]).mean(), inner * 1.5)       # top meets bottom

    def test_paper_is_calm_sand(self):
        a = _a(paper_texture())
        self.assertTrue((a[..., 3] == 255).all())
        self.assertLess(_lum(a).std(), 9)                 # texture, not pattern: text must stay readable
        r, g, b = a[..., :3].reshape(-1, 3).mean(0)
        self.assertGreater(r, g); self.assertGreater(g, b)  # warm parchment
        self.assertGreater(_lum(a).mean(), 190)            # light: dark ink reads on it

    def test_vignette_darkens_edges_only(self):
        a = _a(vignette())
        h, w = a.shape[:2]
        self.assertEqual(0, a[h // 2, w // 2, 3])
        self.assertGreater(a[h // 2, 0, 3], 70)
        self.assertGreater(a[0, 0, 3], a[h // 2, 0, 3])     # corners darkest
        np.testing.assert_allclose(a[..., 3], a[:, ::-1, 3], atol=1)  # symmetric

    def test_glyph_band_repeats_seamlessly(self):
        a = _a(glyph_band())
        self.assertEqual(0, a.shape[1] % BAND_STEP)
        np.testing.assert_allclose(a[:, 0, 3], a[:, -1, 3], atol=40)  # only the rule crosses the ends
        seen = a[..., 3] > 20
        self.assertLess(seen.mean(), 0.35)                            # mostly see-through: marks, not a bar
        np.testing.assert_allclose(a[..., :3][seen].mean(0), INK, atol=25)

    def test_glyphs_are_not_all_the_same(self):
        a = _a(glyph_band())[..., 3]
        cells = [a[:, i * BAND_STEP:(i + 1) * BAND_STEP] for i in range(6)]
        self.assertGreater(len({c.tobytes() for c in cells}), 4)

    def test_seal_and_corner(self):
        s = _a(seal())
        h, w = s.shape[:2]
        self.assertEqual(h, w)
        self.assertGreater(s[h // 2, 3, 3], 100)         # ring on the edge
        self.assertLess(s[2, 2, 3], 10)                  # round: the square's corners are empty
        c = _a(corner())
        self.assertGreater(c[2, :, 3].max(), 100)        # an L: along the top...
        self.assertGreater(c[:, 2, 3].max(), 100)        # ...and down the side
        self.assertLess(c[-3, -3, 3], 10)                # open towards the inside


if __name__ == "__main__":
    unittest.main()

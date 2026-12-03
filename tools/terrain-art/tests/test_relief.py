import unittest

import numpy as np

from terrainart.geometry import TILE
from terrainart.objects import WORK
from terrainart.painted import GRID_HALF
from terrainart.relief import (FOREST_SIZE, FORESTS, HILLS, LOWER, VARIANTS, hex_distances, hill_shade, inside,
                               relief_files)
from terrainart.tileset import ON_HILL


def alpha(img):
    return np.asarray(img.getchannel("A"), np.float32)


def coverage(img):
    """Share of the hex interior that is mostly covered."""
    a = alpha(img)
    hexin = np.minimum.reduce(hex_distances(img.size)) > 6
    return float((a[hexin] > 128).mean())


@unittest.skipUnless((WORK / "cut-ForestG.png").exists(), "approved cut-outs are not in work/objects")
class ReliefTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.files = relief_files()

    def forests(self):
        return {n: im for n, im in self.files.items() if im.size == FOREST_SIZE}

    def test_every_hill_and_forest_variant_is_made(self):
        names = set(HILLS)
        for image in FORESTS:
            for v in range(VARIANTS):
                suffix = "" if v == 0 else str(v + 1)
                names |= {image + suffix, image + ON_HILL + suffix}
        self.assertEqual(set(self.files), names)

    def test_sizes(self):
        for name in HILLS:
            self.assertEqual(self.files[name].size, TILE, name)
        self.assertEqual(len(self.forests()), len(FORESTS) * VARIANTS * 2)

    def test_nothing_hangs_past_the_lower_edges(self):
        # tiles below are drawn later and would cut anything there off in a straight line
        for name, img in self.files.items():
            d = hex_distances(img.size)
            below = np.minimum.reduce([d[i] for i in LOWER]) < 0
            self.assertLess(alpha(img)[below].max(initial=0), 8, name)

    def test_trees_lean_only_a_little_past_the_upper_side_edges(self):
        for name, img in self.forests().items():
            d = hex_distances(img.size)
            far = (d[3] < -15) | (d[5] < -15)
            self.assertLess(alpha(img)[far].max(initial=0), 8, name)

    def test_hills_leave_the_grid_line_clear(self):
        for name in HILLS:
            img = self.files[name]
            near_border = np.minimum.reduce(hex_distances(img.size)) < GRID_HALF + 1
            self.assertLess(alpha(img)[near_border].max(), 8, name)

    def test_hills_melt_into_the_ground(self):
        # the design's hills fade into the grass over a long way: much of the mound is partly see-through
        for name in HILLS:
            a = alpha(self.files[name])
            seen = a[a > 10]
            self.assertGreater(((seen < 230).sum()) / seen.size, 0.45, name)

    def test_forests_are_dense_and_sparser_on_hills(self):
        for image in FORESTS:
            plain, on_hill = coverage(self.files[image]), coverage(self.files[image + ON_HILL])
            self.assertGreater(plain, 0.6, image)
            self.assertLess(on_hill, plain - 0.1, image)

    def test_variants_differ(self):
        for image in FORESTS:
            a, b, c = (alpha(self.files[image + s]) for s in ("", "2", "3"))
            self.assertGreater(np.abs(a - b).mean(), 5, image)
            self.assertGreater(np.abs(b - c).mean(), 5, image)

    def test_trees_cast_a_shadow_to_the_bottom_right(self):
        img = np.asarray(self.files["ForestG"].convert("RGB"), np.float32).sum(axis=2)
        a = alpha(self.files["ForestG"])
        # the darkest see-through pixels (ground with shadow) sit lower-right of the trees' centre
        ys, xs = np.nonzero((a > 40) & (a < 200))
        dark = img[ys, xs] < np.percentile(img[ys, xs], 20)
        ty, tx = np.nonzero(a > 200)
        self.assertGreater(xs[dark].mean(), tx.mean() - 2)
        self.assertGreater(ys[dark].mean(), ty.mean())


@unittest.skipUnless((WORK / "cut-ForestG.png").exists(), "approved cut-outs are not in work/objects")
class TreeFillTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        from terrainart.relief import tree_fill_files
        cls.files = tree_fill_files()

    def test_one_piece_per_upper_edge_and_kind(self):
        self.assertEqual(sorted(self.files), sorted(f"Trees-{k}-{k}-{d}" for k in ("Forest", "Jungle")
                                                    for d in ("Top", "TopLeft", "TopRight")))

    def test_trees_stand_on_their_edge(self):
        # the trunks (lowest tree pixels) sit along the named edge: more tree near it than near the opposite one
        for name, img in self.files.items():
            d = hex_distances(img.size)
            edge = {"Top": 4, "TopLeft": 3, "TopRight": 5}[name.split("-")[-1]]
            a = alpha(img)
            near = a[(np.abs(d[edge]) < 14)].mean()
            centre = a[np.minimum.reduce(d) > 40].mean()
            self.assertGreater(near, 40, name)
            self.assertGreater(near, centre * 2, name)

    def test_nothing_hangs_past_the_lower_edges(self):
        for name, img in self.files.items():
            d = hex_distances(img.size)
            below = np.minimum.reduce([d[i] for i in LOWER]) < 0
            self.assertLess(alpha(img)[below].max(initial=0), 8, name)


class HillShadeTest(unittest.TestCase):
    def test_shade_only_darkens_and_falls_on_the_bottom_right(self):
        img = hill_shade(TILE)
        self.assertEqual(np.asarray(img.convert("RGB")).max(), 0)  # black at some alpha = a pure multiply
        a = alpha(img)
        h, w = a.shape
        self.assertGreater(a[h // 2:, w // 2:].mean(), a[:h // 2, :w // 2].mean() + 3)
        self.assertGreater(a.max(), 30)

    def test_shade_fades_out_before_the_grid(self):
        a = alpha(hill_shade(TILE))
        self.assertLess(a[np.minimum.reduce(hex_distances(TILE)) < GRID_HALF + 1].max(), 2)
        self.assertEqual(a[inside(TILE, clear=0, soft=1) < 1].max(), 0)

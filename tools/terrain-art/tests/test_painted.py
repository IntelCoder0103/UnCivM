"""Both tiles of a shared edge draw half of what sits on it; these tests put two neighbours together."""
import unittest

from terrainart.geometry import TILE
from terrainart.painted import EDGE_VARIANTS, blend, coastline_land, coastline_water, grid_layer

W, H = TILE
# A tile's Top neighbour sits directly above it: A's Top edge is the row y=0 of A, B's Bottom edge the row y=H-1 of B.


def column_depth(img, x, from_top):
    """How many px the image covers in column x, counted from the top or bottom edge row."""
    ys = range(H) if from_top else range(H - 1, -1, -1)
    n = 0
    for y in ys:
        if img.getpixel((x, y))[3] < 128:
            break
        n += 1
    return n


class PaintedTest(unittest.TestCase):
    def test_grid_dashes_line_up_across_an_edge(self):
        land, water = grid_layer(False), grid_layer(True)
        mismatched = sum(1 for x in range(52, 140)
                         if (land.getpixel((x, 1))[3] > 20) != (water.getpixel((x, H - 2))[3] > 20))
        self.assertLessEqual(mismatched, 4)

    def test_border_lobes_are_split_between_the_two_tiles(self):
        below = blend("Top", "Plains", "Grassland")      # plains tile, grassland above it
        above = blend("Bottom", "Grassland", "Plains")   # that grassland tile
        a = [column_depth(below, x, True) for x in range(52, 140)]
        b = [column_depth(above, x, False) for x in range(52, 140)]
        self.assertTrue(any(d > 8 for d in a), "no grass lobe on the plains side")
        self.assertTrue(any(d > 8 for d in b), "no plains lobe on the grass side")
        self.assertFalse([x for x, (p, q) in enumerate(zip(a, b)) if p > 4 and q > 4], "lobes overlap")

    def test_coast_halves_agree(self):
        land = coastline_land("Top", "Coast")   # land tile, coast above it
        sea = coastline_water("Bottom")         # that coast tile
        for x in range(56, 136):
            r, g, b, a = land.getpixel((x, 2))
            land_is_water = a > 200 and b > r
            r2, g2, b2, a2 = sea.getpixel((x, H - 3))
            sea_is_sand = a2 > 200 and r2 > b2 + 30
            self.assertFalse(land_is_water and sea_is_sand, x)

    def test_coast_bends_both_ways(self):
        land, sea = coastline_land("Top", "Coast"), coastline_water("Bottom")
        bays = sum(1 for x in range(56, 136) if land.getpixel((x, 2))[2] > land.getpixel((x, 2))[0] and land.getpixel((x, 2))[3] > 200)
        spits = sum(1 for x in range(56, 136) if sea.getpixel((x, H - 3))[0] > sea.getpixel((x, H - 3))[2] + 30)
        self.assertGreater(bays, 5)
        self.assertGreater(spits, 5)


    def test_every_border_shape_is_split_between_the_two_tiles(self):
        # the engine picks one shape per shared edge, the same on both tiles; each shape's halves must meet
        for v in range(EDGE_VARIANTS):
            below = blend("Top", "Plains", "Grassland", variant=v)
            above = blend("Bottom", "Grassland", "Plains", variant=v)
            a = [column_depth(below, x, True) for x in range(52, 140)]
            b = [column_depth(above, x, False) for x in range(52, 140)]
            self.assertTrue(any(d > 8 for d in a) or any(d > 8 for d in b), v)
            self.assertFalse([x for x, (p, q) in enumerate(zip(a, b)) if p > 4 and q > 4], f"lobes overlap, shape {v}")

    def test_border_shapes_differ(self):
        profiles = [tuple(column_depth(blend("Top", "Plains", "Grassland", variant=v), x, True) for x in range(52, 140, 4))
                    for v in range(EDGE_VARIANTS)]
        self.assertEqual(len(set(profiles)), EDGE_VARIANTS)
        self.assertGreaterEqual(EDGE_VARIANTS, 3)

    def test_bulges_push_the_whole_edge_one_way(self):
        # shapes 1 and 2 bend the whole edge into one tile or the other, which hides the hex outline
        sides = []
        for v in (1, 2):
            below = blend("Top", "Plains", "Grassland", variant=v)
            above = blend("Bottom", "Grassland", "Plains", variant=v)
            sides.append((sum(column_depth(below, x, True) for x in range(60, 132)),
                          sum(column_depth(above, x, False) for x in range(60, 132))))
        (b1, a1), (b2, a2) = sides
        self.assertTrue((b1 > 300 and a1 < 60) or (a1 > 300 and b1 < 60), sides)
        self.assertTrue((b2 > 300 and a2 < 60) or (a2 > 300 and b2 < 60), sides)
        self.assertNotEqual(b1 > a1, b2 > a2, "the two bulges go opposite ways")

    def test_every_coast_shape_has_halves_that_agree(self):
        for v in range(EDGE_VARIANTS):
            land, sea = coastline_land("Top", "Coast", variant=v), coastline_water("Bottom", variant=v)
            for x in range(56, 136):
                r, g, b, a = land.getpixel((x, 2))
                r2, g2, b2, a2 = sea.getpixel((x, H - 3))
                self.assertFalse(a > 200 and b > r and a2 > 200 and r2 > b2 + 30, (v, x))


if __name__ == "__main__":
    unittest.main()

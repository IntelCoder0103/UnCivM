import unittest

from terrainart.edges import edge_files, river_files
from terrainart.geometry import DIRECTIONS, TILE

GROUPS = ["Beach-Land-Coast", "Beach-Land-Ocean", "Shore-Land-Lakes", "Foam-Water-Land", "Blend-Ocean-Coast"]


class EdgesTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.edges = edge_files()
        cls.rivers = river_files()

    def test_edge_file_names(self):
        self.assertEqual(sorted(self.edges), sorted(f"{g}-{d}" for g in GROUPS for d in DIRECTIONS))
        for img in self.edges.values():
            self.assertEqual(img.size, TILE)

    def test_edge_names_never_use_generic_water_destination(self):
        self.assertFalse([n for n in self.edges if "-Land-Water-" in n])

    def test_beach_band_on_its_edge(self):
        img = self.edges["Beach-Land-Coast-Top"]
        r, g, b, a = img.getpixel((96, 4))
        self.assertGreater(a, 200)
        for got, want in zip((r, g, b), (236, 216, 160)):
            self.assertLessEqual(abs(got - want), 30)
        self.assertEqual(img.getpixel((96, 84))[3], 0)

    def test_beach_band_reaches_into_corners(self):
        # bands must run all the way into the hex corners, or neighbouring beaches leave notches
        img = self.edges["Beach-Land-Coast-Top"]
        self.assertGreater(img.getpixel((46, 8))[3], 200)   # just inside the top-left corner
        self.assertGreater(img.getpixel((146, 8))[3], 200)  # just inside the top-right corner
        foam = self.edges["Foam-Water-Land-Top"]
        self.assertGreater(foam.getpixel((46, 3))[3], 150)

    def test_river_names(self):
        self.assertEqual(sorted(self.rivers), ["River-Bottom", "River-BottomLeft", "River-BottomRight"])

    def test_river_bottom_on_bottom_edge(self):
        l, t, r, b = self.rivers["River-Bottom"].getchannel("A").getbbox()
        self.assertGreaterEqual(t, 136)
        self.assertGreaterEqual(l, 30)
        self.assertLessEqual(r, 162)

    def test_river_reaches_into_corners(self):
        # like the beaches: river segments must join at hex corners
        self.assertGreater(self.rivers["River-Bottom"].getpixel((47, 165))[3], 150)
        self.assertGreater(self.rivers["River-Bottom"].getpixel((145, 165))[3], 150)

    def test_river_has_banks(self):
        img = self.rivers["River-Bottom"]
        column = [img.getpixel((96, y)) for y in range(167, 120, -1)]
        water = [p for p in column if p[3] > 200 and p[2] > p[1]]
        banks = [p for p in column if p[3] > 60 and p[1] > p[2]]
        self.assertTrue(water, "no water at the edge")
        self.assertTrue(banks, "no greener bank on the land side")

    def test_river_inner_edge_is_wavy(self):
        img = self.rivers["River-Bottom"]
        def depth(x):
            return sum(1 for y in range(168) if img.getpixel((x, y))[3] > 60)
        depths = [depth(x) for x in (60, 72, 84, 96, 108, 120, 132)]
        self.assertGreaterEqual(max(depths) - min(depths), 3, depths)


if __name__ == "__main__":
    unittest.main()

import unittest

from terrainart.edges import edge_files, river_files
from terrainart.geometry import DIRECTIONS, TILE

LAND = ["Grassland", "Plains", "Desert", "Tundra", "Snow", "Mountain"]
GROUPS = ["Depth-Coast-Ocean", "Depth-Ocean-Coast", "Coastline-Land-Coast", "Coastline-Land-Ocean", "Coastline-Coast-Land",
          "Coastline-Ocean-Land", "Coastline-Land-Lakes", "Coastline-Lakes-Land"] + \
         [f"Blend-{a}-{b}" for a in LAND for b in LAND if a != b]  # every pair of land grounds, both ways


class EdgesTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.edges = edge_files()
        cls.rivers = river_files()

    def test_edge_file_names(self):
        # every border in EDGE_VARIANTS shapes (Name, Name2, Name3: the engine picks one per shared edge), plus the
        # trees that fill the gap between two forest hexes, drawn by the lower tile on its upper edges
        from terrainart.painted import EDGE_VARIANTS
        shapes = [""] + [str(i) for i in range(2, EDGE_VARIANTS + 1)]
        borders = {f"{g}-{d}{v}" for g in GROUPS for d in DIRECTIONS for v in shapes}
        trees = {f"Trees-{k}-{k}-{d}" for k in ("Forest", "Jungle") for d in ("Top", "TopLeft", "TopRight")}
        self.assertEqual(sorted(self.edges), sorted(borders | trees))
        for name, img in self.edges.items():
            if name.startswith("Trees-"):
                from terrainart.relief import FOREST_SIZE
                self.assertEqual(img.size, FOREST_SIZE, name)  # trees may rise above the hex
            else:
                self.assertEqual(img.size, TILE, name)

    def test_edge_names_never_use_generic_water_destination(self):
        # "Water" would also match lakes, which get their own shore
        self.assertFalse([n for n in self.edges if "-Land-Water-" in n])

    def test_coastline_beach_on_land_side_of_its_edge(self):
        img = self.edges["Coastline-Land-Coast-Top"]
        r, g, b, a = img.getpixel((60, 8))
        self.assertGreater(a, 200)
        self.assertGreater(r, b)  # sand or wet sand, not water
        self.assertEqual(img.getpixel((96, 84))[3], 0)

    def test_coastline_reaches_into_corners(self):
        # at the corners the coastline sits on the hex edge, so beaches of neighbouring tiles join without notches
        img = self.edges["Coastline-Land-Coast-Top"]
        self.assertGreater(img.getpixel((46, 8))[3], 200)
        self.assertGreater(img.getpixel((146, 8))[3], 200)
        surf = self.edges["Coastline-Coast-Land-Top"]
        self.assertGreater(surf.getpixel((46, 3))[3], 150)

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

import unittest

import numpy as np
from PIL import Image

from skinart import minimap_tiles
from skinart.slots import PLAIN_IMAGES, SKIN_KEYS


class MinimapTilesTest(unittest.TestCase):
    """Owner 2026-12-11 picked "seamless painted" for the minimap: Codex's painted hexes, one per terrain, which the
    game draws in place of today's flat hexagon (MinimapTerrain.kt)"""

    @classmethod
    def setUpClass(cls):
        cls.tiles = minimap_tiles.tiles()

    def test_every_terrain_the_game_asks_for(self):
        self.assertEqual(16, len(self.tiles))
        for name in ("Grassland", "Ocean", "Lake", "Mountain", "Forest", "Flood plains", "City"):
            self.assertIn(name, self.tiles)
            self.assertIn(f"{minimap_tiles.FOLDER}/{name}", PLAIN_IMAGES)

    def test_tiles_sit_where_todays_hexagon_sits(self):
        """Same canvas as OtherIcons/Hexagon, so the game swaps the image without moving anything"""
        hexagon = np.asarray(Image.open(minimap_tiles.HEXAGON).convert("RGBA").resize(minimap_tiles.SIZE, Image.LANCZOS))
        for name, tile in self.tiles.items():
            a = np.asarray(tile)
            self.assertEqual(minimap_tiles.SIZE, tile.size, name)
            inside = hexagon[..., 3] > 200
            self.assertTrue((a[..., 3][inside] == 255).all(), name)          # the whole hexagon painted...
            self.assertEqual(0, a[0, 0, 3], name)                             # ...and its corners clear

    def test_tiles_reach_past_the_hexagon_so_no_gap_shows(self):
        hexagon = np.asarray(Image.open(minimap_tiles.HEXAGON).convert("RGBA").resize(minimap_tiles.SIZE, Image.LANCZOS))
        for name, tile in self.tiles.items():
            a = np.asarray(tile)
            self.assertGreater((a[..., 3] > 200).sum(), (hexagon[..., 3] > 200).sum() * 1.02, name)

    def test_no_magenta_left(self):
        for name, tile in self.tiles.items():
            a = np.asarray(tile).astype(int)
            seen = a[..., 3] > 20
            purple = (a[..., 0] > a[..., 1] + 50) & (a[..., 2] > a[..., 1] + 50)
            self.assertEqual(0, int((seen & purple).sum()), name)

    def test_painted_colours_differ_between_land_and_sea(self):
        def mean(name):
            a = np.asarray(self.tiles[name]).astype(float)
            return a[..., :3][a[..., 3] == 255].mean(0)
        self.assertGreater(mean("Ocean")[2], mean("Ocean")[0] + 40)          # blue sea
        self.assertGreater(mean("Grassland")[1], mean("Grassland")[2] + 40)  # green grass



class AtlasMinimapTest(unittest.TestCase):
    """Owner 2026-12-11 "for minimap, can we have second option (atlas version)": the concept's middle minimap, muted
    parchment colours with thin ink hex lines, a red-roofed town, dotted territory lines and a thin gold view box"""

    def test_atlas_is_the_minimap_in_the_skin(self):
        self.assertEqual("atlas", minimap_tiles.STYLE)
        self.assertEqual({"painted", "atlas"}, set(minimap_tiles.SHEETS))
        for sheet in minimap_tiles.SHEETS.values():
            self.assertTrue(sheet.exists(), sheet)    # the painted one stays: a one-line switch back

    def test_hexes_have_an_ink_edge(self):
        size = minimap_tiles.SIZE
        hexagon = np.asarray(Image.open(minimap_tiles.HEXAGON).convert("RGBA").resize(size, Image.LANCZOS))[..., 3] > 127
        from scipy import ndimage
        rim = hexagon & ~ndimage.binary_erosion(hexagon, iterations=3)
        middle = ndimage.binary_erosion(hexagon, iterations=12)
        for name, tile in minimap_tiles.tiles().items():
            lum = np.asarray(tile)[..., :3].astype(float).mean(-1)
            self.assertLess(lum[rim].mean(), lum[middle].mean() - 20, name)

    def test_dotted_territory_line(self):
        self.assertIn("WorldScreen/Minimap/BorderDash", PLAIN_IMAGES)   # MinimapTerrain.BORDER_DASH
        dash = PLAIN_IMAGES["WorldScreen/Minimap/BorderDash"]()
        self.assertEqual(4, round(dash.width / dash.height))             # the game stretches it to a hex edge x 1/4
        from scipy import ndimage
        a = np.asarray(dash)
        _, dots = ndimage.label(a[..., 3] > 127)
        self.assertEqual(3, dots)
        self.assertTrue((a[..., :3][a[..., 3] > 250].max(-1) > 200).any())   # white, the game tints it

    def test_gold_view_box(self):
        self.assertEqual((249, 190, 60), tuple(SKIN_KEYS["skinColors"]["minimapView"][:3]))   # measured on the concept


if __name__ == "__main__":
    unittest.main()

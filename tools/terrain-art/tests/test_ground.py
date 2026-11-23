import unittest

from PIL import ImageChops

from terrainart.geometry import TILE, hex_mask
from terrainart.ground import COLORS, ground_files, paint_ground

TERRAINS = ["Grassland", "Plains", "Desert", "Tundra", "Snow", "Coast", "Ocean", "Lakes"]


def ring_mean(img):
    """Mean RGB of the outer 3-px ring just inside the hex."""
    ring = ImageChops.subtract(hex_mask(), hex_mask(inset=3)).point(lambda v: 255 if v > 200 else 0)
    px = [p for p, m in zip(img.getdata(), ring.getdata()) if m]
    return [sum(p[i] for p in px) / len(px) for i in range(3)]


class GroundTest(unittest.TestCase):
    def test_palette(self):
        self.assertEqual(COLORS["Grassland"], (118, 172, 72))
        self.assertEqual(COLORS["Snow"], (232, 238, 242))
        self.assertEqual(COLORS["Lakes"], (70, 160, 200))
        self.assertEqual(set(TERRAINS) <= set(COLORS), True)

    def test_ground_files_names(self):
        files = ground_files("Grassland")
        self.assertEqual(list(files), ["Grassland", "Grassland2", "Grassland3", "Grassland4"])
        for img in files.values():
            self.assertEqual(img.size, TILE)

    def test_ground_outside_hex_transparent(self):
        img = paint_ground("Plains", 1)
        self.assertEqual(img.getpixel((2, 2))[3], 0)
        self.assertEqual(img.getpixel((96, 84))[3], 255)

    def test_variants_differ(self):
        files = ground_files("Grassland")
        self.assertNotEqual(files["Grassland"].tobytes(), files["Grassland2"].tobytes())

    def test_marks_are_antialiased_not_pixel_strokes(self):
        # pixel-art strokes are fully opaque or fully empty; smooth painted marks have soft edges
        from terrainart.geometry import hex_mask as mask
        from terrainart.ground import marks_layer
        for terrain in ("Grassland", "Plains", "Desert"):
            alpha = [a for a in marks_layer(terrain, 3, mask(inset=10)).getchannel("A").getdata() if a > 0]
            soft = sum(1 for a in alpha if a < 230) / len(alpha)
            self.assertGreater(soft, 0.4, terrain)

    def test_grass_tufts_vary(self):
        from terrainart.geometry import hex_mask as mask
        from terrainart.ground import marks_layer
        a = marks_layer("Grassland", 3, mask(inset=10))
        b = marks_layer("Grassland", 4, mask(inset=10))
        self.assertNotEqual(a.tobytes(), b.tobytes())

    def test_variants_share_edge_ring_colour(self):
        for terrain in TERRAINS:
            files = list(ground_files(terrain).values())
            a, b = ring_mean(files[0]), ring_mean(files[1])
            for i in range(3):
                self.assertLessEqual(abs(a[i] - b[i]), 3, (terrain, a, b))


if __name__ == "__main__":
    unittest.main()

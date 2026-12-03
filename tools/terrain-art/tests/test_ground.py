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
        self.assertEqual(COLORS["Grassland"], (98, 178, 52))
        self.assertEqual(COLORS["Plains"], (206, 184, 64))  # kept: a paler gold was too close to desert in play
        self.assertEqual(COLORS["Snow"], (232, 238, 242))
        self.assertEqual(COLORS["Lakes"], (70, 160, 200))
        self.assertEqual(set(TERRAINS) <= set(COLORS), True)

    def test_ground_files_names(self):
        # land terrains: 6 variants = 3 brightness classes (index % 3) x 2 textures, for variantColoring
        files = ground_files("Grassland")
        self.assertEqual(list(files), ["Grassland"] + [f"Grassland{i}" for i in range(2, 7)])
        for img in files.values():
            self.assertEqual(img.size, TILE)
        for terrain in ("Ocean", "Coast", "Lakes", "Snow"):
            self.assertEqual(len(ground_files(terrain)), 6, terrain)  # every terrain uses the patchwork now
        self.assertEqual(list(ground_files("Mountain", name="MountainGround")),
                         ["MountainGround"] + [f"MountainGround{i}" for i in range(2, 7)])

    def test_variants_share_one_brightness(self):
        # painted, joined-up look: no lighter/middle/darker hex blocks any more
        def luma(img):
            px = [p for p in img.getdata() if p[3] == 255]
            return sum(0.3 * r + 0.59 * g + 0.11 * b for r, g, b, a in px) / len(px)
        for terrain in ("Grassland", "Plains", "Desert", "Snow", "Coast", "Ocean", "Mountain"):
            lumas = [luma(img) for img in ground_files(terrain).values()]
            self.assertLess(max(lumas) / min(lumas), 1.06, terrain)  # texture alone; the old patchwork spread was ~1.13

    def test_ground_has_the_dashed_grid_at_its_edges(self):
        plain = paint_ground("Grassland", 1, grid=False)
        with_grid = paint_ground("Grassland", 1)
        diffs = [sum(abs(a - b) for a, b in zip(plain.getpixel((x, 1)), with_grid.getpixel((x, 1)))) for x in range(50, 142)]
        self.assertGreater(sum(1 for d in diffs if d > 10), 30)  # dashes along the top edge
        self.assertLess(sum(1 for d in diffs if d > 10), 85)     # with gaps between them
        self.assertEqual(plain.getpixel((96, 84)), with_grid.getpixel((96, 84)))  # the middle is untouched

    def test_ground_outside_hex_transparent(self):
        img = paint_ground("Plains", 1)
        self.assertEqual(img.getpixel((2, 2))[3], 0)
        self.assertEqual(img.getpixel((96, 84))[3], 255)

    def test_variants_differ(self):
        files = ground_files("Grassland")
        self.assertNotEqual(files["Grassland"].tobytes(), files["Grassland2"].tobytes())

    def test_no_bevel_edges(self):
        # the owner preferred no bevel: top and bottom edges of a tile are no lighter/darker than its centre
        img = paint_ground("Grassland", 1)
        def mean_luma(box):
            px = [img.getpixel((x, y)) for x in range(box[0], box[2]) for y in range(box[1], box[3])]
            return sum(0.3 * r + 0.59 * g + 0.11 * b for r, g, b, a in px) / len(px)
        self.assertLess(mean_luma((80, 2, 112, 6)) - mean_luma((80, 162, 112, 166)), 8)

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
            same_class = 3 if len(files) == 6 else 1  # with brightness classes, compare two textures of one class
            a, b = ring_mean(files[0]), ring_mean(files[same_class])
            for i in range(3):
                self.assertLessEqual(abs(a[i] - b[i]), 3, (terrain, a, b))


if __name__ == "__main__":
    unittest.main()

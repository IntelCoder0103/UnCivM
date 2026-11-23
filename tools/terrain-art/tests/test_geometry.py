import unittest

from terrainart.geometry import DIRECTIONS, TALL, TILE, edge_corners, hex_mask, hex_points


class GeometryTest(unittest.TestCase):
    def test_sizes(self):
        self.assertEqual(TILE, (192, 168))
        self.assertEqual(TALL, (192, 192))
        self.assertEqual(DIRECTIONS, ["Top", "TopRight", "BottomRight", "Bottom", "BottomLeft", "TopLeft"])

    def test_hex_points_flat_top(self):
        self.assertEqual(hex_points(192, 168), [(192, 84), (144, 168), (48, 168), (0, 84), (48, 0), (144, 0)])

    def test_hex_mask_coverage(self):
        mask = hex_mask()
        coverage = sum(mask.getdata()) / 255 / (mask.width * mask.height)
        self.assertAlmostEqual(coverage, 0.75, delta=0.02)

    def test_edge_corners_top(self):
        self.assertEqual(edge_corners("Top"), ((48, 0), (144, 0)))

    def test_edge_corners_all_directions_touch_neighbouring_corners(self):
        pts = hex_points(*TILE)
        for d in DIRECTIONS:
            a, b = edge_corners(d)
            self.assertIn(a, pts)
            self.assertIn(b, pts)
            self.assertNotEqual(a, b)


if __name__ == "__main__":
    unittest.main()

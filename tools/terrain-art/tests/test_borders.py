import json
import unittest
from pathlib import Path

import numpy as np

from terrainart.borders import (BAND_ALPHA, EDGE_Y, HEIGHT, LINE_ALPHA, OVERHANG, OVERHANG_SHARE, WIDTH,
                                rounded_border_files)
from terrainart.overlays import BORDERS

REPO = Path(__file__).resolve().parents[3]


def alpha(img):
    return np.asarray(img.getchannel("A")).astype(float) / 255


class RoundedBordersTest(unittest.TestCase):
    """Owner 2026-12-18 on the game map's country borders: "current fine, just add rounded corners + more lighter and
    transparent"."""

    @classmethod
    def setUpClass(cls):
        cls.files = rounded_border_files()

    def test_the_eight_pieces_white_and_sized(self):
        self.assertEqual(sorted(self.files), sorted(f"Borders/{b}" for b in BORDERS))
        for name, img in self.files.items():
            self.assertEqual(img.size, (WIDTH, HEIGHT), name)
            px = np.asarray(img)
            seen = px[..., 3] > 0
            self.assertTrue(seen.any(), name)
            self.assertGreaterEqual(px[..., :3][seen].min(), 250, name)  # the game tints them

    def test_lighter_and_see_through(self):
        for name, img in self.files.items():
            limit = LINE_ALPHA if name.endswith("Outer") else BAND_ALPHA
            self.assertLessEqual(alpha(img).max(), limit + 0.01, name)
        self.assertLess(BAND_ALPHA, 0.7)

    def test_mirrored_pieces_match(self):  # left and right ends are made the same way
        for kind in ("Inner", "Outer"):
            for a, b in (("Convex", "Convex"), ("Concave", "Concave"), ("ConcaveConvex", "ConvexConcave")):
                left = alpha(self.files[f"Borders/{a}{kind}"])
                right = alpha(self.files[f"Borders/{b}{kind}"])[:, ::-1]
                self.assertLess(np.abs(left - right).max(), 0.05, f"{a}{kind}")

    def test_outer_corners_are_round(self):
        line = alpha(self.files["Borders/ConvexOuter"])
        corner_x = WIDTH // 4  # the hexagon's bottom-left corner
        self.assertGreater(line[EDGE_Y - 3, WIDTH // 2], 0.5)      # the line runs along the edge...
        self.assertLess(line[EDGE_Y - 3, corner_x + 2], 0.1)       # ...but cuts the corner off

    def test_the_games_left_end_is_the_images_right_end(self):
        # TileMapView.getLeftSharedNeighbor is the neighbour two clock hours back, which lies at the image's right once
        # the piece is turned onto its edge: seen in game 2026-12-18, mixed corners did not meet until swapped
        line = alpha(self.files["Borders/ConvexConcaveOuter"])  # game: left convex, right concave
        right_corner_x = WIDTH * 3 // 4
        self.assertLess(line[EDGE_Y - 3, right_corner_x - 2], 0.1)    # image right: the corner is cut off (convex)
        self.assertGreater(line[EDGE_Y + 2:, :WIDTH // 2].max(), 0.5)  # image left: bulges past the edge (concave)
        self.assertEqual(line[EDGE_Y + 2:, WIDTH // 2:].max(), 0)

    def test_inner_corners_are_round_and_reach_past_the_edge(self):
        concave = alpha(self.files["Borders/ConcaveOuter"])
        convex = alpha(self.files["Borders/ConvexOuter"])
        self.assertGreater(concave[EDGE_Y + 2:].max(), 0.5)        # the curve bulges past the hex's edge
        self.assertEqual(convex[EDGE_Y + 2:].max(), 0)
        self.assertEqual(HEIGHT - EDGE_Y, OVERHANG)

    def test_the_tileset_tells_the_game_how_far_below_the_edge_the_pieces_reach(self):
        config = json.loads((REPO / "android/assets/jsons/TileSets/Realistic.json").read_text())
        self.assertAlmostEqual(config["borderOverhang"], OVERHANG_SHARE, places=4)
        self.assertAlmostEqual(OVERHANG_SHARE, OVERHANG / WIDTH)


class RoundedBordersWiringTest(unittest.TestCase):
    def test_only_realistic_uses_the_rounded_pieces(self):
        from terrainart.sets import SETS
        self.assertTrue(SETS["Realistic"].rounded_borders)
        self.assertFalse(SETS["Modern"].rounded_borders)

    def test_the_config_names_the_overhang_only_when_asked(self):
        import tempfile
        from terrainart.tileset import write_config
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "T.json"
            write_config(path, fallback="Modern", border_overhang=OVERHANG_SHARE)
            self.assertAlmostEqual(json.loads(path.read_text())["borderOverhang"], OVERHANG_SHARE)
            write_config(path)
            self.assertNotIn("borderOverhang", json.loads(path.read_text()))


if __name__ == "__main__":
    unittest.main()

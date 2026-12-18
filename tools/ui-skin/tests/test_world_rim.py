import math
import unittest

import numpy as np

from skinart import world_rim as rim
from skinart.slots import PLAIN_IMAGES


class WorldRimTest(unittest.TestCase):
    """Owner 2026-12-18 picked the lit rim with round corners for my lands' and my vassals' borders in the realistic
    world map (border-rim-round.png): white pieces the game tints (OnlineWorldOverlay.drawRealistic)"""

    def setUp(self):
        self.band = np.asarray(rim.band()).astype(int)
        self.line = np.asarray(rim.line()).astype(int)

    def test_a_flat_topped_hexagon_the_games_size(self):
        h, w = self.band.shape[:2]
        self.assertEqual(rim.WIDTH, w)
        self.assertAlmostEqual(w * math.sqrt(3) / 2, h, delta=1)          # KingdomLayout's hex: width 2r, height r*sqrt(3)
        self.assertEqual(self.band.shape, self.line.shape)
        for name in ("RimBand", "RimLine"):
            self.assertIn(f"OnlineScreen/Kingdom/{name}", PLAIN_IMAGES)

    def test_white_so_the_game_can_tint_it(self):
        for a in (self.band, self.line):
            seen = a[a[..., 3] > 0]
            self.assertTrue((seen[:, :3] == 255).all())

    def test_the_line_runs_round_the_edge_and_the_band_fades_inward(self):
        h, w = self.band.shape[:2]
        cx, cy = w // 2, h // 2
        top = round(cy - rim.INSET * h / 2)                    # the top side, at the game's border inset
        self.assertEqual(255, self.band[top, cx, 3])
        self.assertGreater(self.line[top, cx, 3], 200)
        inward = [self.band[top + d, cx, 3] for d in (12, 20, 30)]
        self.assertTrue(200 > inward[0] > inward[1] > inward[2], inward)   # a soft band, fading
        self.assertEqual(0, self.band[cy, cx, 3])              # the middle clear: the town shows whole
        self.assertEqual(0, self.band[2, 2, 3])                # nothing outside

    def test_round_corners(self):
        h, w = self.band.shape[:2]
        cy = h // 2
        corner = round(w / 2 - rim.INSET * w / 2)              # where the left corner's point would be
        self.assertEqual(0, self.band[cy, corner + 1, 3])      # cut off by the rounding
        self.assertTrue((self.band[cy, corner + 8:corner + 30, 3] > 0).any())   # the rounded line further in


if __name__ == "__main__":
    unittest.main()

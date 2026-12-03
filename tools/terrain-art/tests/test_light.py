import unittest

import numpy as np

from terrainart.light import PERIOD, PIECE, light_files


def px(img):
    return np.asarray(img.convert("RGB"), np.int16)


class LightTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.files = light_files()
        cls.p = lambda self, c, r: px(self.files[f"LandscapeLight/{c % PERIOD}-{r % PERIOD}"])

    def assertSame(self, a, b, msg):
        self.assertLessEqual(np.abs(a - b).max(), 1, msg)

    def test_one_piece_per_cell(self):
        self.assertEqual(len(self.files), PERIOD * PERIOD)
        for img in self.files.values():
            self.assertEqual(img.size, PIECE)

    def test_pieces_meet_their_neighbour_above(self):
        for c in range(PERIOD):
            for r in range(PERIOD):  # r = PERIOD - 1 checks the wrap around
                self.assertSame(self.p(c, r)[0], self.p(c, r + 1)[-1], f"{c}-{r} top")

    def test_pieces_meet_the_next_column_half_a_row_off(self):
        half = (PIECE[1] - 1) // 2
        for c in range(PERIOD):  # c = PERIOD - 1 checks the wrap around
            for r in range(PERIOD):
                right = self.p(c, r)[:, -1]
                if c % 2 == 0:  # the next column is odd, half a row higher
                    upper, lower = self.p(c + 1, r), self.p(c + 1, r - 1)
                else:           # the next column is even, half a row lower
                    upper, lower = self.p(c + 1, r + 1), self.p(c + 1, r)
                self.assertSame(right[:half + 1], upper[half:, 0], f"{c}-{r} right, upper half")
                self.assertSame(right[half:], lower[:half + 1, 0], f"{c}-{r} right, lower half")

    def test_light_is_neutral_on_average_and_gentle(self):
        allpx = np.concatenate([px(i).reshape(-1, 3) for i in self.files.values()]).astype(np.float32)
        self.assertLess(abs(allpx.mean() - 127.5), 8)          # mid-grey = no change in the engine's multiply
        self.assertGreater(allpx.std(), 12)                    # but there are visible patches
        self.assertGreaterEqual(allpx.min(), 15)                # stored as light - 0.5: never darker than ~0.56 x
        self.assertLessEqual(allpx.max(), 215)                  # never brighter than ~1.35 x

    def test_shade_is_deeper_and_sunlight_paler(self):
        # like the design's palettes: blue moves most, so shade is more saturated and sunlight paler
        allpx = np.concatenate([px(i).reshape(-1, 3) for i in self.files.values()]).astype(np.float32)
        lit = allpx[allpx[:, 1] > 140]
        shade = allpx[allpx[:, 1] < 115]
        self.assertGreater((lit[:, 2] - lit[:, 1]).mean(), 0)     # blue rises most in sunlight
        self.assertLess((shade[:, 2] - shade[:, 1]).mean(), 0)    # and falls most in shade
        self.assertGreater((lit[:, 0] - lit[:, 1]).mean(), 0)     # red a little more than green
        self.assertLess((shade[:, 0] - shade[:, 1]).mean(), 0)

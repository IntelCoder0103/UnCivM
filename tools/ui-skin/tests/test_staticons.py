import unittest

import numpy as np

from skinart import staticons
from skinart.slots import PLAIN_IMAGES, SKIN_KEYS


class GoldStatIcons(unittest.TestCase):
    """Owner 2026-12-11 "matching design": the mock-up's top bar shows the game's silver book and mask in gold"""

    def test_silver_icons_turn_gold_and_keep_their_shape(self):
        for stat in staticons.SILVER:
            original = np.asarray(staticons.original(stat), float)
            gold = np.asarray(staticons.gold(stat), float)
            self.assertEqual(original.shape, gold.shape, stat)
            self.assertTrue(np.array_equal(original[..., 3], gold[..., 3]), stat)   # same outline
            seen = gold[..., 3] > 128
            r, b = gold[..., 0][seen].mean(), gold[..., 2][seen].mean()
            self.assertGreater(r - b, 60, stat)                                       # gold, not silver
            lum_o = original[..., :3][seen].mean(-1)
            lum_g = gold[..., :3][seen].mean(-1)
            self.assertGreater(np.corrcoef(lum_o, lum_g)[0, 1], 0.9, stat)          # same shading

    def test_the_skin_ships_them_for_the_top_bar(self):
        for stat in staticons.SILVER:
            self.assertIn(f"{staticons.FOLDER}/{stat}", PLAIN_IMAGES, stat)
        self.assertEqual("WorldScreen/TopBar/Icons", staticons.FOLDER)

    def test_the_bar_text_is_the_mock_ups_cream_with_a_gold_divider(self):
        colours = SKIN_KEYS["skinColors"]
        self.assertEqual((245, 218, 168), tuple(colours["topBarText"][:3]))
        self.assertEqual((200, 149, 81), tuple(colours["topBarAccent"][:3]))

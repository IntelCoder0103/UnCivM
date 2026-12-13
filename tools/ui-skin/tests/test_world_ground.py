import unittest

import numpy as np

from skinart import world_ground
from skinart.slots import PLAIN_IMAGES


class WorldGroundTest(unittest.TestCase):
    """Owner 2026-12-11: "design and build world-map differently from current land hex ... just place infinite
    background, and place hex relatively": Codex's meadow, repeated without end under the players' hexes"""

    @classmethod
    def setUpClass(cls):
        cls.tile = world_ground.tile()
        cls.a = np.asarray(cls.tile).astype(float)

    def test_in_the_skin(self):
        self.assertIn(world_ground.NAME, PLAIN_IMAGES)
        self.assertEqual("OnlineScreen/WorldGround", world_ground.NAME)   # OnlineKingdomMap.groundImage
        self.assertEqual(world_ground.SIZE, self.tile.size)
        self.assertTrue((self.a[..., 3] == 255).all())                     # opaque: nothing shows through

    def test_repeats_without_a_seam(self):
        a = self.a[..., :3]
        inner_x = np.abs(np.diff(a, axis=1)).mean()
        inner_y = np.abs(np.diff(a, axis=0)).mean()
        # a step at the edge no bigger than inside the painting (10% or one grey level: smooth paper has tiny steps)
        self.assertLess(np.abs(a[:, 0] - a[:, -1]).mean(), max(inner_x * 1.1, inner_x + 1))   # right edge into left
        self.assertLess(np.abs(a[0] - a[-1]).mean(), max(inner_y * 1.1, inner_y + 1))         # bottom into top

    def test_every_style_is_painted_and_calm(self):
        """Owner 2026-12-11 "change world map background, redesign using Codex": the old meadow and Codex's three new
        grounds, any of them picked by STYLE; then "no i mean to re-design old war terrain style background": three
        old war map grounds"""
        self.assertEqual({"meadow", "atlas", "wash", "fields", "war_ink", "war_tinted", "war_survey"},
                         set(world_ground.SHEETS))
        self.assertIn(world_ground.STYLE, world_ground.SHEETS)
        for style, sheet in world_ground.SHEETS.items():
            self.assertTrue(sheet.exists(), sheet)
            lum = world_ground.seamless(sheet)[..., :3].mean(-1)
            self.assertTrue(90 < lum.mean() < 235, (style, lum.mean()))       # light, never dark nor plain white
            self.assertLess(lum.std(), 45, style)

    def test_calm_under_the_emblems(self):
        lum = self.a[..., :3].mean(-1)
        self.assertTrue(90 < lum.mean() < 235, lum.mean())                   # light, never dark nor plain white
        self.assertLess(lum.std(), 45)                                       # no strong contrast


class WarChartGroundTest(unittest.TestCase):
    """Owner 2026-12-11 picked the war chart mock-up (round-1211/mockup-world-crowd-chart.png): "yeah war chart fine,
    can you make terrain background bit more darker?" """

    def test_the_war_chart_is_the_ground(self):
        self.assertEqual("war_tinted", world_ground.STYLE)

    def test_the_terrain_takes_the_mockups_tone_a_bit_darker(self):
        mean = np.asarray(world_ground.tile()).astype(float)[..., :3].reshape(-1, 3).mean(0)
        for got, want in zip(mean, world_ground.TONE):
            self.assertAlmostEqual(want, got, delta=4)
        mockup_terrain = (194, 161, 100)                           # measured on the mock-up's open terrain
        self.assertLess(mean.mean(), np.mean(mockup_terrain) - 5)  # darker than the mock-up
        self.assertGreater(mean.mean(), 120)                       # not dark: the plots and ribbons stay readable

"""The minimap's toggle buttons in concept M3 "dark and gold" (owner 2026-12-11 "keep M3, and just change bottom for
M1": only the minimap frame is M1): dark discs with a gold icon, a lit gold ring when on and a dull dark bronze one
when off. The icons are today's, recoloured: their black glyph in gold, their green disc dropped."""
import tempfile
import unittest
from pathlib import Path

import numpy as np
from PIL import Image

from skinart.build import build
from skinart.minimap import GLYPH_GOLD, TOGGLES

ICONS = ["Movement", "Yields", "WorkedTiles", "Resources", "Improvements"]


class MinimapToggles(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        cls.out = Path(cls.tmp.name)
        build(cls.out)

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def test_one_glyph_per_toggle(self):
        self.assertEqual(ICONS, list(TOGGLES))

    def test_on_and_off_are_the_same_size(self):
        on = Image.open(self.out / "WorldScreen/Minimap/ToggleOn.png")
        off = Image.open(self.out / "WorldScreen/Minimap/ToggleOff.png")
        self.assertEqual(on.size, off.size)
        self.assertEqual(on.width, on.height)

    def test_glyphs_are_gold_without_the_green_disc(self):
        for name in ICONS:
            a = np.asarray(Image.open(self.out / f"WorldScreen/Minimap/Toggle/{name}.png").convert("RGBA")).astype(int)
            solid = a[a[..., 3] > 200][:, :3]
            self.assertGreater(len(solid), 50, name)
            self.assertTrue((np.abs(solid - np.array(GLYPH_GOLD)).max(1) < 2).all(), f"{name} is one gold")
            self.assertEqual(0, a[1, a.shape[1] // 2, 3], f"{name}: the green disc's edge is gone")

    def _ring(self, state):
        a = np.asarray(Image.open(self.out / f"WorldScreen/Minimap/Toggle{state}.png").convert("RGBA")).astype(float)
        h, w = a.shape[:2]
        centre = a[h // 2, w // 2]
        rim = a[(a[..., 3] > 250) & (np.abs(a[..., :3] - centre[:3]).sum(-1) > 12)][:, :3]  # the ring's metal
        return centre, rim

    def test_both_states_have_a_dark_disc(self):
        for state in ("On", "Off"):
            centre, _ = self._ring(state)
            self.assertLess(centre[:3].mean(), 50, state)
            self.assertEqual(255, centre[3])

    def test_on_is_lit_gold_and_off_is_dull(self):
        _, on = self._ring("On")
        _, off = self._ring("Off")
        self.assertGreater(on.mean(), off.mean() + 40)
        r, g, b = on.mean(0)
        self.assertGreater(r, b + 60, "gold")

    def test_on_glows(self):
        a = np.asarray(Image.open(self.out / "WorldScreen/Minimap/ToggleOn.png").convert("RGBA"))
        b = np.asarray(Image.open(self.out / "WorldScreen/Minimap/ToggleOff.png").convert("RGBA"))
        self.assertGreater(a[3, a.shape[1] // 2, 3], b[3, b.shape[1] // 2, 3], "a soft halo outside the ring")


class MinimapFrame(unittest.TestCase):
    def test_the_frame_is_m1_cast_bronze(self):
        """Codex's M1 frame: thick bronze, a rivet in each corner, a dark field the map covers"""
        from skinart.minimap import frame
        a = np.asarray(frame().convert("RGBA")).astype(int)
        h, w = a.shape[:2]
        self.assertLess(a[h // 2, w // 2, :3].mean(), 60, "a dark field")
        r, g, b = a[20, w // 2, :3]
        self.assertGreater(r, b + 40, "bronze metal at the top edge")


if __name__ == "__main__":
    unittest.main()


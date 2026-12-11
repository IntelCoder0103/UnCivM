"""The tech tree's cards and medallions: Codex's gold plate (materials/techtree) re-cast in each state's metal.
Owner 2026-12-11 picked mock-up T4FI4 "real metals": gold researched, copper researching, blued steel queued,
verdigris available, dark bronze locked; every card keeps a blank dark field."""
import tempfile
import unittest
from pathlib import Path

import numpy as np
from PIL import Image

from skinart.build import build
from skinart.ninepatch import read_ninepatch
from skinart.techtree import CARD_HEIGHT, FIELD, RING_SIZE, STATES, UNLOCK_RING_SIZE

STATE_NAMES = ["Researched", "Researching", "Queued", "Available", "Locked"]


def _rim(img):
    """The painted metal: opaque pixels well away from the dark field's colour"""
    a = np.asarray(img.convert("RGBA")).astype(np.float32)
    far = np.abs(a[..., :3] - np.array(FIELD)).sum(-1) > 90
    return a[..., :3][(a[..., 3] > 250) & far]


class TechTreeArt(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        cls.out = Path(cls.tmp.name)
        build(cls.out)

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def test_every_state_has_a_metal(self):
        self.assertEqual(STATE_NAMES, list(STATES))

    def test_a_card_frame_per_state_keeps_a_dark_blank_field(self):
        for state in STATE_NAMES:
            img, stretch, pad = read_ninepatch(self.out / f"TechPickerScreen/TechCard/{state}.9.png")
            self.assertEqual(CARD_HEIGHT, img.height, state)
            self.assertIsNotNone(pad, state)
            centre = img.getpixel((img.width // 2, img.height // 2))
            self.assertLess(max(abs(c - f) for c, f in zip(centre[:3], FIELD)), 12, f"{state} field {centre}")
            self.assertEqual(255, centre[3])

    def test_the_metals_differ_by_hue(self):
        means = {s: _rim(read_ninepatch(self.out / f"TechPickerScreen/TechCard/{s}.9.png")[0]).mean(0) for s in STATE_NAMES}
        r, g, b = means["Researching"]
        self.assertGreater(r, b + 40, "copper is red-orange")
        r, g, b = means["Queued"]
        self.assertGreater(b, r + 30, "blued steel is blue")
        r, g, b = means["Available"]
        self.assertGreater(g, r + 20, "verdigris is green")
        r, g, b = means["Researched"]
        self.assertGreater(r, b + 60, "gold is warm")
        self.assertLess(means["Locked"].mean(), means["Researched"].mean() - 30, "locked bronze is dull")

    def test_nothing_looks_silver(self):
        """Owner: no silver art. Every metal's rim keeps its colour: little of it is grey"""
        for state in STATE_NAMES:
            rim = _rim(read_ninepatch(self.out / f"TechPickerScreen/TechCard/{state}.9.png")[0])
            sat = rim.max(-1) - rim.min(-1)
            self.assertLess((sat < 18).mean(), 0.1, state)

    def test_a_ring_per_state_with_a_dark_centre(self):
        for state in STATE_NAMES:
            ring = Image.open(self.out / f"TechPickerScreen/TechRing/{state}.png")
            self.assertEqual((RING_SIZE, RING_SIZE), ring.size)
            centre = ring.getpixel((RING_SIZE // 2, RING_SIZE // 2))
            self.assertLess(max(abs(c - f) for c, f in zip(centre[:3], FIELD)), 12, f"{state} centre {centre}")
            self.assertEqual(0, ring.getpixel((2, 2))[3], "outside the ring is clear")

    def test_unlocks_sit_in_a_small_gold_ring(self):
        ring = Image.open(self.out / "TechPickerScreen/UnlockRing.png")
        self.assertEqual((UNLOCK_RING_SIZE, UNLOCK_RING_SIZE), ring.size)
        r, g, b = _rim(ring).mean(0)
        self.assertGreater(r, b + 60)


if __name__ == "__main__":
    unittest.main()

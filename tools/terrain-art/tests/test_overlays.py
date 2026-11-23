import unittest
from pathlib import Path

from PIL import Image

from terrainart.overlays import OVERLAY_SIZES, overlay_files

FANTASYHEX = Path(__file__).resolve().parents[3] / "android/Images.Tilesets/TileSets/FantasyHex"


def mean_colour(img):
    px = [p for p in img.getdata() if p[3] > 128]
    return [sum(p[i] for p in px) / len(px) for i in range(3)]


class OverlaysTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.files = overlay_files(FANTASYHEX)

    def test_overlay_names_and_sizes(self):
        self.assertEqual(len(self.files), 21)
        self.assertEqual(sorted(self.files), sorted(OVERLAY_SIZES))
        for name, img in self.files.items():
            self.assertEqual(img.size, OVERLAY_SIZES[name], name)
            ow, oh = Image.open(FANTASYHEX / f"{name}.png").size
            self.assertAlmostEqual(img.width / img.height, ow / oh, delta=0.02 * ow / oh, msg=name)

    def test_borders_are_white(self):
        for name, img in self.files.items():
            if name.startswith("Borders/"):
                for r, g, b, a in img.getdata():
                    if a > 0:
                        self.assertGreaterEqual(min(r, g, b), 240, name)

    def test_arrow_colours_kept(self):
        r, g, b = mean_colour(self.files["Arrows/UnitAttacked"])
        for got, want in zip((r, g, b), (255, 31, 0)):
            self.assertLessEqual(abs(got - want), 30)

    def test_highlight_matches_original_solid_disc(self):
        # the original is a solid white disc; the game tints it and sets its alpha in code
        r, g, b = mean_colour(self.files["Highlight"])
        self.assertGreater(min(r, g, b), 240)

    def test_no_top_border(self):
        self.assertNotIn("TopBorder", self.files)

    def test_overlays_not_empty(self):
        for name, img in self.files.items():
            self.assertIsNotNone(img.getchannel("A").getbbox(), name)


if __name__ == "__main__":
    unittest.main()

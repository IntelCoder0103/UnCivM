import tempfile
import unittest
from pathlib import Path

from PIL import Image, ImageDraw

from unitart.place import CANVAS, place_sprite, write_sprite_layers

GREY = (90, 90, 90, 255)
BLUE = (0x2F, 0x5D, 0xD8, 255)
GOLD = (0xF2, 0xC1, 0x4E, 255)


def rect(w, h, color=GREY):
    return Image.new("RGBA", (w, h), color)


def bbox(img):
    return img.getchannel("A").getbbox()


class PlaceTest(unittest.TestCase):
    def test_place_military_right_edge_and_feet(self):
        out = place_sprite(rect(30, 60), "person", "military")
        self.assertEqual(out.size, (384, 336))  # 2x, so units stay clean at the 4x map zoom
        l, t, r, b = bbox(out)
        self.assertAlmostEqual(r, 376, delta=1)
        self.assertAlmostEqual(b, 252, delta=1)
        self.assertLessEqual(b - t, round(0.62 * 336) + 1)

    def test_place_civilian_left_edge(self):
        l, t, r, b = bbox(place_sprite(rect(30, 60), "person", "civilian"))
        self.assertAlmostEqual(l, 8, delta=1)
        self.assertAlmostEqual(b, 252, delta=1)

    def test_place_respects_width_limit(self):
        l, t, r, b = bbox(place_sprite(rect(200, 20), "vehicle", "military"))
        self.assertLessEqual(r - l, round(0.61 * 384) + 1)

    def test_place_rejects_air(self):
        with self.assertRaises(ValueError):
            place_sprite(rect(30, 30), "air", "military")

    def test_civilian_and_military_do_not_overlap(self):
        mil = place_sprite(rect(30, 60), "person", "military").getchannel("A")
        civ = place_sprite(rect(30, 60), "person", "civilian").getchannel("A")
        overlap = [1 for a, b in zip(mil.getdata(), civ.getdata()) if a > 0 and b > 0]
        self.assertEqual(overlap, [])


class WriteLayersTest(unittest.TestCase):
    def test_write_layers_empty_inner_when_only_blue(self):
        img = rect(30, 60)
        ImageDraw.Draw(img).rectangle((5, 5, 20, 30), fill=BLUE)
        with tempfile.TemporaryDirectory() as d:
            paths = write_sprite_layers(place_sprite(img, "person", "military"), Path(d), "X")
            self.assertEqual(sorted(p.name for p in paths), ["X-1.png", "X-2.png", "X.png"])
            self.assertIsNone(bbox(Image.open(Path(d) / "X-1.png")))
            self.assertIsNotNone(bbox(Image.open(Path(d) / "X-2.png")))

    def test_write_layers_no_masks_without_team_colour(self):
        with tempfile.TemporaryDirectory() as d:
            paths = write_sprite_layers(place_sprite(rect(30, 60), "person", "military"), Path(d), "X")
            self.assertEqual([p.name for p in paths], ["X.png"])

    def test_write_layers_inner_only(self):
        img = rect(30, 60)
        ImageDraw.Draw(img).rectangle((5, 5, 20, 30), fill=GOLD)
        with tempfile.TemporaryDirectory() as d:
            paths = write_sprite_layers(place_sprite(img, "person", "military"), Path(d), "X")
            self.assertEqual(sorted(p.name for p in paths), ["X-1.png", "X.png"])


if __name__ == "__main__":
    unittest.main()

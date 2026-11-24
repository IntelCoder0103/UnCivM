import colorsys
import unittest

from PIL import Image, ImageDraw

from unitart.portrait import PORTRAIT_SIZE, make_background, make_portrait


class PortraitTest(unittest.TestCase):
    def test_make_portrait_size_margin_neutral(self):
        img = Image.new("RGBA", (300, 400), (0, 0, 0, 0))
        d = ImageDraw.Draw(img)
        d.rectangle((0, 0, 299, 399), fill=(110, 90, 70, 255))
        d.rectangle((50, 50, 250, 200), fill=(0x2F, 0x5D, 0xD8, 255))
        out = make_portrait(img)
        self.assertEqual(out.size, (PORTRAIT_SIZE, PORTRAIT_SIZE))
        l, t, r, b = out.getchannel("A").getbbox()
        self.assertGreaterEqual(min(l, t), 10)
        self.assertLessEqual(max(r, b), 150)
        for px in out.getdata():
            if px[3] < 128:
                continue
            h, s, v = colorsys.rgb_to_hsv(px[0] / 255, px[1] / 255, px[2] / 255)
            self.assertFalse(205 <= h * 360 <= 250 and s > 0.35, px)

    def test_make_portrait_centred(self):
        out = make_portrait(Image.new("RGBA", (100, 50), (120, 120, 120, 255)))
        l, t, r, b = out.getchannel("A").getbbox()
        self.assertAlmostEqual((l + r) / 2, 80, delta=1)
        self.assertAlmostEqual((t + b) / 2, 80, delta=1)

    def test_make_background_is_a_framed_cream_disc(self):
        # UnitPortraits/Background makes the game draw portraits at full size inside our own frame
        bg = make_background()
        self.assertEqual(bg.size, (PORTRAIT_SIZE, PORTRAIT_SIZE))
        self.assertEqual(bg.getpixel((0, 0))[3], 0)  # outside the disc
        self.assertEqual(bg.getpixel((PORTRAIT_SIZE - 1, PORTRAIT_SIZE - 1))[3], 0)
        r, g, b, a = bg.getpixel((80, 80))
        self.assertEqual(a, 255)
        self.assertTrue(r > g > b and r > 230, (r, g, b))  # cream
        r, g, b, a = bg.getpixel((80, 1))
        self.assertGreater(a, 200)
        self.assertLess(max(r, g, b), 90)  # dark outer rim


if __name__ == "__main__":
    unittest.main()

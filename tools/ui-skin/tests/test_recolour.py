import unittest

from PIL import Image

from skinart.recolour import dim


class RecolourTest(unittest.TestCase):
    def test_dim_is_darker_and_greyer(self):
        img = Image.new("RGBA", (2, 2), (200, 60, 40, 255))
        r, g, b, a = dim(img).getpixel((0, 0))
        self.assertLess(max(r, g, b), 200)
        self.assertLess(max(r, g, b) - min(r, g, b), 160)
        self.assertEqual(255, a)


if __name__ == "__main__":
    unittest.main()

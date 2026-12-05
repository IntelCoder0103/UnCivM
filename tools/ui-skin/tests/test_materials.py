import unittest

from PIL import Image, ImageDraw

from skinart.materials import cut_sheet

MAGENTA = (255, 0, 255, 255)
BOXES = {"a": (40, 40, 200, 100), "b": (300, 40, 120, 120), "c": (40, 220, 160, 80)}


def sheet(shapes, size=(500, 360)):
    img = Image.new("RGBA", size, MAGENTA)
    d = ImageDraw.Draw(img)
    for box, colour in shapes:
        d.rectangle(box, fill=colour)
    return img


class MaterialsTest(unittest.TestCase):
    def test_cut_finds_shifted_pieces(self):
        img = sheet([((70, 60, 250, 150), (20, 40, 80, 255)),     # a, shifted 30 px right
                     ((320, 70, 430, 170), (200, 170, 80, 255)),   # b, shifted
                     ((50, 230, 190, 290), (90, 90, 90, 255))])    # c
        r = cut_sheet(img, BOXES)
        self.assertEqual({"a", "b", "c"}, set(r.pieces))
        self.assertEqual((20, 40, 80, 255), r.pieces["a"].getpixel((10, 10)))
        self.assertEqual((181, 91), r.pieces["a"].size)
        self.assertEqual([], r.missing)
        self.assertEqual([], r.stray)

    def test_magenta_becomes_transparent(self):
        img = sheet([((40, 40, 240, 140), (20, 40, 80, 255))])
        img.putpixel((40, 40), MAGENTA)  # a corner pixel inside the bounding box but magenta
        piece = cut_sheet(img, {"a": BOXES["a"]}).pieces["a"]
        self.assertEqual(0, piece.getpixel((0, 0))[3])
        self.assertEqual(255, piece.getpixel((50, 50))[3])

    def test_cut_reports_missing_and_stray(self):
        img = sheet([((40, 40, 240, 140), (20, 40, 80, 255)),
                     ((260, 300, 280, 320), (200, 200, 200, 255))])  # a blob in a gap, no box
        r = cut_sheet(img, BOXES)
        self.assertIn("b", r.missing)
        self.assertIn("c", r.missing)
        self.assertEqual(1, len(r.stray))

    def test_two_blobs_in_one_box_merge(self):
        img = sheet([((300, 40, 340, 80), (200, 170, 80, 255)), ((380, 120, 410, 150), (250, 250, 250, 255))])
        r = cut_sheet(img, {"b": BOXES["b"]})
        self.assertEqual((111, 111), r.pieces["b"].size)

    def test_shadow_over_magenta_becomes_dark_and_see_through(self):
        """A soft shadow painted over the magenta background must not stay purple"""
        from skinart.materials import key_out
        img = Image.new("RGBA", (3, 1))
        img.putpixel((0, 0), (128, 0, 128, 255))   # half-strength black shadow over magenta
        img.putpixel((1, 0), (178, 58, 48, 255))   # crimson stays as it is
        img.putpixel((2, 0), (242, 207, 106, 255)) # gold stays as it is
        a = key_out(img)
        r, g, b, alpha = a[0, 0]
        self.assertAlmostEqual(128, alpha, delta=12)
        self.assertLess(max(r, g, b), 40)
        self.assertEqual((178, 58, 48, 255), tuple(round(v) for v in a[0, 1]))
        self.assertEqual((242, 207, 106, 255), tuple(round(v) for v in a[0, 2]))

    def test_specks_are_ignored(self):
        img = sheet([((40, 40, 240, 140), (20, 40, 80, 255))])
        img.putpixel((450, 330), (0, 0, 0, 255))  # one stray pixel of noise
        r = cut_sheet(img, {"a": BOXES["a"]})
        self.assertEqual([], r.stray)


if __name__ == "__main__":
    unittest.main()

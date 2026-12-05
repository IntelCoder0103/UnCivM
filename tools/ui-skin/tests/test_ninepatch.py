import tempfile
import unittest
from pathlib import Path

from PIL import Image

from skinart.ninepatch import read_ninepatch, write_ninepatch


class NinePatchTest(unittest.TestCase):
    def test_roundtrip_markers(self):
        img = Image.new("RGBA", (60, 40), (120, 80, 40, 255))
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "a" / "b.9.png"
            write_ninepatch(img, (12, 8, 14, 6), (20, 10, 22, 9), path)
            out, stretch, pad = read_ninepatch(path)
            self.assertEqual((12, 8, 14, 6), stretch)
            self.assertEqual((20, 10, 22, 9), pad)
            self.assertEqual(img.size, out.size)
            self.assertEqual(img.getpixel((30, 20)), out.getpixel((30, 20)))

    def test_one_black_run_per_edge(self):
        img = Image.new("RGBA", (30, 30), (0, 0, 0, 255))  # black art must not be mistaken for markers
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "c.9.png"
            write_ninepatch(img, (5, 6, 7, 8), (9, 4, 3, 2), path)
            full = Image.open(path).convert("RGBA")
            w, h = full.size
            for name, line in (("top", [full.getpixel((x, 0)) for x in range(1, w - 1)]),
                               ("left", [full.getpixel((0, y)) for y in range(1, h - 1)]),
                               ("bottom", [full.getpixel((x, h - 1)) for x in range(1, w - 1)]),
                               ("right", [full.getpixel((w - 1, y)) for y in range(1, h - 1)])):
                marks = [p[3] > 0 for p in line]
                runs = sum(1 for i, m in enumerate(marks) if m and (i == 0 or not marks[i - 1]))
                self.assertEqual(1, runs, name)
            for corner in ((0, 0), (w - 1, 0), (0, h - 1), (w - 1, h - 1)):
                self.assertEqual(0, full.getpixel(corner)[3])

    def test_rejects_margins_that_leave_no_stretch(self):
        img = Image.new("RGBA", (20, 20))
        with tempfile.TemporaryDirectory() as d, self.assertRaises(ValueError):
            write_ninepatch(img, (10, 2, 10, 2), (0, 0, 0, 0), Path(d) / "x.9.png")


if __name__ == "__main__":
    unittest.main()

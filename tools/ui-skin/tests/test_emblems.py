import json
import tempfile
import unittest
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

from skinart import emblems


def _sheet():
    """A stand-in for a Codex sheet: twelve coloured discs on magenta, each in its grid cell"""
    sheet = Image.new("RGB", emblems.SHEET, (255, 0, 255))
    d = ImageDraw.Draw(sheet)
    for i, (x, y, w, h) in enumerate(emblems.GRID):
        s = min(w, h) - 20
        cx, cy = x + w // 2, y + h // 2
        d.ellipse((cx - s // 2, cy - s // 2, cx + s // 2, cy + s // 2), fill=(20 * i, 120, 60))
    return sheet


class EmblemsTest(unittest.TestCase):
    def test_sheet_order_is_the_major_nations_then_city_states(self):
        names = emblems.sheet_names()
        self.assertEqual(36, len(names))
        self.assertEqual("Babylon", names[0])
        self.assertNotIn("Spectator", names)
        self.assertEqual("CityState", names[-1])

    def test_cut_gives_round_square_emblems_in_sheet_order(self):
        names = [f"N{i}" for i in range(12)]
        pieces = emblems.cut(_sheet(), names)
        self.assertEqual(names, list(pieces))
        for i, name in enumerate(names):
            a = np.asarray(pieces[name])
            self.assertEqual((emblems.EMBLEM_SIZE, emblems.EMBLEM_SIZE, 4), a.shape)
            self.assertEqual(0, a[0, 0, 3])                       # round: the corners clear
            c = emblems.EMBLEM_SIZE // 2
            self.assertEqual(255, a[c, c, 3])
            self.assertEqual(20 * i, a[c, c, 0])                  # each disc lands on its own name
            self.assertGreater(a[c, 2, 3], 200)                   # the disc fills the square

    def test_install_writes_portraits_and_marks_them_full_colour(self):
        with tempfile.TemporaryDirectory() as tmp:
            out, listing = Path(tmp) / "NationPortraits", Path(tmp) / "FullColourIcons.json"
            listing.write_text(json.dumps(["Other/Icon"]))
            pieces = emblems.cut(_sheet(), ["Babylon", "Greece"] + [f"N{i}" for i in range(9)] + ["CityState"])
            emblems.install(pieces, out, listing)
            self.assertTrue((out / "Babylon.png").exists())
            self.assertFalse((out / "CityState.png").exists())   # city states keep their own look
            listed = json.loads(listing.read_text())
            self.assertIn("NationPortraits/Babylon", listed)
            self.assertIn("Other/Icon", listed)
            self.assertNotIn("NationPortraits/CityState", listed)


if __name__ == "__main__":
    unittest.main()

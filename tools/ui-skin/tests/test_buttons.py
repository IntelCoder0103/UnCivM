import tempfile
import unittest
from pathlib import Path

from PIL import Image

from skinart.buttons import BUTTON_KINDS, BUTTON_STATES, button_boxes, build_button_prompt, draw_button_template
from skinart.concept import SHEET_SIZE


class ButtonSheetTest(unittest.TestCase):
    """Owner: 'add some more button kinds.. like gold, silver, bronze, steel, etc to row 15 design'"""

    def test_kinds_and_states(self):
        for kind in ("gold", "silver", "bronze", "steel"):
            self.assertIn(kind, BUTTON_KINDS)
        self.assertEqual(["normal", "hover", "pressed", "disabled"], BUTTON_STATES)

    def test_one_box_per_kind_and_state_inside_sheet_without_overlap(self):
        boxes = button_boxes()
        self.assertEqual(len(BUTTON_KINDS) * len(BUTTON_STATES), len(boxes))
        W, H = SHEET_SIZE
        items = list(boxes.items())
        for name, (x, y, w, h) in items:
            self.assertTrue(x >= 24 and y >= 24 and x + w <= W - 24 and y + h <= H - 24, name)
        for i, (a, (ax, ay, aw, ah)) in enumerate(items):
            for b, (bx, by, bw, bh) in items[i + 1:]:
                self.assertTrue(ax + aw + 20 <= bx or bx + bw + 20 <= ax or ay + ah + 20 <= by or by + bh + 20 <= ay, (a, b))

    def test_prompt_names_every_kind_keeps_the_style_and_no_text(self):
        p = build_button_prompt("x.png")
        for kind in BUTTON_KINDS:
            self.assertIn(kind, p)
        low = p.lower()
        self.assertIn("chamfered", low)
        self.assertIn("no text", low)
        self.assertIn("#ff00ff", low)
        self.assertNotIn("civilization", low)

    def test_template_has_grey_boxes_on_magenta(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "t.png"
            draw_button_template(path)
            img = Image.open(path).convert("RGB")
            x, y, w, h = next(iter(button_boxes().values()))
            self.assertEqual((190, 190, 190), img.getpixel((x + w // 2, y + h // 2)))
            self.assertEqual((255, 0, 255), img.getpixel((3, 3)))


if __name__ == "__main__":
    unittest.main()

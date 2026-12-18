import json
import tempfile
import unittest
from pathlib import Path

import numpy as np
from PIL import Image

import cli
from skinart import realistic
from skinart.frames import compose, frame_margins
from skinart.ninepatch import read_ninepatch
from skinart.slots import INK, NINE_PATCH_SCALE

from tests.test_fantasy import _contrast


class RealisticSkinTest(unittest.TestCase):
    """Owner 2026-12-18: "can you add realistic ui-skin, and redraw this main menu skin first?", then picked mock-up H
    (white gold, leaf-and-vine filigree, curling scroll ends, dark labels): "this looks great". The skin is Modern
    with its own main menu: its config names Modern as its base and it ships only what it redraws"""

    def test_built_on_modern(self):
        c = realistic.config()
        self.assertEqual("Modern", c["baseSkin"])
        self.assertEqual(set(realistic.SLOTS), set(c["skinVariants"]))

    def test_main_menu_wears_white_gold_with_dark_labels(self):
        recipe = realistic.SLOTS["MainMenuScreen/MenuButton"]
        self.assertEqual("whole_whitegold", recipe.kind)
        self.assertTrue(recipe.frame)
        self.assertEqual(INK, recipe.text)
        self.assertEqual(INK, recipe.icon)
        self.assertTrue(realistic.config()["skinVariants"]["MainMenuScreen/MenuButton"]["frame"])

    def test_one_whole_picture_scaled_to_the_button(self):
        """Owner: "we don't need stretch - as all buttons have same ratio": no repeated band and nothing fixed, the
        game scales the whole painted button (its centre ornaments too); its shape is the painting's own"""
        recipe = realistic.SLOTS["MainMenuScreen/MenuButton"]
        self.assertNotIn("band", realistic.config()["skinVariants"]["MainMenuScreen/MenuButton"])
        self.assertEqual((0, 0, 0, 0), frame_margins(recipe.kind))
        painted = compose(recipe.kind)
        w, h = recipe.min_size
        self.assertAlmostEqual(painted.width / painted.height, w / h, delta=0.03)

    def test_labels_read_on_the_white_gold(self):
        recipe = realistic.SLOTS["MainMenuScreen/MenuButton"]
        a = np.asarray(compose(recipe.kind), float)
        h, w = a.shape[:2]
        face = a[h * 2 // 5:h * 3 // 5, w // 3:w * 2 // 3, :3].reshape(-1, 3)
        worst = min(_contrast(INK, px) for px in face[::7])
        self.assertGreaterEqual(worst, 4.5)

    def test_the_label_keeps_clear_of_the_curled_ends_and_the_rims(self):
        recipe = realistic.SLOTS["MainMenuScreen/MenuButton"]
        art_w, art_h = (round(v / NINE_PATCH_SCALE) for v in recipe.min_size)
        left, top, right, bottom = recipe.pad
        self.assertGreaterEqual(left, realistic.END_SHARE * art_w)
        self.assertGreaterEqual(right, realistic.END_SHARE * art_w)
        self.assertGreaterEqual(top, realistic.FACE_ROWS[0] * art_h)
        self.assertGreaterEqual(bottom, (1 - realistic.FACE_ROWS[1]) * art_h)

    def test_the_label_sits_on_the_middle_of_the_face(self):
        """Owner asked "is vertical align of label correct?": it sat 3 px low, centred on art row 137 while the face's
        middle is row 131. The face is the long light run down a column away from the centre ornaments"""
        recipe = realistic.SLOTS["MainMenuScreen/MenuButton"]
        art_w, art_h = (round(v / NINE_PATCH_SCALE) for v in recipe.min_size)
        a = np.asarray(compose(recipe.kind, (art_w, art_h)).convert("RGB"), float).mean(axis=2)
        for share in (0.3, 0.4, 0.6, 0.7):
            light = np.flatnonzero(a[:, round(art_w * share)] > 165)
            runs = np.split(light, np.flatnonzero(np.diff(light) > 1) + 1)
            face = max(runs, key=len)
            face_middle = (face[0] + face[-1]) / 2
            _, top, _, bottom = recipe.pad
            self.assertAlmostEqual(face_middle, (top + art_h - bottom) / 2, delta=2, msg=f"column at {share}")

    def test_no_pink_left_from_the_key(self):
        """Owner: "can you remove some pinky pixels remained from main menu button?": Codex painted the plate on magenta;
        rose rings stayed round the holes in the curls, on the outer edge and in the top ornament. White gold is warm:
        no visible pixel may lean pink or red (hue from 280 round to 12 degrees)"""
        recipe = realistic.SLOTS["MainMenuScreen/MenuButton"]
        a = np.asarray(compose(recipe.kind).convert("RGBA"), float)
        rgb, alpha = a[..., :3], a[..., 3]
        hsv = np.asarray(Image.fromarray(rgb.astype(np.uint8)).convert("HSV"), float)
        hue, sat, value = hsv[..., 0] * 360 / 255, hsv[..., 1] / 255, hsv[..., 2]
        # near-black pixels (7, 6, 6) have no colour an eye can see, only rounding
        pink = (alpha > 40) & (value > 30) & (sat > 0.10) & ((hue >= 280) | (hue < 12))
        self.assertEqual(0, int(pink.sum()), f"pink pixels at {np.argwhere(pink)[:5].tolist()}")

    def test_build_writes_only_its_own_pieces_and_config(self):
        with tempfile.TemporaryDirectory() as d:
            out = Path(d)
            files = realistic.build(out / "Skins/Realistic", out / "Realistic.json")
            names = sorted(str(p.relative_to(out / "Skins/Realistic")) for p in files if p.suffix == ".png")
            self.assertEqual(["MainMenuScreen/MenuButton.9.png"], names)
            self.assertEqual("Modern", json.loads((out / "Realistic.json").read_text())["baseSkin"])
            img, stretch, pad = read_ninepatch(out / "Skins/Realistic/MainMenuScreen/MenuButton.9.png")
            self.assertEqual((0, 0, 0, 0), tuple(stretch))   # no fixed margins: the whole picture scales
            self.assertEqual(realistic.SLOTS["MainMenuScreen/MenuButton"].pad, tuple(pad))

    def test_the_cli_builds_it_into_the_game(self):
        self.assertEqual(cli.REPO / "android/Images.Skin/Skins/Realistic", realistic.skin_dir(cli.REPO))
        self.assertEqual(cli.REPO / "android/assets/jsons/Skins/Realistic.json", realistic.config_path(cli.REPO))


if __name__ == "__main__":
    unittest.main()

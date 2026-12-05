import tempfile
import unittest
from pathlib import Path

from PIL import Image

from skinart.concept import CONCEPT_STYLES, PIECES, SHEET_SIZE, build_sheet_prompt, draw_template

MAGENTA = (255, 0, 255)


class ConceptTest(unittest.TestCase):
    def test_boxes_fit_and_do_not_overlap(self):
        W, H = SHEET_SIZE
        boxes = list(PIECES.items())
        for name, (x, y, w, h) in boxes:
            self.assertTrue(x >= 24 and y >= 24 and x + w <= W - 24 and y + h <= H - 24, name)
        for i, (a, (ax, ay, aw, ah)) in enumerate(boxes):
            for b, (bx, by, bw, bh) in boxes[i + 1:]:
                apart = ax + aw + 24 <= bx or bx + bw + 24 <= ax or ay + ah + 24 <= by or by + bh + 24 <= ay
                self.assertTrue(apart, f"{a} and {b} closer than 24 px")

    def test_template_is_magenta_with_grey_boxes(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "t.png"
            draw_template(path)
            img = Image.open(path).convert("RGB")
            self.assertEqual(SHEET_SIZE, img.size)
            for name, (x, y, w, h) in PIECES.items():
                r, g, b = img.getpixel((x + w // 2, y + h // 2))
                self.assertTrue(r == g == b and 150 <= r <= 230, name)
            self.assertEqual(MAGENTA, img.getpixel((5, 5)))

    def test_prompt_lists_every_piece_and_rules(self):
        for style in CONCEPT_STYLES:
            p = build_sheet_prompt(style, "x.png")
            self.assertIn("x.png", p)
            self.assertIn("#FF00FF", p)
            self.assertIn("no text", p.lower())
            self.assertIn("do not imitate", p.lower())
            self.assertGreaterEqual(p.count("\n- "), len(PIECES))

    def test_prompt_never_names_a_commercial_game(self):
        for style in CONCEPT_STYLES:
            p = build_sheet_prompt(style, "x.png").lower()
            for word in ("civilization", "civ ", "firaxis", "sid meier"):
                self.assertNotIn(word, p)

    def test_goldnavy_swaps_navy_and_gold(self):
        """Owner: 'can we swap navy enamel and gold?' - gold enamel faces, deep navy rims, navy symbols"""
        lines = build_sheet_prompt("goldnavy", "x.png").splitlines()
        window = next(l for l in lines if "large window panel" in l)
        face, rim = window.split(":", 1)[1].split(" centre,")
        self.assertIn("gold", face)
        self.assertNotIn("navy", face)
        self.assertIn("navy", rim)
        icon = next(l for l in lines if "crossed swords" in l)
        self.assertIn("navy symbol", icon)

    def test_brown_is_shades_of_brown_not_wood(self):
        """Owner: 'i wanna see in style of shades of browns' - smooth browns, not the dropped wood-grain kit"""
        p = build_sheet_prompt("brown", "x.png")
        self.assertGreaterEqual(p.lower().count("brown"), 3)
        style_line = next(l for l in p.splitlines() if l.startswith("Style:"))
        self.assertNotIn("wood grain", style_line.split("no ")[0].lower())
        self.assertIn("no wood grain", p.lower())

    def test_clay_sepia_sand_styles(self):
        """Owner: 'something more like clay or sepia or sand'"""
        lines = build_sheet_prompt("sand", "x.png").splitlines()
        window = next(l for l in lines if "large window panel" in l)
        button = next(l for l in lines if "wide button, normal state" in l)
        self.assertIn("sand", window.split(" centre,")[0])
        self.assertIn("sepia", window.split(" centre,")[1])
        self.assertIn("clay", button)
        window = next(l for l in build_sheet_prompt("sepia", "x.png").splitlines() if "large window panel" in l)
        self.assertIn("sepia", window.split(" centre,")[0])
        self.assertIn("sand", window.split(" centre,")[1])

    def test_bronze_uses_the_two_reference_browns(self):
        """Owner pointed at two colours of the reference bar: khaki-bronze (#7B6746) and dark red-brown (#4A2F21)"""
        p = build_sheet_prompt("bronze", "x.png")
        window = next(l for l in p.splitlines() if "large window panel" in l)
        self.assertIn("#4A2F21", window.split(" centre,")[0])
        self.assertIn("#7B6746", window.split(" centre,")[1])

    def test_bronzewide_has_wide_matte_khaki_frames(self):
        p = build_sheet_prompt("bronzewide", "x.png")
        window = next(l for l in p.splitlines() if "large window panel" in l)
        self.assertIn("#4A2F21", window.split(" centre,")[0])
        self.assertIn("wide", window.split(" centre,")[1])
        self.assertIn("matte", window.split(" centre,")[1])

    def test_khaki_reverses_the_two_browns(self):
        """Owner: 'revert those two colors' - khaki-bronze faces inside wide dark red-brown frames"""
        window = next(l for l in build_sheet_prompt("khaki", "x.png").splitlines() if "large window panel" in l)
        face, rim = window.split(":", 1)[1].split(" centre,")
        self.assertIn("#7B6746", face)
        self.assertIn("#4A2F21", rim)
        self.assertIn("wide", rim)

    def test_multicolour_styles_give_each_colour_a_role(self):
        """Owner: 'just single color can't make UI looks modern', 'especially header, and dialog'"""
        for style in ("mixdark", "mixlight"):
            lines = build_sheet_prompt(style, "x.png").splitlines()
            line = lambda key: next(l for l in lines if key in l)
            self.assertIn("sapphire", line("a round icon button: "))
            self.assertIn("gold", line("the same tab, selected"))
            self.assertIn("teal-navy", line("wide button, normal state"))
            self.assertIn("yellow", line("a coin"))
            self.assertIn("green", line("a wheat sheaf"))
            self.assertIn("blue", line("a science flask"))
        dark = build_sheet_prompt("mixdark", "x.png").splitlines()
        light = build_sheet_prompt("mixlight", "x.png").splitlines()
        window = lambda ls: next(l for l in ls if "large window panel" in l)
        header = lambda ls: next(l for l in ls if "header band" in l)
        self.assertIn("teal-navy", window(dark).split(" centre,")[0])
        self.assertIn("khaki", header(dark))
        self.assertIn("khaki", window(light).split(" centre,")[0])
        self.assertIn("teal-navy", header(light))

    def test_sand_with_strong_colours(self):
        """Owner: 'i like background of sand & clay version, but buttons and others colors, still not enough'"""
        expect = {"sandcool": ("teal", "sapphire", "emerald"), "sandwarm": ("clay red", "teal", "gold-orange")}
        for style, (header_c, button_c, main_c) in expect.items():
            lines = build_sheet_prompt(style, "x.png").splitlines()
            line = lambda key: next(l for l in lines if key in l)
            self.assertIn("sand", line("large window panel").split(" centre,")[0])
            self.assertIn(header_c, line("header band"))
            self.assertIn(button_c, line("wide button, normal state"))
            self.assertIn(main_c, line("for the main action"))
            self.assertIn("gold", line("the same tab, selected"))
            self.assertIn("yellow", line("a coin"))

    def test_sandmix_is_mixlight_on_sand(self):
        """Owner: 'go with khaki-panel version, just keep background color i said' (sand), and 'do both'"""
        mix = build_sheet_prompt("mixlight", "x.png").splitlines()
        sand = build_sheet_prompt("sandmix", "x.png").splitlines()
        window = lambda ls: next(l for l in ls if "large window panel" in l).split(" centre,")[0]
        self.assertIn("sand", window(sand))
        self.assertIn("khaki", window(mix))
        for key in ("header band", "wide button, normal state", "for the main action", "a round icon button: ",
                    "the same tab, selected", "a coin"):
            pick = lambda ls: next(l for l in ls if key in l)
            self.assertEqual(pick(mix), pick(sand), key)

    def test_sandbrown_sand_dark_brown_textured_header(self):
        """Owner: 'use this sand and dark brown color (instead of sand & clay)', 'add some textures on the header'"""
        lines = build_sheet_prompt("sandbrown", "x.png").splitlines()
        line = lambda key: next(l for l in lines if key in l)
        self.assertIn("sand", line("large window panel").split(" centre,")[0])
        self.assertIn("dark brown", line("wide button, normal state"))
        self.assertNotIn("clay", line("wide button, normal state"))
        header = line("header band")
        self.assertIn("texture", header)
        self.assertIn("repeats", header)  # tiled in game, so the pattern must repeat left to right
        self.assertIn("light sand", line("the same tab, selected"))

    def test_sandgame_keeps_colours_and_looks_like_a_game(self):
        """Owner: 'design is too simple ... looks like web page, rather than game' - keep row 13's colours"""
        self.assertIn("topbar", PIECES)
        self.assertIn("close", PIECES)
        lines = build_sheet_prompt("sandgame", "x.png").splitlines()
        line = lambda key: next(l for l in lines if key in l)
        self.assertIn("sand", line("large window panel").split(" centre,")[0])
        self.assertIn("dark brown", line("wide button, normal state"))
        self.assertIn("3D", line("wide button, normal state"))
        self.assertIn("light sand", line("a tab:"))
        self.assertIn("dark brown", line("the same tab, selected"))
        self.assertIn("light sand", line("top bar"))
        self.assertIn("close button", line("close button"))
        self.assertIn("game", build_sheet_prompt("sandgame", "x.png").lower())
        self.assertNotIn("texture", line("top bar").lower().replace("no texture", ""))

    def test_sandmetal_is_sharp_and_metal(self):
        """Owner: 'i'd like it feel sthing sharp and metal' - keep row 14's colours"""
        p = build_sheet_prompt("sandmetal", "x.png")
        lines = p.splitlines()
        line = lambda key: next(l for l in lines if key in l)
        self.assertIn("sand", line("large window panel").split(" centre,")[0])
        for key in ("large window panel", "wide button, normal state", "top bar"):
            self.assertIn("chamfer", line(key).lower(), key)
            self.assertIn("metal", line(key).lower(), key)
        self.assertNotIn("rounded corners", line("wide button, normal state").replace("no rounded corners", ""))
        self.assertIn("light sand", line("a tab:"))
        self.assertIn("calm", p)

    def test_unknown_style_rejected(self):
        with self.assertRaises(ValueError):
            build_sheet_prompt("nope", "x.png")


if __name__ == "__main__":
    unittest.main()

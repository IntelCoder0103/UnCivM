import unittest
from pathlib import Path

from PIL import Image, ImageDraw

from skinart.icons import (record_full_colour, ICON_STYLES, SAMPLE, EXCLUDED, load_copies, FOLDERS, ORDER, REPO, SHEET_SIZE, IconSpec, build_icon_prompt, cut_icons,
                           draw_icon_template, fit_like, load_batches, role_ok, sheet_boxes)


def disc(size, box, colour):
    img = Image.new("RGBA", size, (0, 0, 0, 0))
    ImageDraw.Draw(img).ellipse(box, fill=colour)
    return img


BATCH = [IconSpec("StatIcons", "Food", "colour"), IconSpec("UnitActionIcons", "Fortify", "white"),
         IconSpec("OtherIcons", "Turn right", "white")]


class IconsTest(unittest.TestCase):
    def test_icon_keeps_original_canvas(self):
        original = disc((100, 100), (20, 30, 80, 70), (255, 255, 255, 255))
        new = disc((300, 260), (10, 10, 290, 250), (200, 200, 200, 255))
        out = fit_like(original, new)
        self.assertEqual((100, 100), out.size)
        ox0, oy0, ox1, oy1 = original.getbbox()
        x0, y0, x1, y1 = out.getbbox()
        self.assertTrue(x0 >= ox0 - 1 and y0 >= oy0 - 1 and x1 <= ox1 + 1 and y1 <= oy1 + 1, out.getbbox())
        self.assertAlmostEqual((x0 + x1) / 2, (ox0 + ox1) / 2, delta=1.5)
        self.assertAlmostEqual((y0 + y1) / 2, (oy0 + oy1) / 2, delta=1.5)
        self.assertTrue(x1 - x0 >= ox1 - ox0 - 2 or y1 - y0 >= oy1 - oy0 - 2, "content should fill the box one way")

    def test_white_role_icons_near_greyscale(self):
        original = disc((100, 100), (10, 10, 90, 90), (255, 255, 255, 255))
        self.assertTrue(role_ok(disc((100, 100), (10, 10, 90, 90), (232, 226, 218, 255)), "white", original))
        self.assertFalse(role_ok(disc((100, 100), (10, 10, 90, 90), (230, 180, 60, 255)), "white", original))

    def test_stat_icon_hue_kept(self):
        green = disc((100, 100), (10, 10, 90, 90), (40, 170, 60, 255))
        self.assertTrue(role_ok(disc((100, 100), (10, 10, 90, 90), (60, 190, 40, 255)), "colour", green))
        self.assertFalse(role_ok(disc((100, 100), (10, 10, 90, 90), (200, 40, 40, 255)), "colour", green))

    def test_batches_cover_all_listed_icons_once(self):
        batches = load_batches()
        listed = [(s.folder, s.name) for b in batches for s in b]
        self.assertEqual(len(listed), len(set(listed)), "an icon is listed twice")
        on_disk = {(f, p.stem) for f, d in FOLDERS.items() for p in (REPO / d).glob("*.png")}
        copies = load_copies()
        copied = {tuple(k.split("/", 1)) for k in copies}
        self.assertFalse(copied & set(listed), "a copy is also drawn")
        self.assertEqual(on_disk - EXCLUDED, set(listed) | copied)
        drawn = {f"{f}/{n}" for f, n in listed}
        self.assertTrue(all(src in drawn for src in copies.values()), "every copy's source is drawn")
        self.assertEqual("UnitActionIcons/Sleep", copies["OtherIcons/Sleep"])
        self.assertNotIn("NotificationIcons/FoundReligion", copies, "a different shape is drawn on its own")
        self.assertEqual("StatIcons/Food", copies["EmojiIcons/Food"], "text icons reuse the stat icon")
        self.assertIn(("EmojiIcons", "Turn"), set(listed))
        self.assertTrue(all(1 <= len(b) <= 16 for b in batches))
        self.assertEqual([s.key for s in SAMPLE], [s.key for s in batches[0]], "batch 0 is the style round's sample")
        folders = [ORDER.index(s.folder) for b in batches[1:10] for s in b]
        self.assertEqual(sorted(folders), folders, "then StatIcons, UnitActionIcons, NotificationIcons, OtherIcons")

    def test_roles_follow_todays_icons(self):
        roles = {(s.folder, s.name): s.role for b in load_batches() for s in b}
        self.assertEqual("colour", roles[("StatIcons", "Food")])
        self.assertEqual("white", roles[("UnitActionIcons", "Fortify")])

    def test_cut_names_each_icon_by_its_box(self):
        sheet = Image.new("RGB", SHEET_SIZE, (255, 0, 255))
        d = ImageDraw.Draw(sheet)
        boxes = sheet_boxes(len(BATCH))
        for x, y, w, h in boxes:
            d.ellipse((x + 40, y + 50, x + w - 40, y + h - 30), fill=(240, 240, 240))
        cut = cut_icons(sheet, BATCH)
        self.assertEqual({s.key for s in BATCH}, set(cut))
        self.assertTrue(all(img.mode == "RGBA" and img.getbbox() is not None for img in cut.values()))

    def test_cut_reports_an_empty_box(self):
        sheet = Image.new("RGB", SHEET_SIZE, (255, 0, 255))
        x, y, w, h = sheet_boxes(len(BATCH))[0]
        ImageDraw.Draw(sheet).ellipse((x + 40, y + 40, x + w - 40, y + h - 40), fill=(240, 240, 240))
        with self.assertRaises(ValueError) as e:
            cut_icons(sheet, BATCH)
        self.assertIn("Fortify", str(e.exception))

    def test_template_and_guide_share_the_grid(self):
        import tempfile
        with tempfile.TemporaryDirectory() as t:
            template, guide = Path(t) / "t.png", Path(t) / "g.png"
            draw_icon_template(BATCH, template, guide)
            ti, gi = Image.open(template).convert("RGB"), Image.open(guide).convert("RGB")
            self.assertEqual(SHEET_SIZE, ti.size)
            self.assertEqual(SHEET_SIZE, gi.size)
            self.assertEqual((255, 0, 255), ti.getpixel((3, 3)))
            for x, y, w, h in sheet_boxes(len(BATCH)):
                r, g, b = ti.getpixel((x + 3, y + 3))
                self.assertTrue(r == g == b, "template box is grey")
            x, y, w, h = sheet_boxes(len(BATCH))[0]
            self.assertTrue(any(gi.getpixel((x + i, y + j))[1] > 120 for i in range(0, w, 4) for j in range(0, h, 4)),
                            "guide shows today's green Food icon in its box")

    def test_prompt_lists_every_icon_and_rules(self):
        p = build_icon_prompt(BATCH, Path("style.png"))
        for words in ("Food", "Fortify", "Turn right"):
            self.assertIn(words, p)
        self.assertIn("#FF00FF", p)
        self.assertIn("no text", p.lower())
        self.assertIn("do not imitate", p.lower())
        self.assertIn("style.png", p)

    def test_style_prompts_design_new_symbols_for_mobile(self):
        kept_roles = [s for s in ICON_STYLES if "white" in ICON_STYLES[s]]  # round 1: today's colours and roles kept
        self.assertGreaterEqual(len(kept_roles), 3)
        for style in kept_roles:
            p = build_icon_prompt(BATCH, Path("style.png"), style=style)
            self.assertIn(ICON_STYLES[style]["look"], p)
            self.assertIn("new symbol", p.lower())
            self.assertIn("20 px", p)
            self.assertIn("green", p.split("StatIcons/Food")[1].split("\n")[0], "Food keeps its colour by name")
            self.assertIn("no colour", p.split("UnitActionIcons/Fortify")[1].split("\n")[0].lower())

    def test_free_prompt_designs_each_icon_in_its_own_colours(self):
        p = build_icon_prompt(BATCH, Path("style.png"), style="emblem", free=True)
        food = p.split("StatIcons/Food")[1].split("\n")[0]
        fortify = p.split("UnitActionIcons/Fortify")[1].split("\n")[0]
        self.assertNotIn("as today", food)
        self.assertNotIn("no colour", fortify.lower())
        self.assertIn("colours that suit", p)
        self.assertIn("20 px", p)

    def test_ancient_styles_use_their_own_metal_colours(self):
        for style in ("relief", "cloisonne", "patina"):
            p = build_icon_prompt(BATCH, Path("style.png"), style=style, free=True)
            self.assertIn(ICON_STYLES[style]["colours"], p)
            self.assertNotIn("rich and saturated", p)
            self.assertIn("20 px", p)

    def test_batches_match_the_approved_family(self):
        p = build_icon_prompt(BATCH, Path("style.png"), style="relief", free=True, family_ref="approved.png")
        self.assertIn("approved.png", p)
        self.assertIn("same family", p)
        self.assertIn(ICON_STYLES["relief"]["colours"], p)

    def test_full_colour_list_grows_sorted_without_duplicates(self):
        import json, tempfile
        with tempfile.TemporaryDirectory() as t:
            path = Path(t) / "FullColourIcons.json"
            record_full_colour(["StatIcons/Gold", "StatIcons/Food"], path)
            record_full_colour(["StatIcons/Food", "OtherIcons/Close"], path)
            self.assertEqual(["OtherIcons/Close", "StatIcons/Food", "StatIcons/Gold"], json.loads(path.read_text()))

    def test_every_drawn_icon_has_a_meaning(self):
        from skinart.icon_meanings import MEANINGS
        missing = [s.key for b in load_batches() for s in b if s.key not in MEANINGS]
        self.assertEqual([], missing)

    def test_sample_mixes_stat_and_white_icons(self):
        self.assertEqual(16, len(SAMPLE))
        roles = {s.role for s in SAMPLE}
        self.assertEqual({"white", "colour"}, roles)
        self.assertTrue(all(s.path.exists() for s in SAMPLE))

    def test_flat_copies_keep_todays_symbols_for_buttons(self):
        import tempfile
        from skinart.icons import FLAT_ROOT, flat_path, write_flat_copies
        self.assertEqual(REPO / "android/Images.Icons/FlatIcons/UnitActionIcons/Fortify.png",
                         flat_path(IconSpec("UnitActionIcons", "Fortify", "white")))
        self.assertEqual(REPO / "android/Images.Icons/FlatIcons", FLAT_ROOT)
        with tempfile.TemporaryDirectory() as t:
            originals, dest = Path(t) / "originals", Path(t) / "flat"
            for folder in ("OtherIcons", "EmojiIcons"):
                (originals / folder).mkdir(parents=True)
                disc((20, 20), (2, 2, 18, 18), (255, 255, 255, 255)).save(originals / folder / "Close.png")
            written = write_flat_copies(originals, dest)
            self.assertEqual(["OtherIcons/Close"], written)
            self.assertTrue((dest / "OtherIcons/Close.png").exists())
            self.assertFalse((dest / "EmojiIcons").exists(), "text icons are never on buttons")

    def test_dark_symbols_become_white_for_the_dark_disc(self):
        import tempfile
        from skinart.icons import write_flat_copies
        with tempfile.TemporaryDirectory() as t:
            originals, dest = Path(t) / "originals", Path(t) / "flat"
            (originals / "UnitActionIcons").mkdir(parents=True)
            (originals / "OtherIcons").mkdir(parents=True)
            disc((20, 20), (2, 2, 18, 18), (30, 30, 30, 200)).save(originals / "UnitActionIcons/Sleep.png")
            disc((20, 20), (2, 2, 18, 18), (40, 170, 60, 255)).save(originals / "OtherIcons/Green.png")
            write_flat_copies(originals, dest)
            sleep = Image.open(dest / "UnitActionIcons/Sleep.png").convert("RGBA")
            self.assertEqual((255, 255, 255, 200), sleep.getpixel((10, 10)), "dark glyph made white, alpha kept")
            self.assertEqual((0, 0, 0, 0)[3], sleep.getpixel((0, 0))[3])
            green = Image.open(dest / "OtherIcons/Green.png").convert("RGBA")
            self.assertEqual((40, 170, 60, 255), green.getpixel((10, 10)), "a coloured symbol is kept")

    def test_grown_icons_fill_more_of_their_canvas(self):
        # owner, 2026-12-05: Automate and ForwardArrow looked small; a wide arrow in today's tall triangle box shrank
        from skinart.icons import GROW, fit_icon
        tall = disc((50, 50), (8, 0, 42, 50), (255, 255, 255, 255))
        wide = disc((120, 100), (0, 0, 120, 100), (200, 200, 200, 255))
        plain = fit_icon("OtherIcons/Something", tall, wide).getbbox()
        self.assertAlmostEqual(tall.getbbox()[2] - tall.getbbox()[0], plain[2] - plain[0], delta=1)  # today's box
        grown = fit_icon("OtherIcons/ForwardArrow", tall, wide)
        x0, y0, x1, y1 = grown.getbbox()
        self.assertEqual((50, 50), grown.size)
        self.assertGreaterEqual(x1 - x0, 44)
        self.assertIn("UnitActionIcons/Automate", GROW)

    def test_coloured_dark_symbols_keep_their_colours(self):
        # review, 2026-12-05: Fire, Puppet, WLTKD... are dark on average but coloured; only black glyphs turn white
        import tempfile
        from skinart.icons import write_flat_copies
        with tempfile.TemporaryDirectory() as t:
            originals, dest = Path(t) / "originals", Path(t) / "flat"
            (originals / "OtherIcons").mkdir(parents=True)
            fire = Image.new("RGBA", (20, 20), (10, 10, 10, 255))
            ImageDraw.Draw(fire).rectangle((0, 0, 19, 7), fill=(200, 30, 20, 255))
            fire.save(originals / "OtherIcons/Fire.png")
            write_flat_copies(originals, dest)
            self.assertEqual((200, 30, 20, 255), Image.open(dest / "OtherIcons/Fire.png").convert("RGBA").getpixel((5, 2)))

    def test_missing_original_of_a_redrawn_icon_stops_the_tool(self):
        # review, 2026-12-05: on a fresh checkout work/ is empty and today's file already holds the metal art
        import tempfile, json
        import skinart.icons as icons
        with tempfile.TemporaryDirectory() as t:
            listed = Path(t) / "FullColourIcons.json"
            listed.write_text(json.dumps(["StatIcons/Food"]))
            old = icons.ORIGINALS, icons.FULL_COLOUR_JSON
            icons.ORIGINALS, icons.FULL_COLOUR_JSON = Path(t) / "none", listed
            try:
                with self.assertRaises(FileNotFoundError) as e:
                    IconSpec("StatIcons", "Food", "colour").original()
                self.assertIn("already redrawn", str(e.exception))
                self.assertIsNotNone(IconSpec("StatIcons", "Gold", "colour").original())  # not redrawn: today's file
            finally:
                icons.ORIGINALS, icons.FULL_COLOUR_JSON = old


if __name__ == "__main__":
    unittest.main()

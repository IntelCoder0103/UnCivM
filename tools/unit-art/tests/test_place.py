import tempfile
import unittest
from pathlib import Path

from PIL import Image, ImageDraw

from unitart.place import CANVAS, REALISTIC_GROW, REALISTIC_KIND_SIZE, REALISTIC_SIZE, place_sprite, realistic_size, write_sprite_layers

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


class RealisticSizeTest(unittest.TestCase):
    """Owner 2026-12-16 picked mock-up B: realistic units 1.3x today's size."""

    def test_realistic_units_are_1_3x(self):
        self.assertEqual(REALISTIC_SIZE, 1.3)
        l, t, r, b = bbox(place_sprite(rect(30, 60), "person", "military", REALISTIC_SIZE))
        self.assertAlmostEqual(b - t, round(0.62 * 336 * 1.3), delta=1)

    def test_bigger_units_keep_their_feet_and_grow_above_the_hex(self):
        out = place_sprite(rect(30, 60), "person", "military", REALISTIC_SIZE)
        l, t, r, b = bbox(out)
        self.assertEqual(out.width, 384)  # the game fits the picture to the hex by width
        self.assertAlmostEqual(out.height - b, 336 - 252, delta=1)  # feet as high above the bottom as today
        self.assertGreaterEqual(t, 0)
        self.assertAlmostEqual(r, 376, delta=1)

    def test_every_kind_gets_the_same_canvas_at_a_size(self):
        sizes = {place_sprite(rect(30, 60), kind, "military", REALISTIC_SIZE).size
                 for kind in ("person", "ship", "vehicle", "mounted")}
        self.assertEqual(len(sizes), 1)

    def test_todays_size_keeps_todays_canvas(self):
        self.assertEqual(place_sprite(rect(30, 60), "person", "military", 1.0).size, CANVAS)


class TallerRidersAndMachinesTest(unittest.TestCase):
    """Owner 2026-12-18: mounted units looked small next to men on foot -> picked +37%; machines too ("okay")."""

    def test_riders_and_machines_grow_37_percent(self):
        self.assertEqual(REALISTIC_GROW, {"mounted": 1.37, "vehicle": 1.37})

    def test_a_rider_stands_37_percent_taller(self):
        l, t, r, b = bbox(place_sprite(rect(30, 60), "mounted", "military", REALISTIC_SIZE, grow=1.37))
        self.assertAlmostEqual(b - t, round(0.52 * 336 * 1.3 * 1.37), delta=1)

    def test_growing_keeps_the_width_limit(self):
        l, t, r, b = bbox(place_sprite(rect(300, 20), "vehicle", "military", REALISTIC_SIZE, grow=1.37))
        self.assertAlmostEqual(r - l, round(0.61 * 384 * 1.3), delta=1)  # wide machines stay inside the hex

    def test_a_grown_unit_keeps_its_feet(self):
        out = place_sprite(rect(30, 60), "mounted", "military", REALISTIC_SIZE, grow=1.37)
        l, t, r, b = bbox(out)
        self.assertEqual(out.width, 384)
        self.assertAlmostEqual(out.height - b, 336 - 252, delta=1)
        self.assertGreaterEqual(t, 0)

    def test_not_growing_changes_nothing(self):
        before = place_sprite(rect(30, 60), "mounted", "military", REALISTIC_SIZE)
        self.assertEqual(before.tobytes(), place_sprite(rect(30, 60), "mounted", "military", REALISTIC_SIZE, grow=1.0).tobytes())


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


class ContactShadowTest(unittest.TestCase):
    """Owner 2026-12-18 picked look 2 (units hard to spot against trees): a soft shadow on the ground under each
    realistic unit, written as its own white layer that the game tints dark."""

    def setUp(self):
        from unitart.place import contact_shadow
        self.shadow = contact_shadow
        self.figure = Image.new("RGBA", (384, 355), (0, 0, 0, 0))
        ImageDraw.Draw(self.figure).rectangle((250, 120, 310, 270), fill=GREY)  # a figure, feet on row 270

    def test_the_shadow_lies_under_the_feet(self):
        a = self.shadow(self.figure).getchannel("A")
        l, t, r, b = a.getbbox()
        self.assertAlmostEqual((l + r) / 2, 280, delta=3)
        self.assertGreater(a.getpixel((280, 270)), 150)  # darkest at the feet
        self.assertEqual(a.getpixel((280, 200)), 0)  # nothing up the body
        self.assertLess(b, 300)

    def test_the_shadow_is_as_wide_as_the_footprint_and_flat(self):
        l, t, r, b = self.shadow(self.figure).getchannel("A").point(lambda v: 255 if v > 40 else 0).getbbox()
        self.assertGreater(r - l, 55)
        self.assertLess(r - l, 110)
        self.assertLess(b - t, (r - l) / 2)

    def test_the_shadow_is_white_so_the_game_can_tint_it(self):
        r, g, b, a = self.shadow(self.figure).getpixel((280, 270))
        self.assertEqual((r, g, b), (255, 255, 255))

    def test_an_empty_figure_has_no_shadow(self):
        empty = Image.new("RGBA", (384, 355), (0, 0, 0, 0))
        self.assertIsNone(self.shadow(empty).getchannel("A").getbbox())

    def test_layers_include_the_shadow_only_when_asked(self):
        with tempfile.TemporaryDirectory() as d:
            write_sprite_layers(self.figure, Path(d), "Alpha")
            self.assertFalse((Path(d) / "Alpha-shadow.png").exists())
            written = write_sprite_layers(self.figure, Path(d), "Beta", shadow=True)
            self.assertIn(Path(d) / "Beta-shadow.png", written)
            self.assertTrue((Path(d) / "Beta-shadow.png").exists())


class SmallerPeopleOnFootTest(unittest.TestCase):
    """Owner 2026-12-18: "humans much bigger than other units like riders and cannon compared to city ... make human
    unit bit smaller, keep machine and horse rider same" -> picked 85% (a rider then stands ~1.35x a man)."""

    def test_only_people_on_foot_are_85_percent(self):
        self.assertEqual(REALISTIC_KIND_SIZE, {"person": 0.85})
        self.assertAlmostEqual(realistic_size("person"), REALISTIC_SIZE * 0.85)
        for kind in ("mounted", "vehicle", "ship"):
            self.assertEqual(realistic_size(kind), REALISTIC_SIZE)

    def test_a_man_on_foot_stands_85_percent_as_tall(self):
        l, t, r, b = bbox(place_sprite(rect(30, 60), "person", "military", realistic_size("person")))
        self.assertAlmostEqual(b - t, round(0.62 * 336 * 1.3 * 0.85), delta=1)

    def test_a_smaller_man_keeps_his_feet_and_the_width(self):
        out = place_sprite(rect(30, 60), "person", "military", realistic_size("person"))
        l, t, r, b = bbox(out)
        self.assertEqual(out.width, 384)  # the game fits the picture to the hex by width: same scale as the riders
        self.assertAlmostEqual(out.height - b, 336 - 252, delta=1)

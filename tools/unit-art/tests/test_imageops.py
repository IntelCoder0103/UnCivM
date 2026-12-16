import colorsys
import unittest

from PIL import Image, ImageDraw

from unitart.imageops import SheetLayoutError, cut_layers, key_magenta, mask_fraction, recolour_neutral, split_units

MAGENTA = (255, 0, 255, 255)


def _hsv(px):
    r, g, b = px[:3]
    h, s, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
    return h * 360, s, v


class KeyMagentaTest(unittest.TestCase):
    def test_key_magenta_background_transparent(self):
        img = Image.new("RGBA", (40, 40), MAGENTA)
        ImageDraw.Draw(img).rectangle((15, 15, 24, 24), fill=(128, 128, 128, 255))
        out = key_magenta(img)
        self.assertEqual(out.getpixel((0, 0))[3], 0)
        self.assertEqual(out.getpixel((39, 39))[3], 0)
        self.assertEqual(out.getpixel((20, 20))[3], 255)

    def test_key_magenta_leaves_no_pink_fringe(self):
        big = Image.new("RGBA", (160, 160), MAGENTA)
        ImageDraw.Draw(big).ellipse((30, 30, 130, 130), fill=(120, 120, 120, 255))
        out = key_magenta(big.resize((40, 40), Image.LANCZOS))
        for r, g, b, a in out.getdata():
            if a > 0:
                self.assertLessEqual(min(r, b) - g, 60, (r, g, b, a))


    def test_key_magenta_keeps_purple_inside_objects(self):
        # purple grapes or an indigo pot inside an object are not background and must stay opaque
        img = Image.new("RGBA", (80, 80), MAGENTA)
        d = ImageDraw.Draw(img)
        d.rectangle((10, 10, 69, 69), fill=(110, 110, 110, 255))
        d.rectangle((30, 30, 49, 49), fill=(128, 0, 128, 255))
        out = key_magenta(img)
        self.assertEqual(out.getpixel((40, 40)), (128, 0, 128, 255))
        self.assertEqual(out.getpixel((2, 2))[3], 0)


    def test_key_magenta_clears_enclosed_background_holes(self):
        # a gap of background fully enclosed by the object (between leaves and grapes) is still background
        img = Image.new("RGBA", (80, 80), MAGENTA)
        d = ImageDraw.Draw(img)
        d.rectangle((10, 10, 69, 69), fill=(110, 110, 110, 255))
        d.rectangle((30, 30, 37, 37), fill=(252, 4, 250, 255))   # enclosed, near-pure magenta hole
        d.rectangle((45, 45, 52, 52), fill=(128, 0, 128, 255))   # enclosed purple paint: must stay
        out = key_magenta(img)
        self.assertEqual(out.getpixel((33, 33))[3], 0)
        self.assertEqual(out.getpixel((48, 48)), (128, 0, 128, 255))

    def test_key_magenta_clears_shaded_enclosed_holes(self):
        # realistic sheets shade the background in a gap (catapult frame, ship rigging, 2026-12-15): still background
        img = Image.new("RGBA", (80, 80), MAGENTA)
        d = ImageDraw.Draw(img)
        d.rectangle((10, 10, 69, 69), fill=(110, 110, 110, 255))
        d.rectangle((30, 30, 37, 37), fill=(190, 10, 165, 255))   # enclosed, shaded magenta hole
        d.rectangle((45, 45, 52, 52), fill=(128, 0, 128, 255))    # enclosed purple paint: must stay
        out = key_magenta(img)
        self.assertEqual(out.getpixel((33, 33))[3], 0)
        self.assertEqual(out.getpixel((48, 48)), (128, 0, 128, 255))

    def test_key_magenta_despills_pink_glow_next_to_a_gap(self):
        # realistic Catapult 2026-12-15: blurred magenta glow (~211,106,151) on a rope beside a gap, never pure enough
        img = Image.new("RGBA", (80, 80), MAGENTA)
        d = ImageDraw.Draw(img)
        d.rectangle((10, 10, 69, 69), fill=(140, 100, 60, 255))     # wood
        d.rectangle((30, 30, 37, 37), fill=(252, 4, 250, 255))      # the gap
        d.rectangle((38, 30, 40, 37), fill=(211, 106, 151, 255))    # pink glow just right of it
        d.rectangle((50, 50, 57, 57), fill=(128, 0, 128, 255))      # purple paint far from any gap: stays
        out = key_magenta(img)
        r, g, b, a = out.getpixel((39, 33))
        self.assertGreaterEqual(a, 128)  # kept as rope, only edge-softened
        self.assertLessEqual(min(r, b) - g, 15)
        self.assertEqual(out.getpixel((53, 53)), (128, 0, 128, 255))

    def test_key_magenta_despills_faint_rose_on_a_soft_outer_edge(self):
        # realistic hills 2026-12-15: an edge fading into the magenta leaves a dusty rose rim (~112,64,80)
        img = Image.new("RGBA", (80, 80), MAGENTA)
        d = ImageDraw.Draw(img)
        d.rectangle((10, 10, 69, 69), fill=(118, 112, 70, 255))   # earth
        d.rectangle((10, 10, 13, 69), fill=(112, 64, 80, 255))    # rose rim along the outer edge
        d.rectangle((66, 10, 69, 69), fill=(240, 96, 144, 255))   # sand blended with magenta: red far above blue
        d.rectangle((40, 40, 47, 47), fill=(150, 60, 40, 255))    # red-brown rock inside (blue below green): stays
        out = key_magenta(img)
        r, g, b, a = out.getpixel((12, 40))
        self.assertGreaterEqual(a, 128)
        self.assertLessEqual(min(r, b) - g, 4)
        r, g, b, a = out.getpixel((68, 40))
        self.assertLessEqual(min(r, b) - g, 4)
        self.assertEqual(out.getpixel((43, 43)), (150, 60, 40, 255))

    def test_key_magenta_clears_the_dark_edge_of_an_enclosed_hole(self):
        # the gap's own shadowed edge (~120,20,80) is background too when it touches the gap's pure magenta
        img = Image.new("RGBA", (80, 80), MAGENTA)
        d = ImageDraw.Draw(img)
        d.rectangle((10, 10, 69, 69), fill=(110, 110, 110, 255))
        d.rectangle((26, 26, 41, 41), fill=(120, 20, 80, 255))    # shaded edge of the hole, 4 px wide
        d.rectangle((30, 30, 37, 37), fill=(252, 4, 250, 255))    # the hole's pure magenta
        d.rectangle((50, 50, 57, 57), fill=(120, 20, 80, 255))    # same colour as paint, touching no hole: stays
        out = key_magenta(img)
        self.assertEqual(out.getpixel((27, 27))[3], 0)
        self.assertEqual(out.getpixel((33, 33))[3], 0)
        self.assertEqual(out.getpixel((53, 53)), (120, 20, 80, 255))


class SplitUnitsTest(unittest.TestCase):
    def _sheet(self, boxes):
        img = Image.new("RGBA", (400, 100), (0, 0, 0, 0))
        d = ImageDraw.Draw(img)
        for box in boxes:
            d.rectangle(box, fill=(90, 90, 90, 255))
        return img

    def test_split_units_four_columns(self):
        sheet = self._sheet([(30 + 100 * i, 20, 69 + 100 * i, 79) for i in range(4)])
        units = split_units(sheet)
        self.assertEqual(len(units), 4)
        for u in units:
            self.assertAlmostEqual(u.width, 40, delta=1)
            self.assertAlmostEqual(u.height, 60, delta=1)

    def test_split_units_handles_off_centre_units(self):
        # generated sheets do not centre units in equal quarters: split at the empty gaps instead
        sheet = self._sheet([(10, 20, 49, 79), (90, 20, 189, 79), (230, 20, 269, 79), (330, 20, 389, 79)])
        self.assertEqual([u.width for u in split_units(sheet)], [40, 100, 40, 60])

    def test_split_units_separates_units_overlapping_in_x(self):
        # an arrow reaching over the next unit's ram: x-ranges overlap, shapes do not touch
        sheet = self._sheet([(10, 20, 49, 79), (90, 20, 189, 40), (170, 50, 249, 79), (300, 20, 359, 79)])
        self.assertEqual([u.size for u in split_units(sheet)], [(40, 60), (100, 21), (80, 30), (60, 60)])

    def test_split_units_keeps_small_detached_piece_with_nearest_unit(self):
        boxes = [(10, 20, 49, 79), (110, 20, 149, 79), (153, 40, 156, 43),  # a 4x4 arrow tip next to unit 2
                 (210, 20, 249, 79), (310, 20, 349, 79)]
        units = split_units(self._sheet(boxes))
        self.assertEqual(len(units), 4)
        self.assertEqual(units[1].width, 47)

    def test_split_units_drops_far_away_specks(self):
        # a 1-pixel generator speck far below a unit must not stretch that unit's box
        sheet = self._sheet([(10, 10, 49, 49), (110, 10, 149, 49), (210, 10, 249, 49), (310, 10, 349, 49)])
        sheet.putpixel((120, 99), (90, 90, 90, 255))
        self.assertEqual([u.size for u in split_units(sheet)], [(40, 40)] * 4)

    def test_split_units_groups_a_unit_made_of_separate_pieces(self):
        # a camp = tent + campfire: two large shapes close together, far from the next object
        boxes = [(10, 20, 49, 79), (110, 20, 139, 79), (146, 40, 169, 79), (230, 20, 269, 79), (330, 20, 369, 79)]
        units = split_units(self._sheet(boxes))
        self.assertEqual(len(units), 4)
        self.assertEqual(units[1].width, 60)

    def test_split_units_rejects_touching_columns(self):
        boxes = [(30, 20, 69, 79), (130, 20, 230, 79), (330, 20, 369, 79)]  # 2nd box crosses into column 3
        with self.assertRaises(SheetLayoutError):
            split_units(self._sheet(boxes))

    def test_split_units_rejects_empty_column(self):
        with self.assertRaises(SheetLayoutError):
            split_units(self._sheet([(30, 20, 69, 79), (130, 20, 169, 79), (230, 20, 269, 79)]))


class LayersTest(unittest.TestCase):
    def _blocks(self):
        img = Image.new("RGBA", (40, 10), (0, 0, 0, 0))
        d = ImageDraw.Draw(img)
        d.rectangle((0, 0, 9, 9), fill=(0x2F, 0x5D, 0xD8, 255))   # team blue
        d.rectangle((10, 0, 19, 9), fill=(0xF2, 0xC1, 0x4E, 255))  # team gold
        d.rectangle((20, 0, 29, 9), fill=(0xE8, 0xB4, 0x8A, 255))  # skin
        d.rectangle((30, 0, 39, 9), fill=(0xB0, 0x7A, 0x3A, 255))  # bronze
        return img

    def test_cut_layers_routes_team_colours(self):
        base, inner, outer = cut_layers(self._blocks())
        a = lambda img, x: img.getpixel((x, 5))[3]
        self.assertEqual([a(outer, x) for x in (5, 15, 25, 35)], [255, 0, 0, 0])
        self.assertEqual([a(inner, x) for x in (5, 15, 25, 35)], [0, 255, 0, 0])
        self.assertEqual([a(base, x) for x in (5, 15, 25, 35)], [0, 0, 255, 255])

    def test_masks_are_greyscale(self):
        _, inner, outer = cut_layers(self._blocks())
        r, g, b, _ = outer.getpixel((5, 5))
        self.assertEqual(r, g)
        self.assertEqual(g, b)
        self.assertGreater(r, 200)

    def test_recolour_neutral_removes_team_blue(self):
        out = recolour_neutral(self._blocks())
        for px in out.getdata():
            if px[3] == 0:
                continue
            h, s, v = _hsv(px)
            self.assertFalse(205 <= h <= 250 and s > 0.35, px)

    def test_mask_fraction(self):
        img = self._blocks()
        _, _, outer = cut_layers(img)
        self.assertAlmostEqual(mask_fraction(outer, img), 0.25, places=2)


if __name__ == "__main__":
    unittest.main()

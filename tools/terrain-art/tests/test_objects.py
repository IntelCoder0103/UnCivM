import unittest

from PIL import Image

from terrainart.geometry import TALL, TILE
from terrainart.objects import PLACE, build_object_prompt, load_objects, padded, place_object

PHASE2 = ["ForestG", "ForestT", "Jungle", "Marsh", "HillG", "HillP", "HillD", "HillT", "HillS", "MountainPeak",
          "MountainPeak2", "Oasis", "Flood plains", "Ice", "Ice2", "Ice3", "Atoll", "Fallout"]


def square(n=300):
    return Image.new("RGBA", (n, n), (90, 120, 60, 255))


class ObjectsTest(unittest.TestCase):
    def test_objects_manifest_phase2(self):
        phase2 = [o for o in load_objects() if o["phase"] == 2]
        self.assertEqual([o["image"] for o in phase2], PHASE2)
        self.assertTrue(all(o["status"] in ("placeholder", "approved") for o in phase2))
        self.assertTrue(all(o["look"] for o in phase2))
        self.assertTrue(all(o["kind"] in PLACE for o in phase2))

    def test_build_object_prompt(self):
        items = [("FOREST", "trees"), ("JUNGLE", "palms"), ("HILL", "a hill"), ("MARSH", "reeds")]
        p = build_object_prompt(items, "sheet.png")
        positions = [p.index(label) for label, _ in items]
        self.assertEqual(positions, sorted(positions))
        self.assertIn("#FF00FF", p)
        self.assertIn("match the attached reference image's style", p)
        self.assertNotIn("#2F5DD8", p)
        self.assertIn("sheet.png", p)
        self.assertIn("NO black outlines", p)
        self.assertIn("NO base", p)
        with self.assertRaises(ValueError):
            build_object_prompt(items[:3], "sheet.png")

    def test_place_object_forest(self):
        out = place_object(Image.new("RGBA", (300, 200), (90, 120, 60, 255)), "forest")
        self.assertEqual(out.size, TILE)
        l, t, r, b = out.getchannel("A").getbbox()
        self.assertAlmostEqual(r - l, 0.80 * 192, delta=2)
        self.assertAlmostEqual(b, 0.86 * 168, delta=2)
        self.assertAlmostEqual((l + r) / 2, 96, delta=2)

    def test_too_tall_object_shrinks_to_keep_its_bottom(self):
        out = place_object(Image.new("RGBA", (100, 400), (90, 120, 60, 255)), "forest")
        l, t, r, b = out.getchannel("A").getbbox()
        self.assertAlmostEqual(b, 0.86 * 168, delta=2)
        self.assertGreaterEqual(t, 0)

    def test_resource_sits_left_of_centre(self):
        out = place_object(Image.new("RGBA", (300, 200), (90, 120, 60, 255)), "resource")
        l, t, r, b = out.getchannel("A").getbbox()
        self.assertAlmostEqual((l + r) / 2, 0.38 * 192, delta=2)
        self.assertAlmostEqual(r - l, 0.45 * 192, delta=2)

    def test_padded_fills_a_short_sheet_to_four(self):
        group = [{"image": "A"}, {"image": "B"}, {"image": "C"}]
        self.assertEqual([o["image"] for o in padded(group)], ["A", "B", "C", "A"])
        self.assertEqual(len(padded(group[:4])), 4)

    def test_objects_manifest_phase3_resources(self):
        phase3 = [o for o in load_objects() if o["phase"] == 3]
        self.assertEqual(len(phase3), 35)
        self.assertTrue(all(o["kind"] == "resource" and o["look"] for o in phase3))
        self.assertIn("Gold Ore", [o["image"] for o in phase3])

    def test_improvement_sits_right_of_centre(self):
        out = place_object(Image.new("RGBA", (300, 200), (90, 120, 60, 255)), "improvement")
        l, t, r, b = out.getchannel("A").getbbox()
        self.assertAlmostEqual((l + r) / 2, 0.62 * 192, delta=2)

    def test_city_uses_tall_canvas_and_rises_above_the_hex(self):
        out = place_object(Image.new("RGBA", (300, 300), (90, 120, 60, 255)), "city")
        self.assertEqual(out.size, TALL)
        l, t, r, b = out.getchannel("A").getbbox()
        self.assertLess(t, 24)  # rises above the hex, which starts at row 24

    def test_objects_manifest_phase4(self):
        phase4 = [o for o in load_objects() if o["phase"] == 4]
        names = [o["image"] for o in phase4]
        self.assertEqual(len(phase4), 46)
        for era in ("City center", "City center-Medieval era", "City center-Industrial era", "City center-Modern era"):
            self.assertIn(era, names)
        # every pillaged image directly follows its improvement, so both are drawn on the same sheet
        for i, n in enumerate(names):
            if n.endswith("-Pillaged"):
                self.assertEqual(names[i - 1], n[:-len("-Pillaged")])
                self.assertEqual(i % 2, 1)

    def test_objects_manifest_phase5_wonders(self):
        phase5 = [o for o in load_objects() if o["phase"] == 5]
        # 14, and since 2026-12-18 the G&K wonders King Solomon's Mines, Lake Victoria and Mount Kilimanjaro
        self.assertEqual(len(phase5), 17)
        self.assertTrue(all(o["kind"] == "wonder" and o["look"] for o in phase5))
        self.assertIn("Mount Fuji", [o["image"] for o in phase5])

    def test_mountain_peak_is_a_tall_object_without_ground(self):
        out = place_object(square(), "mountain")
        self.assertEqual(out.size, TALL)
        self.assertEqual(out.getpixel((1, 186))[3], 0)  # no ground in the hex corner: MountainGround is its own layer
        l, t, r, b = out.getchannel("A").getbbox()
        self.assertLess(t, 24)  # rises above the hex

if __name__ == "__main__":
    unittest.main()

import sys
import unittest
from pathlib import Path

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "unit-art"))

from terrainart import resources, sets, towns  # noqa: E402
from terrainart.objects import clean_cut, load_objects  # noqa: E402


class ResourcesTest(unittest.TestCase):
    """Owner 2026-12-17: "re-paint next part" - the 35 resources in the realistic look of the towns and units"""

    def test_every_resource_has_a_realistic_look(self):
        names = [o["image"] for o in load_objects() if o.get("kind") == "resource"]
        self.assertEqual(len(names), 35)
        self.assertEqual(sorted(resources.LOOKS), sorted(names))

    def test_resources_are_painted_like_the_towns_and_units(self):
        for name, extra in resources.realistic_fields().items():
            self.assertEqual(extra["reference-Realistic"], towns.UNIT_REFERENCE)
            self.assertIn("not a scale model", extra["style-Realistic"])
            look = extra["look-Realistic"]
            self.assertIn("real", look, name)
            self.assertIn("aerial photograph", look, name)
            self.assertIn("NO ground patch", look, name)       # stands on the map's own ground
            self.assertIn("shrunk to 50 px", look, name)       # a resource is small on the tile

    def test_the_prompt_avoids_magenta_things(self):
        for name, look in resources.LOOKS.items():
            for word in ("pink", "magenta", "purple"):
                self.assertNotIn(word, look, name)

    def test_resource_cuts_are_capped_like_the_units_but_keep_their_colour(self):
        sets.use("Realistic")
        try:
            arr = np.zeros((60, 60, 4), np.uint8)
            arr[10:50, 10:50] = (40, 200, 40, 255)                       # far too saturated green
            o = {"image": "Wine", "kind": "resource"}
            from unitart.imageops import REALISTIC_COLOUR, _hsv_arrays, _strength
            rgba, *_ = _hsv_arrays(clean_cut(Image.fromarray(arr, "RGBA"), o))
            self.assertLessEqual(_strength(rgba[..., :3], rgba[..., 3] > 200), REALISTIC_COLOUR + 0.01)
            grape = np.zeros((60, 60, 4), np.uint8)
            grape[10:50, 10:50] = (70, 40, 75, 255)                      # dark grape: must not be punched out
            out = np.asarray(clean_cut(Image.fromarray(grape, "RGBA"), o))
            self.assertEqual(out[10:50, 10:50, 3].min(), 255)
        finally:
            sets.use("Modern")

    def test_the_ten_repainted_resources(self):
        # owner 2026-12-17: "fix those 7 as well as jewlery (currently looks old and traditional, we can make it
        # modern but realistic), same as gems and gold"
        L = resources.LOOKS
        for name in ("Gems", "Gold Ore"):
            self.assertIn("modern", L[name], name)
            for old in ("rough", "outcrop", "wooden", "carved", "treasure"):
                self.assertNotIn(old, L[name], name)
        self.assertNotIn("tree", L["Incense"])          # read as any tree
        self.assertNotIn("bush", L["Silk"])             # read as any bush
        self.assertNotIn("sea", L["Whales"])            # brought its own patch of sea
        self.assertIn("pale", L["Furs"])                # brown pelts vanished on tundra
        self.assertIn("bright", L["Silver"])            # dark rock did not read as silver
        self.assertIn("fresh green", L["Sugar"])        # dry cane read as reeds

    def test_jewelry_is_the_old_chest_made_appealing(self):
        # owner 2026-12-17: "for jewelry can you just improve the box from old image? so it looks traditional,
        # realistic but looks appealing" (after trying a modern black box)
        look = resources.LOOKS["Jewelry"]
        for word in ("open", "traditional", "polished", "wood", "brass", "gold", "spill"):
            self.assertIn(word, look)
        for word in ("modern", "black", "lacquer"):
            self.assertNotIn(word, look)

    def test_gems_are_bright_like_real_rubies_and_emeralds(self):
        # owner 2026-12-17: "for gems, can you make it more brighter like real rubies or emeralds"
        look = resources.LOOKS["Gems"]
        for word in ("bright", "rubies", "emeralds", "sunlight"):
            self.assertIn(word, look)
        self.assertGreaterEqual(resources.COLOUR_CAP["Gems"], 0.9)    # the cut keeps the stones' colour
        sets.use("Realistic")
        try:
            arr = np.zeros((60, 60, 4), np.uint8)
            arr[10:30, 10:50] = (220, 20, 40, 255)                       # ruby red
            arr[30:50, 10:50] = (20, 200, 80, 255)                       # emerald green
            from unitart.imageops import _hsv_arrays, _strength
            before = _strength(arr[..., :3].astype(float), arr[..., 3] > 200)
            o = {"image": "Gems", "kind": "resource", "colour-cap-Realistic": resources.COLOUR_CAP["Gems"]}
            rgba, *_ = _hsv_arrays(clean_cut(Image.fromarray(arr, "RGBA"), o))
            self.assertGreater(_strength(rgba[..., :3], rgba[..., 3] > 200), before - 0.02)
        finally:
            sets.use("Modern")

    def test_silver_is_painted_like_the_gold(self):
        # owner 2026-12-17: "for Silver, can you make it same style as gold"
        look = resources.LOOKS["Silver"]
        for word in ("modern", "stack", "silver bars", "stamped", "nuggets"):
            self.assertIn(word, look)
        self.assertNotIn("rock", look)
        self.assertNotIn("gold", look)

    def test_spices_keep_more_colour(self):
        # the units' colour cap dulled the chillies and turmeric
        self.assertGreater(resources.COLOUR_CAP["Spices"], 0.45)
        fields = resources.realistic_fields()
        self.assertEqual(fields["Spices"]["colour-cap-Realistic"], resources.COLOUR_CAP["Spices"])
        self.assertNotIn("colour-cap-Realistic", fields["Cattle"])
        sets.use("Realistic")
        try:
            arr = np.zeros((60, 60, 4), np.uint8)
            arr[10:50, 10:50] = (200, 40, 20, 255)                       # chilli red
            from unitart.imageops import _hsv_arrays, _strength
            o = {"image": "Spices", "kind": "resource", "colour-cap-Realistic": resources.COLOUR_CAP["Spices"]}
            rgba, *_ = _hsv_arrays(clean_cut(Image.fromarray(arr, "RGBA"), o))
            self.assertGreater(_strength(rgba[..., :3], rgba[..., 3] > 200), 0.55)
        finally:
            sets.use("Modern")


if __name__ == "__main__":
    unittest.main()

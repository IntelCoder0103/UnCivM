import sys
import unittest
from pathlib import Path

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "unit-art"))

from terrainart import improvements, sets, towns  # noqa: E402
from terrainart.objects import clean_cut, load_objects  # noqa: E402


class ImprovementsTest(unittest.TestCase):
    """Owner 2026-12-18: "yeah let's draw these now" - the tile improvements and natural wonders in the realistic look"""

    def test_every_improvement_but_the_holy_site_has_a_realistic_look(self):
        listed = {o["image"] for o in load_objects() if o.get("kind") == "improvement"}
        wanted = listed - {"Holy site", "Holy site-Pillaged"}  # religion is off
        self.assertEqual(sorted(wanted), sorted(n for n in improvements.images() if n not in improvements.WONDERS))
        self.assertEqual(len(wanted), 37)

    def test_every_natural_wonder_of_the_rulesets_has_a_realistic_look(self):
        import re
        repo = Path(__file__).resolve().parents[3]
        text = (repo / "android/assets/jsons/Civ V - Gods & Kings/Terrains.json").read_text()
        wonders = [re.search(r'"name"\s*:\s*"([^"]+)"', b).group(1) for b in re.split(r"\n\t\{", text)
                   if '"NaturalWonder"' in b]
        self.assertEqual(sorted(wonders), sorted(improvements.WONDERS))

    def test_a_whole_place_and_its_wreck_share_a_sheet(self):
        batches = improvements.batches()
        for group in batches:
            self.assertLessEqual(len(group), 4)
            for name in group:
                if name.endswith("-Pillaged"):
                    self.assertIn(name[:-len("-Pillaged")], group)
        painted = [n for g in batches for n in g]
        self.assertEqual(sorted(painted), sorted(improvements.images()))
        self.assertFalse(any(set(g) & set(improvements.WONDERS) and set(g) - set(improvements.WONDERS)
                             for g in batches))  # wonders (tall canvas, phase 5) never share a sheet with improvements

    def test_a_pillaged_place_is_the_same_place_wrecked(self):
        look = improvements.look("Farm-Pillaged")
        self.assertIn(improvements.LOOKS["Farm"], look)
        self.assertIn("pillaged", look)

    def test_painted_like_the_resources_towns_and_units(self):
        for name, extra in improvements.realistic_fields().items():
            self.assertEqual(extra["reference-Realistic"], towns.UNIT_REFERENCE)
            self.assertIn("not a scale model", extra["style-Realistic"])
            look = extra["look-Realistic"]
            self.assertIn("real", look, name)
            self.assertIn("aerial photograph", look, name)
            self.assertIn("NOT a miniature", look, name)
        self.assertEqual(improvements.realistic_fields()["Uluru"]["edge-Realistic"], "dissolve-foot")
        self.assertNotIn("edge-Realistic", improvements.realistic_fields()["Farm"])

    def test_the_prompt_avoids_magenta_things_and_game_names(self):
        texts = list(improvements.LOOKS.values()) + list(improvements.PILLAGED.values()) + \
            list(improvements.WONDERS.values()) + [improvements.STYLE]
        for text in texts:
            for word in ("pink", "magenta", "purple", "civilization", "Civ "):
                self.assertNotIn(word, text)

    def test_green_fields_keep_more_colour(self):  # owner 2026-12-18 "also redraw polder"
        fields = improvements.realistic_fields()
        self.assertGreater(fields["Polder"]["colour-cap-Realistic"], 0.45)
        self.assertGreater(fields["Terrace farm"]["colour-cap-Realistic"], 0.45)
        self.assertNotIn("colour-cap-Realistic", fields["Farm"])
        self.assertIn("windmill large and clear", fields["Polder"]["look-Realistic"])

    def test_the_new_wonders_are_realistic_only(self):
        for entry in improvements.new_wonder_entries():
            self.assertEqual(entry["kind"], "wonder")
            self.assertEqual(entry["phase"], 5)
            self.assertNotEqual(entry["status"], "approved")  # Modern keeps falling back

    def test_improvement_and_wonder_cuts_are_as_calm_as_the_units(self):
        sets.use("Realistic")
        try:
            loud = Image.new("RGBA", (40, 40), (20, 200, 40, 255))  # a vivid green field
            for kind in ("improvement", "wonder"):
                out = np.asarray(clean_cut(loud, {"kind": kind, "image": "X"})).astype(int)
                sat = (out[..., :3].max(-1) - out[..., :3].min(-1)) / np.maximum(out[..., :3].max(-1), 1)
                self.assertLess(sat.max(), 0.85, kind)
        finally:
            sets.use("Modern")

    def test_wonder_cuts_lose_the_violet_left_by_the_key(self):
        # Krakatoa's water and Mount Fuji's foot came out with a blue-violet fringe: magenta half pulled out of the edge
        sets.use("Realistic")
        try:
            fringe = Image.new("RGBA", (40, 40), (91, 96, 126, 255))
            out = np.asarray(clean_cut(fringe, {"kind": "wonder", "image": "X"})).astype(int)[..., :3]
            self.assertLessEqual((out[..., 2] - out[..., :2].max(-1)).max(), 12)
            sea = Image.new("RGBA", (40, 40), (30, 70, 150, 255))  # deep blue water keeps its blue
            out = np.asarray(clean_cut(sea, {"kind": "wonder", "image": "X"})).astype(int)[..., :3]
            self.assertGreater((out[..., 2] - out[..., 1]).min(), 50)
        finally:
            sets.use("Modern")


if __name__ == "__main__":
    unittest.main()

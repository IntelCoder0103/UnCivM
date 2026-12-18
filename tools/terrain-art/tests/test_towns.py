import json
import tempfile
import unittest
from pathlib import Path

from PIL import Image

from terrainart import towns
from terrainart.tileset import write_config

# the regions the game's Nations.json give as "style" (NationTownStyleTest in the game's tests)
STYLES = ["Northern Europe", "Mediterranean", "Middle East", "East Asia", "South Asia", "Africa", "Americas",
          "Steppe and Woodland", "Pacific"]


def ALL():
    """every painting: towns, Industrial capitals, Modern towns and capitals"""
    return towns.town_objects() + towns.capital_objects() + towns.modern_objects()


class TownsTest(unittest.TestCase):
    """Owner 2026-12-16: one town look per region (9) for the Ancient and Medieval eras, 4 shared looks for the
    Industrial era; Modern again one per region, town and capital ("all modern cities looks same ... repaint it from
    real city scene so all looks unique"); towns are drawn 1.5x, above the ground"""

    def test_the_regions_are_the_games(self):
        self.assertEqual(towns.STYLES, STYLES)

    def test_towns_by_era(self):
        names = [o["image"] for o in towns.town_objects()]
        self.assertEqual(len(names), 22)
        for style in STYLES:
            self.assertIn(f"City center-{style}-Ancient era", names)
            self.assertIn(f"City center-{style}-Medieval era", names)
        for group in towns.GROUPS:
            self.assertIn(f"City center-{group}-Industrial era", names)
        self.assertFalse([n for n in names if "Modern" in n])                      # modern towns are their own phase

    def test_each_region_has_its_own_modern_town_and_capital_side_by_side(self):
        objs = towns.modern_objects()
        self.assertEqual([o["image"] for o in objs],
                         [n for s in STYLES for n in (f"City center-{s}-Modern era", f"City center-{s}-Modern era-Capital")])
        self.assertEqual({o["phase"] for o in objs}, {towns.MODERN_PHASE})
        self.assertEqual(len({towns.PHASE, towns.CAPITAL_PHASE, towns.MODERN_PHASE}), 3)
        self.assertEqual(len({o["look"] for o in objs}), 18)                      # every one described on its own
        for o in objs:
            self.assertIn("real", o["look"])                                        # from real city scenes of today

    def test_towns_are_realistic_cities_that_fade_into_the_ground(self):
        for o in ALL():
            self.assertEqual(o["kind"], "city")
            self.assertIn(o["phase"], (towns.PHASE, towns.CAPITAL_PHASE, towns.MODERN_PHASE))
            self.assertEqual(o["edge-Realistic"], "dissolve-foot")  # trees and towers stay whole
            look = o["look-Realistic"]
            self.assertIn("10 to 13 buildings", look)  # owner: fuller towns, no empty yards
            self.assertIn("largest", look)  # owner: larger main building
            self.assertIn("NO town wall", look)  # owner: "repaint without walls, and make it bit more natural"
            self.assertIn("thin out into the fields", look)
            self.assertIn("full leaf", look)
            self.assertIn("no building cut off", look)  # owner circled huts sliced by a straight edge (sheet 4)  # bare twigs against the magenta come out mauve (Africa sheet 2)
            self.assertIn("NO raised base", look)  # owner: "it does look no realistic" - they sat on model bases
            self.assertIn("aerial photograph", look)

    def test_towns_are_painted_like_the_realistic_units(self):
        """owner: "it does look no realistic ... compared to our unit style" - the units' film-still reference and words"""
        from terrainart.sets import REPO
        for o in ALL():
            self.assertEqual(o["reference-Realistic"], "tools/unit-art/reference/realistic.png")
            self.assertTrue((REPO / o["reference-Realistic"]).exists())
            self.assertIn("live-action", o["style-Realistic"])
            self.assertIn("historical film" if "Modern" not in o["image"] else "film set today", o["style-Realistic"])
            self.assertIn("not a scale model", o["style-Realistic"])

    def test_the_sheet_prompt_uses_the_towns_style_and_reference_line(self):
        from terrainart import sets
        from terrainart.objects import build_object_prompt
        sets.use("Realistic")
        try:
            o = towns.town_objects()[0]
            prompt = build_object_prompt([(o["label"], o["look-Realistic"])] * 4, "x.png",
                                         style=o["style-Realistic"], reference_line=o["reference-line-Realistic"])
            self.assertIn("live-action historical film", prompt)
            self.assertIn("film still", prompt)
            self.assertNotIn("trees, rocks, ground and water", prompt)
        finally:
            sets.use("Modern")

    def test_town_cuts_lose_their_pink_cast_like_the_preview(self):
        import numpy as np
        from PIL import Image
        from terrainart import sets
        from terrainart.objects import clean_cut
        sets.use("Realistic")
        try:
            arr = np.zeros((60, 60, 4), np.uint8)
            arr[10:50, 10:50] = (120, 100, 70, 255)                    # a solid town
            arr[28:32, 28:32] = (255, 40, 220, 255)                    # a hot pink gap inside it
            img = Image.fromarray(arr, "RGBA")
            town = np.asarray(clean_cut(img, {"kind": "city"}))
            self.assertEqual(int(town[30, 30, 3]), 0)                  # the key seen through a gap: see-through, no pink
            from terrainart.trees import unpink
            hill = np.asarray(clean_cut(img, {"kind": "small"}))
            self.assertTrue((hill == unpink(arr, clear=None)).all())                    # other objects: as before
        finally:
            sets.use("Modern")

    def test_town_colour_is_capped_like_the_units(self):
        # owner 2026-12-16: towns as calm as the realistic units (units' cap REALISTIC_COLOUR 0.45)
        import numpy as np
        from PIL import Image
        from terrainart import sets
        from terrainart.objects import clean_cut
        from unitart.imageops import REALISTIC_COLOUR, _hsv_arrays, _strength
        sets.use("Realistic")
        try:
            arr = np.zeros((60, 60, 4), np.uint8)
            arr[10:50, 10:50] = (60, 160, 40, 255)                     # strong leaf green
            town = clean_cut(Image.fromarray(arr, "RGBA"), {"kind": "city"})
            rgba, *_ = _hsv_arrays(town)
            self.assertLessEqual(_strength(rgba[..., :3], rgba[..., 3] > 200), REALISTIC_COLOUR + 0.01)
            calm = arr.copy()
            calm[10:50, 10:50] = (120, 110, 100, 255)                  # already calm: left alone
            self.assertTrue((np.asarray(clean_cut(Image.fromarray(calm, "RGBA"), {"kind": "city"})) == calm).all())
        finally:
            sets.use("Modern")

    def test_magenta_seen_through_a_town_becomes_see_through(self):
        # sheet 3: belfry arches showed the key colour, despilled to maroon
        import numpy as np
        from PIL import Image
        from terrainart import sets
        from terrainart.objects import clean_cut
        sets.use("Realistic")
        try:
            arr = np.zeros((60, 60, 4), np.uint8)
            arr[10:50, 10:50] = (150, 135, 110, 255)                   # stone
            arr[20:23, 20:23] = (80, 29, 61, 255)                      # shaded magenta through an arch
            arr[40:42, 40:42] = (230, 180, 200, 255)                   # a pale pink blossom
            arr[30:32, 30:32] = (211, 105, 125, 255)                   # rose: key mixed into a sunlit arch
            arr[12:15, 40:44] = (180, 90, 70, 255)                     # red roof tiles
            out = np.asarray(clean_cut(Image.fromarray(arr, "RGBA"), {"kind": "city"}))
            self.assertEqual(int(out[21, 21, 3]), 0)
            self.assertEqual(int(out[31, 31, 3]), 0)
            self.assertEqual(int(out[41, 41, 3]), 255)
            self.assertEqual(int(out[13, 42, 3]), 255)
        finally:
            sets.use("Modern")

    def test_towns_are_mostly_roofs_not_trees(self):
        # owner 2026-12-16: "why do we have so many trees in building, unlike realistic"
        import re
        for o in ALL():
            look = o["look-Realistic"]
            self.assertIn("at most one or two small trees", look, o["image"])
            words = re.findall(r"\b(trees?|palms?|orchards?|banyans?|baobabs?|oaks?|cypress(?:es)?|olives?|pines?|birch(?:es)?|acacias?|mangos?|maples?)\b", look)
            self.assertLessEqual(len(words), 4, (o["image"], words))

    def test_modern_towns_are_all_modern(self):
        # owner 2026-12-16: "currently asia and africa modern era doesn't looks modern"
        for o in ALL():
            if o["image"].endswith("Modern era") or o["image"].endswith("Modern era-Capital"):
                self.assertIn("no old or traditional houses", o["look"], o["image"])
                for old in ("pavilion", "awnings", "colourful mid-rise"):
                    self.assertNotIn(old, o["look"], o["image"])
                # owner 2026-12-16: "all modern cities looks same ... not realistic": no village words in the prompt
                for village in ("dirt lanes", "kitchen gardens", "thatch", "mud-brick", "wattle"):
                    self.assertNotIn(village, o["look-Realistic"] + o["style-Realistic"], o["image"])

    def test_modern_streets_do_not_end_at_a_cut_edge(self):
        # owner 2026-12-16 ("yeah fix if possible"): roads and a flyover ran into a round cut edge (Modern sheet 3)
        for o in towns.modern_objects():
            look = o["look-Realistic"]
            self.assertIn("no road, street or flyover cut off at the town's edge", look, o["image"])
            self.assertIn("dirt tracks that fade into the fields", look, o["image"])
            self.assertIn("not a round or circular patch", look, o["image"])

    def test_every_modern_town_has_a_main_building(self):
        # owner 2026-12-17 (circled Northern Europe and Mediterranean): "after images are poor than before images, cuz
        # there is no main building"
        for o in towns.modern_objects():
            self.assertIn("the landmark stands in the middle and dominates the town", o["look-Realistic"], o["image"])
        for style in ("Northern Europe", "Mediterranean"):
            for o in towns.modern_objects():
                if o["image"].startswith(f"City center-{style}-"):
                    self.assertTrue(o["look"].split(": ", 1)[1].startswith("a large"), o["image"])  # named first

    def test_the_americas_capital_is_no_white_domed_capitol(self):
        # owner 2026-12-17: "can you replace white-house into something else?"
        look = next(o["look"] for o in towns.modern_objects() if o["image"] == "City center-Americas-Modern era-Capital")
        for word in ("dome", "capitol", "white"):
            self.assertNotIn(word, look)
        self.assertIn("civic centre", look)
        # owner 2026-12-17: "it doesn't feel like big city espeically streets and other buildings" (office park look)
        for word in ("packed", "busy", "skyscrapers", "tallest"):
            self.assertIn(word, look)
        for word in ("parking garage", "low building"):
            self.assertNotIn(word, look)

    def test_capitals_for_the_industrial_and_modern_eras(self):
        # owner 2026-12-16: "let's just draw capital look for modern and industral era, skip other eras"
        caps = towns.capital_objects()
        self.assertEqual([o["image"] for o in caps], [f"City center-{g}-Industrial era-Capital" for g in towns.GROUPS])
        modern_caps = [o for o in towns.modern_objects() if o["image"].endswith("-Capital")]
        self.assertEqual(len(modern_caps), 9)
        for o in caps:
            self.assertEqual(o["phase"], towns.CAPITAL_PHASE)
        for o in caps + modern_caps:
            self.assertEqual(o["kind"], "city")
            look = o["look-Realistic"]
            self.assertIn("capital", o["look"])
            self.assertIn("about a third of the town's width", look)       # grander landmark than a town's quarter
            for rule in ("NO town wall", "at most one or two small trees", "no building cut off", "NO raised base"):
                self.assertIn(rule, look, o["image"])
            self.assertEqual(o["edge-Realistic"], "dissolve-foot")
            self.assertEqual(o["reference-Realistic"], towns.UNIT_REFERENCE)

    def test_no_town_describes_a_wall(self):
        import re
        for o in ALL():
            own = o["look"]  # the town's own description, before the shared no-wall words
            self.assertIsNone(re.search(r"\b(walls?|walled|palisade|rampart|gate|gatehouse|bastions?)\b", own), o["image"])

    def test_every_region_finds_every_era(self):
        painted = {o["image"]: Image.new("RGBA", (4, 4)) for o in ALL()}
        files = {**painted, **towns.town_copies(painted)}
        for style in STYLES:
            for era in ("Ancient era", "Medieval era", "Industrial era", "Modern era"):
                self.assertIn(f"City center-{style}-{era}", files)
            for era in ("Industrial era", "Modern era"):
                self.assertIn(f"City center-{style}-{era}-Capital", files)

    def test_only_the_industrial_era_shares_its_groups_town(self):
        painted = {o["image"]: Image.new("RGBA", (4, 4)) for o in ALL()}
        copies = towns.town_copies(painted)
        self.assertIs(copies["City center-South Asia-Industrial era"], painted["City center-Asia-Industrial era"])
        self.assertIs(copies["City center-Mediterranean-Industrial era"], painted["City center-Western-Industrial era"])
        self.assertIs(copies["City center-East Asia-Industrial era-Capital"],
                      painted["City center-Asia-Industrial era-Capital"])
        for style in STYLES:                                  # modern: never overwritten by a group's (Africa, Middle East)
            for name in (f"City center-{style}-Modern era", f"City center-{style}-Modern era-Capital"):
                self.assertNotIn(name, copies)

    def test_nations_without_a_region_get_plain_towns(self):
        painted = {o["image"]: Image.new("RGBA", (4, 4)) for o in ALL()}
        copies = towns.town_copies(painted)
        for name in ("City center", "City center-Medieval era", "City center-Industrial era", "City center-Modern era",
                     "City center-Industrial era-Capital", "City center-Modern era-Capital"):
            self.assertIn(name, copies)
        self.assertIs(copies["City center-Modern era"], painted["City center-Northern Europe-Modern era"])

    def test_no_copies_before_the_towns_are_approved(self):
        self.assertEqual(towns.town_copies({}), {})

    def test_realistic_config_draws_towns_above_the_ground_at_1_5(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "Realistic.json"
            write_config(path, fallback="Modern", city_scale=1.5)
            data = json.loads(path.read_text())
            self.assertEqual(data["drawnAboveTerrain"], ["City center"])
            self.assertEqual(data["tileScales"], {"City center": 1.5})

    def test_other_sets_keep_towns_in_their_hex(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "Modern.json"
            write_config(path)
            data = json.loads(path.read_text())
            self.assertNotIn("drawnAboveTerrain", data)
            self.assertNotIn("tileScales", data)

    def test_realistic_set_uses_1_5(self):
        from terrainart import sets
        self.assertEqual(sets.SETS["Realistic"].city_scale, 1.5)
        self.assertEqual(sets.SETS["Modern"].city_scale, 1.0)


if __name__ == "__main__":
    unittest.main()


class FadeBehindUnitsConfigTest(unittest.TestCase):
    """Owner 2026-12-18 (look 2): realistic trees and resources fade to 0.35 on a tile with a unit."""

    def test_realistic_config_fades_behind_units(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "Realistic.json"
            write_config(path, fallback="Modern", city_scale=1.5, fade_behind_units=0.35)
            self.assertEqual(json.loads(path.read_text())["fadeBehindUnits"], 0.35)

    def test_other_sets_fade_nothing(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "Modern.json"
            write_config(path)
            self.assertNotIn("fadeBehindUnits", json.loads(path.read_text()))

    def test_only_realistic_fades(self):
        from terrainart import sets
        self.assertEqual(sets.SETS["Realistic"].fade_behind_units, 0.35)
        self.assertEqual(sets.SETS["Modern"].fade_behind_units, 1.0)

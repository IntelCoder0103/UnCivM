import json
import tempfile
import unittest
from pathlib import Path

import numpy as np
from PIL import Image

import cli
from skinart import surface
from skinart.build import build, config
from skinart.frames import frame_margins
from skinart.ninepatch import read_ninepatch
from skinart.frames import TOP_BARS
from skinart.slots import TOP_BAR, CITY_EDGES_IMAGE, CITY_PAPER_IMAGE, NINE_PATCH_SCALE, COLOUR_SLOTS, GOLD_TEXT, INK, LIGHT, PLAIN_IMAGES, SKIN_NAME, SLOTS

MINIMAL = Path(__file__).resolve().parents[3] / "android/Images.Skin/Skins/Minimal"

# The state slots the engine reads (SkinWidgetStyles.kt); the art must use exactly these names
ENGINE_STATE_SLOTS = [
    *(f"General/Button{kind}{state}" for kind in ("", "Positive", "Negative", "Gold", "Silver", "Steel", "DarkBronze")
      for state in ("", "Hover", "Pressed", "Disabled")),
    "General/CheckBox", "General/CheckBoxChecked", "General/CheckBoxDisabled", "General/CheckBoxCheckedDisabled",
    "General/SelectBox", "General/SelectBoxHover", "General/SelectBoxOpen", "General/SelectBoxDisabled",
    "General/SliderTrack", "General/SliderFill", "General/SliderKnob", "General/SliderKnobHover",
    "General/ScrollKnob", "General/TextField", "General/TextFieldFocus", "General/TextFieldDisabled",
    "General/ListSelection", "General/ListBackground", "General/ListFill", "General/Tab", "General/TabHover", "General/TabSelected",
]


def _rgb(colour):
    return np.array([colour[k] for k in "rgb"]) * 255


def _contrast(a, b):
    def lum(c):
        c = np.asarray(c, float) / 255
        c = np.where(c <= 0.03928, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)
        return c @ np.array([0.2126, 0.7152, 0.0722])
    hi, lo = sorted((lum(a), lum(b)), reverse=True)
    return (hi + 0.05) / (lo + 0.05)


class SlotsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        cls.out = Path(cls.tmp.name)
        cls.files = build(cls.out)

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def test_skin_is_modern(self):
        self.assertEqual("Modern", SKIN_NAME)
        self.assertEqual("Modern", cli.SKIN_DIR.name)
        self.assertEqual("Modern.json", cli.CONFIG.name)

    def test_every_slot_built(self):
        from skinart.slots import PLAIN_IMAGES
        from skinart import techtree
        bands = sum(1 for recipe in SLOTS.values() if recipe.surface)
        from skinart import minimap
        tech_tree = len(techtree.STATES) + len(techtree.plain_images())  # cards, rings (test_techtree)
        tech_tree += len(minimap.plain_images())  # the minimap's toggles (test_minimap)
        self.assertEqual(len(SLOTS) + len(PLAIN_IMAGES) + bands + tech_tree, len(self.files))
        for slot in SLOTS:
            self.assertTrue((self.out / f"{slot}.9.png").exists(), slot)

    def test_engine_state_slots_present(self):
        for slot in ENGINE_STATE_SLOTS:
            self.assertIn(slot, SLOTS)

    def test_stretch_is_the_frame(self):
        for slot, recipe in SLOTS.items():
            img, stretch, _ = read_ninepatch(self.out / f"{slot}.9.png")
            want = surface.stretch(recipe.kind, img.height) if recipe.surface else frame_margins(recipe.kind)
            self.assertEqual(want, stretch, slot)

    def test_text_clears_the_frame(self):
        """Owner: "add paddings to buttons/tabs ... originally it was pure solid but now it is image with borders, so
        buttons looks too tight". Content padding = at least today's (2x Minimal at the 0.5 scale) AND clear of the
        metal frame (its corners and edges) by 4 art px"""
        for slot in ("General/Button", "General/ButtonPositive", "General/ButtonNegative", "General/ButtonGold",
                     "General/ButtonSilver", "General/ButtonSteel", "General/ButtonDarkBronze", "General/Tab",
                     "General/TabSelected",
                     "General/TextField", "General/SelectBox", "MainMenuScreen/MenuButton"):
            shape = "select-box" if slot == "General/SelectBox" else "roundedEdgeRectangle"
            _, _, minimal = read_ninepatch(MINIMAL / f"{shape}.9.png")
            _, stretch, pad = read_ninepatch(self.out / f"{slot}.9.png")
            for side in range(4):
                self.assertGreaterEqual(pad[side], 2 * minimal[side], (slot, side))
                # a surfaced button's ends are wider than its metal border: the text clears the border itself
                border = frame_margins(SLOTS[slot].kind) if SLOTS[slot].surface else stretch
                self.assertGreaterEqual(pad[side], border[side] + 4, (slot, side))

    def test_framed_panels_keep_their_opt_in(self):
        """Panels whose art is the whole panel opt in with "frame" (SkinStrings.hasFramedArt); a rebuild keeps it"""
        variants = config()["skinVariants"]
        for slot in ("WorldScreen/UnitTable", "WorldScreen/BattleTable", "CityScreen/CityConstructionTable/Header",
                     "CityScreen/CityConstructionTable/ConstructionsQueueTable",
                     "CityScreen/CityConstructionTable/AvailableConstructionsTable"):
            self.assertTrue(variants[slot].get("frame"), slot)
        self.assertNotIn("frame", variants["General/Button"])

    def test_surfaced_buttons_tile_their_band(self):
        """Owner's brushed buttons: each one's middle is a band the game tiles (config key "band"), as tall as its
        frame, with the frame's middle see-through so the band shows there"""
        variants = config()["skinVariants"]
        surfaced = [slot for slot, recipe in SLOTS.items() if recipe.surface]
        for slot in ENGINE_STATE_SLOTS[:28] + ["General/SmallButton", "MainMenuScreen/MenuButton"]:
            self.assertIn(slot, surfaced)
        for slot in surfaced:
            frame, _, _ = read_ninepatch(self.out / f"{slot}.9.png")
            band = Image.open(self.out / f"{slot}Band.png")
            self.assertEqual((surface.tile(SLOTS[slot].kind), frame.height), band.size, slot)
            self.assertEqual(slot + "Band", variants[slot]["band"], slot)
            # the bars' wide wood is tiled at its own width and cut off; buttons fit whole tiles
            self.assertEqual(SLOTS[slot].kind in surface.BAR_KINDS, variants[slot].get("bandCrop", False), slot)
            cap = surface.cap(SLOTS[slot].kind)
            self.assertEqual(0, np.asarray(frame)[:, cap:cap + 2, 3].max(), slot)

    def test_main_menu_buttons_are_cast_silver(self):
        """Owner 2026-12-09: "can we design for buttons here separately? (... use dark plain icon, rather than current
        brown metalic icon)", then the relief icons' material, "same shape": its own cast-silver kind, dark text, and
        an icon colour (MainMenuScreen then shows the plain symbol in it, no disc), both reading on the face"""
        recipe = SLOTS["MainMenuScreen/MenuButton"]
        # owner 2026-12-10: "dark button on the main menu? with white icon and label?", then fantasy plates on trial
        # (test_fantasy checks the plate, its padding and its colours)
        self.assertTrue(recipe.kind.startswith("fantasy_"))
        entry = config()["skinVariants"]["MainMenuScreen/MenuButton"]
        for key in ("foregroundColor", "iconColor"):
            self.assertIn(key, entry)

    def test_buttons_are_codex_cast_metal(self):
        """Owner: "redesign buttons again with similar way - various metals (similar to icon material)", "all art work,
        use codex": every button slot uses a Codex-painted cast metal, in its own state"""
        metals = {"General/Button": "bronze", "General/SmallButton": "bronze", "General/ButtonPositive": "emerald",
                  "General/ButtonNegative": "crimson", "General/ButtonGold": "gold", "General/ButtonSilver": "silver",
                  "General/ButtonSteel": "steel", "General/ButtonDarkBronze": "darkbronze"}
        for prefix, metal in metals.items():
            for name in ("", "Hover", "Pressed", "Disabled"):
                self.assertEqual("cast_" + metal, SLOTS[prefix + name].kind, prefix + name)

    def test_surfaced_labels_read(self):
        """Mobile clarity: a brushed button's label reads 4.5:1 on most of its surface (surface.face_colour). Normal
        states, as test_button_text_colours: some hover and pressed faces read under 4.5 the same way without the
        surface (the surface costs about 0.1)"""
        variants = config()["skinVariants"]
        for slot, recipe in SLOTS.items():
            if not recipe.surface or recipe.state != "normal" or recipe.text is None:  # bars: test_top_bar_...
                continue
            text = _rgb(variants[slot]["foregroundColor"])
            colour = surface.face_colour(Image.open(self.out / f"{slot}Band.png"), tuple(text))
            self.assertGreaterEqual(_contrast(colour, text), 4.5, slot)

    def test_min_size_matches_minimal(self):
        """A nine-patch's minimum size is its whole image; keep Minimal's so widgets don't shrink or grow (not the main
        menu's plate: owner 2026-12-10 "we need to increase button height", see test_fantasy)"""
        for slot, minimal_shape in (("General/Button", "roundedEdgeRectangle"), ("General/ButtonGold", "roundedEdgeRectangle"),
                                    ("General/Tab", "roundedEdgeRectangle"), ("General/TabSelected", "roundedEdgeRectangle"),
                                    ("General/TextField", "roundedEdgeRectangle"),
                                    ("General/SelectBox", "select-box"), ("General/KeyCapturingButton", "roundedEdgeRectangle-small")):
            img, _, _ = read_ninepatch(self.out / f"{slot}.9.png")
            want, _, _ = read_ninepatch(MINIMAL / f"{minimal_shape}.9.png")
            scale = SLOTS[slot].scale or 0.5
            shown = (round(img.width * scale), round(img.height * scale))
            if slot == "General/SelectBox":  # 6 px wider: the padding around its frame needs room for text
                self.assertEqual((want.width + 6, want.height), shown, slot)
            else:
                self.assertEqual(want.size, shown, slot)

    def test_window_keeps_corners_and_stays_small(self):
        img, stretch, _ = read_ninepatch(self.out / "General/Popup/InnerTable.9.png")
        self.assertEqual((48, 48, 48, 48), stretch)
        self.assertLess(img.width, 256)

    def test_select_box_padding_clears_arrow(self):
        _, stretch, pad = read_ninepatch(self.out / "General/SelectBox.9.png")
        self.assertGreaterEqual(pad[2], stretch[2])  # text ends before the arrow zone

    def test_list_items_get_room(self):
        """A list sizes its rows from the selection's padding: without it the open drop-down's rows crowd together
        and the highlight is squashed thinner than its own frame"""
        img, stretch, pad = read_ninepatch(self.out / "General/ListSelection.9.png")
        self.assertGreaterEqual(pad[1] + pad[3], 20)
        self.assertGreaterEqual(pad[0], 16)

    def test_tabs_solid_and_the_selected_one_sand(self):
        """Owner picked highlight B: the selected tab is light with dark text - since 2026-12-10 in cast metal: the
        tabs cast bronze, the selected one cast gold"""
        self.assertEqual("cast_bronze", SLOTS["General/Tab"].kind)
        self.assertEqual("cast_bronze", SLOTS["General/TabHover"].kind)
        self.assertEqual("cast_gold", SLOTS["General/TabSelected"].kind)
        self.assertEqual(GOLD_TEXT, SLOTS["General/TabSelected"].text)

    def test_civilopedia_sidebar_rows(self):
        """Owner: "what about sidebar" - Civilopedia entries are bronze rows; highlight B: the selected one is a light
        sand plate with dark ink, like the paper page it opens"""
        v = config()["skinVariants"]
        self.assertEqual("cast_bronze", SLOTS["CivilopediaScreen/EntryButton"].kind)
        self.assertEqual("inner", SLOTS["CivilopediaScreen/EntryButtonSelected"].kind)
        self.assertEqual(INK, SLOTS["CivilopediaScreen/EntryButtonSelected"].text)
        for slot in ("CivilopediaScreen/EntryButton", "CivilopediaScreen/EntryButtonSelected"):
            img, _, _ = read_ninepatch(self.out / f"{slot}.9.png")
            if SLOTS[slot].surface:  # the frame's middle is see-through: test_surfaced_labels_read
                continue
            face = np.asarray(img.convert("RGB"), float)[img.height // 2, img.width // 2]
            self.assertGreaterEqual(_contrast(_rgb(v[slot]["foregroundColor"]), face), 4.5, slot)
            self.assertLessEqual(img.height * 0.5, 60, slot)  # the rows are 75 px tall

    def test_top_bar_is_dark_and_gold(self):
        """Owner 2026-12-11: "redesign a new top bar background (fantasy or professional style)", then picked the second
        mock-up, dark and gold: Codex's dark plate with a thin gold rod along its bottom. Its text is the game's own
        light colours (no ink); the stats row takes the top of the plate, the resources row the bottom, the side fillers
        all of it. The bar's height comes from its padding, not from the art"""
        self.assertIn(TOP_BAR, TOP_BARS)
        self.assertEqual(TOP_BAR + "_top", SLOTS["WorldScreen/TopBar/StatsTable"].kind)
        self.assertEqual(TOP_BAR + "_bottom", SLOTS["WorldScreen/TopBar/ResourceTable"].kind)
        for slot in ("StatsTableOnly", "LeftAttachment", "RightAttachment"):
            self.assertEqual(TOP_BAR, SLOTS[f"WorldScreen/TopBar/{slot}"].kind, slot)
        v = config()["skinVariants"]
        for slot in ("StatsTable", "ResourceTable", "StatsTableOnly", "LeftAttachment", "RightAttachment"):
            self.assertNotIn("inkColor", v[f"WorldScreen/TopBar/{slot}"], slot)
            self.assertFalse(SLOTS[f"WorldScreen/TopBar/{slot}"].surface, slot)
            img, _, _ = read_ninepatch(self.out / f"WorldScreen/TopBar/{slot}.9.png")
            self.assertLessEqual(img.width * 0.5, 64, slot)
            self.assertLessEqual(img.height * 0.5, 32, slot)
        img, _, _ = read_ninepatch(self.out / "WorldScreen/TopBar/StatsTableOnly.9.png")
        a = np.asarray(img.convert("RGBA"), float)
        h, w = a.shape[:2]
        field = a[h // 2, w // 2, :3]
        self.assertGreaterEqual(_contrast(LIGHT, tuple(field)), 7)       # dark: the light stats read at 7:1
        bottom = a[h * 3 // 4:, w // 2, :3]
        gold = bottom[(bottom[:, 0] > 150) & (bottom[:, 0] > bottom[:, 2] + 60)]
        self.assertGreater(len(gold), 0)                                  # the gold rod along the bottom

    def test_top_bar_matches_the_second_mock_up(self):
        """Owner 2026-12-11: "update top bar with second option, matching design" - the mock-up's charcoal band: a gold
        line along the top as well as the bottom, a warm field (brown-black, not grey), lighter at the top"""
        img, _, _ = read_ninepatch(self.out / "WorldScreen/TopBar/StatsTableOnly.9.png")
        a = np.asarray(img.convert("RGBA"), float)
        h, w = a.shape[:2]
        column = a[:, w // 2, :3]

        def is_gold(c):
            return c[0] > 150 and c[0] > c[2] + 60
        self.assertTrue(any(is_gold(c) for c in column[: h // 6]), "gold line along the top")
        self.assertTrue(any(is_gold(c) for c in column[h * 3 // 4:]), "gold rail along the bottom")  # thick: bright on top
        upper, lower = column[h // 4], column[h // 2]   # the band, above the thick rail
        self.assertGreaterEqual(upper[0] - upper[2], 5, "warm field")  # the mock-up: 7; the old grey bar: -1
        self.assertGreater(upper.sum(), lower.sum(), "lighter at the top")

    def test_top_bar_has_the_wood_mock_ups_rail_with_brass_balls(self):
        """Owner 2026-12-11, circling the first mock-up's bottom border: "can you add this kind of bottom border to top
        bar?" - its thick gold rail, ending in a brass ball at each end that stands out below the bar"""
        img, _, _ = read_ninepatch(self.out / "WorldScreen/TopBar/StatsTableOnly.9.png")
        a = np.asarray(img.convert("RGBA"), float)
        h, w = a.shape[:2]
        self.assertLess(a[-1, w // 2, 3], 64, "below the rail the middle is open (the rail's soft edge at most)")
        for side, cols in (("left", slice(0, w // 4)), ("right", slice(w * 3 // 4, w))):
            ball = a[-2, cols]
            seen = ball[ball[:, 3] > 200]
            self.assertGreater(len(seen), 0, f"{side} ball stands out below the rail")
            self.assertGreater(seen[:, 0].mean(), seen[:, 2].mean() + 20, f"{side} ball is brass")
        column = a[:, w // 2]
        # bright gold over darker gold: 5 rows in the 64 px piece; the old thin line had 3
        rail = [y for y in range(h) if column[y, 3] > 200 and column[y, 0] > 100 and column[y, 0] > column[y, 2] + 50]
        self.assertGreaterEqual(len([y for y in rail if y > h * 3 // 4]), 5, "a thick rail, not a thin line")

    def test_world_tech_button_is_bronze(self):
        """Step 5: the world screen's tech button ("Pottery", "Pick a tech!") is a bronze plate with light text, as
        the mock-up, instead of the code's teal; its own padding stays small (the code pads its content)"""
        r = SLOTS["WorldScreen/PickTechButton"]
        self.assertEqual("cast_bronze", r.kind)
        self.assertTrue(r.tint_white)
        self.assertEqual(LIGHT, r.text)
        self.assertLessEqual(max(r.pad), 24)

    def test_tutorial_card_is_sand_with_ink(self):
        """Step 5: the tutorial card on the map ("Move a unit!") is light sand with a thin bronze rim and dark ink,
        as the text panes; little padding of its own, as the code pads its content and fits the card between the
        other widgets"""
        r = SLOTS["WorldScreen/TutorialTaskTable"]
        self.assertEqual("inner", r.kind)
        self.assertEqual(INK, r.ink)
        self.assertIn("inkColor", config()["skinVariants"]["WorldScreen/TutorialTaskTable"])
        self.assertLessEqual(max(r.pad), 8)

    def test_unit_panel_is_a_sand_window_with_ink(self):
        """Step 5: the unit panel (bottom left) is a sand window in a riveted bronze frame with dark ink, as the
        mock-up; its padding clears the frame, since the code leaves the padding to skins with their own art"""
        r = SLOTS["WorldScreen/UnitTable"]
        self.assertEqual("window", r.kind)
        self.assertEqual(INK, r.ink)
        self.assertIn("inkColor", config()["skinVariants"]["WorldScreen/UnitTable"])
        self.assertGreaterEqual(min(r.pad), 20)  # the metal is 18 art pixels wide

    def test_battle_panel_is_a_sand_window_with_ink(self):
        """Step 5 sweep: the battle preview (attacker against defender, above the unit panel) is the unit panel's
        sand window with ink instead of a see-through dark panel with a white border"""
        r = SLOTS["WorldScreen/BattleTable"]
        self.assertEqual(("window", INK), (r.kind, r.ink))
        self.assertEqual(SLOTS["WorldScreen/UnitTable"].pad, r.pad)

    def _centre(self, slot):
        img, _, _ = read_ninepatch(self.out / f"{slot}.9.png")
        return img, img.getpixel((img.width // 2, img.height // 2))

    def test_tile_info_and_date_are_dark_gold_plates(self):
        """Owner 2026-12-11 "keep M3, and just change bottom for M1": the tile info box and the date plate (which
        shares its slot) stay M3 "dark and gold", dark plates in the tech cards' gold rim, cream text, no ink; the
        code's 1 px white border around them stays invisible"""
        r = SLOTS["WorldScreen/TileInfoTable"]
        self.assertEqual(("dark_gold", LIGHT, None), (r.kind, r.text, r.ink))
        self.assertNotIn("inkColor", config()["skinVariants"]["WorldScreen/TileInfoTable"])
        self.assertEqual(0, config()["skinVariants"]["WorldScreen/TileInfoTableBorder"]["tint"]["a"])
        self.assertEqual("plain", SLOTS["WorldScreen/TileInfoTableBorder"].kind)
        img, centre = self._centre("WorldScreen/TileInfoTable")
        self.assertLess(sum(centre[:3]) / 3, 50, "a dark field")
        self.assertLessEqual(img.height * NINE_PATCH_SCALE, 48, "small enough for the one-line date plate")

    def test_the_date_shares_the_tile_info_plate(self):
        """M3 has no date plate of its own: the code falls back to the tile info's"""
        self.assertNotIn("WorldScreen/TurnDatePlate", SLOTS)
        self.assertFalse((self.out / "WorldScreen/TurnDatePlate.9.png").exists())

    def test_minimap_sits_in_a_riveted_cast_bronze_frame(self):
        """M1 below the M3 plates (owner 2026-12-11): the minimap in Codex's thick cast bronze frame with a rivet in each corner; with the code's own 5 px gap
        the map starts inside the metal"""
        r = SLOTS["WorldScreen/Minimap/Border"]
        self.assertEqual("m1_frame", r.kind)
        img, _, _ = read_ninepatch(self.out / "WorldScreen/Minimap/Border.9.png")
        from skinart.minimap import LEATHER  # the metal across the middle of the left side, up to the flat field
        metal = next(x for x in range(img.width)
                     if max(abs(c - f) for c, f in zip(img.getpixel((x, img.height // 2)), LEATHER)) < 4)
        self.assertLessEqual(metal * NINE_PATCH_SCALE, 9, "owner 2026-12-11: make the frame border thinner")
        self.assertTrue(all(p >= metal for p in r.pad), "the map starts inside the metal")

    def test_small_buttons_are_bronze_and_lower(self):
        """Step 5: the small buttons (world menu, unit context menu, Buy, specialists) are the bronze button with less
        padding top and bottom, instead of Minimal's blue tinted shape"""
        for state in ("", "Hover", "Pressed", "Disabled"):
            small, big = SLOTS["General/SmallButton" + state], SLOTS["General/Button" + state]
            self.assertEqual(big.kind, small.kind)  # the same metal (now cast bronze)
            self.assertEqual(big.state, small.state)
            self.assertEqual(big.text, small.text)
            self.assertLessEqual(small.pad[1] + small.pad[3], big.pad[1] + big.pad[3] - 20)

    def test_shared_colours_are_bronze(self):
        """Step 5: Skin.json's shared colours, which code reads for the slider's -/+ buttons, the city's citizen
        buttons and separators, are bronze instead of Minimal's blue; light text reads on each"""
        colours = config()["skinColors"]
        self.assertEqual({"color", "pressed", "highlight", "disabled", "selection", "promotion-default",
                          "promotion-selected", "promotion-path", "promotion-prerequisite", "promotion-pickable",
                          "icon-disc", "icon-symbol", "topBarText", "topBarAccent", "minimapView"},
                         set(colours))
        rgbs = {name: tuple(round(c[k] * 255) for k in "rgb") for name, c in colours.items()}
        promotion = [rgbs[n] for n in colours if n.startswith("promotion-")]
        self.assertEqual(len(promotion), len(set(promotion)))  # each promotion state its own colour
        for name, c in colours.items():
            rgb = tuple(round(c[k] * 255) for k in "rgb")
            if name == "promotion-pickable":  # the positive plate's emerald, darker: can be picked
                self.assertGreater(rgb[1], rgb[0], name)
            else:
                self.assertGreaterEqual(rgb[0], rgb[2], name)  # warm, not blue
            if name == "icon-symbol":  # the light symbol itself, on the disc
                self.assertGreaterEqual(_contrast(rgb, rgbs["icon-disc"]), 4.5, name)
            elif name.startswith("topBar"):  # the top bar's text and divider, on its dark band
                self.assertGreaterEqual(_contrast(rgb, (36, 33, 26)), 4.5 if name == "topBarText" else 3, name)
            elif name == "minimapView":  # the atlas minimap's thin gold view box, on its dark ground
                self.assertGreaterEqual(_contrast(rgb, (34, 25, 16)), 3, name)
            elif name != "highlight":  # hover only
                self.assertGreaterEqual(_contrast(LIGHT, rgb), 4.5, name)

    def test_city_screen_panels_rows_and_headers(self):
        """Step 5 sweep: the city screen's construction panels are sand with ink, their rows bronze and the selected
        row sand with ink (highlight B), the "Current construction" header a darker sand band (owner 2026-12-10: no
        button-like rim on panels); expander bars
        (Units, Buildings, ...) bronze plates; the stats panel sand, its outer border hidden"""
        city = "CityScreen/CityConstructionTable/"
        for slot in (city + "ConstructionsQueueTable", city + "AvailableConstructionsTable",
                     "CityScreen/CityStatsTable/InnerTable", "CityScreen/CityScreenTileTable/InnerTable"):
            self.assertEqual(("parchment", INK), (SLOTS[slot].kind, SLOTS[slot].ink), slot)
        for row in ("QueueEntry", "PickConstructionButton"):
            self.assertEqual("cast_bronze", SLOTS[city + row].kind)
            self.assertEqual(("inner", INK), (SLOTS[city + row + "Selected"].kind, SLOTS[city + row + "Selected"].ink))
        self.assertEqual(("parchment_band", INK), (SLOTS[city + "Header"].kind, SLOTS[city + "Header"].ink))
        self.assertEqual("cast_bronze", SLOTS["General/ExpanderTab"].kind)
        variants = config()["skinVariants"]
        for hidden in ("CityScreen/CityStatsTable/Background", "CityScreen/CityScreenTileTable/Background",
                       "CityScreen/ConstructionInfoTable/Background"):
            self.assertEqual("plain", SLOTS[hidden].kind)
            self.assertEqual(0, variants[hidden]["tint"]["a"], hidden)

    def test_nation_details_text_on_sand(self):
        """Step 5 sweep: the nation picker's description sits on sand with ink instead of navy; the nation-coloured
        title row and border keep the code's colours (they identify the nation)"""
        r = SLOTS["NewGameScreen/NationTable/RightInnerTable"]
        self.assertEqual(("inner", INK), (r.kind, r.ink))
        for coloured in ("NewGameScreen/NationTable/Title", "NewGameScreen/NationTable/BorderTable",
                         "NewGameScreen/NationTable/Background"):
            self.assertNotIn(coloured, SLOTS)

    def test_policy_screen_is_bronze(self):
        """Step 5 sweep: the policy screen's colours (PolicyScreen/Colors/*) are warm bronze and umber instead of navy
        and teal, its borders bronze instead of white; the icon colours (white, faded, gold) and the gold of a
        completed branch stay, as they mark a policy's state"""
        v = config()["skinVariants"]
        def rgb(slot):
            c = v[slot]["tint"]
            return tuple(round(c[k] * 255) for k in "rgb")
        for name in ("ButtonBGPickable", "ButtonBGPickableSelected", "ButtonBGNotPickable", "ButtonBGNotPickableSelected",
                     "ButtonBGAdopted", "ButtonBGAdoptedSelected", "BranchBGNotAdopted", "BranchBGAdopted",
                     "BranchHeaderBG"):
            r, g, b = rgb("PolicyScreen/Colors/" + name)
            self.assertGreater(r, b, name)  # warm, not navy or teal
            self.assertGreaterEqual(_contrast(LIGHT, (r, g, b)), 4.5, name)  # white icons and labels read
        self.assertNotEqual(rgb("PolicyScreen/Colors/ButtonBGPickable"), rgb("PolicyScreen/Colors/ButtonBGPickableSelected"))
        for name in ("ButtonIconPickable", "ButtonIconAdopted", "BranchLabelPickable"):
            self.assertNotIn("PolicyScreen/Colors/" + name, v)
        for border in ("PolicyBranchBackground", "PolicyBranchHeader", "PolicyButton"):
            r, g, b = rgb(f"PolicyScreen/{border}Border")
            self.assertGreater(r, b + 40, border)  # bronze, not white

    def test_city_stats_totals_bronze(self):
        """Step 5 sweep: the "Total" rows of the city's stats popup are bronze instead of bright blue"""
        c = config()["skinVariants"]["CityScreen/DetailedStatsPopup/Total"]["tint"]
        rgb = tuple(round(c[k] * 255) for k in "rgb")
        self.assertGreater(rgb[0], rgb[2])
        self.assertGreaterEqual(_contrast(LIGHT, rgb), 4.5)

    def test_notification_header_lines_bronze(self):
        """Step 5 sweep: the lines beside a notification group's name ("Units") are bronze instead of white"""
        c = config()["skinVariants"]["WorldScreen/Notification/CategoryLine"]["tint"]
        self.assertEqual((150, 108, 60), tuple(round(c[k] * 255) for k in "rgb"))

    def test_version_label_is_a_sand_card(self):
        """Step 5 sweep: the main menu's version label is a small sand card with ink, as the notifications, instead
        of a see-through grey pill over the busy map"""
        r = SLOTS["MainMenuScreen/Version"]
        self.assertEqual(("inner", INK), (r.kind, r.ink))
        self.assertEqual((28, 18, 28, 18), r.pad)  # the framed notifications' padding, before they became pills

    def test_config_keys(self):
        c = config()
        self.assertEqual("Minimal", c["fallbackSkin"])
        self.assertEqual(0.5, c["ninePatchScale"])
        self.assertNotIn("defaultVariantTint", c)  # tintable slots keep their code colours
        white = {"r": 1, "g": 1, "b": 1, "a": 1}
        for slot, recipe in SLOTS.items():
            entry = c["skinVariants"].get(slot, {})
            if slot in COLOUR_SLOTS:
                continue
            if recipe.tint_white:
                self.assertEqual(white, entry.get("tint"), slot)
            else:
                self.assertNotIn("tint", entry, slot)
        json.dumps(c)  # serialisable

    def test_fonts_are_bundled(self):
        """Text in Alegreya Sans Medium, headings in Alegreya SC Bold, both shipped with their licence"""
        c = config()
        self.assertEqual("SkinFonts/AlegreyaSans-Medium.ttf", c["font"])
        self.assertEqual("SkinFonts/AlegreyaSC-Bold.ttf", c["titleFont"])
        assets = Path(__file__).resolve().parents[3] / "android/assets"
        for f in (c["font"], c["titleFont"], "SkinFonts/OFL-AlegreyaSans.txt", "SkinFonts/OFL-AlegreyaSC.txt"):
            self.assertTrue((assets / f).exists(), f)

    def test_sand_slots_get_dark_ink(self):
        """Owner: everything clearly visible. Text on sand windows turns into dark ink that reads on the paper"""
        c = config()
        paper = _rgb(c["paperColor"])
        for slot in ("General/Popup/InnerTable", "General/AnimatedMenu"):
            ink = _rgb(c["skinVariants"][slot]["inkColor"])
            self.assertGreaterEqual(_contrast(ink, paper), 7, slot)
        for slot in ("General/Button", "General/TextField", "General/SelectBox"):
            self.assertNotIn("inkColor", c["skinVariants"].get(slot, {}), slot)  # dark metal keeps light text

    def test_text_panes_are_sand_with_ink(self):
        """Step 4: text-heavy panes are the plain sand pane, with dark ink, and small enough for short texts"""
        c = config()
        for slot in ("CivilopediaScreen/EntryPane",
                     "CityScreen/ConstructionInfoTable/SelectedConstructionTable",
                     "OverviewScreen/ReligionOverviewTab/BeliefDescription"):
            self.assertEqual("paper_frame", SLOTS[slot].kind, slot)  # the plain pane with a burnt edge (owner's pick)
            self.assertIn("inkColor", c["skinVariants"][slot], slot)
        for slot in ("WorldScreen/Notification",
                     "OverviewScreen/NotificationOverviewTable/Notification", "General/Tooltip"):
            img, _, _ = read_ninepatch(self.out / f"{slot}.9.png")
            self.assertLessEqual(max(img.size) * 0.5, 50, slot)  # the whole image is the minimum size
        # the Civilopedia pane always fills half the screen; it needs room for its glyph bands
        img, _, _ = read_ninepatch(self.out / "CivilopediaScreen/EntryPane.9.png")
        self.assertLessEqual(max(img.size) * 0.5, 120)

    def test_paper_images_built(self):
        """The parchment is plain images (tiled or stretched by the engine), not nine-patches"""
        from PIL import Image
        for name in ("General/Paper", "General/PaperVignette", "General/PaperGlyphBand", "General/PaperSeal",
                     "General/PaperCorner"):
            path = self.out / f"{name}.png"
            self.assertTrue(path.exists(), name)
            self.assertEqual("RGBA", Image.open(path).mode, name)

    def test_top_bar_is_slim(self):
        """Owner 2026-12-10: "so that top bar becomes slim" (S2 of the mock-ups): until there are resources the stats
        row is the whole bar, padded only to clear the frame's metal band at the bottom (2026-12-11: the gold rod)"""
        top, bottom = SLOTS["WorldScreen/TopBar/StatsTableOnly"].pad[1::2]
        self.assertLessEqual(top + bottom, 8 + 24 + 5 + 5)  # 2026-12-11: "increase top bar height (i.e 5px)"
        self.assertGreaterEqual(bottom, 14 + 4)              # clears the gold rail

    def test_picker_descriptions_have_no_frame(self):
        """Owner 2026-12-10, the tech picker's "Buildings enabled" text cut off in its sand frame: "better to remove
        frame here so it looks natural". No slot: the game leaves the description see-through, light text on the bar"""
        self.assertNotIn("PickerScreen/Description", SLOTS)
        self.assertNotIn("PickerScreen/Description", config()["skinVariants"])
        self.assertFalse((self.out / "PickerScreen/Description.9.png").exists())

    def test_nation_cards_wear_the_golden_filigree_frame(self):
        """Owner 2026-12-10, country screen: picked C2 and "can we design a fantasy golden frame for each country box",
        then G1 filigree corners of Codex's four: the card is that painted frame, untinted, dark inside for light text"""
        from PIL import Image
        self.assertEqual("nation_card", SLOTS["OnlineScreen/NationCard"].kind)
        self.assertTrue(SLOTS["OnlineScreen/NationCard"].tint_white)  # gold, not the nation's colour
        a = np.asarray(Image.open(self.out / "OnlineScreen/NationCard.9.png").convert("RGBA"), float)[1:-1, 1:-1]
        h, w = a.shape[:2]
        corner = a[: h // 4, : w // 6]
        gold = (corner[..., 3] > 200) & (corner[..., 0] > 110) & (corner[..., 0] > corner[..., 2] + 40)
        self.assertGreater(gold.mean(), 0.05, "filigree in the corner")
        middle = a[h // 3: 2 * h // 3, w // 3: 2 * w // 3, :3] @ np.array([0.299, 0.587, 0.114])
        self.assertLess(middle.mean(), 45, "dark inside, for light text")

    def test_nation_shield_is_a_rim_round_a_field_the_game_colours(self):
        """C2's shield emblems: the painted bronze shield's empty middle is cut out as a white field the game tints in
        the nation's colour; the rim goes on top, the nation's emblem on that"""
        from PIL import Image
        for name in ("OnlineScreen/NationShield", "OnlineScreen/NationShieldField"):
            self.assertIn(name, PLAIN_IMAGES)
        rim = np.asarray(Image.open(self.out / "OnlineScreen/NationShield.png").convert("RGBA"), float)
        field = np.asarray(Image.open(self.out / "OnlineScreen/NationShieldField.png").convert("RGBA"), float)
        self.assertEqual(rim.shape, field.shape)
        h, w = rim.shape[:2]
        self.assertEqual(0, rim[h // 2, w // 2, 3], "the rim is open in the middle")
        self.assertEqual(255, field[h // 2, w // 2, 3], "the field fills the middle")
        self.assertTrue((field[field[..., 3] > 0][:, :3] > 250).all(), "the field is white, for tinting")
        # rim and field together cover the shield with no gap
        inside = field[..., 3] > 0
        covered = (rim[..., 3] > 0) | inside
        self.assertGreater(covered[h // 4: 3 * h // 4, w // 4: 3 * w // 4].mean(), 0.999)

    def test_close_plate_without_its_x(self):
        """The close plate is the dark bronze (owner 2026-12-10: "don't use silver button, doesn't look good", picked
        L4 dark bronze of the mock-ups), square, cut corners, no X of its own: the game draws its X in the skin's
        light iconColor on top (red on hover)"""
        from PIL import Image
        img = np.asarray(Image.open(self.out / "General/CloseButton.png").convert("RGBA"), float)
        h, w = img.shape[:2]
        self.assertLessEqual(abs(h - w), 4)
        self.assertLess(img[1, 1, 3], 20)  # cut corners
        middle = img[h * 3 // 10:h * 7 // 10, w * 3 // 10:w * 7 // 10]
        self.assertTrue((middle[..., 3] > 200).all())
        rgb = middle[..., :3].reshape(-1, 3)
        self.assertLess((rgb @ np.array([0.299, 0.587, 0.114])).mean(), 70)  # dark, no X painted in
        r, g, b = rgb.mean(0)
        self.assertGreater(r - b, 6)  # warm bronze, not grey silver
        x = _rgb(config()["skinVariants"]["General/CloseButton"]["iconColor"])
        self.assertGreaterEqual(_contrast(tuple(rgb.mean(0)), x), 4.5)

    def test_leave_buttons_are_dark_bronze_not_silver(self):
        """Owner 2026-12-10: "don't use silver button, doesn't look good"; picked L4: the bronze of every other button,
        darker, light text. Same painted pieces, only darker"""
        from PIL import Image
        for state in ("", "Hover", "Pressed", "Disabled"):
            self.assertEqual("cast_darkbronze", SLOTS["General/ButtonDarkBronze" + state].kind, state)

        def face(slot):
            a = np.asarray(Image.open(self.out / f"{slot}Band.png").convert("RGBA"), float)
            a = a[a[..., 3] > 200][:, :3]
            return a @ np.array([0.299, 0.587, 0.114])
        self.assertLess(face("General/ButtonDarkBronze").mean(), 0.8 * face("General/Button").mean())

    def test_disabled_buttons_keep_their_metal_dulled(self):
        """Owner 2026-12-13, picked A: a disabled button is its own metal, duller and darker (bronze stays bronze, a
        green one green), not the grey and silver Codex painted for "disabled"; its label still reads 4.5:1"""
        from PIL import Image

        def face(slot):
            a = np.asarray(Image.open(self.out / f"{slot}Band.png").convert("RGBA"), float)
            return np.median(a[a[..., 3] > 200][:, :3], axis=0)
        for slot in ("General/Button", "General/ButtonPositive", "General/ButtonNegative", "General/ButtonGold",
                     "General/ButtonSteel", "General/ButtonDarkBronze", "General/ButtonSilver"):
            on, off = face(slot), face(slot + "Disabled")
            lum_on, lum_off = on @ [0.299, 0.587, 0.114], off @ [0.299, 0.587, 0.114]
            self.assertLess(lum_off, 0.75 * lum_on, slot)                                   # darker
            tint_on, tint_off = on - lum_on, off - lum_off
            self.assertGreater(tint_on @ tint_off / np.linalg.norm(tint_on) / np.linalg.norm(tint_off), 0.9, slot)
            self.assertGreaterEqual(np.linalg.norm(tint_off), 0.25 * np.linalg.norm(tint_on), slot)  # not grey
            self.assertGreaterEqual(_contrast(off, SLOTS[slot + "Disabled"].text), 4.5, slot)

    def test_old_bronze_plates_are_cast_metal(self):
        """Owner 2026-12-10: "review all screens which doesn't have newer button style, fix it": rows, expander bars,
        the tech button and tabs wear the Codex cast bronze; the selected tab is cast gold with dark text"""
        for slot in ("CivilopediaScreen/EntryButton", "WorldScreen/PickTechButton", "General/ExpanderTab",
                     "CityScreen/CityConstructionTable/QueueEntry",
                     "CityScreen/CityConstructionTable/PickConstructionButton", "General/Tab", "General/TabHover"):
            self.assertEqual("cast_bronze", SLOTS[slot].kind, slot)
            self.assertTrue(SLOTS[slot].surface, slot)
        selected = SLOTS["General/TabSelected"]
        self.assertEqual("cast_gold", selected.kind)
        self.assertLess(max(selected.text), 100)   # dark text on the light gold

    def test_policy_adopt_bar_is_a_cast_plate(self):
        """Owner 2026-12-10 screen review: a policy branch's "Adopt" bar is the cast bronze plate, not a thin outlined
        bar; the plate has its own rim, so the code's border is hidden, and the code's tint keeps the art's colours
        (white) when the branch can be adopted and dims it when it cannot"""
        r = SLOTS["PolicyScreen/PolicyBranchAdoptButton"]
        self.assertEqual("cast_bronze", r.kind)
        self.assertTrue(r.surface)
        v = config()["skinVariants"]
        self.assertEqual(0, v["PolicyScreen/PolicyBranchAdoptButtonBorder"]["tint"]["a"])
        self.assertEqual("plain", SLOTS["PolicyScreen/PolicyBranchAdoptButtonBorder"].kind)
        def rgb(slot):
            c = v[slot]["tint"]
            return tuple(round(c[k] * 255) for k in "rgb")
        self.assertEqual((255, 255, 255), rgb("PolicyScreen/Colors/BranchAdoptPickable"))
        dim = rgb("PolicyScreen/Colors/BranchAdoptNotPickable")
        self.assertTrue(all(100 <= c < 255 for c in dim), dim)
        # the label of a branch out of reach, on that dimmed plate (measured 4.4:1 with the engine's half-white)
        dimmed_face = tuple(round(f * d / 255) for f, d in zip((106, 85, 59), dim))
        self.assertGreaterEqual(_contrast(rgb("PolicyScreen/Colors/BranchLabelNotPickable"), dimmed_face), 4.5)
        # an adopted branch's label sits on the plate and, as the branch fills, on the gold progress: it reads on both
        label = rgb("PolicyScreen/Colors/BranchLabelAdopted")
        progress = rgb("PolicyScreen/Colors/BranchBGCompleted")
        self.assertGreaterEqual(_contrast(label, (106, 85, 59)), 4.5)   # brightest part of the bronze face
        self.assertGreaterEqual(_contrast(label, progress), 4.5)
        self.assertGreater(progress[0], progress[2] + 80)   # still gold

    def test_city_rows_have_room(self):
        """Owner 2026-12-10 (city build list): "add paddings, looks too tight". The rows' own art carries the room
        around their content (frame: the code then adds no 5 px padding of its own), at least 14 px at the sides and
        8 px above and below on screen, clear of the bronze bevel"""
        for slot in ("PickConstructionButton", "PickConstructionButtonSelected", "QueueEntry", "QueueEntrySelected"):
            r = SLOTS["CityScreen/CityConstructionTable/" + slot]
            self.assertTrue(r.frame, slot)
            left, top, right, bottom = (p * NINE_PATCH_SCALE for p in r.pad)
            self.assertGreaterEqual(min(left, right), 14, slot)
            self.assertGreaterEqual(min(top, bottom), 8, slot)

    CITY_PANELS = ("CityScreen/CityConstructionTable/ConstructionsQueueTable",
                   "CityScreen/CityConstructionTable/AvailableConstructionsTable",
                   "CityScreen/CityStatsTable/InnerTable", "CityScreen/CityScreenTileTable/InnerTable")

    def _art(self, slot):
        return np.asarray(Image.open(self.out / (slot + ".9.png")).convert("RGBA"), float)[1:-1, 1:-1]

    @staticmethod
    def _rough_depth(a):
        """How deep (art px) the torn edge reaches in from the image's sides, along the middle row and column"""
        h, w = a.shape[:2]
        row, col = a[h // 2, :, 3] > 250, a[:, w // 2, 3] > 250
        return max(np.argmax(row), np.argmax(row[::-1]), np.argmax(col), np.argmax(col[::-1]))

    def test_city_panels_are_torn_parchment(self):
        """Owner 2026-12-10: "with no border, it looks bit simple, can we make it have ruff boundaries then? add some
        textures like wood or paper?", then picked P1 parchment from Codex's mock-ups: the panels' edges are torn
        (see-through in places, irregular), their middle the parchment tiled (never stretched) with no aged-edge
        overlay; the header a darker band of the same parchment that still holds its ink at 4.5:1"""
        variants = config()["skinVariants"]
        for slot in self.CITY_PANELS:
            a = self._art(slot)
            edge = np.concatenate([a[0, :, 3], a[-1, :, 3], a[:, 0, 3], a[:, -1, 3]])
            self.assertGreater((edge < 128).mean(), 0.2, slot)        # the torn edge lets the screen show through
            w = a.shape[1]
            starts = np.argmax(a[:, w // 4:3 * w // 4, 3] > 128, axis=0)   # where the paper starts, column by column
            self.assertGreater(starts.std(), 1.0, slot)               # irregular, not a straight cut
            self.assertEqual(255, a[a.shape[0] // 2, a.shape[1] // 2, 3], slot)
            self.assertEqual(CITY_PAPER_IMAGE, variants[slot]["paper"], slot)
            self.assertNotIn("vignette", variants[slot], slot)
            self.assertEqual(CITY_EDGES_IMAGE, variants[slot]["edges"], slot)
        # the torn edge all along every side, not only at the corners: the game repeats these edges, never stretches
        edges = np.asarray(Image.open(self.out / (CITY_EDGES_IMAGE + ".png")).convert("RGBA"), float)
        h, w = edges.shape[:2]
        sides = (edges[h // 4:3 * h // 4, :60, 3],                        # left: where the paper starts, row by row
                 edges[h // 4:3 * h // 4, ::-1][:, :60, 3],
                 edges[:60, w // 4:3 * w // 4, 3].T, edges[::-1][:60, w // 4:3 * w // 4, 3].T)
        for side in sides:
            self.assertGreater(np.argmax(side > 128, axis=1).std(), 1.0)
        tile = np.asarray(Image.open(self.out / (CITY_PAPER_IMAGE + ".png")).convert("RGB"), float)
        self.assertLess(np.abs(tile[:, 0] - tile[:, -1]).mean(), 4)   # repeats without a seam
        self.assertLess(np.abs(tile[0] - tile[-1]).mean(), 4)
        self.assertGreater(tile.mean(2).std(), 1.0)                     # a texture, not a flat colour
        worst = min(_contrast(INK, tuple(px)) for px in tile.reshape(-1, 3)[::53])
        self.assertGreaterEqual(worst, 4.5)
        header = self._art("CityScreen/CityConstructionTable/Header")
        self.assertEqual(255, header[..., 3].min())
        self.assertLess(header[..., :3].mean(), tile.mean() - 10)      # a band, darker than the panel
        self.assertGreaterEqual(min(_contrast(INK, tuple(px)) for px in header[..., :3].reshape(-1, 3)[::17]), 4.5)

    def test_city_panels_hold_their_content_clear_of_the_torn_edge(self):
        """Owner 2026-12-10: "add paddings, looks too tight", then "what about frames padding i said earlier?": what
        is inside a city panel keeps at least 6 px (on screen) clear of where its torn edge ends"""
        for slot in self.CITY_PANELS:
            r = SLOTS[slot]
            clear = (min(r.pad) - self._rough_depth(self._art(slot))) * (r.scale or NINE_PATCH_SCALE)
            self.assertGreaterEqual(clear, 6, slot)

    def test_icon_disc_and_ring(self):
        """Step 5 (plan 5.2): round icons get the design's bronze ring over a white disc the code tints; both square
        plain images of the same size, the ring hollow, the disc reaching under the ring so no gap shows"""
        from PIL import Image
        ring = np.asarray(Image.open(self.out / "General/IconRing.png").convert("RGBA"), float)
        disc = np.asarray(Image.open(self.out / "General/IconDisc.png").convert("RGBA"), float)
        self.assertEqual(ring.shape, disc.shape)
        h, w = ring.shape[:2]
        self.assertEqual(h, w)
        c = h // 2
        self.assertEqual(0, ring[c, c, 3])            # hollow
        self.assertGreater(ring[c, 3, 3], 200)        # the ring at the edge
        self.assertEqual(0, ring[0, 0, 3])            # round
        self.assertTrue((disc[c, :, :3][disc[c, :, 3] > 0] == 255).all())  # white, to take the tint
        inner_edge = next(x for x in range(c, 0, -1) if ring[c, x, 3] > 128)
        self.assertGreater(disc[c, inner_edge - 1, 3], 200)  # the disc reaches under the ring

    def test_text_panes_carry_paper(self):
        """Owner's pick (paper look 2 + B): parchment and aged edges on the text panes, the glyph header/footer
        only on the big Civilopedia pane"""
        v = config()["skinVariants"]
        for slot in ("CivilopediaScreen/EntryPane",
                     "CityScreen/ConstructionInfoTable/SelectedConstructionTable",
                     "OverviewScreen/ReligionOverviewTab/BeliefDescription"):
            self.assertEqual("General/Paper", v[slot]["paper"], slot)
            self.assertEqual("General/PaperVignette", v[slot]["vignette"], slot)
        self.assertEqual("General/Paper", v["CivilopediaScreen/EntryPane"]["ornament"])
        for slot in ("General/Button", "WorldScreen/Notification", "General/Tooltip", "General/Popup/InnerTable"):
            self.assertNotIn("paper", v.get(slot, {}), slot)  # never behind buttons, bars or small notes

    def test_notifications_keep_their_highlight(self):
        """Notifications are sand (plain pills since 2026-12-11), but the code's highlight tint (one-time
        notifications) must still show"""
        for slot in ("WorldScreen/Notification", "OverviewScreen/NotificationOverviewTable/Notification"):
            self.assertEqual("pill", SLOTS[slot].kind, slot)
            self.assertFalse(SLOTS[slot].tint_white, slot)

    def test_paper_is_the_window_fill(self):
        img, _, _ = read_ninepatch(self.out / "General/Popup/InnerTable.9.png")
        centre = np.asarray(img.convert("RGB"), float)[img.height // 2, img.width // 2]
        np.testing.assert_allclose(centre, _rgb(config()["paperColor"]), atol=2)

    def test_popup_dim_has_a_plain_image(self):
        """The engine applies a skin's own tint only to the skin's own image; without one, popups get today's grey"""
        img, _, _ = read_ninepatch(self.out / "General/Popup/Background.9.png")
        a = np.asarray(img.convert("RGBA"))
        self.assertTrue((a == 255).all())  # plain white: the tint alone gives the colour
        self.assertFalse(SLOTS["General/Popup/Background"].tint_white)

    def test_colour_only_slots(self):
        v = config()["skinVariants"]
        dim = v["General/Popup/Background"]["tint"]
        self.assertGreater(dim["r"], dim["b"])  # warm, not today's grey
        self.assertLess(dim["a"], 0.7)          # still see-through

    def test_button_text_colours(self):
        """Light text on the dark metals, dark text on gold and silver, readable on every face"""
        v = config()["skinVariants"]
        for slot in ENGINE_STATE_SLOTS:
            if slot.startswith("General/Button") or slot.startswith("General/Tab"):
                self.assertIn("foregroundColor", v[slot], slot)
        for slot in ("General/Button", "General/ButtonGold", "General/ButtonSilver", "General/ButtonSteel",
                     "General/ButtonDarkBronze",
                     "General/ButtonPositive", "General/ButtonNegative", "General/Tab", "General/TabSelected"):
            img, _, _ = read_ninepatch(self.out / f"{slot}.9.png")
            if SLOTS[slot].surface:  # the frame's middle is see-through: test_surfaced_labels_read
                continue
            face = np.asarray(img.convert("RGB"), float)[img.height // 2, img.width // 2]
            self.assertGreaterEqual(_contrast(_rgb(v[slot]["foregroundColor"]), face), 4.5, slot)


class OwnerRound20261211(unittest.TestCase):
    """Owner 2026-12-11, after testing on the phone"""

    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        cls.out = Path(cls.tmp.name)
        build(cls.out)

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def test_waiting_box_is_a_small_scroll_with_a_wax_seal(self):
        """Owner: "improve these kind of loading modal (too big), make redesign frame with Codex", then picked mock-up 3
        (a scroll): Codex's parchment scroll, its rolled ends never stretched, about 76 px tall on screen with ink text;
        beside the text its red wax seal, which the game turns as a spinner"""
        slot = "General/Popup/Waiting"
        r = SLOTS[slot]
        self.assertEqual(INK, r.ink)
        a = np.asarray(Image.open(self.out / (slot + ".9.png")).convert("RGBA"), float)
        art = a[1:-1, 1:-1]
        h, w = art.shape[:2]
        self.assertTrue(60 <= h * NINE_PATCH_SCALE <= 90, h)
        stretch_x = np.nonzero(a[0, 1:-1, 3] > 0)[0]                      # the nine-patch's stretch marks, top row
        self.assertGreater(stretch_x.min(), w * 0.1)                     # the left roll stays whole
        self.assertLess(stretch_x.max(), w * 0.9)                        # and the right one
        middle = art[h // 2, w // 2]
        self.assertEqual(255, middle[3])
        self.assertGreaterEqual(_contrast(INK, tuple(middle[:3])), 4.5)
        self.assertEqual(0, art[0, 0, 3])                                # the rolls' corners see-through
        seal = np.asarray(Image.open(self.out / "General/Popup/WaitingSeal.png").convert("RGBA"), float)
        self.assertEqual(seal.shape[0], seal.shape[1])
        self.assertEqual(0, seal[0, 0, 3])
        c = seal[seal.shape[0] // 2, seal.shape[1] // 4]
        self.assertGreater(c[0], c[1] + 60)                              # red wax

    def _art(self, slot):
        img, _, _ = read_ninepatch(self.out / f"{slot}.9.png")
        return np.asarray(img.convert("RGBA")).astype(int)

    def test_neighbour_pane_is_the_designs_dark_plate_in_gold(self):
        """Owner 2026-12-11 "improve neightbors pane like design": the mock-up's dark brown pane in a gold rim, solid
        (not see-through like the map corner's plates), cream text"""
        r = SLOTS["OnlineScreen/NeighbourPanel"]
        self.assertEqual(("dark_gold_solid", LIGHT), (r.kind, r.text))
        a = self._art("OnlineScreen/NeighbourPanel")
        h, w = a.shape[:2]
        self.assertGreaterEqual(a[h // 2, w // 2, 3], 235, "solid")
        self.assertLess(a[h // 2, w // 2, :3].mean(), 50, "dark")
        self.assertGreater(a[h // 2, w // 2, 0], a[h // 2, w // 2, 2] + 8, "warm brown")
        self.assertEqual(255, a[h // 2, :6, 3].max(), "the gold rim")

    def test_go_to_buttons_are_small_dark_plates_in_gold(self):
        """The design's "Go to": small dark buttons in a thin gold rim, cream text"""
        for state in ("", "Pressed"):
            r = SLOTS[f"OnlineScreen/GoTo{state}"]
            self.assertTrue(r.kind.startswith("dark_gold_button"), r.kind)
            self.assertEqual(LIGHT, r.text)
            a = self._art(f"OnlineScreen/GoTo{state}")
            h, w = a.shape[:2]
            self.assertLessEqual(h * NINE_PATCH_SCALE, 40, "small")
            self.assertGreaterEqual(a[h // 2, w // 2, 3], 235)
        plain = self._art("OnlineScreen/GoTo")
        pressed = self._art("OnlineScreen/GoToPressed")
        self.assertGreater(pressed[pressed.shape[0] // 2, pressed.shape[1] // 2, :3].mean(),
                           plain[plain.shape[0] // 2, plain.shape[1] // 2, :3].mean() + 10, "lit when pressed")

    def test_date_and_tile_info_plates_are_half_see_through(self):
        """"please add opacity (i.e 50%) to background": the dark field at half opacity, the gold rim solid"""
        a = self._art("WorldScreen/TileInfoTable")
        h, w = a.shape[:2]
        self.assertTrue(115 <= a[h // 2, w // 2, 3] <= 140, a[h // 2, w // 2])
        self.assertEqual(255, a[h // 2, :6, 3].max(), "the rim stays solid")

    def test_top_bar_is_5px_taller(self):
        """"increase top bar height (i.e 5px) so it has some paddings": 10 art px more, split top and bottom"""
        self.assertEqual(40, sum(SLOTS["WorldScreen/TopBar/StatsTableOnly"].pad[1::2]))

    def test_top_bar_content_sits_in_the_middle(self):
        """Owner 2026-12-11 "fix vertical align on topbar items": the stats sit in the middle of the dark band, between
        its gold line and its rail (thick since "add this kind of bottom border")"""
        top, bottom = SLOTS["WorldScreen/TopBar/StatsTableOnly"].pad[1::2]
        img, _, _ = read_ninepatch(self.out / "WorldScreen/TopBar/StatsTableOnly.9.png")
        column = np.asarray(img.convert("RGBA"), float)[:, img.width // 2]
        field = [y for y in range(img.height) if column[y, 3] > 200 and column[y, :3].sum() < 150]
        last = next((a for a, b in zip(field, field[1:]) if b != a + 1), field[-1])   # the dark run down to the rail
        top_border, bottom_border = field[0], img.height - 1 - last   # the gold line; the rail and balls
        # the stats centre on the dark field between them: the padding is as uneven as the borders are
        self.assertLessEqual(abs((bottom - top) - (bottom_border - top_border)), 4, (top, bottom, top_border, bottom_border))

    def test_minimap_field_is_half_transparent(self):
        """Owner 2026-12-14 "fill those black areas to half transparent in mini map": the frame's dark field lets the map
        behind show through at half strength (it was solid and hid the 40% dark background the owner had asked for)"""
        from skinart.minimap import LEATHER
        img, _, _ = read_ninepatch(self.out / "WorldScreen/Minimap/Border.9.png")
        r, g, b, a = img.convert("RGBA").getpixel((img.width // 2, img.height // 2))
        self.assertLessEqual(max(abs(c - f) for c, f in zip((r, g, b), LEATHER)), 2, "resizing shifts it a step")
        self.assertAlmostEqual(128, a, delta=2)

    def test_minimap_background_adds_no_second_layer(self):
        """The background under the map sits on the half transparent field: clear, so the inside stays at half"""
        self.assertEqual("plain", SLOTS["WorldScreen/Minimap/Background"].kind, "the engine tints only the skin's own image")
        tint = config()["skinVariants"]["WorldScreen/Minimap/Background"]["tint"]
        self.assertAlmostEqual(0.0, tint["a"], places=2)

    def test_notifications_are_plain_sand_pills(self):
        """"remove frames on this kind of small notifications ... just notification style": a rounded sand pill, no
        bronze rim (its edge is the sand, not darker metal)"""
        for slot in ("WorldScreen/Notification", "OverviewScreen/NotificationOverviewTable/Notification"):
            self.assertEqual("pill", SLOTS[slot].kind, slot)
            a = self._art(slot)
            h, w = a.shape[:2]
            centre = a[h // 2, w // 2, :3]
            edge = a[h // 2, :w // 2][a[h // 2, :w // 2, 3] > 200][0, :3]
            self.assertLess(np.abs(edge - centre).max(), 12, f"{slot}: no rim")
            self.assertEqual(0, a[0, 0, 3], f"{slot}: rounded")
            self.assertGreater(centre.mean(), 170, f"{slot}: light, for the code's dark text")


if __name__ == "__main__":
    unittest.main()


class SkinFontsShipOnAndroid(unittest.TestCase):
    """Owner 2026-12-11: the phone drew the top bar in its own font, because the Android build drops assets/fonts."""

    def test_the_skin_fonts_are_in_a_folder_the_android_build_keeps(self):
        import re
        from skinart.slots import SKIN_KEYS
        repo = Path(__file__).resolve().parents[3]
        gradle = (repo / "android/build.gradle.kts").read_text()
        ignored = re.search(r'ignoreAssetsPattern\s*=\s*"([^"]*)"', gradle).group(1)
        dropped = {p.lstrip("!") for p in ignored.split(":")}
        for key in ("font", "titleFont"):
            path = SKIN_KEYS[key]
            self.assertNotIn(path.split("/")[0], dropped, f"{key} {path} is left out of the APK")
            self.assertTrue((repo / "android/assets" / path).is_file(), path)

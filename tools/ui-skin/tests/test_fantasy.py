import unittest

import numpy as np

from skinart import surface
from skinart.frames import CAST_STATES, FANTASY_HEIGHT, FANTASY_PLATES, MATERIALS, compose, frame_margins
from skinart.slots import LIGHT, NINE_PATCH_SCALE, SLOTS


def _column_step(a, x0, x1):
    solid = (a[:, x0, 3] > 250) & (a[:, x1, 3] > 250)
    return float(np.abs(a[solid, x0, :3] - a[solid, x1, :3]).mean())


def _lum(rgb):
    def lin(c):
        c = np.asarray(c, float) / 255
        return np.where(c <= 0.03928, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)
    rgb = np.asarray(rgb, float)
    return 0.2126 * lin(rgb[..., 0]) + 0.7152 * lin(rgb[..., 1]) + 0.0722 * lin(rgb[..., 2])


def _contrast(a, b):
    la, lb = _lum(a), _lum(b)
    return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)


class FantasyPlateTest(unittest.TestCase):
    """Owner 2026-12-10, main menu: mock-ups first, "make all borders very fantasy", taller buttons; "2a and 3b looks
    good", "try those": the dark face with dark scrollwork (darkscroll) and the gold face with the gold key band
    (goldkey), every state painted by Codex (~/Documents/unciv-ui-design/cast-buttons/fantasy.py); code only cuts them
    from the sheet, scales them and makes the middle repeat"""

    def test_every_state_is_painted(self):
        for name in FANTASY_PLATES:
            for state in CAST_STATES:
                self.assertEqual(f"buttons/fantasy/{name}_{state}.png", MATERIALS[f"fantasy_{name}@{state}"].file)

    def test_taller_than_todays_buttons(self):
        for name in FANTASY_PLATES:
            kind = f"fantasy_{name}"
            img = surface.piece(kind, "normal", FANTASY_HEIGHT)
            self.assertEqual(FANTASY_HEIGHT, img.height)
            self.assertGreaterEqual(FANTASY_HEIGHT * NINE_PATCH_SCALE, 1.25 * 68)   # today's menu button: 68 px
            self.assertEqual(2 * surface.cap(kind) + surface.tile(kind), img.width)

    def test_ornamented_ends_stay_whole(self):
        """The ends carry the big corner ornaments: they are never stretched, only the band between them repeats"""
        for name in FANTASY_PLATES:
            kind = f"fantasy_{name}"
            self.assertGreaterEqual(surface.cap(kind), 60, name)
            self.assertEqual(frame_margins(kind)[0], surface.cap(kind), name)
            # the nine-patch keeps those ends whole: its stretchable columns start after them
            left, _, right, _ = surface.stretch(kind, FANTASY_HEIGHT)
            self.assertEqual((surface.cap(kind), surface.cap(kind)), (left, right), name)

    def test_middle_repeats_and_joins_both_ends(self):
        for name in FANTASY_PLATES:
            kind = f"fantasy_{name}"
            cap, tile = surface.cap(kind), surface.tile(kind)
            for state in CAST_STATES:
                frame, band = surface.split(surface.piece(kind, state, FANTASY_HEIGHT), cap, tile)   # 2 columns apart
                f, b = np.asarray(frame, float), np.asarray(band, float)
                typical = np.mean([_column_step(b, x, x + 1) for x in range(tile - 1)])
                for left, right in ((b[:, -1:], b[:, :1]), (f[:, cap - 1:cap], b[:, :1]),
                                    (b[:, -1:], f[:, cap + 2:cap + 3])):
                    self.assertLessEqual(_column_step(np.concatenate([left, right], axis=1), 0, 1),
                                         2 * typical + 1, (name, state))

    def test_states_read_as_states(self):
        for name in FANTASY_PLATES:
            def face(state):
                a = np.asarray(compose(f"fantasy_{name}", None, state), float)
                h, w = a.shape[:2]
                return a[h * 2 // 5:h * 3 // 5, w * 2 // 5:w * 3 // 5, :3].reshape(-1, 3).mean(0)
            self.assertNotEqual(tuple(np.round(face("normal"))), tuple(np.round(face("disabled"))), name)

    def test_main_menu_wears_a_fantasy_plate(self):
        """The menu button's art pads its own content clear of the ornamented ends (framed: the code adds no padding),
        and its label and icon colours read on the face"""
        recipe = SLOTS["MainMenuScreen/MenuButton"]
        self.assertTrue(recipe.kind.startswith("fantasy_"))
        self.assertTrue(recipe.frame)
        self.assertGreater(recipe.pad[0], surface.cap(recipe.kind))
        self.assertGreater(recipe.pad[2], surface.cap(recipe.kind))
        a = np.asarray(compose(recipe.kind), float)
        h, w = a.shape[:2]
        face = a[h * 2 // 5:h * 3 // 5, w // 3:w * 2 // 3, :3].reshape(-1, 3)
        for colour in (recipe.text, recipe.icon):
            worst = min(_contrast(colour, px) for px in face[::7])
            self.assertGreaterEqual(worst, 4.5, colour)


def _piece(name, state):
    from PIL import Image
    from skinart.frames import MATERIALS_DIR
    return np.asarray(Image.open(MATERIALS_DIR / f"buttons/fantasy/{name}_{state}.png").convert("RGBA"), float)


class DarkKeyPlateTest(unittest.TestCase):
    """Owner 2026-12-10, after mock-ups: "increase height, as border became thicker" (the label had no room), then
    "use H3-dark, 116 but border frame looks like golden's", "dark plate plus gold key frame recolored to dark",
    "use K1 border + D0 content color": goldkey's painted frame in gunmetal around darkscroll's painted face"""

    def test_main_menu_wears_the_dark_key_plate(self):
        recipe = SLOTS["MainMenuScreen/MenuButton"]
        self.assertEqual("fantasy_darkkey", recipe.kind)
        self.assertEqual(LIGHT, recipe.text)
        self.assertEqual(LIGHT, recipe.icon)

    def test_menu_button_is_116_tall_with_room_inside_the_border(self):
        recipe = SLOTS["MainMenuScreen/MenuButton"]
        self.assertEqual(116, recipe.min_size[1])
        band = FANTASY_PLATES["darkkey"][1] * FANTASY_HEIGHT / 176 * NINE_PATCH_SCALE   # border band, on screen
        self.assertGreaterEqual(recipe.min_size[1] - 2 * band, 75)   # the face: 54 at 88 tall, the label had no room

    def test_frame_is_the_gold_key_shape_in_dark_metal(self):
        for state in CAST_STATES:
            dark, gold = _piece("darkkey", state), _piece("goldkey", state)
            self.assertEqual(gold.shape, dark.shape)
            self.assertLess(np.abs(dark[..., 3] - gold[..., 3]).mean(), 1, state)   # same outline and ornaments
            frame = (dark[..., 3] > 250)
            frame[40:136, 60:582] = False   # outside the face
            rgb = dark[frame, :3]
            self.assertLess((rgb.max(1) - rgb.min(1)).mean(), 12, state)   # grey metal, no gold left
            self.assertLess(rgb.mean(), gold[frame, :3].mean(), state)      # darker than the gold

    def test_face_is_the_dark_plates_face(self):
        for state in CAST_STATES:
            dark, scroll = _piece("darkkey", state), _piece("darkscroll", state)
            mid = (slice(60, 116), slice(200, 442))
            self.assertLess(np.abs(dark[mid][..., :3].mean((0, 1)) - scroll[mid][..., :3].mean((0, 1))).max(), 3, state)
            self.assertGreater(dark[mid][..., :3].mean(2).std(), 0.7 * scroll[mid][..., :3].mean(2).std(), state)

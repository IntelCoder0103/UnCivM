import unittest

import numpy as np
from PIL import Image
from scipy import ndimage

from skinart import surface
from skinart.frames import CAST_METALS, CAST_STATES, MATERIALS, compose
from skinart.surface import CAP, HEIGHT, TILE, dress, face_mask, load_detail, piece, split

KINDS = ("bronze", "steel", "emerald", "crimson", "gold", "silver")


def _ramp(width=2 * CAP + TILE, height=HEIGHT):
    """A piece whose red channel is its column number, fully opaque: joins show as jumps in the numbers"""
    a = np.zeros((height, width, 4), np.uint8)
    a[..., 0] = np.minimum(np.arange(width), 255)[None, :]
    a[..., 3] = 255
    return Image.fromarray(a, "RGBA")


def _red(img, x):
    return float(np.asarray(img, float)[:, x, 0].mean())


def _column_step(a, x0, x1):
    """Mean colour difference between two columns of an RGBA array (solid pixels in both)"""
    solid = (a[:, x0, 3] > 250) & (a[:, x1, 3] > 250)
    return float(np.abs(a[solid, x0, :3] - a[solid, x1, :3]).mean())


class ButtonSurfaceTest(unittest.TestCase):
    """Owner 2026-12-09: today's buttons, same border, colour and shape, with a brushed metal surface (from the CC0
    photo Metal011) on the face. The surface repeats every TILE art px, so the game tiles the middle"""

    def test_detail_repeats_without_a_jump(self):
        d = load_detail()
        self.assertEqual((HEIGHT, TILE), d.shape)
        typical = np.abs(np.diff(d, axis=1)).mean()
        self.assertLessEqual(np.abs(d[:, -1] - d[:, 0]).mean(), 1.5 * typical)

    def test_band_starts_where_the_left_end_stops(self):
        frame, band = split(_ramp())
        self.assertEqual(_red(frame, CAP - 1) + 1, _red(band, 0))

    def test_right_end_carries_on_from_the_band(self):
        frame, band = split(_ramp())
        self.assertEqual(TILE, band.width)
        self.assertEqual(_red(band, TILE - 1) + 1, _red(frame, CAP + 2))

    def test_frame_is_the_two_ends_with_a_see_through_middle(self):
        frame, _ = split(_ramp())
        self.assertEqual((2 * CAP + 2, HEIGHT), frame.size)
        self.assertEqual(0, np.asarray(frame)[:, CAP:CAP + 2, 3].max())

    def test_only_the_face_changes(self):
        for kind in KINDS:
            plain = compose(kind, (2 * CAP + TILE, HEIGHT), "normal")
            dressed = np.asarray(dress(plain), float)
            before = np.asarray(plain, float)
            outside = face_mask(plain) == 0
            self.assertEqual(0, np.abs(dressed - before)[outside].max(), kind)    # border and bevel untouched
            self.assertGreater(np.abs(dressed - before)[~outside].mean(), 1, kind)  # the face has a surface

    def test_face_stays_inside_the_border(self):
        for kind in KINDS:
            plain = compose(kind, (2 * CAP + TILE, HEIGHT), "normal")
            mask = face_mask(plain) > 0
            solid = np.asarray(plain)[..., 3] > 0
            inside = ndimage.distance_transform_edt(solid)
            self.assertGreaterEqual(inside[mask].min(), 6, kind)          # clear of the metal border
            self.assertGreaterEqual(mask[:, mask.shape[1] // 2].mean(), .55, kind)  # most of the height is face

    def test_pieces_tile_and_join_without_a_seam(self):
        for kind in KINDS:
            for state in ("normal", "hover", "pressed", "disabled"):
                frame, band = split(piece(kind, state))
                f, b = np.asarray(frame, float), np.asarray(band, float)
                typical = np.mean([_column_step(b, x, x + 1) for x in range(TILE - 1)])
                wrap = np.dstack([b[..., :][:, -1:], b[:, :1]]).reshape(HEIGHT, 2, 4)
                self.assertLessEqual(_column_step(wrap, 0, 1), 2 * typical + 1, (kind, state))
                left = np.concatenate([f[:, CAP - 1:CAP], b[:, :1]], axis=1)
                self.assertLessEqual(_column_step(left, 0, 1), 2 * typical + 1, (kind, state))
                right = np.concatenate([b[:, -1:], f[:, CAP + 2:CAP + 3]], axis=1)
                self.assertLessEqual(_column_step(right, 0, 1), 2 * typical + 1, (kind, state))

    def test_stretch_keeps_the_border_rows(self):
        from skinart.frames import frame_margins
        for kind in KINDS:
            left, top, right, bottom = surface.stretch(kind)
            self.assertEqual((CAP, CAP), (left, right))
            self.assertEqual(frame_margins(kind)[1::2], (top, bottom))



def _lum(rgb):
    return np.asarray(rgb, float)[..., :3] @ np.array([0.299, 0.587, 0.114])


BAR_KINDS = {"topbar": 64, "topbar_top": 34, "topbar_bottom": 34}  # art heights of the slots that use them


class TopBarSurfaceTest(unittest.TestCase):
    """Owner 2026-12-09: "remove borders on topbar (only bottom keep), and add such surface on it": light sand to the
    top and to both sides, the metal band only along the bottom, straight across; the sand brushed"""

    def test_metal_only_along_the_bottom(self):
        for kind in ("topbar", "topbar_bottom"):
            a = np.asarray(piece(kind, "normal", BAR_KINDS[kind]), float)
            h, w = a.shape[:2]
            self.assertEqual(255, a[..., 3].min(), kind)                       # no cut corners
            self.assertGreater(_lum(a[0]).mean(), 170, kind)                   # sand at the top
            self.assertGreater(_lum(a[h // 3, :4]).mean(), 170, kind)          # and at both sides
            self.assertGreater(_lum(a[h // 3, -4:]).mean(), 170, kind)
            self.assertLess(_lum(a[-3]).mean(), 120, kind)                     # metal along the bottom...
            self.assertLess(np.abs(a[-3] - a[-3, w // 2]).max(), 1, kind)      # ...one straight band

    def test_stats_row_is_all_sand(self):
        a = np.asarray(piece("topbar_top", "normal", BAR_KINDS["topbar_top"]), float)
        self.assertGreater(_lum(a).min(), 150)

    def test_sand_is_brushed_metal_untouched(self):
        for kind, h in BAR_KINDS.items():
            plain = np.asarray(piece(kind, "normal", h, dressed=False), float)
            a = np.asarray(piece(kind, "normal", h), float)
            sand = surface.bar_sand_rows(plain)
            self.assertGreater(np.abs(a - plain)[:sand].mean(), 1, kind)
            if sand < h:  # the stats row is all sand
                self.assertEqual(0, np.abs(a - plain)[sand:].max(), kind)

    def test_bar_tiles_and_joins_without_a_seam(self):
        for kind, h in BAR_KINDS.items():
            cap = surface.cap(kind)
            frame, band = split(piece(kind, "normal", h), cap, surface.tile(kind))
            f, b = np.asarray(frame, float), np.asarray(band, float)
            self.assertEqual((2 * cap + 2, h), frame.size)
            typical = np.mean([_column_step(b, x, x + 1) for x in range(b.shape[1] - 1)])
            for left, right in ((b[:, -1:], b[:, :1]), (f[:, cap - 1:cap], b[:, :1])):
                self.assertLessEqual(_column_step(np.concatenate([left, right], axis=1), 0, 1), 2 * typical + 1, kind)

    def test_bar_stretch_keeps_the_bottom_metal(self):
        self.assertEqual(0, surface.stretch("topbar_top", 34)[3])
        for kind in ("topbar", "topbar_bottom"):
            l, t, r, b = surface.stretch(kind, BAR_KINDS[kind])
            self.assertEqual((surface.cap(kind), 0, surface.cap(kind)), (l, t, r), kind)
            a = np.asarray(piece(kind, "normal", BAR_KINDS[kind], dressed=False), float)
            self.assertEqual(BAR_KINDS[kind] - surface.bar_sand_rows(a), b, kind)



class WoodBarTest(unittest.TestCase):
    """Owner 2026-12-09: "for top bar let's use light wood (wood095)", after "but textures looks repeating", then
    "or use this" (the first preview's fine straight grain): the grain of the CC0 photo Wood095 on the bar's light sand
    colour, the whole photo in one tile 320 art px wide (160 on screen, the preview's scale), so it repeats without a
    seam; the game tiles it at its own width and cuts off the last (skin key bandCrop) instead of squeezing"""

    def test_wood_is_one_wide_tile_that_repeats_without_a_jump(self):
        d = surface.load_detail("wood")
        self.assertEqual((surface.BAR_HEIGHT, surface.BAR_TILE), d.shape)
        self.assertEqual(320, surface.BAR_TILE)
        typical = np.abs(np.diff(d, axis=1)).mean()
        self.assertLessEqual(np.abs(d[:, -1] - d[:, 0]).mean(), 2 * typical)

    def test_grain_runs_along_the_bar(self):
        """Owner: "why top bar doesn't look like what i gave you before?" - the preview's long straight streaks, not
        the photo's curved rings: a column still looks like the one 24 px further along (the photo unsquashed: 0.3)"""
        d = surface.load_detail("wood")
        for rows in (d, d[:34]):  # the whole tile, and the rows the stats row shows
            ahead = np.roll(rows, -24, axis=1)
            same = np.mean([np.corrcoef(rows[:, x], ahead[:, x])[0, 1] for x in range(rows.shape[1])])
            self.assertGreaterEqual(same, 0.45)
        self.assertLess(np.abs(np.diff(d, axis=1)).mean(), np.abs(np.diff(d, axis=0)).mean())

    def test_bars_take_the_wood_with_thin_ends(self):
        for kind, h in BAR_KINDS.items():
            self.assertEqual(("wood", surface.BAR_TILE), (surface.detail_name(kind), surface.tile(kind)), kind)
            self.assertLessEqual(surface.cap(kind), 2, kind)
            frame, band = split(piece(kind, "normal", h), surface.cap(kind), surface.tile(kind))
            self.assertEqual((surface.BAR_TILE, h), band.size, kind)


CAST, STATES = CAST_METALS, CAST_STATES
OUTLINED = tuple(m for m in CAST if m != "brightsilver")   # the main menu's silver has no black outline


class CastMetalTest(unittest.TestCase):
    """Owner 2026-12-09: the relief icons' material for the buttons ("what you did for icons", "generate with codex",
    "use C", "update button looks more whiter", "redesign buttons again with similar way - various metals", "all art
    work, use codex"): every kind and every state painted by Codex (~/Documents/unciv-ui-design/cast-buttons,
    metals.py), used as painted; code only scales them and makes the middle repeat"""

    def test_every_state_is_painted(self):
        for metal in CAST:
            for state in STATES:
                kind = surface.cast_kind(metal)
                # disabled: the normal piece dulled (owner 2026-12-13, A), not Codex's grey one
                painted = "normal" if state == "disabled" and metal not in ("whitesilver", "brightsilver",
                                                                             "chromesilver") else state
                self.assertEqual(f"buttons/cast/{metal}_{painted}.png", MATERIALS[f"{kind}@{state}"].file)
                plain = np.asarray(compose(kind, (2 * CAP + TILE, HEIGHT), state))
                a = np.asarray(piece(kind, state))
                self.assertEqual(0, np.abs(a[:, :CAP].astype(int) - plain[:, :CAP]).max(), (metal, state))

    def test_middle_repeats_and_joins_both_ends(self):
        for metal in CAST:
            for state in STATES:
                frame, band = split(piece(surface.cast_kind(metal), state))
                f, b = np.asarray(frame, float), np.asarray(band, float)
                typical = np.mean([_column_step(b, x, x + 1) for x in range(TILE - 1)])
                for left, right in ((b[:, -1:], b[:, :1]), (f[:, CAP - 1:CAP], b[:, :1]),
                                    (b[:, -1:], f[:, CAP + 2:CAP + 3])):
                    self.assertLessEqual(_column_step(np.concatenate([left, right], axis=1), 0, 1), 2 * typical + 1,
                                         (metal, state))

    def test_states_read_as_states(self):
        def face(metal, state):
            a = np.asarray(piece(surface.cast_kind(metal), state), float)
            return a[35:65, CAP:CAP + TILE, :3].reshape(-1, 3).mean(0)
        for metal in CAST:
            normal, pressed, disabled = face(metal, "normal"), face(metal, "pressed"), face(metal, "disabled")
            self.assertLess(_lum(pressed[None])[0], _lum(normal[None])[0], metal)
            self.assertLessEqual(np.ptp(disabled), np.ptp(normal) + 2, metal)   # greyed: no more colourful

    def test_main_menu_metal_is_whiter_than_c(self):
        a = np.asarray(piece(surface.cast_kind("whitesilver"), "normal"), float)
        self.assertGreaterEqual(_lum(a[35:65, CAP:CAP + TILE, :3].reshape(-1, 3).mean(0)[None])[0], 205)

    def test_dark_outline(self):
        for metal in OUTLINED:
            a = np.asarray(piece(surface.cast_kind(metal), "normal"), float)
            self.assertLess(_lum(a[HEIGHT // 2, :2, :3]).mean(), 80, metal)

    def test_main_menu_rim_is_thicker(self):
        """Owner 2026-12-10: "border is too thin when it rendered on main screen": the main menu's metal keeps Codex's
        painting, its rim (outline, bevel, chamfer) drawn wider than the other metals' on every side"""
        def rim(metal, axis):
            a = np.asarray(piece(surface.cast_kind(metal), "normal"), float)
            lum = _lum(a[..., :3].reshape(-1, 3)).reshape(a.shape[:2])
            line = lum[HEIGHT // 2, :] if axis == 0 else lum[:, CAP + TILE // 2]
            face = np.median(lum[HEIGHT // 2 - 8:HEIGHT // 2 + 8, CAP:CAP + TILE])
            near = np.abs(line - face) < 12
            return next(i for i in range(len(line) - 4) if near[i:i + 4].all())
        for axis in (0, 1):
            self.assertGreaterEqual(rim("brightsilver", axis), 1.4 * rim("silver", axis), axis)
            # the dark main menu (owner 2026-12-10 "dark button on the main menu"): Codex's steel, its rim as wide
            self.assertGreaterEqual(rim("menusteel", axis), 1.4 * rim("steel", axis), axis)

    def test_dark_main_menu_is_the_painted_steel(self):
        for state in STATES:
            self.assertEqual(f"buttons/cast/steel_{state}.png", MATERIALS[f"{surface.cast_kind('menusteel')}@{state}"].file)

    def test_main_menu_has_no_black_outline(self):
        """Owner 2026-12-10, on the main menu's silver: "but why see black outline?": its edge is the silver bevel"""
        for state in STATES:
            a = np.asarray(piece(surface.cast_kind("brightsilver"), state), float)
            h, w = a.shape[:2]
            mid_rows, mid_cols = slice(h // 4, 3 * h // 4), slice(w // 4, 3 * w // 4)
            for side, strip in {"left": a[mid_rows, :4], "right": a[mid_rows, -4:],
                                "top": a[:4, mid_cols], "bottom": a[-4:, mid_cols]}.items():
                solid = strip[..., 3] >= 128
                self.assertTrue(solid.any(), (state, side))
                self.assertGreaterEqual(np.median(_lum(strip[solid][:, :3])), 90, (state, side))

    def test_outline_is_solid_and_clean_on_every_side(self):
        """Owner 2026-12-10 (phone crop of the main menu's left ends): Codex lights the art from the upper left, so the
        left outline is thin, and keying out the magenta left it half see-through and pink; on bright silver over the
        map it all but vanished. Every side reads as a dark outline over a light map, with no magenta in the edge"""
        for metal in OUTLINED:
            for state in STATES:
                a = np.asarray(piece(surface.cast_kind(metal), state), float)
                over = a[..., :3] * a[..., 3:] / 255 + 200 * (1 - a[..., 3:] / 255)   # on a light map
                h, w = a.shape[:2]
                mid_rows, mid_cols = slice(h // 4, 3 * h // 4), slice(w // 4, 3 * w // 4)
                sides = {"left": over[mid_rows, :3], "right": over[mid_rows, -3:],
                         "top": over[:3, mid_cols].transpose(1, 0, 2), "bottom": over[-3:, mid_cols].transpose(1, 0, 2)}
                for side, strip in sides.items():   # strip: along the side x the 3 outermost lines
                    darkest = _lum(strip.reshape(-1, 3)).reshape(strip.shape[:2]).min(1)
                    self.assertLessEqual(np.median(darkest), 40, (metal, state, side))
                edge = (a[..., 3] > 0) & ~ndimage.binary_erosion(a[..., 3] > 0, iterations=3)
                r, g, b = (a[..., i][edge] for i in range(3))
                self.assertLessEqual(np.percentile(np.minimum(r, b) - g, 95), 10, (metal, state, "pink edge"))


if __name__ == "__main__":
    unittest.main()

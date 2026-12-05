import unittest

import numpy as np

from skinart.frames import MATERIALS, STATES, compose, frame_margins

BUTTON = (104, 100)  # Minimal's button minimum size at 2x


def _rgba(img):
    return np.asarray(img.convert("RGBA"), float)


def _lum(a):
    return a[..., :3] @ np.array([0.299, 0.587, 0.114])


def _opaque_mean_lum(img):
    a = _rgba(img)
    return _lum(a)[a[..., 3] > 200].mean()


def _saturation(a):
    rgb = a[..., :3] / 255
    mx, mn = rgb.max(-1), rgb.min(-1)
    return np.where(mx > 0, (mx - mn) / np.maximum(mx, 1e-9), 0)


class FramesTest(unittest.TestCase):
    def test_top_bar_halves_stack_into_one_framed_bar(self):
        """Step 5, the world screen's top bar (light sand in a metal frame): its stats row takes the top half of the
        bar piece, its resources row the bottom half, so the two rows read as one bar; the side fillers take all
        of it. The middle is one flat sand, with no rivets where the menu and Overview buttons sit"""
        size = (400, 80)
        whole = _rgba(compose("topbar", size))
        top = _rgba(compose("topbar_top", (400, 40)))
        bottom = _rgba(compose("topbar_bottom", (400, 40)))
        h, w = whole.shape[:2]
        sand = whole[h // 2, w // 2]
        self.assertGreater(_lum(sand), 180)                                  # light sand
        self.assertLess(_lum(top[10, w // 2]), 120)                          # metal along the top...
        self.assertLess(_lum(bottom[-6, w // 2]), 120)                       # ...and the bottom
        np.testing.assert_array_equal(top[-1, w // 2], sand)                 # the halves meet in sand
        np.testing.assert_array_equal(bottom[0, w // 2], sand)
        l, t, r, b = frame_margins("topbar")
        inside = whole[t + 1:h - b - 1, 16:w - 16]                           # clear of the frame: flat
        self.assertLess(np.abs(_lum(inside) - _lum(sand)).max(), 12)

    def test_states_share_size_and_margins(self):
        for kind in ("bronze", "gold", "crimson", "tab", "field", "dropdown", "check"):
            sizes = {compose(kind, BUTTON, state).size for state in STATES}
            self.assertEqual(1, len(sizes), kind)
        # a widget's sibling pieces (selected tab, ticked box) line up with the plain one
        for plain, sibling in (("tab", "tab_active"), ("check", "check_on")):
            self.assertEqual(frame_margins(plain), frame_margins(sibling))
            self.assertEqual(compose(plain, BUTTON).size, compose(sibling, BUTTON).size)
        # every button kind has the same frame, so styles can be swapped without moving text
        self.assertEqual(1, len({frame_margins(k) for k in ("bronze", "gold", "silver", "steel", "crimson", "emerald")}))

    def test_corners_identical_across_states_except_tone(self):
        normal = compose("bronze", BUTTON, "normal")
        for state in ("hover", "pressed", "disabled", "pale"):
            other = compose("bronze", BUTTON, state)
            np.testing.assert_array_equal(_rgba(normal)[..., 3], _rgba(other)[..., 3], state)
        self.assertGreater(_opaque_mean_lum(compose("bronze", BUTTON, "hover")), _opaque_mean_lum(normal) + 3)
        self.assertLess(_opaque_mean_lum(compose("bronze", BUTTON, "pressed")), _opaque_mean_lum(normal) - 3)
        gold, gold_off = _rgba(compose("gold", BUTTON)), _rgba(compose("gold", BUTTON, "disabled"))
        self.assertLess(_saturation(gold_off)[gold_off[..., 3] > 200].mean(), _saturation(gold)[gold[..., 3] > 200].mean() - 0.1)

    def test_fill_centre_is_calm(self):
        """No texture where text sits: along each row the centre is one colour; panels are flat altogether"""
        for kind in ("window", "inner", "bronze", "gold", "field", "dropdown", "tab", "tab_active"):
            a = _rgba(compose(kind, (300, 200)))
            l, t, r, b = frame_margins(kind)
            centre = _lum(a[t:a.shape[0] - b, l:a.shape[1] - r])
            self.assertLess(centre.std(axis=1).max(), 2, kind)
            if kind in ("window", "inner"):
                self.assertLess(centre.std(), 6, kind)

    def test_pale_is_greyscale(self):
        for kind in ("bronze", "window"):
            a = _rgba(compose(kind, BUTTON, "pale"))
            self.assertLess(_saturation(a)[a[..., 3] > 200].mean(), 0.08, kind)
            self.assertGreater(_lum(a)[a[..., 3] > 200].min(), 120, kind)  # light rim: tints stay readable

    def test_no_magenta_fringe(self):
        """Codex paints on magenta; no purple pixels may survive on any edge"""
        for kind in MATERIALS:
            a = _rgba(compose(kind))
            seen = a[..., 3] > 20
            purple = (a[..., 0] > a[..., 1] + 50) & (a[..., 2] > a[..., 1] + 50)
            self.assertEqual(0, int((seen & purple).sum()), kind)

    def test_slider_parts(self):
        track, fill, knob = compose("slider_track", (64, 24)), compose("slider_fill", (64, 24)), compose("slider_knob")
        self.assertEqual(track.height, fill.height)
        self.assertGreater(knob.height, track.height)
        k = _rgba(knob)
        for x, y in ((0, 0), (k.shape[1] - 1, 0), (0, k.shape[0] - 1), (k.shape[1] - 1, k.shape[0] - 1)):
            self.assertLess(k[y, x, 3], 30)  # an oval gem: the track behind it is cut away
        self.assertGreater(_lum(_rgba(fill))[fill.height // 2].max(), _lum(_rgba(track))[track.height // 2].max() + 60)

    def test_buttons_have_the_designs_border(self):
        """Owner: "border of buttons is not same as design". Every kind wears the design sheet's button frame
        (dark line, bronze bevel band, dark line); only its face and the band's tint change"""
        from skinart.frames import _load
        design = _rgba(_load("sandmetal/button.png"))
        h, w = design.shape[:2]
        for kind in ("bronze", "gold", "silver", "steel", "crimson", "emerald"):
            a = _rgba(compose(kind))
            self.assertEqual((w, h), (a.shape[1], a.shape[0]), kind)
            np.testing.assert_array_equal(design[..., 3] > 127, a[..., 3] > 127, kind)  # same outline
            # same bevel shading across the top band: bright highlight rows, then the dark inner line
            band = _lum(a[:12, w // 2])
            self.assertLess(band[9], band[5] - 60, kind)
        bronze = _rgba(compose("bronze"))
        np.testing.assert_allclose(bronze[h // 2, 2, :3], design[h // 2, 2, :3], atol=8)  # bronze is the design itself
        gold, silver = _rgba(compose("gold")), _rgba(compose("silver"))
        self.assertGreater(gold[h // 2, w // 2, 0], gold[h // 2, w // 2, 2] + 60)    # gold face stays gold
        self.assertLess(abs(silver[h // 2, w // 2, 0] - silver[h // 2, w // 2, 2]), 25)  # silver stays neutral

    def test_drop_down_list_is_plain(self):
        """Owner: "for select option, make it simple" - a flat highlight bar and a plain dark list with a thin edge"""
        bar = _rgba(compose("list_selection", (52, 40)))
        self.assertTrue((bar[..., 3] == 255).all())                     # square corners, no frame
        self.assertEqual(1, len(np.unique(bar[..., :3].reshape(-1, 3), axis=0)))  # one flat colour
        panel = _rgba(compose("list_background", (64, 64)))
        self.assertTrue((panel[..., 3] == 255).all())
        edge, inside = panel[0, 32, :3], panel[32, 32, :3]
        self.assertGreater(_lum(edge), _lum(inside) + 40)               # a light bronze edge around a dark inside
        self.assertEqual(1, len(np.unique(panel[6:-6, 6:-6, :3].reshape(-1, 3), axis=0)))  # flat inside
        l, t, r, b = frame_margins("list_background")
        self.assertTrue((panel[:4, 32, :3] == edge).all())              # the edge: one 4 art px line...
        self.assertTrue((panel[4:t, 32, :3] == inside).all())           # ...then the flat inside, still in the caps

    def test_tabs_solid_and_selected_highlighted(self):
        """Owner: "make all tabs solid as default, and highlight when selected" - dark metal tabs; highlight B: the
        selected one is the light sand tab of the same shape"""
        plain, selected = _rgba(compose("tab_active", BUTTON)), _rgba(compose("tab", BUTTON))
        self.assertGreater(((plain[..., 3] > 127) == (selected[..., 3] > 127)).mean(), 0.99)  # the same shape
        h, w = plain.shape[:2]
        self.assertLess(_lum(plain[h // 2, w // 2]), 100)                              # solid dark
        self.assertGreater(_lum(selected[h // 2, w // 2]), _lum(plain[h // 2, w // 2]) + 60)  # clearly highlighted
        self.assertGreater(_lum(selected[h // 2, w // 2]), 180)                          # light sand

    def test_paper_frame_has_a_burnt_edge_inside_the_rim(self):
        """The text panes' frame: the sand inside its rim darkens towards the rim (burnt edge, following the cut
        corners), so the tiled paper and its stretched vignette inside continue it without a light seam"""
        plain, burnt = _rgba(compose("inner", (120, 120))), _rgba(compose("paper_frame", (120, 120)))
        np.testing.assert_array_equal(plain[..., 3], burnt[..., 3])              # same shape
        self.assertEqual(frame_margins("inner"), frame_margins("paper_frame"))
        l, t, r, b = frame_margins("paper_frame")
        mid = burnt.shape[0] // 2
        just_inside_rim, cap_edge = _lum(burnt[mid, 10]), _lum(burnt[mid, l - 1])
        self.assertLess(just_inside_rim, cap_edge - 15)                           # darker towards the rim
        self.assertLess(cap_edge, _lum(plain[mid, l - 1]) - 20)                   # already darkened at the cap edge
        np.testing.assert_allclose(burnt[mid, 2], plain[mid, 2], atol=1)          # the rim itself untouched

    def test_size_is_exact_when_caps_fit(self):
        self.assertEqual(BUTTON, compose("bronze", BUTTON).size)
        self.assertEqual((80, 60), compose("dropdown", (80, 60)).size)
        self.assertEqual((62, 62), compose("check").size)


if __name__ == "__main__":
    unittest.main()

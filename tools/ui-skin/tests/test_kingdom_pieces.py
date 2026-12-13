import unittest

import numpy as np

from skinart import kingdom_pieces as k
from skinart.slots import PLAIN_IMAGES, SLOTS


class KingdomPiecesTest(unittest.TestCase):
    """Owner 2026-12-11, world map look 1 ("living kingdom"): villages, the player's castle, name ribbons and the gold
    frame of the player's hex, cut from Codex's sheet"""

    def _clean(self, img, name):
        a = np.asarray(img).astype(int)
        purple = (a[..., 0] > a[..., 1] + 50) & (a[..., 2] > a[..., 1] + 50) & (a[..., 3] > 60)
        self.assertLess(int(purple.sum()), a.shape[0] * a.shape[1] * 0.002, name)

    def test_villages_and_castle(self):
        for name in k.BOXES:
            img = k.piece(name)
            self.assertEqual(k.WIDTHS[name], img.width, name)
            a = np.asarray(img)
            self.assertEqual(0, a[0, 0, 3], name)                        # cut out, not a box
            # no box past the sheet's edge (PIL fills it black: a black line on the map)
            for edge in (a[0, :, 3], a[-1, :, 3], a[:, 0, 3], a[:, -1, 3]):
                self.assertLess(int((edge > 200).mean() * 100), 50, name)
            self.assertGreater((a[..., 3] > 200).mean(), 0.3, name)      # but mostly the painting
            self._clean(img, name)
            self.assertIn(f"{k.FOLDER}/{name}", PLAIN_IMAGES, name)
        self.assertGreater(k.piece("Castle").height, k.piece("Village1").height)

    def test_ribbons_hold_the_names(self):
        for kind, slot, text in (("ribbon_dark", "OnlineScreen/NameTag", (245, 218, 168)),
                                 ("ribbon_gold", "OnlineScreen/MyNameTag", (58, 38, 10))):
            r = SLOTS[slot]
            self.assertEqual(kind, r.kind, slot)
            self.assertEqual(text, tuple(r.ink[:3]) if r.ink else None, slot)
            img = k.ribbon(kind)
            self._clean(img, kind)
            a = np.asarray(img).astype(float)
            band = a[img.height // 2, img.width // 2]
            self.assertEqual(255, band[3], kind)

    def test_frame_follows_the_hexagon_with_room_for_its_glow(self):
        img = k.frame()
        sx = k.HEXAGON[0] / k.FRAME_BOX[2]
        self.assertAlmostEqual(k.HEXAGON[0] + 2 * k.FRAME_MARGIN * sx, img.width, delta=2)
        a = np.asarray(img)
        self.assertEqual(0, a[img.height // 2, img.width // 2, 3])     # the hex itself shows through
        self.assertEqual(255, a[img.height // 2, :img.width // 8, 3].max())  # the gold along its side
        self.assertIn(f"{k.FOLDER}/Frame", PLAIN_IMAGES)

    def test_frame_edges_are_clear(self):
        # its crop runs past the sheet's bottom: that must be keyed like magenta, not black (seen as a black line on the map)
        a = np.asarray(k.frame())[..., 3]
        for edge, row in (("top", a[0]), ("bottom", a[-1]), ("left", a[:, 0]), ("right", a[:, -1])):
            self.assertLess(int(row.max()), 40, edge)


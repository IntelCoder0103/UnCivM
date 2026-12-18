import unittest
from pathlib import Path

import numpy as np
from PIL import Image

from terrainart import sets, textures
from terrainart.geometry import TILE


class SetsTest(unittest.TestCase):
    def tearDown(self):
        sets.use("Modern")

    def test_modern_is_the_default_and_keeps_its_paths(self):
        s = sets.active()
        self.assertEqual(s.name, "Modern")
        self.assertEqual(s.atlas.name, "Images.ModernTerrain")
        self.assertEqual(s.config.name, "Modern.json")
        self.assertEqual(s.fallback, "HexaRealm")
        self.assertFalse(s.textures)

    def test_realistic_has_its_own_atlas_work_folder_and_falls_back_to_modern(self):
        s = sets.use("Realistic")
        self.assertIs(sets.active(), s)
        self.assertEqual(s.atlas.name, "Images.RealisticTerrain")
        self.assertEqual(s.config.name, "Realistic.json")
        self.assertEqual(s.fallback, "Modern")  # resources, improvements, wonders come from Modern until repainted
        self.assertTrue(s.textures)
        self.assertNotEqual(s.work, sets.SETS["Modern"].work)

    def test_unknown_set_is_refused(self):
        with self.assertRaises(KeyError):
            sets.use("Shiny")

    def test_install_writes_under_the_set_name(self):
        import tempfile
        from terrainart.tileset import install
        with tempfile.TemporaryDirectory() as d:
            written = install({"Grassland": Image.new("RGBA", (4, 4))}, "Tiles", Path(d), name="Realistic")
            self.assertEqual(written, [Path(d) / "TileSets/Realistic/Tiles/Grassland.png"])

    def test_config_names_its_fallback(self):
        import json
        import tempfile
        from terrainart.tileset import write_config
        with tempfile.TemporaryDirectory() as d:
            write_config(Path(d) / "Realistic.json", fallback="Modern")
            config = json.loads((Path(d) / "Realistic.json").read_text())
            self.assertEqual(config["fallbackTileSet"], "Modern")
            self.assertIn("Grassland+Forest", config["ruleVariants"])


class TexturesTest(unittest.TestCase):
    def test_split_sheet_cuts_nine_cells_inside_the_white_gutters(self):
        sheet = Image.new("RGB", (300, 300), (255, 255, 255))
        for i in range(9):
            x, y = (i % 3) * 100, (i // 3) * 100
            sheet.paste((i * 20, 100, 50), (x + 3, y + 3, x + 97, y + 97))
        cells = textures.split_sheet(sheet, inset=6)
        self.assertEqual(len(cells), 9)
        for i, c in enumerate(cells):
            colours = {px for px in c.getdata()}
            self.assertEqual(colours, {(i * 20, 100, 50)})  # no white gutter left in any cell

    def test_flatten_removes_a_sheet_wide_gradient_but_keeps_mottling(self):
        rng = np.random.default_rng(1)
        h, w = 320, 500
        xs = np.mgrid[0:h, 0:w][1]
        mottling = 14 * np.sin(xs / 7.0)  # patches of a few dozen px: the mock-up's natural look
        a = 100 + 50 * xs / w + mottling + rng.normal(0, 4, (h, w))  # light falls off across the sheet
        img = Image.fromarray(np.clip(np.dstack([a] * 3), 0, 255).astype(np.uint8))
        out = np.asarray(textures.flatten(img), np.float32)[..., 0]
        left, right = out[60:260, 100:200].mean(), out[60:260, 300:400].mean()
        self.assertLess(abs(left - right), 6)
        self.assertLess(abs(out.mean() - np.asarray(img, np.float32).mean()), 3)
        self.assertGreater(out[60:260, 200:300].std(), 8)  # mottling stays

    def test_crop_is_tile_sized_and_differs_by_seed(self):
        swatch = Image.fromarray(np.random.default_rng(2).integers(0, 255, (330, 500, 3), dtype=np.uint8))
        a, b = textures.crop_from(swatch, 1), textures.crop_from(swatch, 2)
        self.assertEqual(a.shape, (TILE[1], TILE[0], 3))
        self.assertFalse(np.array_equal(a, b))
        self.assertTrue(np.array_equal(a, textures.crop_from(swatch, 1)))


class RealisticGroundTest(unittest.TestCase):
    def setUp(self):
        sets.use("Realistic")
        if not textures.has("Grassland"):
            self.skipTest("no Realistic swatches in work/realistic/textures (run textures-process)")

    def tearDown(self):
        sets.use("Modern")

    def test_ground_comes_from_the_texture(self):
        from terrainart.ground import paint_ground
        tile = np.asarray(paint_ground("Grassland", 5, grid=False), np.float32)
        centre = tile[60:110, 70:120, :3].reshape(-1, 3).mean(axis=0)
        self.assertLess(np.abs(centre - np.array(textures.mean_colour("Grassland"))).max(), 14)
        self.assertEqual(tile[0, 0, 3], 0)  # still cut to the hexagon

    def test_variants_are_different_windows(self):
        from terrainart.ground import ground_files
        files = ground_files("Desert")
        self.assertEqual(len(files), 6)
        a, b = (np.asarray(files[k], np.float32) for k in ("Desert", "Desert2"))
        self.assertGreater(np.abs(a - b).mean(), 3)

    def test_colour_of_a_terrain_is_its_texture_mean(self):
        from terrainart.ground import colour
        self.assertEqual(colour("Ocean"), textures.mean_colour("Ocean"))
        sets.use("Modern")
        from terrainart.ground import COLORS
        self.assertEqual(colour("Ocean"), COLORS["Ocean"])

    def test_bay_water_and_beach_on_a_coast_are_textured(self):
        from terrainart.painted import _sand, _water
        shape = (300, 400)
        water, sand = _water("Ocean", shape), _sand(shape)
        self.assertEqual(water.shape, shape + (3,))
        self.assertGreater(water.std(axis=(0, 1)).max(), 3)  # not one flat colour
        self.assertGreater(sand.std(axis=(0, 1)).max(), 3)
        sets.use("Modern")
        self.assertEqual(_water("Ocean", shape).shape, (3,))  # Modern keeps its flat colour


class RealisticObjectsTest(unittest.TestCase):
    def tearDown(self):
        sets.use("Modern")

    def test_object_prompt_uses_the_set_style(self):
        from terrainart.objects import build_object_prompt
        items = [("A", "a"), ("B", "b"), ("C", "c"), ("D", "d")]
        self.assertIn("tabletop", build_object_prompt(items, "x.png"))
        sets.use("Realistic")
        p = build_object_prompt(items, "x.png")
        self.assertIn("aerial photograph", p)
        self.assertNotIn("tabletop", p)
        self.assertNotIn("satin paint", p)

    def test_work_folder_and_approval_are_per_set(self):
        from terrainart.objects import status_key, work_dir
        self.assertEqual(work_dir(), sets.SETS["Modern"].work / "objects")
        self.assertEqual(status_key(), "status")
        sets.use("Realistic")
        self.assertEqual(work_dir(), sets.SETS["Realistic"].work / "objects")
        self.assertEqual(status_key(), "status-Realistic")

    def test_realistic_looks_drop_the_modern_flat_colours(self):
        from terrainart.objects import look_for
        o = {"image": "HillG", "look": "one low rounded hill covered in fresh green grass (RGB about 118,172,72), wide"}
        self.assertEqual(look_for(o), o["look"])
        sets.use("Realistic")
        self.assertEqual(look_for(o), "one low rounded hill covered in fresh green grass, wide")
        self.assertEqual(look_for(dict(o, **{"look-Realistic": "a real hill"})), "a real hill")


class AtlasPackingTest(unittest.TestCase):
    def test_every_set_folder_packs_trimmed(self):
        """Edges are full-tile images that are mostly empty: untrimmed, Realistic took 5 atlas pages where 3 do.
        Unit mirroring also needs trimmed regions (TrimmedRegionDrawable.contentCentreX)."""
        import json
        for ts in sets.SETS.values():
            for folder in (ts.atlas, ts.units.parents[2]):
                settings = folder / "TexturePacker.settings"
                self.assertTrue(settings.exists(), settings)
                config = json.loads(settings.read_text())
                self.assertTrue(config.get("stripWhitespaceX") and config.get("stripWhitespaceY"), settings)


class RealisticRiverTest(unittest.TestCase):
    def setUp(self):
        sets.use("Realistic")
        if not textures.has("Lakes"):
            self.skipTest("no Realistic swatches")

    def tearDown(self):
        sets.use("Modern")

    def test_river_winds_away_from_the_edge(self):
        """Owner 2026-12-16 agreed: rivers looked ruler-straight (one bank was the hex edge itself)."""
        from terrainart.edges import river_files
        img = np.asarray(river_files()["River-Bottom"], np.float32)
        water = (img[..., 3] > 200) & (img[..., 2] > img[..., 0] + 15)
        nearest, centre = [], []
        for x in range(62, 132, 4):
            ys = np.nonzero(water[:, x])[0]
            self.assertTrue(len(ys), x)
            nearest.append(167 - ys.max())       # px of land left between the hex edge and the water
            centre.append(ys.mean())
        self.assertGreater(max(nearest), 6, nearest)       # mid-side the channel leaves the edge
        self.assertGreater(max(centre) - min(centre), 6, centre)  # and its middle line swings
        self.assertLessEqual(167 - np.nonzero(water[:, 50])[0].max(), 3)  # back on the edge near the corners

    def test_river_water_is_the_lake_texture_not_flat_blue(self):
        from terrainart.edges import RIVER_WATER, river_files
        img = np.asarray(river_files()["River-Bottom"], np.float32)
        water = img[img[..., 3] > 250][:, :3]
        self.assertGreater(len(water), 200)
        self.assertGreater(water.std(axis=0).max(), 3)
        lake = np.array(textures.mean_colour("Lakes"))
        self.assertLess(np.abs(water.mean(axis=0) - lake).max(), np.abs(np.array(RIVER_WATER) - lake).max())


class RealisticLookTest(unittest.TestCase):
    """Owner 2026-12-15 on the first Realistic preview: "it looks far away from mockup"."""

    def tearDown(self):
        sets.use("Modern")

    def test_grid_is_a_thin_solid_line_in_realistic(self):
        from terrainart.painted import edge_frame, grid_alpha
        modern = grid_alpha("Bottom")
        sets.use("Realistic")
        real = grid_alpha("Bottom")
        s, v = edge_frame("Bottom")
        along = (v > 0) & (v < 1.2) & (s > 0.05) & (s < 0.95)
        self.assertGreater((real[along] > 0.5).mean(), 0.97)  # no dashes
        self.assertLess((real > 0.5).sum(), (modern > 0.5).sum())  # thinner overall

    def test_surf_has_lace_offshore_at_sea_but_not_on_lakes(self):
        from terrainart.painted import _foam
        dist = np.array([[1.0, 15.0]])
        s = np.array([[0.5, 0.5]])
        self.assertGreater(_foam(dist, s, 3)[0, 1], 0.3)  # Modern: the dashed outer line
        sets.use("Realistic")
        ss, dd = np.meshgrid(np.linspace(0.05, 0.95, 200), np.linspace(6, 16, 40))
        lace = _foam(dd, ss, 3)
        self.assertTrue(0.03 < lace.mean() < 0.35, lace.mean())  # lace: some foam out there, mostly water
        self.assertGreater(_foam(np.array([[1.0]]), np.array([[0.5]]), 3)[0, 0], 0.5)  # white at the waterline
        lake_edge = np.array([[3.5, 10.0]])
        self.assertLess(_foam(lake_edge, np.array([[0.5, 0.5]]), 3, ring=False).max(), 0.2)  # no lace on lakes

    def test_calm_edges_keeps_centre_mottling_and_evens_the_rim(self):
        from terrainart.geometry import hex_mask
        h, w = TILE[1], TILE[0]
        ys, xs = np.mgrid[0:h, 0:w]
        rng = np.random.default_rng(4)
        tiles = []
        for k in range(2):  # two crops with different large patches
            patches = 30 * np.sin(xs / 23 + k * 2) * np.cos(ys / 19 + k)
            rgb = np.full((h, w, 3), 110.0) + patches[..., None] + rng.normal(0, 6, (h, w, 3))
            tiles.append(textures.calm_edges(rgb, (110.0, 110.0, 110.0)))
        rim = (np.asarray(hex_mask(), np.float32) > 128) & (np.asarray(hex_mask(inset=5), np.float32) < 128)
        for t in tiles:
            self.assertLess(abs(t[rim].mean() - 110), 4)
        centre = slice(h // 2 - 30, h // 2 + 30), slice(w // 2 - 30, w // 2 + 30)
        self.assertGreater(tiles[0][centre].mean(axis=2).std(), 8)  # mottling stays inside

    def test_beach_is_a_narrow_strip_in_realistic(self):
        from terrainart.painted import beach_width
        self.assertEqual(beach_width(15), 15)
        sets.use("Realistic")
        self.assertLessEqual(beach_width(15), 9)

    def test_land_border_is_the_same_line_seen_from_both_tiles(self):
        from terrainart.painted import edge_frame, land_border, border_wave
        sets.use("Realistic")
        s, v = edge_frame("Top")
        for a, b in (("Top", "Bottom"), ("TopRight", "BottomLeft"), ("TopLeft", "BottomRight")):
            for var in range(3):
                np.testing.assert_allclose(land_border(s, v, a, var), land_border(s, v, b, var), atol=1e-4)
        wave = border_wave(s, "Top", amp=22.0)
        mid = (s > 0.2) & (s < 0.8)
        self.assertGreater(np.abs(land_border(s, v, "Top", 0) - wave)[mid].mean(), 3)  # rough, not the bare wave

    def test_realistic_land_blend_breaks_up_in_patches_not_a_soft_fog(self):
        from terrainart.painted import blend

        def stats(img):
            a = np.asarray(img.getchannel("A"), np.float32) / 255
            seen = a > 0.06
            soft = ((a > 0.2) & (a < 0.8) & seen).sum() / seen.sum()
            return soft
        modern = stats(blend("Top", "Tundra", "Snow"))
        sets.use("Realistic")
        real = stats(blend("Top", "Tundra", "Snow"))
        self.assertGreater(modern, 0.55)  # Modern: a wide see-through cross-fade (about 0.63)
        self.assertLess(real, 0.4)        # Realistic: mostly solid patches (about 0.35)

    def test_dissolve_follows_the_fade_in_patches(self):
        from terrainart.relief import dissolve
        h, w = 120, 160
        fade = np.tile(np.linspace(0, 1, w, dtype=np.float32), (h, 1))
        m = dissolve(fade, seed=2)
        self.assertEqual(m.shape, fade.shape)
        self.assertLess(m[:, :10].max(), 0.05)
        self.assertGreater(m[:, -10:].min(), 0.95)
        middle = m[:, 70:90]
        self.assertTrue(0.25 < middle.mean() < 0.75)
        self.assertLess(((middle > 0.15) & (middle < 0.85)).mean(), 0.3)  # mostly solid or clear, not see-through

    def test_realistic_snowy_hill_has_no_see_through_skirt(self):
        from terrainart.relief import soft_hill
        sets.use("Realistic")
        from terrainart.objects import work_dir
        if not (work_dir() / "cut-HillS.png").exists():
            self.skipTest("Realistic hill cut-out not in this worktree")
        a = np.asarray(soft_hill("HillS").getchannel("A"), np.float32) / 255
        seen = a > 0.06
        self.assertLess(((a > 0.2) & (a < 0.8) & seen).sum() / seen.sum(), 0.2)

    def test_a_redo_sheet_holds_only_the_named_objects(self):
        from terrainart.objects import sheets_for
        sets.use("Realistic")
        redo = sheets_for(2, ["Oasis", "Flood plains", "Ice", "Atoll"])
        self.assertEqual(len(redo), 1)
        name, group = redo[0]
        self.assertEqual(name, "sheet-2-redo.png")
        self.assertEqual([o["image"] for o in group], ["Oasis", "Flood plains", "Ice", "Atoll"])
        normal = sheets_for(2)
        self.assertEqual(normal[0][0], "sheet-2-1.png")
        self.assertEqual(len(normal), 5)  # Ice2 and Ice3 push Atoll and Fallout onto a fifth sheet

    def test_place_width_can_differ_per_set(self):
        from terrainart.objects import place_for
        o = {"image": "Oasis", "kind": "small", "width-Realistic": 0.84}
        self.assertEqual(place_for(o)[0], 0.60)
        sets.use("Realistic")
        self.assertEqual(place_for(o)[0], 0.84)

    def test_dissolve_edges_breaks_up_only_the_outline(self):
        from terrainart.relief import dissolve_edges
        yy, xx = np.mgrid[0:160, 0:160]
        disc = (np.hypot(xx - 80, yy - 80) < 60).astype(np.uint8) * 255
        img = Image.fromarray(np.dstack([np.full((160, 160, 3), 120, np.uint8), disc]), "RGBA")
        a = np.asarray(dissolve_edges(img, width=12, seed=3).getchannel("A"), np.float32) / 255
        r = np.hypot(xx - 80, yy - 80)
        self.assertGreater(a[r < 44].min(), 0.95)          # inside stays solid
        self.assertLess(a[r > 60].max(), 0.01)              # nothing grows outside
        rim = a[(r > 50) & (r < 58)]
        self.assertGreater((rim < 0.2).mean(), 0.15)        # the rim has clear gaps...
        self.assertGreater((rim > 0.8).mean(), 0.15)        # ...and solid patches

    def test_dissolve_foot_keeps_what_stands_against_the_sky(self):
        # owner 2026-12-16: towns lost their watchtower, cypresses and oaks - thin things at the top are all edge
        from terrainart.relief import dissolve_edges
        yy, xx = np.mgrid[0:200, 0:160]
        alpha = (np.hypot(xx - 80, (yy - 120) * 1.3) < 60).astype(np.uint8) * 255
        alpha[20:80, 76:82] = 255                                       # a tower on the back edge
        img = Image.fromarray(np.dstack([np.full((200, 160, 3), 120, np.uint8), alpha]), "RGBA")
        plain = np.asarray(dissolve_edges(img, width=12, seed=3).getchannel("A"), np.float32) / 255
        foot = np.asarray(dissolve_edges(img, width=12, seed=3, foot_only=True).getchannel("A"), np.float32) / 255
        self.assertLess(plain[20:60, 76:82].mean(), 0.6)               # the old edge eats the tower
        self.assertGreater(foot[20:60, 76:82].min(), 0.99)             # the foot-only edge keeps it whole
        r = np.hypot(xx - 80, (yy - 120) * 1.3)
        low = foot[(r > 50) & (r < 58) & (yy > 150)]                    # the front ground edge still breaks up
        self.assertGreater((low < 0.2).mean(), 0.15)
        self.assertLess(foot[alpha == 0].max(), 0.01)                   # nothing grows outside

    def test_finish_edge_follows_the_object(self):
        from terrainart.objects import finish_edge
        sets.use("Realistic")
        img = Image.new("RGBA", (80, 80), (0, 0, 0, 0))
        img.paste((120, 120, 120, 255), (10, 10, 70, 70))
        self.assertIs(finish_edge(img, {"image": "Hill"}), img)
        for edge in ("dissolve", "dissolve-foot"):
            out = finish_edge(img, {"image": "X", "edge-Realistic": edge})
            self.assertLess(np.asarray(out.getchannel("A")).min(), 255, edge)

    def test_town_fade_keeps_walls_at_the_edge(self):
        # owner 2026-12-16 circled a house at a town's edge losing its wall to the 12 px fade
        from terrainart.objects import finish_edge
        sets.use("Realistic")
        img = Image.new("RGBA", (192, 192), (0, 0, 0, 0))
        img.paste((150, 130, 100, 255), (20, 20, 172, 172))
        a = np.asarray(finish_edge(img, {"image": "City center-X", "edge-Realistic": "dissolve-foot"}).getchannel("A"))
        self.assertGreaterEqual(a[100:170, 25:30].min(), 250)       # 5 px inside the lower edge: still solid wall
        self.assertLess(a[100:170, 20:22].mean(), 230)               # the outline itself still softens

    def test_cut_tree_keeps_the_tree_and_drops_strays(self):
        from terrainart.trees import cut_tree, cells
        cell = np.zeros((120, 100, 3), np.uint8)
        cell[:] = (255, 0, 255)
        yy, xx = np.mgrid[0:120, 0:100]
        cell[np.hypot(xx - 50, yy - 50) < 30] = (40, 110, 40)   # the crown
        cell[60:100, 47:53] = (90, 60, 30)                       # the trunk
        cell[2:8, 90:97] = (40, 110, 40)                         # a stray bit of the neighbour's tree
        tree = cut_tree(Image.fromarray(cell))
        self.assertTrue(55 <= tree.width <= 62 and 75 <= tree.height <= 81, tree.size)  # crown + trunk, no stray
        empty = np.zeros((120, 100, 3), np.uint8); empty[:] = (255, 0, 255)
        self.assertIsNone(cut_tree(Image.fromarray(empty)))
        self.assertEqual(len(cells(Image.new("RGB", (600, 300)))), 18)

    def test_cut_tree_leaves_no_pink_between_the_leaves(self):
        from terrainart.trees import cut_tree
        cell = np.zeros((120, 100, 3), np.uint8)
        cell[:] = (255, 0, 255)
        yy, xx = np.mgrid[0:120, 0:100]
        cell[np.hypot(xx - 50, yy - 50) < 30] = (40, 110, 40)
        cell[45:48, 45:48] = (120, 30, 120)     # shaded magenta seen through a gap in the crown
        cell[55:57, 40:43] = (150, 90, 140)     # a leaf edge mixed with magenta
        a = np.asarray(cut_tree(Image.fromarray(cell)).convert("RGBA")).astype(int)
        pink = (a[..., 3] > 0) & (np.minimum(a[..., 0], a[..., 2]) - a[..., 1] > 8)
        self.assertEqual(int(pink.sum()), 0)

    def test_realistic_forest_is_a_grove_of_single_trees_with_grass_between(self):
        from terrainart.relief import dense_forest, hex_distances, tree_pool
        sets.use("Realistic")
        if not tree_pool("ForestG"):
            self.skipTest("Realistic single trees not cut in this worktree")
        self.assertTrue(all("conifer" in p.name for p in tree_pool("ForestT")))
        self.assertTrue(any("broadleaf" in p.name for p in tree_pool("ForestG")))
        inner = np.minimum.reduce(hex_distances()) > 14
        for seed in (11, 18, 25):
            a = np.asarray(dense_forest("ForestG", seed).getchannel("A"), np.float32) / 255
            cover = (a[inner] > 0.6).mean()
            self.assertTrue(0.4 < cover < 0.85, cover)  # a wood, but grass shows through the gaps

    def test_realistic_forest_joins_use_single_trees(self):
        from terrainart import relief
        sets.use("Realistic")
        if not relief.tree_pool("ForestG"):
            self.skipTest("Realistic single trees not cut in this worktree")
        used = []
        real = relief._pick_single
        relief._pick_single = lambda *a, **k: used.append(a[0]) or real(*a, **k)
        try:
            relief.tree_fill("Forest", "Top")
        finally:
            relief._pick_single = real
        self.assertGreaterEqual(len(used), 5)

    def test_coast_line_is_the_same_seen_from_land_and_water(self):
        from terrainart.painted import edge_frame, coast_line, coast_wave
        sets.use("Realistic")
        s, v = edge_frame("Top")
        for a, b in (("Top", "Bottom"), ("TopRight", "BottomLeft"), ("TopLeft", "BottomRight")):
            for var in range(3):
                np.testing.assert_allclose(coast_line(s, v, a, 20, var), coast_line(s, v, b, 20, var), atol=1e-4)
        mid = (s > 0.2) & (s < 0.8)
        rough = np.abs(coast_line(s, v, "Top", 20, 0) - coast_wave(s, "Top", 20))[mid].mean()
        self.assertGreater(rough, 3)  # an irregular shore, not the bare wave

    def test_realistic_beach_width_varies_along_the_shore(self):
        from terrainart.painted import beach_band
        sets.use("Realistic")
        s = np.linspace(0, 1, 200)
        band = beach_band(s, "Top", 9.0, 0)
        self.assertGreater(band.std(), 1.5)
        self.assertGreaterEqual(band.min(), 1.0)

    def test_unpink_can_despill_without_clearing(self):
        from terrainart.trees import unpink
        arr = np.array([[[150, 60, 140, 255], [90, 60, 30, 255]]], np.uint8)
        out = unpink(arr, clear=None)
        self.assertEqual(out[0, 0, 3], 255)                              # kept
        self.assertLessEqual(int(min(out[0, 0, 0], out[0, 0, 2])) - int(out[0, 0, 1]), 0)  # no longer pink
        self.assertEqual(out[0, 1].tolist(), [90, 60, 30, 255])          # brown untouched

    def test_coast_line_eases_into_the_corners(self):
        from terrainart.painted import coast_line, coast_wave
        sets.use("Realistic")
        s = np.array([0.02, 0.98])
        u = np.zeros(2)
        for var in range(3):
            # within 2 % of a corner the shore is within a pixel of the corner: no spike
            self.assertLess(np.abs(coast_line(s, u, "TopLeft", 20, var) - coast_wave(s, "TopLeft", 20, var)).max(), 1.0)

    def test_lake_shores_are_calmer_than_sea_coasts(self):
        from terrainart.painted import edge_frame, coast_line, coast_wave
        sets.use("Realistic")
        s, v = edge_frame("Top")
        mid = (s > 0.2) & (s < 0.8)
        sea = np.abs(coast_line(s, v, "Top", 20) - coast_wave(s, "Top", 20))[mid].mean()
        lake = np.abs(coast_line(s, v, "Top", 14) - coast_wave(s, "Top", 14))[mid].mean()
        self.assertLess(lake, sea * 0.8)

    def test_shallow_water_fades_out_from_the_shore(self):
        from terrainart.painted import coastline_water, edge_frame
        from terrainart.geometry import TILE
        def alpha_at(img, depth):
            a = np.asarray(img.getchannel("A"), np.float32) / 255
            s, v = edge_frame("Top", TILE, 1)
            return a[(np.abs(v - depth) < 1.5) & (s > 0.35) & (s < 0.65)].mean()
        modern = coastline_water("Top")
        self.assertLess(alpha_at(modern, 40), 0.05)
        sets.use("Realistic")
        real = coastline_water("Top")
        self.assertGreater(alpha_at(real, 15), 0.45)   # light sandy shallows near the shore
        self.assertGreater(alpha_at(real, 15), alpha_at(real, 45) + 0.15)
        self.assertLess(alpha_at(real, 120), 0.08)     # open water further out (the mock-up's shallows are wide)

    def test_lake_outline_is_irregular_not_round(self):
        """Owner 2026-12-16: "make lake looks natural - currently looks circle"."""
        from terrainart.painted import coast_line, EDGE_VARIANTS
        sets.use("Realistic")
        s = np.linspace(0, 1, 101)
        lines = [coast_line(s, np.zeros_like(s), d, 14, v, lake=True)
                 for d in ("Top", "TopRight", "TopLeft") for v in range(EDGE_VARIANTS)]
        mids = [line[50] for line in lines]
        self.assertGreater(max(mids) - min(mids), 12, mids)    # some sides bulge far, others barely or inward
        peaks = [s[np.argmax(np.abs(line))] for line in lines]
        self.assertGreater(max(peaks) - min(peaks), 0.2, peaks)  # lopsided bulges, not centred arcs
        for line in lines:
            self.assertLess(np.abs(line).max(), 30)                 # stays inside the shore tiles

    def test_lake_corners_are_cut_in_and_both_sides_agree(self):
        """The shore no longer runs through the hex corners (they showed as points); the two sides that meet at a
        corner cut it in by the same amount, and the land tile across each side agrees with the lake tile."""
        from terrainart.painted import coast_line, lake_corner_ends
        from terrainart.geometry import DIRECTIONS
        sets.use("Realistic")
        at = {}
        for d in DIRECTIONS:
            for end, corner in zip((0.0, 1.0), lake_corner_ends(d)):
                c = float(coast_line(np.array([end]), np.zeros(1), d, 14, 0, lake=True, water_side=d)[0])
                at.setdefault(corner, []).append(c)
                land = DIRECTIONS[(DIRECTIONS.index(d) + 3) % 6]
                self.assertAlmostEqual(c, float(coast_line(np.array([end]), np.zeros(1), land, 14, 0, lake=True,
                                                           water_side=d)[0]), places=4)
        self.assertEqual(len(at), 6)
        for corner, values in at.items():
            self.assertEqual(len(values), 2)
            self.assertAlmostEqual(values[0], values[1], places=3)
            self.assertLessEqual(values[0], 0)                       # sand cuts in; water never spills past a corner
        self.assertLess(min(v[0] for v in at.values()), -8)

    def test_realistic_coast_water_is_bluer(self):
        sets.use("Realistic")
        if not textures.has("Coast"):
            self.skipTest("no Coast swatch")
        r, g, b = textures.mean_colour("Coast")
        self.assertLess(abs(g - 130), 6)
        self.assertLess(abs(b - 128), 6)

    def test_realistic_coast_to_ocean_fade_is_wide_and_irregular(self):
        from terrainart.painted import blend
        a_mod = np.asarray(blend("Top", "Ocean", "Coast", water=True).getchannel("A"), np.float32) / 255
        sets.use("Realistic")
        a_real = np.asarray(blend("Top", "Ocean", "Coast", water=True).getchannel("A"), np.float32) / 255
        self.assertGreater(np.abs(a_real - a_mod).mean(), 0.02)            # not the plain wave
        seen = a_real > 0.06
        self.assertGreater(((a_real > 0.2) & (a_real < 0.8) & seen).sum() / seen.sum(), 0.5)  # still a soft fade
        self.assertGreater((a_real > 0.06).sum(), (a_mod > 0.06).sum())    # reaches further into the ocean

    def test_realistic_beach_is_pale_grey_beige_like_the_mockup(self):
        from terrainart.painted import _sand
        sets.use("Realistic")
        if not textures.has("Desert"):
            self.skipTest("no Desert swatch")
        sand = _sand((600, 700)).reshape(-1, 3)
        mean = sand[sand.sum(axis=1) > 30].mean(axis=0)
        np.testing.assert_allclose(mean, (205, 190, 150), atol=8)

    def test_realistic_shallows_reach_far_out(self):
        from terrainart.painted import _shallows
        sets.use("Realistic")
        s = np.full(50, 0.5)
        dist = np.linspace(0, 120, 50)
        _, a = _shallows(dist, s, -dist, "Top", lake=False)
        self.assertGreater(a[dist < 10].mean(), 0.5)   # capped at 0.6 so the waves show through
        self.assertGreater(a[(dist > 35) & (dist < 50)].mean(), 0.25)
        self.assertLess(a[dist > 100].max(), 0.05)

    def _fake_scatter(self, folder):
        for kind in ("shrub", "rock", "flowers", "dry"):
            for n in range(3):
                img = Image.new("RGBA", (40, 30))
                yy, xx = np.mgrid[0:30, 0:40]
                a = (((xx - 20) / 20) ** 2 + ((yy - 15) / 15) ** 2 < 1).astype(np.uint8) * 255
                img = Image.fromarray(np.dstack([np.full((30, 40, 3), (60, 120, 40), np.uint8), a]), "RGBA")
                img.save(Path(folder) / f"scatter-{kind}-{n}.png")

    def test_scatter_keeps_clear_of_the_hex_edges(self):
        import tempfile
        from terrainart.scatter import scatter_layer, EDGE_CLEAR
        from terrainart.relief import hex_distances
        with tempfile.TemporaryDirectory() as d:
            self._fake_scatter(d)
            layer = scatter_layer("Grassland", 5, folder=Path(d))
            self.assertIsNone(scatter_layer("Coast", 5, folder=Path(d)))
            again = scatter_layer("Grassland", 5, folder=Path(d))
        a = np.asarray(layer.getchannel("A"), np.float32)
        dist = np.minimum.reduce(hex_distances(TILE))
        self.assertEqual(a[dist < EDGE_CLEAR - 4].max(), 0)       # nothing a neighbour blend could cut
        self.assertGreater((a > 128).mean(), 0.01)                 # some items placed
        self.assertTrue(np.array_equal(a, np.asarray(again.getchannel("A"), np.float32)))  # same seed, same layer

    def test_realistic_ground_tiles_get_scatter(self):
        from terrainart import scatter
        from terrainart.ground import ground_files
        sets.use("Realistic")
        if not textures.has("Grassland"):
            self.skipTest("no Grassland swatch")
        dot = Image.new("RGBA", TILE)
        dot.putpixel((96, 84), (255, 0, 0, 255))
        real = scatter.scatter_layer
        scatter.scatter_layer = lambda terrain, seed, folder=None, size=None: dot
        try:
            img = ground_files("Grassland")["Grassland"]
        finally:
            scatter.scatter_layer = real
        self.assertEqual(img.getpixel((96, 84))[:3], (255, 0, 0))

    def test_scatter_is_sparse(self):
        """Owner 2026-12-16: "there are too many scatters, please reduce a bit"."""
        from terrainart.scatter import MIX
        for terrain in ("Grassland", "Plains", "Tundra"):
            low, high = MIX[terrain][1]
            self.assertLessEqual(high, 4, terrain)
            self.assertLessEqual(low, 2, terrain)

    def test_realistic_overlay_hexagon_is_a_rim_not_a_veil(self):
        from terrainart.overlays import _hexagon
        size = (554, 480)
        modern = np.asarray(_hexagon(size).getchannel("A"))
        self.assertEqual(modern[240, 277], 255)
        sets.use("Realistic")
        real = np.asarray(_hexagon(size).getchannel("A"))
        self.assertLessEqual(real[240, 277], 0.4 * 255)    # the ground shows through the middle
        self.assertGreaterEqual(real[240, 20], 230)        # the rim stays solid, so reachable tiles stand out
        self.assertEqual(real[2, 2], 0)                    # still nothing outside the hexagon

    def test_realistic_textures_have_the_mockups_contrast(self):
        sets.use("Realistic")
        if not textures.has("Desert"):
            self.skipTest("no swatches")
        def contrast(t):
            a = np.asarray(textures.swatch(t), np.float32)
            return a.mean(axis=2).std(), a.reshape(-1, 3).mean(axis=0)
        for terrain, target in (("Desert", 26.0), ("Plains", 24.2), ("Grassland", 21.0)):
            c, mean = contrast(terrain)
            self.assertGreater(c, target - 3, terrain)
            self.assertLess(c, target + 5, terrain)
        r, g, b = contrast("Desert")[1]
        self.assertLess(abs(r - 220), 6)  # the mean colour stays where it was

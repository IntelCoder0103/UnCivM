import tempfile
import unittest
from pathlib import Path

from PIL import Image, ImageDraw

from unitart.batch import approve, process_batch, rebuild_map_sprites, rebuild_portraits, recut_realistic, regrow_realistic
from unitart.manifest import ManifestUnit, load_manifest, save_manifest

MAGENTA = (255, 0, 255, 255)
GREY = (90, 90, 90, 255)
BLUE = (0x2F, 0x5D, 0xD8, 255)


def unit(name, kind="person", side="military", map_sprite=True):
    return ManifestUnit(name, kind, side, map_sprite, "", "placeholder", "placeholder")


def wide_sheet():
    """Magenta sheet with 4 wide, flat figures (60x20), unlike the tall figures of sheet()."""
    img = Image.new("RGBA", (400, 120), MAGENTA)
    d = ImageDraw.Draw(img)
    for i in range(4):
        d.rectangle((20 + 100 * i, 50, 79 + 100 * i, 69), fill=GREY)
    return img


def aspect(img):
    l, t, r, b = img.getchannel("A").getbbox()
    return (r - l) / (b - t)


def sheet(blue_share):
    """400x120 magenta sheet with 4 grey figures; figure i is `blue_share[i]` covered in team blue (top part)."""
    img = Image.new("RGBA", (400, 120), MAGENTA)
    d = ImageDraw.Draw(img)
    for i, share in enumerate(blue_share):
        x0 = 30 + 100 * i
        d.rectangle((x0, 20, x0 + 39, 99), fill=GREY)
        if share:
            d.rectangle((x0, 20, x0 + 39, 20 + round(80 * share) - 1), fill=BLUE)
    return img


UNITS = [unit("Alpha"), unit("Beta"), unit("Gamma", "ship", "civilian"), unit("Delta")]


class BatchTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        self.batch = self.root / "batch-01"
        self.batch.mkdir()
        self.android = self.root / "android"

    def tearDown(self):
        self.tmp.cleanup()

    def test_process_batch_writes_map_and_portrait_files(self):
        sheet([0.3, 0.3, 0.3, 0.3]).save(self.batch / "C.png")
        sheet([0.3, 0.3, 0.3, 0.3]).save(self.batch / "D.png")
        process_batch(self.batch, UNITS)
        for u in UNITS:
            for name in (f"{u.name}.png", f"{u.name}-1.png", f"{u.name}-2.png"):
                self.assertTrue((self.batch / "map" / name).exists(), name)
            portrait = Image.open(self.batch / "portrait" / f"{u.name}.png")
            self.assertEqual(portrait.size, (160, 160))
        self.assertEqual(Image.open(self.batch / "map" / "Alpha.png").size, (384, 336))

    def test_process_batch_prefers_n_sheet_for_map_sprites(self):
        sheet([0.3] * 4).save(self.batch / "C.png")
        sheet([0.0] * 4).save(self.batch / "N.png")  # no team blue: map sprites must come from N
        sheet([0.3] * 4).save(self.batch / "D.png")
        warnings = process_batch(self.batch, UNITS)
        self.assertEqual(warnings["Alpha"], ["no team blue found"])

    def test_process_batch_prefers_the_realistic_sheet(self):
        sheet([0.3] * 4).save(self.batch / "N.png")
        sheet([0.0] * 4).save(self.batch / "R.png")  # no team blue: map sprites must come from R
        warnings = process_batch(self.batch, UNITS)
        self.assertEqual(warnings["Alpha"], ["no team blue found"])

    def test_process_batch_places_realistic_units_bigger(self):
        sheet([0.3] * 4).save(self.batch / "N.png")
        process_batch(self.batch, UNITS)
        painted = Image.open(self.batch / "map" / "Alpha.png").getchannel("A").getbbox()
        sheet([0.3] * 4).save(self.batch / "R.png")
        process_batch(self.batch, UNITS)
        real = Image.open(self.batch / "map" / "Alpha.png").getchannel("A").getbbox()
        self.assertAlmostEqual((real[3] - real[1]) / (painted[3] - painted[1]), 1.3 * 0.85, delta=0.02)  # people on foot 85%

    def test_process_batch_grows_realistic_riders_and_machines(self):
        units = [unit("Alpha", "mounted"), unit("Beta", "vehicle"), unit("Gamma", "ship", "civilian"), unit("Delta")]
        sheet([0.3] * 4).save(self.batch / "N.png")
        process_batch(self.batch, units)
        painted = {n: Image.open(self.batch / "map" / f"{n}.png").getchannel("A").getbbox() for n in ("Alpha", "Beta", "Delta")}
        sheet([0.3] * 4).save(self.batch / "R.png")
        process_batch(self.batch, units)
        for name, grow in (("Alpha", 1.37), ("Beta", 1.37), ("Delta", 0.85)):  # Delta is on foot: 85% (owner 2026-12-18)
            real = Image.open(self.batch / "map" / f"{name}.png").getchannel("A").getbbox()
            p = painted[name]
            self.assertAlmostEqual((real[3] - real[1]) / (p[3] - p[1]), 1.3 * grow, delta=0.03, msg=name)

    def test_process_batch_calms_realistic_colour(self):
        from unitart.imageops import colour_strength
        img = sheet([0.3] * 4)
        d = ImageDraw.Draw(img)
        for i in range(4):  # vivid orange bodies below the team blue
            d.rectangle((30 + 100 * i, 50, 69 + 100 * i, 99), fill=(230, 120, 20, 255))
        img.save(self.batch / "R.png")
        warnings = process_batch(self.batch, UNITS)
        self.assertLessEqual(colour_strength(Image.open(self.batch / "cutout" / "C-Alpha.png")), 0.46)
        self.assertEqual(warnings["Alpha"], [])  # team blue still found

    def test_process_batch_cleans_pink_left_inside_realistic_units(self):
        img = sheet([0.3] * 4)
        d = ImageDraw.Draw(img)
        for i in range(4):  # a blurred pink line across each body, like the Chu-Ko-Nu's crossbow
            d.line((32 + 100 * i, 80, 67 + 100 * i, 80), fill=(240, 74, 190, 255))
        img.save(self.batch / "R.png")
        process_batch(self.batch, UNITS)
        cut = Image.open(self.batch / "cutout" / "C-Alpha.png").convert("RGBA")
        hot = [px for px in cut.getdata() if px[3] and min(px[0], px[2]) - px[1] > 60]
        self.assertEqual(hot, [])

    def test_process_batch_deepens_hazy_shadows_of_realistic_units(self):
        import numpy as np
        img = sheet([0.3] * 4)
        d = ImageDraw.Draw(img)
        for i in range(4):  # a hazy grey body: no shadow darker than 70
            d.rectangle((30 + 100 * i, 50, 69 + 100 * i, 99), fill=(150, 145, 140, 255))
            d.rectangle((30 + 100 * i, 50, 69 + 100 * i, 57), fill=(72, 70, 68, 255))
        img.save(self.batch / "R.png")
        process_batch(self.batch, UNITS)
        rgba = np.asarray(Image.open(self.batch / "cutout" / "C-Alpha.png").convert("RGBA"), dtype=float)
        lum = 0.2126 * rgba[..., 0] + 0.7152 * rgba[..., 1] + 0.0722 * rgba[..., 2]
        self.assertLessEqual(np.percentile(lum[rgba[..., 3] > 200], 2), 26)

    def test_process_batch_gives_realistic_units_a_shadow(self):
        sheet([0.3] * 4).save(self.batch / "R.png")
        process_batch(self.batch, UNITS)
        self.assertTrue((self.batch / "map" / "Alpha-shadow.png").exists())

    def test_painted_units_get_no_shadow(self):
        sheet([0.3] * 4).save(self.batch / "C.png")
        sheet([0.3] * 4).save(self.batch / "D.png")
        process_batch(self.batch, UNITS)
        self.assertFalse((self.batch / "map" / "Alpha-shadow.png").exists())

    def test_approve_installs_the_shadow_with_the_unit(self):
        sheet([0.3] * 4).save(self.batch / "R.png")
        process_batch(self.batch, UNITS)
        manifest = self.root / "units.json"
        save_manifest(UNITS, manifest)
        approve(self.batch, ["Alpha"], manifest, self.android, unit_set="Realistic")
        own = self.android / "Images.RealisticUnits/TileSets/Realistic/Units"
        self.assertTrue((own / "Alpha-shadow.png").exists())

    def test_installed_units_get_their_shadows_made(self):
        from unitart.batch import make_shadows
        units = self.root / "Units"
        units.mkdir()
        figure = Image.new("RGBA", (384, 355), (0, 0, 0, 0))
        ImageDraw.Draw(figure).rectangle((250, 120, 310, 270), fill=(90, 90, 90, 255))
        figure.save(units / "Alpha.png")
        team = Image.new("RGBA", (384, 355), (0, 0, 0, 0))
        ImageDraw.Draw(team).rectangle((200, 150, 249, 280), fill=(255, 255, 255, 255))  # team cloth reaches lower
        team.save(units / "Alpha-1.png")
        made = make_shadows(units)
        self.assertEqual(made, ["Alpha"])
        shadow = Image.open(units / "Alpha-shadow.png").getchannel("A")
        l, t, r, b = shadow.point(lambda v: 255 if v > 40 else 0).getbbox()
        self.assertLess(l, 215)  # the team layer is part of the figure
        self.assertEqual(sorted(p.name for p in units.iterdir()), ["Alpha-1.png", "Alpha-shadow.png", "Alpha.png"])
        self.assertEqual(make_shadows(units), ["Alpha"])  # running again remakes, never shadows a shadow

    def test_process_batch_takes_portraits_from_n_sheet_without_bases(self):
        wide_sheet().save(self.batch / "N.png")
        sheet([0.3] * 4).save(self.batch / "D.png")  # tall figures: must not be used
        process_batch(self.batch, UNITS)
        self.assertGreater(aspect(Image.open(self.batch / "portrait" / "Alpha.png")), 2)

    def test_process_batch_skips_map_sprite_for_air_unit(self):
        units = UNITS[:3] + [unit("Fighter", "air", map_sprite=False)]
        sheet([0.3] * 4).save(self.batch / "C.png")
        sheet([0.3] * 4).save(self.batch / "D.png")
        process_batch(self.batch, units)
        self.assertFalse((self.batch / "map" / "Fighter.png").exists())
        self.assertTrue((self.batch / "portrait" / "Fighter.png").exists())

    def test_mask_warnings(self):
        sheet([0.8, 0.3, 0.3, 0.0]).save(self.batch / "C.png")
        sheet([0.3] * 4).save(self.batch / "D.png")
        warnings = process_batch(self.batch, UNITS)
        self.assertEqual(len(warnings["Alpha"]), 1)
        self.assertRegex(warnings["Alpha"][0], r"^outer mask covers \d+% of the unit$")
        self.assertEqual(warnings["Delta"], ["no team blue found"])
        self.assertEqual(warnings["Beta"], [])

    def _approved_setup(self):
        sheet([0.3, 0.3, 0.3, 0.0]).save(self.batch / "C.png")
        sheet([0.3] * 4).save(self.batch / "D.png")
        process_batch(self.batch, UNITS)
        manifest = self.root / "units.json"
        save_manifest(UNITS, manifest)
        return manifest

    def test_approve_copies_and_updates_manifest(self):
        manifest = self._approved_setup()
        approve(self.batch, ["Beta"], manifest, self.android)
        modern = self.android / "Images.ModernUnits/TileSets/Modern/Units"
        portraits = self.android / "Images.UnitPortraits/UnitPortraits"
        self.assertEqual(sorted(p.name for p in modern.iterdir()), ["Beta-1.png", "Beta-2.png", "Beta.png"])
        self.assertEqual([p.name for p in portraits.iterdir()], ["Beta.png"])
        status = {m.name: (m.status_c, m.status_d) for m in load_manifest(manifest)}
        self.assertEqual(status["Beta"], ("approved", "approved"))
        self.assertEqual(status["Alpha"], ("placeholder", "placeholder"))

    def test_approve_into_a_second_unit_set_keeps_the_default_set_and_manifest(self):
        manifest = self._approved_setup()
        approve(self.batch, ["Beta"], manifest, self.android, unit_set="Realistic")
        own = self.android / "Images.RealisticUnits/TileSets/Realistic"
        self.assertEqual(sorted(p.name for p in (own / "Units").iterdir()), ["Beta-1.png", "Beta-2.png", "Beta.png"])
        self.assertEqual([p.name for p in (own / "UnitPortraits").iterdir()], ["Beta.png"])
        self.assertFalse((self.android / "Images.ModernUnits").exists())
        self.assertFalse((self.android / "Images.UnitPortraits").exists())
        status = {m.name: (m.status_c, m.status_d) for m in load_manifest(manifest)}
        self.assertEqual(status["Beta"], ("placeholder", "placeholder"))

    def test_approve_removes_stale_layers(self):
        manifest = self._approved_setup()
        modern = self.android / "Images.ModernUnits/TileSets/Modern/Units"
        modern.mkdir(parents=True)
        for stale in ("Delta-1.png", "Delta-2.png"):
            Image.new("RGBA", (4, 4)).save(modern / stale)
        approve(self.batch, ["Delta"], manifest, self.android)  # Delta has no team colour
        self.assertEqual(sorted(p.name for p in modern.iterdir()), ["Delta.png"])


class RebuildPortraitsTest(unittest.TestCase):
    def test_rebuild_uses_the_cutout_matching_the_installed_map_sprite(self):
        from unitart.place import place_sprite, write_sprite_layers
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            work, android = root / "work", root / "android"
            old, new, air = work / "batch-01", work / "batch-02", work / "batch-03"
            for b in (old, new, air):
                (b / "cutout").mkdir(parents=True)
            tall = Image.new("RGBA", (20, 60), GREY)
            flat = Image.new("RGBA", (60, 20), GREY)
            sheet([0.3] * 4).save(old / "N.png")
            sheet([0.3] * 4).save(new / "N.png")
            tall.save(old / "cutout" / "C-Alpha.png")   # superseded attempt
            flat.save(new / "cutout" / "C-Alpha.png")   # the approved one
            flat.save(air / "cutout" / "C-Fighter.png")  # no N.png in batch-03: not a base-less cutout
            modern = android / "Images.ModernUnits/TileSets/Modern/Units"
            write_sprite_layers(place_sprite(flat, "person", "military"), modern, "Alpha")
            portraits = android / "Images.UnitPortraits/UnitPortraits"
            portraits.mkdir(parents=True)
            Image.new("RGBA", (160, 160), GREY).save(portraits / "Fighter.png")

            kept = rebuild_portraits(work, [unit("Alpha"), unit("Fighter", "air", map_sprite=False)], android)

            self.assertEqual(kept, ["Fighter"])
            self.assertGreater(aspect(Image.open(portraits / "Alpha.png")), 2)
            self.assertEqual(Image.open(portraits / "Fighter.png").getpixel((0, 0)), GREY)  # untouched
            self.assertEqual(Image.open(portraits / "Background.png").size, (160, 160))


class RebuildMapSpritesTest(unittest.TestCase):
    def test_rebuild_recuts_installed_sprites_at_the_new_size_from_their_own_cutout(self):
        from unitart.place import place_sprite, write_sprite_layers
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            work, android = root / "work", root / "android"
            old, new = work / "batch-01", work / "batch-02"
            for b in (old, new):
                (b / "cutout").mkdir(parents=True)
            tall = Image.new("RGBA", (20, 60), GREY)
            flat = Image.new("RGBA", (60, 20), GREY)
            ImageDraw.Draw(flat).rectangle((0, 0, 59, 5), fill=BLUE)
            tall.save(old / "cutout" / "C-Alpha.png")   # superseded attempt
            flat.save(new / "cutout" / "C-Alpha.png")   # the approved one
            modern = android / "Images.ModernUnits/TileSets/Modern/Units"
            # installed at the old, half-size canvas
            half = place_sprite(flat, "person", "military")
            half = half.resize((half.width // 2, half.height // 2), Image.LANCZOS)
            write_sprite_layers(half, modern, "Alpha")
            Image.new("RGBA", (192, 168), GREY).save(modern / "Lonely.png")  # no cutout anywhere

            kept = rebuild_map_sprites(work, [unit("Alpha"), unit("Lonely"), unit("Fighter", "air", map_sprite=False)],
                                       android)

            self.assertEqual(kept, ["Lonely", "Fighter"])
            alpha = Image.open(modern / "Alpha.png")
            self.assertEqual(alpha.size, (384, 336))
            self.assertGreater(aspect(alpha), 2)
            self.assertEqual(Image.open(modern / "Alpha-2.png").size, (384, 336))  # team colour re-cut too
            self.assertEqual(Image.open(modern / "Lonely.png").size, (192, 168))  # untouched


class RegrowRealisticTest(unittest.TestCase):
    """Owner 2026-12-18 picked +37% for riders and machines: installed Realistic ones are re-cut from their cutout."""

    def test_installed_riders_are_recut_taller_with_their_shadow_and_others_kept(self):
        from unitart.place import REALISTIC_SIZE, place_sprite, write_sprite_layers
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            work, units_dir = root / "work", root / "Units"
            cut = Image.new("RGBA", (40, 80), GREY)
            for batch in ("batch-real-01", "batch-real-02"):
                (work / batch / "cutout").mkdir(parents=True)
            Image.new("RGBA", (80, 40), GREY).save(work / "batch-real-01" / "cutout" / "C-Horse.png")  # an older try
            cut.save(work / "batch-real-02" / "cutout" / "C-Horse.png")
            cut.save(work / "batch-real-02" / "cutout" / "C-Man.png")
            horse, man = unit("Horse", "mounted"), unit("Man")
            for u in (horse, man):
                write_sprite_layers(place_sprite(cut, u.kind, u.side, REALISTIC_SIZE), units_dir, u.name, shadow=True)
            man_before = Image.open(units_dir / "Man.png").getchannel("A").getbbox()
            before = Image.open(units_dir / "Horse.png").getchannel("A").getbbox()

            grown = regrow_realistic(work, [horse, man], units_dir)

            self.assertEqual(grown, ["Horse", "Man"])
            after = Image.open(units_dir / "Horse.png").getchannel("A").getbbox()
            self.assertAlmostEqual((after[3] - after[1]) / (before[3] - before[1]), 1.37, delta=0.02)
            shadow = Image.open(units_dir / "Horse-shadow.png")
            self.assertEqual(shadow.size, Image.open(units_dir / "Horse.png").size)
            man_after = Image.open(units_dir / "Man.png").getchannel("A").getbbox()
            self.assertAlmostEqual((man_after[3] - man_after[1]) / (man_before[3] - man_before[1]), 0.85, delta=0.02)
            self.assertEqual(Image.open(units_dir / "Man-shadow.png").size, Image.open(units_dir / "Man.png").size)

    def test_a_ship_is_left_alone(self):
        from unitart.place import REALISTIC_SIZE, place_sprite, write_sprite_layers
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            work, units_dir = root / "work", root / "Units"
            (work / "batch-real-01" / "cutout").mkdir(parents=True)
            cut = Image.new("RGBA", (80, 40), GREY)
            cut.save(work / "batch-real-01" / "cutout" / "C-Boat.png")
            write_sprite_layers(place_sprite(cut, "ship", "military", REALISTIC_SIZE), units_dir, "Boat", shadow=True)
            before = (units_dir / "Boat.png").read_bytes()
            self.assertEqual(regrow_realistic(work, [unit("Boat", "ship")], units_dir), [])
            self.assertEqual(before, (units_dir / "Boat.png").read_bytes())

    def test_regrowing_twice_does_not_grow_twice(self):
        from unitart.place import REALISTIC_SIZE, place_sprite, write_sprite_layers
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            work, units_dir = root / "work", root / "Units"
            (work / "batch-real-01" / "cutout").mkdir(parents=True)
            cut = Image.new("RGBA", (40, 80), GREY)
            cut.save(work / "batch-real-01" / "cutout" / "C-Horse.png")
            horse = unit("Horse", "mounted")
            write_sprite_layers(place_sprite(cut, "mounted", "military", REALISTIC_SIZE), units_dir, "Horse", shadow=True)
            cut.save(work / "batch-real-01" / "cutout" / "C-Man.png")
            write_sprite_layers(place_sprite(cut, "person", "military", REALISTIC_SIZE), units_dir, "Man", shadow=True)
            regrow_realistic(work, [horse, unit("Man")], units_dir)
            once = [(units_dir / f"{n}.png").read_bytes() for n in ("Horse", "Man")]
            regrow_realistic(work, [horse, unit("Man")], units_dir)
            self.assertEqual(once, [(units_dir / f"{n}.png").read_bytes() for n in ("Horse", "Man")])


class RecutRealisticTest(unittest.TestCase):
    """Owner 2026-12-18 circled blotchy team colours: every installed Realistic unit gets its layers cut again."""

    def test_every_installed_unit_is_recut_from_its_own_cutout_at_its_size(self):
        from unitart.place import REALISTIC_SIZE, place_sprite, write_sprite_layers
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            work, units_dir = root / "work", root / "Units"
            (work / "batch-real-01" / "cutout").mkdir(parents=True)
            cut = Image.new("RGBA", (40, 80), GREY)
            ImageDraw.Draw(cut).rectangle((0, 0, 39, 30), fill=BLUE)
            ImageDraw.Draw(cut).rectangle((0, 31, 39, 40), fill=(0x55, 0x60, 0x78, 255))  # a fold of the cloth
            for n in ("Horse", "Man"):
                cut.save(work / "batch-real-01" / "cutout" / f"C-{n}.png")
            horse, man = unit("Horse", "mounted"), unit("Man")
            write_sprite_layers(place_sprite(cut, "mounted", "military", REALISTIC_SIZE, grow=1.37), units_dir, "Horse",
                                shadow=True)
            write_sprite_layers(place_sprite(cut, "person", "military", REALISTIC_SIZE), units_dir, "Man", shadow=True)
            size = Image.open(units_dir / "Man.png").size
            Image.new("RGBA", size).save(units_dir / "Man-2.png")  # an old, worse cut

            names = recut_realistic(work, [horse, man], units_dir)

            self.assertEqual(sorted(names), ["Horse", "Man"])
            self.assertIsNotNone(Image.open(units_dir / "Man-2.png").getchannel("A").getbbox())
            from unitart.batch import _sprite_alpha
            self.assertEqual(_sprite_alpha(units_dir, "Horse").getbbox(),
                             place_sprite(cut, "mounted", "military", REALISTIC_SIZE, grow=1.37).getchannel("A").getbbox())


class ContactSheetTest(unittest.TestCase):
    def test_contact_sheet_one_row_per_unit_plus_shared_tile(self):
        from unitart.review import ROW_H, contact_sheet
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            batch = root / "batch-01"
            batch.mkdir()
            tiles = root / "android/Images.Tilesets/TileSets/HexaRealm/Tiles"
            tiles.mkdir(parents=True)
            for t in ("Grassland", "Coast"):
                Image.new("RGBA", (64, 56), (80, 140, 60, 255)).save(tiles / f"{t}.png")
            sheet([0.3] * 4).save(batch / "C.png")
            sheet([0.3] * 4).save(batch / "D.png")
            warnings = process_batch(batch, UNITS)
            out = contact_sheet(batch, UNITS, root / "android", warnings)
            img = Image.open(out)
            self.assertEqual(out, batch / "review.png")
            # header + shared military/civilian tile row + one row per unit
            self.assertGreaterEqual(img.height, ROW_H * (len(UNITS) + 1))


if __name__ == "__main__":
    unittest.main()

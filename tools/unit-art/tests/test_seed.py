import tempfile
import unittest
from pathlib import Path

from PIL import Image

from unitart.manifest import ManifestUnit
from unitart.seed import seed_placeholders


def unit(name, status_c="placeholder", map_sprite=True):
    return ManifestUnit(name, "person", "military", map_sprite, "", status_c, "placeholder")


def touch(folder: Path, *names):
    for n in names:
        Image.new("RGBA", (4, 4), (1, 2, 3, 255)).save(folder / f"{n}.png")


class SeedTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.src = Path(self.tmp.name) / "src"
        self.dst = Path(self.tmp.name) / "dst"
        self.src.mkdir()

    def tearDown(self):
        self.tmp.cleanup()

    def files(self):
        return sorted(p.name for p in self.dst.iterdir())

    def test_seed_copies_layers_and_skips_variants(self):
        touch(self.src, "Legion", "Legion-1", "Legion-Rome", "Settler-Industrial era", "Settler")
        seed_placeholders([unit("Legion"), unit("Settler")], self.src, self.dst)
        self.assertEqual(self.files(), ["Legion-1.png", "Legion.png", "Settler.png"])

    def test_seed_keeps_hyphenated_and_apostrophe_names(self):
        names = ["Anti-Tank Gun", "Chu-Ko-Nu", "Hwach'a"]
        touch(self.src, *names)
        seed_placeholders([unit(n) for n in names], self.src, self.dst)
        self.assertEqual(self.files(), sorted(f"{n}.png" for n in names))

    def test_seed_does_not_overwrite_approved(self):
        touch(self.src, "Warrior")
        self.dst.mkdir()
        Image.new("RGBA", (9, 9), (200, 0, 0, 255)).save(self.dst / "Warrior.png")
        seed_placeholders([unit("Warrior", status_c="approved")], self.src, self.dst)
        self.assertEqual(Image.open(self.dst / "Warrior.png").size, (9, 9))

    def test_seed_reports_missing(self):
        touch(self.src, "Warrior")
        missing = seed_placeholders([unit("Warrior"), unit("Scout")], self.src, self.dst)
        self.assertEqual(missing, ["Scout"])

    def test_seed_skips_units_without_map_sprite(self):
        touch(self.src, "Fighter")
        missing = seed_placeholders([unit("Fighter", map_sprite=False)], self.src, self.dst)
        self.assertEqual((missing, self.files()), ([], []))


if __name__ == "__main__":
    unittest.main()

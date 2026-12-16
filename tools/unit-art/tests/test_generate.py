import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest import mock

from unitart.generate import build_prompt, run_codex
from unitart.manifest import ManifestUnit


def unit(name, look):
    return ManifestUnit(name, "person", "military", True, look, "placeholder", "placeholder")


UNITS = [unit("Warrior", "club and hide shield"), unit("Scout", "short spear"),
         unit("Archer", "simple bow"), unit("Spearman", "long spear")]


class BuildPromptTest(unittest.TestCase):
    def test_build_prompt_contains_units_in_order(self):
        p = build_prompt("C", UNITS, "C.png")
        positions = [p.index(u.name) for u in UNITS]
        self.assertEqual(positions, sorted(positions))
        for u in UNITS:
            self.assertIn(u.look, p)
        for needle in ("#FF00FF", "#2F5DD8", "#F2C14E", "3/4 top-down", "readable when shrunk to about 64 px",
                       "not pixel art", "match the attached reference image's style", "C.png"):
            self.assertIn(needle, p)

    def test_every_style_has_every_unit_face_right(self):
        # owner 2026-12-15: "draw all unit facing in one direction, so we can correctly guess it's facing left or right"
        for style in ("C", "D", "N", "R"):
            p = build_prompt(style, UNITS, f"{style}.png")
            self.assertIn("Every unit faces RIGHT", p)
            self.assertIn("never toward the left or straight at the viewer", p)

    def test_realistic_machines_and_ships_look_full_size_not_like_models(self):
        # owner 2026-12-15 on the realistic Catapult and Trireme: "doesn't look realistic enough compared to ... people"
        p = build_prompt("R", UNITS, "R.png")
        for needle in ("full-size", "weathered", "not a scale model", "no 3D-render"):
            self.assertIn(needle, p)

    def test_realistic_light_is_natural_not_boosted(self):
        # owner 2026-12-15: "brighter made it less realistic, i think original brightness was better"
        p = build_prompt("R", UNITS, "R.png")
        self.assertIn("true-to-life exposure", p)
        for needle in ("BRIGHT", "vivid", "lit faces", "bright steel"):
            self.assertNotIn(needle, p)

    def test_build_prompt_requires_four_units(self):
        with self.assertRaises(ValueError):
            build_prompt("C", UNITS[:3], "C.png")

    def test_build_prompt_style_d_mentions_neutral_base(self):
        p = build_prompt("D", UNITS, "D.png")
        self.assertIn("dark slate base", p)
        self.assertNotIn("blue rim", p)

    def test_build_prompt_style_n_has_no_base(self):
        p = build_prompt("N", UNITS, "N.png")
        self.assertIn("NO base", p)
        self.assertNotIn("round dark slate base", p)
        self.assertIn("#2F5DD8", p)  # team colour kept for civ tinting

    def test_build_prompt_rejects_unknown_style(self):
        with self.assertRaises(ValueError):
            build_prompt("X", UNITS, "X.png")


class RunCodexTest(unittest.TestCase):
    def test_run_codex_missing_output_raises(self):
        done = subprocess.CompletedProcess(args=[], returncode=0, stdout="all good", stderr="")
        with tempfile.TemporaryDirectory() as d, mock.patch("unitart.generate.subprocess.run", return_value=done):
            with self.assertRaises(RuntimeError):
                run_codex("prompt", Path(d) / "ref.png", Path(d), "C.png")

    def test_run_codex_timeout_raises_runtime_error(self):
        timeout = subprocess.TimeoutExpired(cmd=["codex"], timeout=1)
        with tempfile.TemporaryDirectory() as d, mock.patch("unitart.generate.subprocess.run", side_effect=timeout):
            with self.assertRaisesRegex(RuntimeError, "timed out"):
                run_codex("prompt", Path(d) / "ref.png", Path(d), "C.png", timeout_s=1)

    def test_run_codex_passes_model_image_and_cwd(self):
        done = subprocess.CompletedProcess(args=[], returncode=0, stdout="", stderr="")
        with tempfile.TemporaryDirectory() as d, \
                mock.patch("unitart.generate.subprocess.run", return_value=done) as run:
            with self.assertRaises(RuntimeError):
                run_codex("prompt", Path(d) / "ref.png", Path(d), "C.png")
            cmd = run.call_args.args[0]
            self.assertEqual(cmd[:2], ["codex", "exec"])
            self.assertIn("gpt-6.1-sol", cmd)
            self.assertEqual(cmd[cmd.index("-i") + 1], str(Path(d) / "ref.png"))
            self.assertEqual(cmd[cmd.index("-C") + 1], str(Path(d)))
            self.assertEqual(cmd[-1], "prompt")


if __name__ == "__main__":
    unittest.main()

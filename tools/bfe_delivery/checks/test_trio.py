"""Verify the single-patch upgrade against private PAC fixtures."""
from pathlib import Path
from unittest.mock import patch
import unittest

import publish as base
import trio

from .trio_install import TrioInstall


class TrioDeliveryTest(unittest.TestCase):
    def setUp(self):
        self.layout = TrioInstall(self)

    def test_roundtrip(self):
        before = self.layout.inventory()
        candidate = self.layout.generate()
        trio.verify_candidate(candidate)
        self.assertEqual(before, self.layout.inventory())
        trio.install(candidate)
        after = trio.check_installed()
        self.assertEqual(self.layout.primary.read_bytes(), (self.layout.game / trio.PATCH).read_bytes())
        self.assertEqual({"game", base.MANUAL, base.BUILD}, {p.name for p in self.layout.release.iterdir()})
        self.assertIn("三机验收记录", (self.layout.release / base.MANUAL).read_text(encoding="utf-8"))
        self.assertEqual(4, len(after["trioUpdate"]["members"]))
        for file in ("Update3.pac", "Update4.pac", "Update5.pac"):
            self.assertEqual(before[Path("game", file)], (self.layout.game / file).read_bytes())
        trio.rollback(candidate)
        self.assertEqual(before, self.layout.inventory())
        self.assertEqual(self.layout.previous, base.check_release())

    def test_refuses_parked_or_enabled_voice_archives(self):
        for location in (self.layout.game, self.layout.release):
            path = location / base.VOICE
            path.write_bytes(b"old variant")
            with self.assertRaises(ValueError):
                self.layout.generate()
            path.unlink()

    def test_rejects_nonmatching_action_data(self):
        (self.layout.assets / "Genha.mek").write_bytes(b"wrong")
        with self.assertRaisesRegex(ValueError, "Loose bytes differ"):
            trio.inspect(self.layout.build)

    def test_evidence_and_runtime_hashes_required(self):
        with self.assertRaisesRegex(ValueError, "At least one"):
            trio.generate(self.layout.build, self.layout.guide, self.layout.proof, [])
        candidate = self.layout.generate()
        self.layout.proof.write_bytes(b'{"changed":true}')
        with self.assertRaisesRegex(ValueError, "changed"):
            trio.verify_candidate(candidate)
        path = base.RUNTIME / "other/state.json"
        state = base.load(path)
        state["game_files_after"][trio.PATCH] = base.info(b"different")
        path.write_bytes(base.jsonbytes(state))
        with self.assertRaisesRegex(ValueError, "Runtime bytes"):
            self.layout.generate()

    def test_no_overwrites_on_conflicts(self):
        candidate = self.layout.generate()
        (self.layout.game / trio.PATCH).write_bytes(b"unrelated file")
        before = self.layout.inventory()
        with self.assertRaises(ValueError):
            trio.install(candidate)
        self.assertEqual(before, self.layout.inventory())

    def test_reject_unsafe_case_and_tampered_build(self):
        case = base.RUNTIME / "normal" / "state.json"
        state = base.load(case)
        state["external_write_count"] = 1
        case.write_bytes(base.jsonbytes(state))
        with self.assertRaisesRegex(ValueError, "unsafe"):
            self.layout.generate()
        self.layout.seal_build()
        self.layout.exe.write_bytes(b"unexpected exe")
        with self.assertRaisesRegex(ValueError, "Build hash"):
            self.layout.generate()
        self.layout.seal_build()
        marker = self.layout.run / ".bhe-playable-owned.json"
        marker.write_bytes(base.jsonbytes(dict(base.load(marker), state="FAILED")))
        with self.assertRaisesRegex(ValueError, "incomplete"):
            self.layout.generate()

    def test_reject_backup_candidate_mismatch(self):
        candidate = self.layout.generate()
        trio.install(candidate)
        installed = self.layout.inventory()
        data = base.load(candidate)
        data["inputs"]["cases"] = []
        candidate.write_bytes(base.jsonbytes(data))
        with self.assertRaisesRegex(ValueError, "Candidate changed"):
            trio.rollback(candidate)
        self.assertEqual(installed, self.layout.inventory())

    def test_failure_after_writes_recovers_entire_prior_installation(self):
        before = self.layout.inventory()
        candidate = self.layout.generate()
        with patch.object(trio, "check_installed", side_effect=ValueError("injected")):
            with self.assertRaisesRegex(ValueError, "injected"):
                trio.install(candidate)
        self.assertEqual(before, self.layout.inventory())
        trio.install(candidate)
        installed = self.layout.inventory()
        with patch.object(base, "check_release", side_effect=ValueError("injected")):
            with self.assertRaisesRegex(ValueError, "injected"):
                trio.rollback(candidate)
        self.assertEqual(installed, self.layout.inventory())
        (candidate.parent / "rollback" / base.MANUAL).write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "Invalid backup"):
            trio.rollback(candidate)
        self.assertEqual(installed, self.layout.inventory())


if __name__ == "__main__":
    unittest.main()

import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
from zipfile import ZipFile

import mod_zip
import named
import publish as base


class ModZipTest(unittest.TestCase):
    def setUp(self):
        scratch = tempfile.TemporaryDirectory(dir=base.TARGET)
        self.addCleanup(scratch.cleanup)
        self.root = Path(scratch.name)
        self.game = self.root / "game"
        self.game.mkdir()
        self.zip = self.root / "BHE_BFE_Mod.zip"
        self.main = {name: name.encode() for name in (
            base.EXE, named.CONFIG, "01ModBhe.pac", "02ModBhe.pac", "03ModBfe.pac", named.PATCH)}
        for name, blob in self.main.items():
            (self.game / name).write_bytes(blob)
        for name in ("Update.pac", "Update2.pac", "Bmp.pac", "Config.dat", "Replay001.dat"):
            (self.game / name).write_bytes(b"excluded")
        self.receipt = dict(sourceBuild="fixture", gameFiles={n: base.info(b) for n, b in self.main.items()})
        for stub in (patch.object(base, "RELEASE", self.root), patch.object(named, "WORK", self.root / "delivery"),
                     patch.object(mod_zip, "OUTPUT", self.zip),
                     patch.object(named, "check_installed", return_value=self.receipt)):
            stub.start()
            self.addCleanup(stub.stop)

    def test_only_six_files_and_no_switch(self):
        mod_zip.export()
        first = self.zip.stat().st_mtime_ns
        with ZipFile(self.zip) as package:
            self.assertEqual(package.namelist(), ["game/" + k for k in self.main])
            for name, blob in self.main.items():
                self.assertEqual(package.read("game/" + name), blob)
        mod_zip.export()
        self.assertEqual(first, self.zip.stat().st_mtime_ns)

    def test_rejects_bad_archive_and_does_not_replace_it(self):
        with ZipFile(self.zip, "w") as archive:
            archive.writestr("game/unknown.pac", b"unrelated file")
        untouched = self.zip.read_bytes()
        with self.assertRaises(ValueError):
            mod_zip.export()
        self.assertEqual(untouched, self.zip.read_bytes())

    def test_drift_during_export_does_not_leave_partial_archive(self):
        (self.game / named.PATCH).write_bytes(b"invalid")
        with self.assertRaises(ValueError):
            mod_zip.export()
        self.assertFalse(self.zip.exists())

    def test_verify_requires_completed_archive(self):
        with self.assertRaises(ValueError):
            mod_zip.export(check=True)
        self.assertFalse(self.zip.exists())

    def previous(self):
        mod_zip.export()
        prior = base.jsonbytes(self.receipt)
        path = named.WORK / self.receipt["sourceBuild"] / "candidate.json"
        backup = path.parent / "rollback"
        backup.mkdir(parents=True)
        (backup / base.BUILD).write_bytes(prior)
        (self.game / named.PATCH).write_bytes(b"final")
        self.receipt["gameFiles"][named.PATCH] = base.info(b"final")
        self.receipt["eightUpdate"] = dict(previousInstallationBuild="fixture")
        (self.root / base.BUILD).write_bytes(base.jsonbytes(self.receipt))
        inputs = dict(refresh=True, previousZip=base.record(self.zip), before={base.BUILD: base.info(prior)})
        path.write_bytes(base.jsonbytes(dict(schema=named.SCHEMA, inputs=inputs, release=self.receipt)))
        (backup / "candidate.sha256").write_text(base.record(path)["sha256"], encoding="ascii")
        return path

    def test_upgrade_verifies_prior_six_files_and_keeps_a_rollback(self):
        candidate = self.previous()
        old = self.zip.read_bytes()
        mod_zip.export(replace_verified=True)
        self.assertEqual((candidate.parent / "rollback" / self.zip.name).read_bytes(), old)
        with ZipFile(self.zip) as package:
            self.assertEqual(len(package.namelist()), 6)
            self.assertEqual(package.read("game/" + named.PATCH), b"final")

    def test_reject_unknown_zip_or_wrong_receipt_even_with_replacement_enabled(self):
        candidate = self.previous()
        original = self.zip.read_bytes()
        bad = base.load(candidate)
        bad["release"]["gameFiles"][named.PATCH] = base.info(b"unrelated")
        candidate.write_bytes(base.jsonbytes(bad))
        with self.assertRaises(ValueError):
            mod_zip.export(replace_verified=True)
        self.assertEqual(original, self.zip.read_bytes())
        self.zip.write_bytes(b"other ZIP")
        with self.assertRaises(ValueError):
            mod_zip.export(replace_verified=True)
        self.assertEqual(self.zip.read_bytes(), b"other ZIP")

    def test_terminal_readback_failure_restores_old_zip(self):
        self.previous()
        original = self.zip.read_bytes()
        verify = mod_zip.verify

        def fail_final(path, members):
            verify(path, members)
            if path == self.zip and path.read_bytes() != original:
                raise ValueError("injected final read")

        with patch.object(mod_zip, "verify", side_effect=fail_final), self.assertRaisesRegex(ValueError, "final read"):
            mod_zip.export(replace_verified=True)
        self.assertEqual(original, self.zip.read_bytes())
        self.assertEqual([], list(self.root.glob(".mod-export-*")))

    def test_late_zip_change_and_shared_file_are_never_overwritten(self):
        self.previous()
        peer = self.root / "other.zip"
        os.link(self.zip, peer)
        with self.assertRaises(ValueError):
            mod_zip.export(replace_verified=True)
        self.assertTrue(peer.samefile(self.zip))
        peer.unlink()
        verify = mod_zip.verify

        def change_during_pack(path, members):
            verify(path, members)
            if path != self.zip:
                self.zip.write_bytes(b"new owner")

        with patch.object(mod_zip, "verify", side_effect=change_during_pack), self.assertRaises(ValueError):
            mod_zip.export(replace_verified=True)
        self.assertEqual(self.zip.read_bytes(), b"new owner")
        self.assertEqual([], list(self.root.glob(".mod-export-*")))


if __name__ == "__main__":
    unittest.main()

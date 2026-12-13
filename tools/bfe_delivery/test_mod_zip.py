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
        (self.root / named.VOICE).write_bytes(b"alt4")
        (self.root / named.PATCH).write_bytes(b"alt5")
        (self.root / base.SWITCH).write_bytes(b"switch")
        (self.root / base.MANUAL).write_bytes(base.textbytes(
            "# Guide\n\n[记录](<../../src/test/resources/proof.json>)\n[来源](https://example.org)\n"))
        self.receipt = dict(sourceBuild="fixture-r6", gameFiles={n: base.info(b) for n, b in self.main.items()},
                            manualSha256=base.record(self.root / base.MANUAL)["sha256"],
                            tooruVoice=dict(switch=base.info(b"switch"), alternate=base.info(b"alt4")),
                            eightUpdate=dict(alternate=base.info(b"alt5")))
        for stub in (patch.object(base, "RELEASE", self.root), patch.object(named, "WORK", self.root / "delivery"),
                     patch.object(mod_zip, "OUTPUT", self.zip),
                     patch.object(named, "check_installed", return_value=self.receipt)):
            stub.start()
            self.addCleanup(stub.stop)

    def test_only_delivery_files_and_embedded_player_guide(self):
        mod_zip.export()
        first = self.zip.stat().st_mtime_ns
        with ZipFile(self.zip) as package:
            self.assertEqual(len(package.namelist()), 10)
            self.assertEqual(set(package.namelist()), {"game/" + k for k in self.main} |
                             {base.SWITCH, base.MANUAL, named.VOICE, named.PATCH})
            guide = package.read(base.MANUAL).decode()
            self.assertNotIn("../", guide)
            self.assertIn("https://example.org", guide)
            self.assertIn("1.08", guide)
        mod_zip.export()
        self.assertEqual(first, self.zip.stat().st_mtime_ns)

    def test_alternate_install_exports_default_without_changing_live_selection(self):
        (self.root / named.VOICE).rename(self.game / named.VOICE)
        (self.game / named.PATCH).write_bytes(b"alt5")
        (self.root / named.PATCH).write_bytes(self.main[named.PATCH])
        mod_zip.export()
        with ZipFile(self.zip) as z:
            self.assertEqual(z.read(named.PATCH), b"alt5")
            self.assertEqual(z.read("game/" + named.PATCH), self.main[named.PATCH])
        self.assertEqual((self.game / named.PATCH).read_bytes(), b"alt5")
        self.assertTrue((self.game / named.VOICE).is_file())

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

    def previous(self, default_only=True):
        mod_zip.export(default_only=default_only)
        path = named.WORK / self.receipt["sourceBuild"] / "candidate.json"
        path.parent.mkdir(parents=True)
        path.write_bytes(base.jsonbytes(dict(schema=named.SCHEMA, release=self.receipt)))
        with ZipFile(self.zip) as package:
            guide = None if default_only else base.info(package.read(base.MANUAL))
        self.enterContext(patch.multiple(mod_zip, R6_RUN=self.receipt["sourceBuild"],
                                         R6_CANDIDATE_SHA256=base.record(path)["sha256"], R6_GUIDE=guide,
                                         R6_ZIPS={base.record(self.zip)["sha256"]: default_only}))
        (self.game / named.PATCH).write_bytes(b"final")
        self.receipt["gameFiles"][named.PATCH] = base.info(b"final")
        return path

    def test_default_only_uses_the_primary_even_when_parked(self):
        (self.root / named.VOICE).rename(self.game / named.VOICE)
        (self.game / named.PATCH).write_bytes(b"alt5")
        (self.root / named.PATCH).write_bytes(self.main[named.PATCH])
        mod_zip.export(default_only=True)
        mod_zip.export(default_only=True, check=True)
        with ZipFile(self.zip) as package:
            self.assertEqual({f"game/{k}" for k in self.main}, set(package.namelist()))
            self.assertEqual(self.main[named.PATCH], package.read("game/" + named.PATCH))
        self.assertEqual((self.game / named.PATCH).read_bytes(), b"alt5")
        with self.assertRaises(ValueError):
            mod_zip.export(check=True, replace_verified=True)

    def test_replace_known_six_with_full_and_verify_installed_bytes(self):
        self.previous()
        original = self.zip.read_bytes()
        with self.assertRaises(ValueError):
            mod_zip.export()
        self.assertEqual(original, self.zip.read_bytes())
        mod_zip.export(replace_verified=True)
        mod_zip.export(check=True)
        with ZipFile(self.zip) as package:
            self.assertEqual(10, len(package.namelist()))
            self.assertEqual(b"final", package.read("game/" + named.PATCH))
        self.assertEqual([], list(self.root.glob(".mod-export-*")))

    def test_replace_known_ten_with_default_only(self):
        self.previous(default_only=False)
        mod_zip.export(default_only=True, replace_verified=True)
        mod_zip.export(default_only=True, check=True)
        with ZipFile(self.zip) as package:
            self.assertEqual(6, len(package.namelist()))
            self.assertEqual(b"final", package.read("game/" + named.PATCH))

    def test_reject_unknown_zip_or_wrong_receipt_even_with_replacement_enabled(self):
        candidate = self.previous()
        original = self.zip.read_bytes()
        candidate.write_bytes(candidate.read_bytes() + b" ")
        with self.assertRaises(ValueError):
            mod_zip.export(replace_verified=True)
        self.assertEqual(original, self.zip.read_bytes())
        # A recognized ZIP hash cannot substitute for matching receipt entries.
        bad = base.load(candidate)
        bad["release"]["gameFiles"][named.PATCH] = base.info(b"unrelated")
        candidate.write_bytes(base.jsonbytes(bad))
        with patch.object(mod_zip, "R6_CANDIDATE_SHA256", base.record(candidate)["sha256"]):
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

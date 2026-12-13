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
        self.receipt = dict(gameFiles={n: base.info(b) for n, b in self.main.items()},
                            manualSha256=base.record(self.root / base.MANUAL)["sha256"],
                            tooruVoice=dict(switch=base.info(b"switch"), alternate=base.info(b"alt4")),
                            eightUpdate=dict(alternate=base.info(b"alt5")))
        for stub in (patch.object(base, "RELEASE", self.root), patch.object(mod_zip, "OUTPUT", self.zip),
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


if __name__ == "__main__":
    unittest.main()

"""Use a synthetic first-trio installation and the real mode-4 packer on Windows."""
from contextlib import ExitStack, redirect_stdout
from io import StringIO
import os
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

import named
from pac import Archive
import prepare_named as prep
import publish as base
import second
import test_trio
import trio


class StandaloneConfigTest(unittest.TestCase):
    """A fresh target only needs the original game Config.pac, never an R4 receipt."""
    def setUp(self):
        prep.checked(prep.WORK).mkdir(parents=True, exist_ok=True)
        root = Path(self.enterContext(tempfile.TemporaryDirectory(dir=prep.WORK)))
        self.source = root / "original.pac"
        self.folder = root / "target/bfe-named"
        self.output = self.folder / named.CONFIG
        self.members = {f"Data{i:02}.dat": str(i).encode() * 50 for i in range(66)}
        self.members["System.dat"] = b"start\0" + named.OLD_NAMES + b"end\0"
        self.source.write_bytes(test_trio.archive(self.members))
        self.enterContext(patch.multiple(prep, ORIGINAL_CONFIG=self.source, STANDALONE=self.folder,
                                         CONFIG_HASH=base.record(self.source)["sha256"], WORK=root / "private"))
        self.enterContext(patch.object(base, "RELEASE", root / "no-installation"))
        self.enterContext(patch.object(named, "NAMED", root / "no-stage"))

    def cli(self, *args):
        with patch.object(sys, "argv", ["prepare_named.py", "--standalone", *args]), redirect_stdout(StringIO()) as out:
            prep.main()
        return out.getvalue()

    def test_check_without_output_does_not_create_directories(self):
        with self.assertRaisesRegex(ValueError, "Missing"):
            self.cli("--check")
        self.assertFalse(self.folder.parent.exists())
        self.assertFalse(prep.WORK.exists())

    @unittest.skipUnless(os.name == "nt", "Windows NexasPack")
    def test_pack_once_and_check_without_an_installation(self):
        self.assertIn(str(self.output), self.cli())
        self.assertEqual([self.output], list(self.folder.iterdir()))
        self.assertFalse(named.NAMED.exists())
        self.assertFalse(base.RELEASE.exists())
        named.check_config(self.source, self.output)
        before = self.output.stat()
        with patch.object(prep, "pack_config", side_effect=AssertionError("unexpected repack")):
            self.cli("--check")
            self.cli()
        self.assertEqual((before.st_ino, before.st_mtime_ns), (self.output.stat().st_ino, self.output.stat().st_mtime_ns))

    def test_old_table_and_damaged_target_are_preserved(self):
        self.folder.mkdir(parents=True)
        for data in (self.source.read_bytes(), b"broken", test_trio.archive({**self.members, "Data00.dat": b"bad"})):
            self.output.write_bytes(data)
            for check in (True, False):
                with self.subTest(check=check, length=len(data)), self.assertRaises(ValueError):
                    prep.prepare(standalone=True, check=check)
                self.assertEqual(data, self.output.read_bytes())

    def test_reject_changed_source_and_redirected_output(self):
        original = self.source.read_bytes()
        self.source.write_bytes(original + b"drift")
        with self.assertRaisesRegex(ValueError, "original Config"):
            prep.prepare(standalone=True)
        self.assertFalse(self.folder.exists())
        self.source.write_bytes(original)
        target = self.folder.parent / "other"
        target.mkdir(parents=True)
        if os.name == "nt":
            import _winapi
            _winapi.CreateJunction(str(target), str(self.folder))
        else:
            self.folder.symlink_to(target, target_is_directory=True)
        with self.assertRaisesRegex(ValueError, "Redirected"):
            prep.prepare(standalone=True)
        self.assertEqual([], list(target.iterdir()))


class PrepareNamedTest(unittest.TestCase):
    def setUp(self):
        # All files, including the mock installer's rollback tree, stay in config-tools.
        self.enterContext(patch.object(trio, "TARGET", prep.checked(prep.WORK)))
        first = test_trio.TrioDeliveryTest()
        self.addCleanup(first.doCleanups)
        first.setUp()
        self.release, self.game = first.release, first.game
        self.inventory = first.inventory
        self.stage = first.root / "named"
        self.enterContext(patch.object(named, "NAMED", self.stage))
        self.enterContext(patch.object(prep, "WORK", first.root / "private"))
        self.members = {f"Data{i:02}.dat": str(i).encode() * 50 for i in range(66)}
        self.members["System.dat"] = b"prefix\0" + named.OLD_NAMES + b"suffix\0"
        self.config = self.game / named.CONFIG
        self.config.write_bytes(test_trio.archive(self.members))
        self.enterContext(patch.object(prep, "CONFIG_HASH", base.record(self.config)["sha256"]))
        for name in named.ORIGINAL:
            (self.game / name).write_bytes(name.encode())
        files = base.inventory(self.game)
        first.previous.update(gameFiles=files, fileCount=len(files), bytes=sum(f["size"] for f in files.values()))
        (self.release / base.BUILD).write_bytes(base.jsonbytes(first.previous))
        first.seal_build()
        trio.install(first.generate())
        self.enterContext(patch.object(second, "TRIO_EXE", base.record(first.exe)["sha256"]))

    def test_check_does_not_create_any_files(self):
        with self.assertRaisesRegex(ValueError, "Missing staged inputs"):
            prep.prepare(check=True)
        self.assertFalse(self.stage.exists())
        self.assertFalse(prep.WORK.exists())

    @unittest.skipUnless(os.name == "nt", "Windows NexasPack")
    def test_real_pack_and_idempotent_rerun_with_parked_voice(self):
        before = self.inventory()
        result = prep.prepare()
        self.assertEqual(before, self.inventory())
        paths = {p.name: (p.stat().st_ino, p.stat().st_mtime_ns) for p in self.stage.iterdir()}
        self.assertEqual({named.CONFIG, *named.RENAMES.values()}, set(paths))
        for old, new in named.RENAMES.items():
            folder = self.release if old == base.VOICE else self.game
            self.assertTrue((folder / old).samefile(self.stage / new))
        with ExitStack() as stack:
            archive = Archive(self.stage / named.CONFIG, stack)
            self.assertEqual(67, len(archive.members))
            for name, value in self.members.items():
                self.assertEqual(value.replace(named.OLD_NAMES, named.NEW_NAMES), archive.read(name.casefold()))
        with patch.object(prep, "pack_config", side_effect=AssertionError("unexpected repack")):
            self.assertEqual(result, prep.prepare(check=True))
            self.assertEqual(result, prep.prepare())
        self.assertEqual(paths, {p.name: (p.stat().st_ino, p.stat().st_mtime_ns) for p in self.stage.iterdir()})
        self.assertEqual(before, self.inventory())

    def test_resume_partial_stage_with_voice_in_game(self):
        # Simulate the alternate switch inside this test's private fake release.
        (self.release / base.VOICE).rename(self.game / base.VOICE)
        parked, active = self.release / trio.PATCH, self.game / trio.PATCH
        spare = self.release / "swap"
        active.rename(spare)
        parked.rename(active)
        spare.rename(parked)
        before = self.inventory()
        self.stage.mkdir()
        config = {**self.members, "System.dat": b"prefix\0" + named.NEW_NAMES + b"suffix\0"}
        (self.stage / named.CONFIG).write_bytes(test_trio.archive(config))
        os.link(self.game / base.DELTA, self.stage / named.RENAMES[base.DELTA])
        prep.prepare()
        self.assertTrue((self.stage / named.VOICE).samefile(self.game / base.VOICE))
        self.assertEqual(before, self.inventory())

    def test_conflict_even_with_identical_bytes_preserves_everything(self):
        self.stage.mkdir()
        conflict = self.stage / named.VOICE
        conflict.write_bytes((self.release / base.VOICE).read_bytes())
        before, staged = self.inventory(), base.inventory(self.stage)
        with self.assertRaisesRegex(ValueError, "Expected hard link"):
            prep.prepare()
        self.assertEqual(before, self.inventory())
        self.assertEqual(staged, base.inventory(self.stage))

    def test_config_conflict_never_overwrites_or_creates_links(self):
        self.stage.mkdir()
        (self.stage / named.CONFIG).write_bytes(self.config.read_bytes())
        before = base.inventory(self.stage)
        with self.assertRaisesRegex(ValueError, "Unexpected Config.pac change"):
            prep.prepare()
        self.assertEqual(before, base.inventory(self.stage))

    def test_late_conflict_does_not_replace_an_existing_file(self):
        before = self.inventory()

        def late_config(_):
            self.stage.mkdir()
            (self.stage / named.CONFIG).write_bytes(b"occupied during packing")
            return b"new"

        with patch.object(prep, "pack_config", side_effect=late_config):
            with self.assertRaises(FileExistsError):
                prep.prepare()
        self.assertEqual({named.CONFIG: base.info(b"occupied during packing")}, base.inventory(self.stage))
        self.assertEqual(before, self.inventory())

    def test_source_drift_refused_before_staging(self):
        (self.release / trio.PATCH).write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "Incorrect parked"):
            prep.prepare()
        self.assertFalse(self.stage.exists())

    def test_reject_ambiguous_names_and_wrong_member_count(self):
        for members in (dict(self.members, **{"System.dat": named.OLD_NAMES * 2}),
                        {"System.dat": named.OLD_NAMES}):
            path = self.release.parent / "invalid.pac"
            path.write_bytes(test_trio.archive(members))
            with self.assertRaisesRegex(ValueError, "package table|member set"):
                prep.pack_config(path)
        self.assertEqual([], list(prep.WORK.iterdir()))

    def test_reject_redirected_parent(self):
        target = self.release.parent / "target"
        target.mkdir()
        if os.name == "nt":
            import _winapi
            _winapi.CreateJunction(str(target), str(self.stage))
        else:
            self.stage.symlink_to(target, target_is_directory=True)
        with self.assertRaisesRegex(ValueError, "Redirected"):
            prep.prepare()
        self.assertEqual([], list(target.iterdir()))


if __name__ == "__main__":
    unittest.main()

"""Use two tiny managed releases in an isolated folder. Never load an installed game."""
from contextlib import redirect_stdout
from io import StringIO
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

import publish as base
import second
import test_trio
import trio


class SecondDeliveryTest(unittest.TestCase):
    def setUp(self):
        # Use the first-stage installer in a private fixture.
        self.enterContext(patch.object(trio, "TARGET", base.TARGET / "bfe-second-tmp/delivery-tests"))
        first = self.first = test_trio.TrioDeliveryTest()
        self.addCleanup(first.doCleanups)
        first.setUp()
        self.release, self.game = first.release, first.game
        self.inventory = first.inventory
        first.members["original.png"] = b"original image"
        (first.assets / "original.png").write_bytes(first.members["original.png"])
        first.primary.write_bytes(test_trio.archive(first.members))
        first.seal_build()
        self.original = self.inventory()
        self.trio_candidate = first.generate()
        trio.install(self.trio_candidate)
        self.previous = trio.check_installed()
        self.enterContext(patch.multiple(second, WORK=first.root / "second-delivery", BUILDS=first.root / "second-builds",
                                         TRIO_EXE=base.record(first.exe)["sha256"], SECOND_EXE=base.info(b"second")["sha256"]))
        self.run = second.BUILDS / "run_second"
        self.build = self.run / base.BUILD
        self.assets = self.run / "second/assets"
        self.assets.mkdir(parents=True)
        self.exe = self.assets.parent / base.EXE
        self.exe.write_bytes(b"second")
        self.main = self.assets.parent / trio.PATCH
        self.members = {**first.members, "BatVoice.grp": b"second main", "Quwon.mek": b"q" * 100,
                        "Ayane.mek": b"a" * 100, "Tukina.mek": b"t" * 100}
        self.guide, self.proof = first.root / "second.md", first.root / "second.json"
        self.guide.write_bytes(base.textbytes("# 第二批\n\n[第一批记录](proof.json)\n"))
        self.proof.write_bytes(base.jsonbytes(dict(cases=["main2", "repeat2"])))
        self.seal()

    def seal(self, **fields):
        for name, blob in self.members.items():
            (self.assets / name).write_bytes(blob)
        self.main.write_bytes(test_trio.archive(self.members))
        self.receipt(**fields)
        for name, package in (("main2", self.main), ("repeat2", self.main)):
            case = base.RUNTIME / name
            case.mkdir(exist_ok=True)
            files = self.previous["gameFiles"].copy()
            files[base.EXE], files[trio.PATCH] = base.record(self.exe), base.record(package)
            manifest = dict(case=str(case), game_files=files)
            (case / "manifest.json").write_bytes(base.jsonbytes(manifest))
            state = dict(**manifest, status="exited", exit_code=0, background_complete=True, guard_violations=[],
                         external_write_count=0, game_files_after=files, failure=None,
                         manifest_sha256=base.record(case / "manifest.json")["sha256"])
            (case / "state.json").write_bytes(base.jsonbytes(state))

    def receipt(self, **fields):
        data = dict(buildRoot=str(self.run), assetRoot=str(self.assets), exe=str(self.exe), pac=str(self.main),
                    packageKind="second", sourceExeSha256=second.TRIO_EXE,
                    exeSha256=base.record(self.exe)["sha256"], pacSha256=base.record(self.main)["sha256"])
        data.update(fields)
        self.build.write_bytes(base.jsonbytes(data))
        owner = dict(schema="nexas.bhe-playable-managed/v1", state="COMPLETE", projectRoot=str(base.ROOT),
                     buildsRoot=str(second.BUILDS), runName=self.run.name, receiptSha256=base.record(self.build)["sha256"])
        (self.run / ".bhe-playable-owned.json").write_bytes(base.jsonbytes(owner))

    def generate(self):
        return second.generate(self.build, self.guide, self.proof, ["main2", "repeat2"])

    def cli(self, *args):
        with patch.object(sys, "argv", ["second.py", *map(str, args)]), redirect_stdout(StringIO()) as out:
            second.main()
        return out.getvalue().strip()

    def test_cli_upgrade_backup_and_two_rollbacks(self):
        before = self.inventory()
        self.assertIn("Verified", self.cli("inspect", "--build", self.build))
        path = Path(self.cli("generate", "--build", self.build, "--guide", self.guide, "--evidence", self.proof,
                             "--case", "main2", "--case", "repeat2"))
        self.assertEqual(second.WORK / self.run.name / "candidate.json", path)
        self.cli("verify", "--candidate", path)
        self.assertEqual(before, self.inventory())
        self.cli("install", "--candidate", path)
        self.assertIn("TOORU", self.cli("verify", "--installed"))
        after = self.inventory()
        self.assertEqual(set(second.BACKUPS), {p.as_posix() for p in before if before[p] != after[p]})
        self.assertEqual(self.main.read_bytes(), after[Path("game", trio.PATCH)])
        self.assertNotIn(Path(trio.PATCH), after)
        self.assertIn("第二批三机验收记录", after[Path(base.MANUAL)].decode())
        self.assertEqual(self.previous["trioUpdate"], second.check_installed()["trioBaseUpdate"])
        backup = path.parent / "rollback"
        for name in second.BACKUPS:
            self.assertEqual(before[Path(name)], (backup / name).read_bytes())
        self.assertEqual({backup / "game" / trio.PATCH}, set(second.WORK.rglob("*.pac")))
        self.cli("rollback", "--candidate", path)
        self.assertEqual(before, self.inventory())
        trio.rollback(self.trio_candidate)
        self.assertEqual(self.original, self.inventory())

    def test_one_successful_runtime_case_suffices(self):
        candidate = second.generate(self.build, self.guide, self.proof, ["main2"])
        second.install(candidate)
        self.assertEqual({"game", base.BUILD, base.MANUAL}, {p.name for p in self.release.iterdir()})
        second.rollback(candidate)

    def test_reject_source_race_before_replacing_any_file(self):
        path = self.generate()
        before = self.inventory()
        verify = second.verify_candidate

        def race(candidate):
            prepared = verify(candidate)
            self.main.write_bytes(b"untested")
            return prepared

        with patch.object(second, "verify_candidate", side_effect=race):
            with self.assertRaisesRegex(ValueError, "Source changed"):
                second.install(path)
        self.assertEqual(before, self.inventory())
        self.assertFalse((path.parent / "rollback").exists())

    def test_unrelated_file_and_mismatched_bank_block_candidate(self):
        extra = self.release / "user-file"
        extra.write_bytes(b"keep")
        before = self.inventory()
        with self.assertRaisesRegex(ValueError, "Unexpected files"):
            self.generate()
        self.assertEqual(before, self.inventory())
        extra.unlink()
        (self.game / base.VOICE).write_bytes(b"stale")
        with self.assertRaises(ValueError):
            self.generate()

    def test_missing_or_unproven_bank_rejected_before_writes(self):
        before = self.inventory()
        for cases in ([], ["main2", "main2"], ["main2", "other"]):
            with self.subTest(cases=cases), self.assertRaises(ValueError):
                second.generate(self.build, self.guide, self.proof, cases)
        path = self.generate()
        for field, value in (("exit_code", 1), ("external_write_count", 1), ("guard_violations", ["unsafe"]),
                             ("game_files_after", {}), ("background_complete", False), ("manifest_sha256", "bad")):
            state = base.RUNTIME / "repeat2/state.json"
            original = state.read_bytes()
            state.write_bytes(base.jsonbytes({**base.load(state), field: value}))
            with self.subTest(field=field), self.assertRaises(ValueError):
                second.install(path)
            state.write_bytes(original)
        self.proof.write_bytes(b'{"changed":true}')
        with self.assertRaisesRegex(ValueError, "changed"):
            second.install(path)
        self.assertEqual(before, self.inventory())
        self.assertFalse((path.parent / "rollback").exists())

    def test_build_identity_and_complete_cumulative_archive(self):
        for field in ("sourceExeSha256", "packageKind"):
            self.receipt(**{field: "wrong"})
            with self.assertRaisesRegex(ValueError, "Unexpected second"):
                second.inspect(self.build)
        self.exe.write_bytes(b"unknown exe")
        self.receipt()
        with self.assertRaisesRegex(ValueError, "Unexpected second"):
            second.inspect(self.build)
        self.exe.write_bytes(b"second")
        self.seal()
        self.build.write_bytes(self.build.read_bytes() + b" ")
        with self.assertRaisesRegex(ValueError, "incomplete"):
            second.inspect(self.build)
        self.members.pop("original.png")
        (self.assets / "original.png").unlink()
        self.seal()
        with self.assertRaisesRegex(ValueError, "Incomplete Update7"):
            second.inspect(self.build)

    def test_failed_install_and_failed_rollback_restore_every_file(self):
        before = self.inventory()
        path = self.generate()
        with patch.object(second, "check_installed", side_effect=ValueError("injected")):
            with self.assertRaisesRegex(ValueError, "injected"):
                second.install(path)
        self.assertEqual(before, self.inventory())
        second.install(path)
        installed = self.inventory()
        check = trio.check_installed

        def fail_previous(expected=None, **kw):
            if expected == self.previous:
                raise ValueError("injected")
            return check(expected, **kw)

        with patch.object(trio, "check_installed", side_effect=fail_previous):
            with self.assertRaisesRegex(ValueError, "injected"):
                second.rollback(path)
        self.assertEqual(installed, self.inventory())
        second.rollback(path)
        self.assertEqual(before, self.inventory())

    def test_refuse_tampering_with_archive_exe_or_backup(self):
        path = self.generate()
        second.install(path)
        for name in ("game/" + trio.PATCH, "game/" + base.EXE):
            for root in (self.release, path.parent / "rollback"):
                file = root / name
                original = file.read_bytes()
                file.write_bytes(b"changed")
                before = self.inventory()
                with self.subTest(file=file), self.assertRaises(ValueError):
                    second.rollback(path)
                self.assertEqual(before, self.inventory())
                file.write_bytes(original)
        path.write_bytes(path.read_bytes() + b" ")
        with self.assertRaisesRegex(ValueError, "Candidate changed"):
            second.rollback(path)

    def test_changed_installation_and_game_open_block_install(self):
        path = self.generate()
        before = self.inventory()
        with patch.object(base, "game_closed", side_effect=ValueError("open")):
            with self.assertRaisesRegex(ValueError, "open"):
                second.install(path)
        self.assertEqual(before, self.inventory())
        (self.release / trio.PATCH).write_bytes(b"unrelated")
        changed = self.inventory()
        with self.assertRaises(ValueError):
            second.install(path)
        self.assertEqual(changed, self.inventory())


if __name__ == "__main__":
    unittest.main()

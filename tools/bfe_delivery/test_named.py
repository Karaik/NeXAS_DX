"""Exercise the named layout only inside temporary, synthetic first-trio installations."""
from contextlib import redirect_stdout
from io import StringIO
import os
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

import named
import prepare_named
import publish as base
import second
import test_trio
import trio
from test_trio import archive


class NamedDeliveryTest(unittest.TestCase):
    def setUp(self):
        self.enterContext(patch.object(trio, "TARGET", base.TARGET / "bfe-second-tmp/named-delivery-tests"))
        first = self.first = test_trio.TrioDeliveryTest()
        self.addCleanup(first.doCleanups)
        first.setUp()
        self.root, self.release, self.game = first.root, first.release, first.game
        self.inventory = first.inventory
        # Use the actual first-stage installer, including its rollback and switch.
        self.old_config = {"system.dat": b"prefix\0" + named.OLD_NAMES + b"suffix\0", "Other.dat": b"other"}
        self.new_config = {**self.old_config, "system.dat": b"prefix\0" + named.NEW_NAMES + b"suffix\0"}
        (self.game / named.CONFIG).write_bytes(archive(self.old_config))
        (self.game / "Update.pac").write_bytes(b"synthetic Update.pac")
        # Use the tracked 1.08 data, but a synthetic PAC directory. Only the
        # outer container hash differs from the original release.
        self.v108 = (base.ROOT / "src/main/resources/game/bsdx/dat/System.dat").read_bytes()
        self.system = self.v108.replace(named.OLD_NAMES, named.NEW_NAMES)
        self.official = self.game / "Update2.pac"
        self.official.write_bytes(archive({"system.dat": self.v108}))
        self.enterContext(patch.object(named, "UPDATE2_SHA256", base.record(self.official)["sha256"]))
        files = base.inventory(self.game)
        first.previous.update(gameFiles=files, fileCount=len(files), bytes=sum(f["size"] for f in files.values()))
        (self.release / base.BUILD).write_bytes(base.jsonbytes(first.previous))
        first.seal_build()
        self.tooru = self.inventory()
        self.trio_candidate = first.generate()
        trio.install(self.trio_candidate)
        self.previous = trio.check_installed()
        self.enterContext(patch.object(second, "TRIO_EXE", base.record(first.exe)["sha256"]))
        self.enterContext(patch.multiple(named, WORK=self.root / "delivery-eight", BUILDS=self.root / "builds-eight",
                                         NAMED=self.root / "named"))
        named.NAMED.mkdir()
        self.config = named.NAMED / named.CONFIG
        self.config.write_bytes(archive(self.new_config))
        for old, new in named.RENAMES.items():
            path = self.release if old == base.VOICE else self.game
            (named.NAMED / new).write_bytes((path / old).read_bytes())
        self.guide, self.proof = self.root / "eight.md", self.root / "eight.json"
        self.guide.write_bytes(base.textbytes("# 八机试玩\n"))
        self.proof.write_bytes(base.jsonbytes(dict(cases=["normal8", "alternate8"])))
        self.fixture("run_eight")

    def fixture(self, run, primary=b"eight primary", alternate=b"eight alternate", extra=None):
        self.run = named.BUILDS / run
        self.build = self.run / base.BUILD
        self.assets = self.run / "eight/assets"
        self.assets.mkdir(parents=True)
        self.main = self.assets.parent / named.PATCH
        self.alt = self.assets.parent / "alternate" / named.PATCH
        self.alt.parent.mkdir()
        self.exe = self.assets.parent / base.EXE
        self.exe.write_bytes(b"eight exe")
        self.members = {**self.first.members, "system.dat": self.system, "BatVoice.grp": primary, "Quwon.mek": b"quwon",
                        "Ayane.mek": b"ayane", "Tukina.mek": b"tukina", "Leviathan.mek": b"reika",
                        "Leviathan2.mek": b"renn", "Leviathan2.waz": b"same action table" * 50}
        self.members.update(extra or {})
        self.alt_members = {**self.members, "BatVoice.grp": alternate}
        for name, blob in self.members.items():
            (self.assets / name).write_bytes(blob)
        self.main.write_bytes(archive(self.members))
        self.alt.write_bytes(archive(self.alt_members))
        self.seal()
        self.cases()

    def seal(self, **fields):
        data = dict(buildRoot=str(self.run), assetRoot=str(self.assets), exe=str(self.exe), pac=str(self.main),
                    alternateVoicePac=str(self.alt), packageKind="eight", sourceExeSha256=second.SECOND_EXE,
                    exeSha256=base.record(self.exe)["sha256"], pacSha256=base.record(self.main)["sha256"],
                    alternateVoiceSha256=base.record(self.alt)["sha256"])
        data.update(fields)
        self.build.write_bytes(base.jsonbytes(data))
        owner = dict(schema="nexas.bhe-playable-managed/v1", state="COMPLETE", projectRoot=str(base.ROOT),
                     buildsRoot=str(named.BUILDS), runName=self.run.name, receiptSha256=base.record(self.build)["sha256"])
        (self.run / ".bhe-playable-owned.json").write_bytes(base.jsonbytes(owner))

    def cases(self):
        for name, package in (("normal8", self.main), ("alternate8", self.alt)):
            case = base.RUNTIME / name
            case.mkdir(exist_ok=True)
            files = {f.name: base.record(f) for f in named.NAMED.iterdir()}
            if package == self.main:
                files.pop(named.VOICE)
            for f in named.ORIGINAL:
                files[f] = base.record(self.game / f)
            files[base.EXE], files[named.PATCH] = base.record(self.exe), base.record(package)
            manifest = dict(case=str(case), game_files=files)
            (case / "manifest.json").write_bytes(base.jsonbytes(manifest))
            state = dict(**manifest, status="exited", exit_code=0, background_complete=True, guard_violations=[],
                         external_write_count=0, game_files_after=files, failure=None,
                         manifest_sha256=base.record(case / "manifest.json")["sha256"])
            (case / "state.json").write_bytes(base.jsonbytes(state))

    def generate(self):
        return named.generate(self.build, self.guide, self.proof, ["normal8", "alternate8"])

    def cli(self, *args):
        with patch.object(sys, "argv", ["named.py", *map(str, args)]), redirect_stdout(StringIO()) as out:
            named.main()
        return out.getvalue().strip()

    def test_cli_migration_moves_large_files_and_restores_both_generations(self):
        before = self.inventory()
        ids = {p: (self.release / p).stat().st_ino for p in before}
        self.assertIn("Verified", self.cli("inspect", "--build", self.build))
        path = Path(self.cli("generate", "--build", self.build, "--guide", self.guide, "--evidence", self.proof,
                             "--case", "normal8", "--case", "alternate8"))
        self.assertEqual(named.WORK / self.run.name / "candidate.json", path)
        self.cli("verify", "--candidate", path)
        self.assertEqual(before, self.inventory())
        self.cli("install", "--candidate", path)
        self.assertIn("TOORU", self.cli("verify", "--installed"))
        self.assertEqual(self.config.read_bytes(), (self.game / named.CONFIG).read_bytes())
        self.assertEqual(self.main.read_bytes(), (self.game / named.PATCH).read_bytes())
        self.assertEqual(self.alt.read_bytes(), (self.release / named.PATCH).read_bytes())
        self.assertIn("八机验收记录", (self.release / base.MANUAL).read_text(encoding="utf-8"))
        self.assertFalse(any((self.game / f"Update{i}.pac").exists() for i in range(3, 8)))
        for old, new in named.RENAMES.items():
            folder = self.release if new == named.VOICE else self.game
            self.assertEqual(ids[(folder / old).relative_to(self.release)], (folder / new).stat().st_ino)
        for official in named.ORIGINAL:
            self.assertEqual(ids[Path("game", official)], (self.game / official).stat().st_ino)
        backup = path.parent / "rollback"
        self.assertEqual({backup / n for n in (*named.OLD_PAIR, "game/Config.pac")}, set(named.WORK.rglob("*.pac")))
        for name in (*named.REPLACE, *named.OLD_PAIR):
            self.assertEqual(before[Path(name)], (backup / name).read_bytes())
        for name in named.OLD_PAIR:
            self.assertEqual(ids[Path(name)], (backup / name).stat().st_ino)
        self.cli("rollback", "--candidate", path)
        self.assertEqual(before, self.inventory())
        for name in (*named.OLD_PAIR, "game/Update3.pac", "game/Update4.pac", "game/Update5.pac", "Update6.pac"):
            self.assertEqual(ids[Path(name)], (self.release / name).stat().st_ino)
        trio.rollback(self.trio_candidate)
        self.assertEqual(self.tooru, self.inventory())

    @unittest.skipUnless(os.name == "nt", "Windows .cmd voice switch")
    def test_preexisting_alternate_switch_both_ways_and_rollback_after_switch(self):
        self.first.switch()
        before = self.inventory()
        path = self.generate()
        named.install(path)
        self.assertIn("TOORU2", self.cli("verify", "--installed"))
        active = self.inventory()
        self.assertEqual(self.alt.read_bytes(), (self.game / named.PATCH).read_bytes())
        ids = [(self.game / named.PATCH).stat().st_ino, (self.release / named.PATCH).stat().st_ino]
        self.first.switch()
        named.check_installed()
        self.assertFalse(named.alternate_active())
        self.assertEqual(ids[::-1], [(self.game / named.PATCH).stat().st_ino, (self.release / named.PATCH).stat().st_ino])
        self.first.switch()
        self.assertEqual(active, self.inventory())
        self.first.switch()
        named.rollback(path)
        self.assertEqual(before, self.inventory())
        self.first.switch()
        trio.check_installed()

    @unittest.skipUnless(os.name == "nt", "Windows .cmd voice switch")
    def test_switch_refuses_changed_config_and_undoes_denied_04_rename(self):
        path = self.generate()
        named.install(path)
        installed = self.inventory()
        with (self.release / named.VOICE).open("rb"):
            self.first.switch(False)
        self.assertEqual(installed, self.inventory())
        (self.game / named.CONFIG).write_bytes(b"foreign config")
        before = self.inventory()
        self.first.switch(False)
        with self.assertRaises(ValueError):
            named.rollback(path)
        self.assertEqual(before, self.inventory())

    def test_only_five_basenames_can_change_in_config(self):
        before = self.inventory()
        self.assertEqual(b"Update\0Update2\0Update3\0Update4\0Update5\0Update6\0Update7\0", named.OLD_NAMES)
        self.assertEqual(b"Update\0Update2\x0001ModBhe\x0002ModBhe\x0003ModBfe\x0004ModBfe\x0005ModBfe\0", named.NEW_NAMES)
        for config in (self.old_config, {"system.dat": self.new_config["system.dat"]},
                       {**self.new_config, "Extra.dat": b"new"}, {**self.new_config, "Other.dat": b"changed"},
                       {**self.new_config, "system.dat": self.new_config["system.dat"] + b"\0"},
                       {**self.new_config, "system.dat": self.new_config["system.dat"].replace(b"Update2", b"Update9")}):
            self.config.write_bytes(archive(config))
            with self.assertRaisesRegex(ValueError, "Config.pac"):
                named.inspect(self.build)
        self.assertEqual(before, self.inventory())

    def test_reject_missing_legacy_or_corrupt_second_load_even_with_matching_cases(self):
        # The first Config.pac load succeeds for each of these. Both managed
        # archives, loose files, receipts and test cases agree on the bad data.
        before = self.inventory()
        loose = self.assets / "system.dat"
        for value in (self.v108, self.new_config["system.dat"], self.system.replace(b"05ModBfe", b"Update7"),
                      self.system[:-1] + b"!", None):
            with self.subTest(case=base.info(value) if value else "missing"):
                main, alt = self.members.copy(), self.alt_members.copy()
                if value is None:
                    loose.unlink()
                    del main["system.dat"], alt["system.dat"]
                else:
                    loose.write_bytes(value)
                    main["system.dat"] = alt["system.dat"] = value
                self.main.write_bytes(archive(main))
                self.alt.write_bytes(archive(alt))
                self.seal()
                self.cases()
                with self.assertRaisesRegex(ValueError, "system.dat"):
                    self.generate()
        self.assertEqual(before, self.inventory())

    def test_reject_repacked_or_substituted_official_update_even_when_receipted(self):
        for key, value in (("System.dat", self.v108), ("system.dat", self.v108 + b"!")):
            self.official.write_bytes(archive({key: value}))
            files = base.inventory(self.game)
            self.previous.update(gameFiles=files, bytes=sum(f["size"] for f in files.values()))
            (self.release / base.BUILD).write_bytes(base.jsonbytes(self.previous))
            if value != self.v108:
                # Exercise the inner data pin independently of the outer hash.
                self.enterContext(patch.object(named, "UPDATE2_SHA256", files["Update2.pac"]["sha256"]))
            with self.subTest(key=key), self.assertRaisesRegex(ValueError, "Update2"):
                named.inspect(self.build)

    def test_installed_verification_reads_live_and_parked_system_independently_of_receipt(self):
        named.install(self.generate())
        receipt = self.release / base.BUILD
        installed = self.inventory()
        for folder, members in ((self.game, self.members), (self.release, self.alt_members)):
            path = folder / named.PATCH
            data = base.load(receipt)
            path.write_bytes(archive({**members, "system.dat": self.v108}))
            if folder == self.game:
                data["gameFiles"][named.PATCH] = base.record(path)
                data["bytes"] = sum(f["size"] for f in data["gameFiles"].values())
            else:
                data["eightUpdate"]["alternate"] = base.record(path)
            receipt.write_bytes(base.jsonbytes(data))
            with self.subTest(folder=folder), self.assertRaisesRegex(ValueError, "system.dat"):
                named.check_installed()
            path.write_bytes(installed[path.relative_to(self.release)])
            receipt.write_bytes(installed[Path(base.BUILD)])
        data = base.load(receipt)
        data["eightUpdate"]["members"]["system.dat"] = base.info(self.v108)["sha256"]
        receipt.write_bytes(base.jsonbytes(data))
        with self.assertRaisesRegex(ValueError, "system.dat"):
            named.check_installed()

    def test_installed_verification_catches_a_reverted_first_load_even_with_updated_inventory(self):
        named.install(self.generate())
        config = self.game / named.CONFIG
        config.write_bytes(archive(self.old_config))
        receipt = self.release / base.BUILD
        data = base.load(receipt)
        data["gameFiles"][named.CONFIG] = base.record(config)
        data["bytes"] = sum(f["size"] for f in data["gameFiles"].values())
        receipt.write_bytes(base.jsonbytes(data))
        with self.assertRaisesRegex(ValueError, "Config.pac"):
            named.check_installed()

    def test_r4_hardlinks_survive_rollback_and_reuse_of_identical_candidate(self):
        # Match the real staging layout and exercise two complete migrations.
        links = {}
        for old, new in named.RENAMES.items():
            source = (self.release if old == base.VOICE else self.game) / old
            link = named.NAMED / new
            link.unlink()
            os.link(source, link)
            links[link] = source
        before = self.inventory()
        candidate = self.generate()
        saved = candidate.read_bytes()
        for _ in range(2):
            self.assertEqual(candidate, self.generate())
            named.verify_candidate(candidate)
            named.install(candidate)
            receipt = named.check_installed()
            self.assertEqual("8d37293c26e7df29e0c1b0c0cd059ca9cfb6f2a6ec469f3c5f693758fcaa6da4",
                             receipt["eightUpdate"]["members"]["system.dat"])
            for link, source in links.items():
                self.assertTrue(link.samefile(source.with_name(link.name)))
            named.rollback(candidate)
            self.assertEqual(before, self.inventory())
            self.assertTrue(all(link.samefile(source) for link, source in links.items()))
        # Keep the rollback seal intact if a changed input would reuse the run.
        self.proof.write_bytes(b'{"different":true}')
        with self.assertRaises(ValueError):
            self.generate()
        self.assertEqual(saved, candidate.read_bytes())
        self.assertEqual(before, self.inventory())

    def test_only_genha_v2_media_may_replace_specific_retired_assets_during_refresh(self):
        codes = "0101 0102 0103 0104 0201 0202 0301 0401 0402 0501 0502 0503 0601 0602 0701 0702 0703 0801 0802 0901".split()
        common = {"C_GENHA.png": b"hud", "Genha_021_0001.png": b"keep", "BFE3_musi.ogg": b"shared"}
        old = {f"Genha{i}_v1.ogg": b"v1" for i in codes}
        old.update({"Genha_021_0002.png": b"2", "Genha_021_0003.png": b"3", "Genha.spm": b"v1"})
        self.fixture("run_v1", extra={**common, **old})
        named.install(self.generate())  # Synthetic fixture only.
        before = self.inventory()
        new = {f"Genha{i}.ogg": b"v2" for i in codes}
        new["GenhaSilent.ogg"] = b"silent"
        voices = b"".join(k[:-4].encode() + b"\0" for k in new)
        new.update(common)
        new["Genha.spm"] = b"Genha_021_0001.png\0"
        self.fixture("run_v2", voices + b"primary", voices + b"alternate", new)
        self.assertIn("genha0101.ogg", named.inspect(self.build)[2])
        for i, key in enumerate(("C_GENHA.png", "Genha_021_0001.png", "BFE3_musi.ogg", "Genha0104.ogg")):
            missing = {k: v for k, v in new.items() if k != key}
            self.fixture(f"run_missing_{i}", voices + b"main", voices + b"alt", missing)
            with self.subTest(key=key), self.assertRaises(ValueError):
                named.inspect(self.build)
        self.fixture("run_old_spm", voices + b"main", voices + b"alt",
                     {**new, "Genha.spm": b"Genha_021_0002.png\0"})
        with self.assertRaises(ValueError):
            named.inspect(self.build)
        self.fixture("run_alt_only", voices + b"main", voices + b"Genha0101_v1\0", new)
        with self.assertRaises(ValueError):
            named.inspect(self.build)
        self.assertEqual(before, self.inventory())

    def test_refresh_only_changed_banks_and_metadata_then_rollback_to_r4(self):
        r4 = self.inventory()
        migration = self.generate()
        named.install(migration)
        first = self.inventory()
        ids = {p: (self.release / p).stat().st_ino for p in first}
        self.fixture("run_refresh", b"new primary", b"new alternate")
        # A refresh reads the installed Config and 01..04 even if the previous
        # run's temporary staging directory has since disappeared.
        with patch.object(named, "NAMED", self.root / "no-stage"):
            path = self.generate()
            self.cli("verify", "--candidate", path)
            self.cli("install", "--candidate", path)
        receipt = named.check_installed()
        self.assertEqual("run_eight", receipt["eightUpdate"]["previousInstallationBuild"])
        self.assertEqual(self.main.read_bytes(), (self.game / named.PATCH).read_bytes())
        self.assertEqual(self.alt.read_bytes(), (self.release / named.PATCH).read_bytes())
        backup = path.parent / "rollback"
        self.assertEqual({backup / n for n in named.NEW_PAIR}, set(backup.rglob("*.pac")))
        for key in ids.keys() - {Path(n) for n in (*named.NEW_PAIR, base.SWITCH, base.BUILD)}:
            self.assertEqual(ids[key], (self.release / key).stat().st_ino, key)
        with self.assertRaises(ValueError):
            named.rollback(migration)
        named.rollback(path)
        self.assertEqual(first, self.inventory())
        self.assertEqual(path, self.generate())
        named.rollback(migration)
        self.assertEqual(r4, self.inventory())

    def alternate_layout(self):
        # Simulate the alternate arrangement only in this test's private files.
        (self.release / named.VOICE).rename(self.game / named.VOICE)
        live, parked = self.game / named.PATCH, self.release / named.PATCH
        temp = self.root / "spare"
        live.rename(temp)
        parked.rename(live)
        temp.rename(parked)

    def test_refresh_one_bank_restores_voice_position_and_skips_identical_bytes(self):
        named.install(self.generate())
        before = self.inventory()
        self.fixture("run_one", primary=b"changed")
        path = self.generate()
        other = self.release / named.PATCH
        old_id = other.stat().st_ino
        named.install(path)
        self.assertEqual(old_id, other.stat().st_ino)
        self.assertFalse((path.parent / "rollback" / named.PATCH).exists())
        self.alternate_layout()
        active = named.check_installed()
        snapshot = self.inventory()
        with patch.object(named, "check_installed", side_effect=[active, ValueError("late rollback failure")]):
            with self.assertRaisesRegex(ValueError, "late rollback failure"):
                named.rollback(path)
        self.assertEqual(snapshot, self.inventory())
        named.check_installed()
        named.rollback(path)
        self.assertEqual(old_id, other.stat().st_ino)
        self.assertEqual(before, self.inventory())

    def test_refresh_identical_archives_in_alternate_layout_and_stage_without_repacking(self):
        named.install(self.generate())
        self.alternate_layout()
        before = self.inventory()
        ids = {p: (self.release / p).stat().st_ino for p in before}
        with patch.object(named, "NAMED", self.root / "restaged"):
            prepare_named.prepare()
            prepare_named.prepare(check=True)
            self.assertTrue((named.NAMED / named.VOICE).samefile(self.game / named.VOICE))
            self.assertEqual((self.game / named.CONFIG).read_bytes(), (named.NAMED / named.CONFIG).read_bytes())
            self.fixture("run_same")
            path = self.generate()
            named.install(path)
        self.assertTrue(named.alternate_active())
        self.assertEqual([], list((path.parent / "rollback").rglob("*.pac")))
        for key in ids.keys() - {Path(base.BUILD)}:
            self.assertEqual(ids[key], (self.release / key).stat().st_ino, key)
        named.rollback(path)
        self.assertEqual(before, self.inventory())

    def test_refresh_rejects_exe_change_and_restores_after_interrupted_install(self):
        named.install(self.generate())
        before = self.inventory()
        self.fixture("run_retry", b"new main", b"new alternate")
        self.exe.write_bytes(b"other exe")
        self.seal()
        with self.assertRaisesRegex(ValueError, "EXE"):
            named.inspect(self.build)
        self.exe.write_bytes(b"eight exe")
        self.seal()
        path = self.generate()
        replace = base.replace_one

        def fail_parked(target, old, new):
            if target == self.release / named.PATCH and new is not None:
                raise OSError("injected 05 failure")
            return replace(target, old, new)

        with patch.object(base, "replace_one", side_effect=fail_parked), self.assertRaisesRegex(OSError, "05 failure"):
            named.install(path)
        self.assertEqual(before, self.inventory())
        named.install(path)
        installed = self.inventory()
        (path.parent / "rollback" / named.PATCH).write_bytes(b"foreign")
        with self.assertRaises(ValueError):
            named.rollback(path)
        self.assertEqual(installed, self.inventory())

    def test_reject_stale_stage_and_untested_or_unsafe_banks(self):
        before = self.inventory()
        for new in named.RENAMES.values():
            staged = named.NAMED / new
            original = staged.read_bytes()
            staged.write_bytes(b"different")
            with self.assertRaisesRegex(ValueError, "Rename would change"):
                named.inspect(self.build)
            staged.write_bytes(original)
        for cases in (["normal8"], ["alternate8"], ["normal8", "other"], ["normal8", "normal8"]):
            with self.assertRaises(ValueError):
                named.generate(self.build, self.guide, self.proof, cases)
        path = self.generate()
        for key, value in (("background_complete", False), ("game_files_after", {}), ("exit_code", 1),
                           ("external_write_count", 1), ("guard_violations", ["unsafe"]), ("manifest_sha256", "bad")):
            state = base.RUNTIME / "alternate8/state.json"
            original = state.read_bytes()
            state.write_bytes(base.jsonbytes({**base.load(state), key: value}))
            with self.assertRaises(ValueError):
                named.install(path)
            state.write_bytes(original)
        self.proof.write_bytes(b'{"changed":true}')
        with self.assertRaisesRegex(ValueError, "changed"):
            named.install(path)
        self.assertEqual(before, self.inventory())
        self.assertFalse((path.parent / "rollback").exists())

    def test_build_ownership_and_matching_attack_bytes(self):
        for key in ("packageKind", "sourceExeSha256"):
            self.seal(**{key: "unknown"})
            with self.assertRaisesRegex(ValueError, "Unexpected eight"):
                named.inspect(self.build)
        self.seal()
        self.build.write_bytes(self.build.read_bytes() + b" ")
        with self.assertRaisesRegex(ValueError, "incomplete"):
            named.inspect(self.build)
        self.alt.write_bytes(archive({**self.alt_members, "Leviathan2.waz": b"weaker"}))
        self.seal()
        with self.assertRaisesRegex(ValueError, "Alternate member differs"):
            named.inspect(self.build)
        self.alt.write_bytes(archive(self.alt_members))
        self.seal()
        (self.assets / "Quwon.mek").write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "Loose bytes differ"):
            named.inspect(self.build)

    def test_install_error_after_moves_and_after_writes_recovers_all_files(self):
        before = self.inventory()
        path = self.generate()
        move = named.move_file

        def fail_second_archive(src, dst, expected):
            if src == self.release / trio.PATCH:
                raise OSError("injected partial move")
            move(src, dst, expected)

        with patch.object(named, "move_file", side_effect=fail_second_archive):
            with self.assertRaisesRegex(OSError, "partial move"):
                named.install(path)
        self.assertEqual(before, self.inventory())
        with patch.object(named, "check_installed", side_effect=ValueError("injected verification")):
            with self.assertRaisesRegex(ValueError, "injected verification"):
                named.install(path)
        self.assertEqual(before, self.inventory())
        named.install(path)
        installed = self.inventory()
        with patch.object(trio, "check_installed", side_effect=ValueError("injected rollback")):
            with self.assertRaisesRegex(ValueError, "injected rollback"):
                named.rollback(path)
        self.assertEqual(installed, self.inventory())
        named.rollback(path)
        self.assertEqual(before, self.inventory())

    def test_candidate_config_and_archive_backup_tampering(self):
        path = self.generate()
        named.install(path)
        installed = self.inventory()
        for name in (*named.OLD_PAIR, "game/Config.pac"):
            file = path.parent / "rollback" / name
            original = file.read_bytes()
            file.write_bytes(b"tamper")
            with self.assertRaises(ValueError):
                named.rollback(path)
            self.assertEqual(installed, self.inventory())
            file.write_bytes(original)
        path.write_bytes(path.read_bytes() + b" ")
        with self.assertRaisesRegex(ValueError, "Candidate changed"):
            named.rollback(path)
        self.assertEqual(installed, self.inventory())

    def test_refuse_changed_config_or_pack_between_verification_and_publish(self):
        path = self.generate()
        before = self.inventory()
        verify = named.verify_candidate
        for source in (self.config, self.main, self.alt):
            original = source.read_bytes()

            def replace_source(candidate):
                result = verify(candidate)
                source.write_bytes(b"untested")
                return result

            with patch.object(named, "verify_candidate", side_effect=replace_source):
                with self.assertRaisesRegex(ValueError, "Changed input"):
                    named.install(path)
            self.assertEqual(before, self.inventory())
            self.assertFalse((path.parent / "rollback").exists())
            source.write_bytes(original)

    def test_install_failure_halfway_through_config_write_recovers_prior_layout(self):
        path = self.generate()
        before = self.inventory()
        replace_one = base.replace_one

        def fail_config(target, old, new):
            if target == self.game / named.CONFIG:
                raise OSError("injected config error")
            return replace_one(target, old, new)

        with patch.object(base, "replace_one", side_effect=fail_config):
            with self.assertRaisesRegex(OSError, "injected config"):
                named.install(path)
        self.assertEqual(before, self.inventory())
        self.assertEqual([], list((path.parent / "rollback").rglob(trio.PATCH)))
        named.install(path)
        named.rollback(path)
        self.assertEqual(before, self.inventory())

    def test_destination_conflict_and_running_game_are_untouched(self):
        path = self.generate()
        before = self.inventory()
        with patch.object(base, "game_closed", side_effect=ValueError("open")):
            with self.assertRaisesRegex(ValueError, "open"):
                named.install(path)
        self.assertEqual(before, self.inventory())
        (self.game / "03ModBfe.pac").write_bytes(b"user file")
        changed = self.inventory()
        with self.assertRaises(ValueError):
            named.install(path)
        self.assertEqual(changed, self.inventory())


if __name__ == "__main__":
    unittest.main()

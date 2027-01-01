"""Exercise the named layout only inside temporary, synthetic first-trio installations."""
from pathlib import Path
from unittest.mock import patch
import os
import unittest

import named
import publish as base
import trio

from .archives import archive, voice_table
from .named_install import NamedInstall


class NamedDeliveryTest(unittest.TestCase):
    def setUp(self):
        self.layout = NamedInstall(self)

    def test_cli_migration_moves_large_files_and_restores_both_generations(self):
        before = self.layout.inventory()
        ids = {p: (self.layout.release / p).stat().st_ino for p in before}
        self.assertIn("Verified", self.layout.cli("inspect", "--build", self.layout.build))
        path = Path(self.layout.cli("generate", "--build", self.layout.build, "--guide", self.layout.guide, "--evidence", self.layout.proof,
                             "--case", "normal8", "--case", "repeat8"))
        self.assertEqual(named.WORK / self.layout.run.name / "candidate.json", path)
        self.layout.cli("verify", "--candidate", path)
        self.assertEqual(before, self.layout.inventory())
        self.layout.cli("install", "--candidate", path)
        self.assertIn("TOORU", self.layout.cli("verify", "--installed"))
        self.assertEqual(self.layout.config.read_bytes(), (self.layout.game / named.CONFIG).read_bytes())
        self.assertEqual(self.layout.main.read_bytes(), (self.layout.game / named.PATCH).read_bytes())
        self.assertEqual({"game", base.MANUAL, base.BUILD}, {p.name for p in self.layout.release.iterdir()})
        receipt = named.check_installed()
        self.assertEqual(41, receipt["tooruVoice"]["group"])
        self.assertEqual(50, receipt["tooruVoice"]["reserve"]["group"])
        self.assertNotIn("alternate", receipt["eightUpdate"])
        self.assertIn("八机验收记录", (self.layout.release / base.MANUAL).read_text(encoding="utf-8"))
        self.assertFalse(any((self.layout.game / f"Update{i}.pac").exists() for i in range(3, 8)))
        for old, new in named.RENAMES.items():
            folder = self.layout.game
            self.assertEqual(ids[(folder / old).relative_to(self.layout.release)], (folder / new).stat().st_ino)
        for official in named.ORIGINAL:
            self.assertEqual(ids[Path("game", official)], (self.layout.game / official).stat().st_ino)
        backup = path.parent / "rollback"
        self.assertEqual({backup / n for n in (*named.OLD_PATCH, "game/Config.pac")}, set(named.WORK.rglob("*.pac")))
        for name in (*named.REPLACE, *named.OLD_PATCH):
            self.assertEqual(before[Path(name)], (backup / name).read_bytes())
        for name in named.OLD_PATCH:
            self.assertEqual(ids[Path(name)], (backup / name).stat().st_ino)
        self.layout.cli("rollback", "--candidate", path)
        self.assertEqual(before, self.layout.inventory())
        for name in (*named.OLD_PATCH, "game/Update3.pac", "game/Update4.pac", "game/Update5.pac"):
            self.assertEqual(ids[Path(name)], (self.layout.release / name).stat().st_ino)
        trio.rollback(self.layout.trio_candidate)
        self.assertEqual(self.layout.tooru, self.layout.inventory())

    def test_local_weapon_review_is_bound_to_the_delta_and_cannot_reuse_old_playtests(self):
        run = self.layout.run
        build = self.layout.build
        proof = self.layout.proof
        build.write_bytes(base.jsonbytes(dict(packageKind="neko")))
        old = {"kou.waz": "A", "sou.waz": "B", "other.waz": "C"}
        previous = dict(sourceBuild="old", eightUpdate=dict(members=old))
        files = {base.EXE: dict(sha256="exe"), named.PATCH: dict(sha256="pac")}
        members = {**old, "kou.waz": "D", "sou.waz": "E"}
        summary = dict(runtime="not-run", sourceBuild=run.name, previousBuild="old",
                       files={base.EXE: "exe", named.PATCH: "pac"}, actions={"kou.waz": "D", "sou.waz": "E"})
        proof.write_bytes(base.jsonbytes(summary))
        review = named.local_weapon_review(build, proof, previous, files, members)
        record = dict(sourceBuild=run.name, gameFiles=files, hellUpdate={}, testedCase=None,
                      gameplayTestedCase=None, gameplayTestedCases=[], eightAcceptance=review,
                      eightUpdate=dict(previousInstallationBuild="old", members=members))
        self.assertTrue(named.local_receipt(record))
        self.assertFalse(named.local_receipt(dict(record, gameplayTestedCases=["previous"])))
        self.assertFalse(named.local_receipt(dict(record, sourceBuild="another")))
        self.assertFalse(named.local_receipt(dict(record, gameFiles={**files, base.EXE: dict(sha256="old")})))
        for invalid in [old, {**members, "other.waz": "X"}, {**members, "additional": "unexpected"},
                        {"kou.waz": "D", "sou.waz": "E"}, {**members, "kou.waz": "mismatch"}]:
            with self.assertRaises(ValueError):
                named.local_weapon_review(build, proof, previous, files, invalid)

    def test_refuse_merged_voice_group_and_missing_reserve_sound(self):
        for name, value in (("BatVoice.grp", voice_table(reserve=False)), ("Tooru0111.ogg", None)):
            members = dict(self.layout.members)
            loose = self.layout.assets / name
            if value is None:
                del members[name]
                loose.unlink()
            else:
                members[name] = value
                loose.write_bytes(value)
            self.layout.main.write_bytes(archive(members))
            self.layout.seal()
            with self.assertRaisesRegex(ValueError, "TOORU"):
                named.inspect(self.layout.build)
            loose.write_bytes(self.layout.members[name])

    def test_only_five_basenames_can_change_in_config(self):
        before = self.layout.inventory()
        self.assertEqual(b"Update\0Update2\0Update3\0Update4\0Update5\0Update6\0Update7\0", named.OLD_NAMES)
        self.assertEqual(b"Update\0Update2\x0001ModBhe\x0002ModBhe\x0003ModBfe\x0004ModBfe\x0005ModBfe\0", named.NEW_NAMES)
        for config in (self.layout.old_config, {"system.dat": self.layout.new_config["system.dat"]},
                       {**self.layout.new_config, "Extra.dat": b"new"}, {**self.layout.new_config, "Other.dat": b"changed"},
                       {**self.layout.new_config, "system.dat": self.layout.new_config["system.dat"] + b"\0"},
                       {**self.layout.new_config, "system.dat": self.layout.new_config["system.dat"].replace(b"Update2", b"Update9")}):
            self.layout.config.write_bytes(archive(config))
            with self.assertRaisesRegex(ValueError, "Config.pac"):
                named.inspect(self.layout.build)
        self.assertEqual(before, self.layout.inventory())

    def test_reject_missing_legacy_or_corrupt_second_load_even_with_matching_cases(self):
        # The first Config.pac load succeeds for each of these. The managed
        # archive, loose files, receipts and test cases agree on the bad data.
        before = self.layout.inventory()
        loose = self.layout.assets / "system.dat"
        for value in (self.layout.v108, self.layout.new_config["system.dat"], self.layout.system.replace(b"05ModBfe", b"Update7"),
                      self.layout.system[:-1] + b"!", None):
            with self.subTest(case=base.info(value) if value else "missing"):
                main = self.layout.members.copy()
                if value is None:
                    loose.unlink()
                    del main["system.dat"]
                else:
                    loose.write_bytes(value)
                    main["system.dat"] = value
                self.layout.main.write_bytes(archive(main))
                self.layout.seal()
                self.layout.cases()
                with self.assertRaisesRegex(ValueError, "system.dat"):
                    self.layout.generate()
        self.assertEqual(before, self.layout.inventory())

    def test_reject_repacked_or_substituted_official_update_even_when_receipted(self):
        for key, value in (("System.dat", self.layout.v108), ("system.dat", self.layout.v108 + b"!")):
            self.layout.official.write_bytes(archive({key: value}))
            files = base.inventory(self.layout.game)
            self.layout.previous.update(gameFiles=files, bytes=sum(f["size"] for f in files.values()))
            (self.layout.release / base.BUILD).write_bytes(base.jsonbytes(self.layout.previous))
            if value != self.layout.v108:
                # Exercise the inner data pin independently of the outer hash.
                self.enterContext(patch.object(named, "UPDATE2_SHA256", files["Update2.pac"]["sha256"]))
            with self.subTest(key=key), self.assertRaisesRegex(ValueError, "Update2"):
                named.inspect(self.layout.build)

    def test_installed_second_load_is_checked_independently_of_the_inventory(self):
        named.install(self.layout.generate())
        path = self.layout.game / named.PATCH
        data = named.check_installed()
        path.write_bytes(archive({**self.layout.members, "system.dat": self.layout.v108}))
        data["gameFiles"][named.PATCH] = base.record(path)
        data["bytes"] = sum(f["size"] for f in data["gameFiles"].values())
        (self.layout.release / base.BUILD).write_bytes(base.jsonbytes(data))
        with self.assertRaisesRegex(ValueError, "system.dat"):
            named.check_installed()

    def test_installed_verification_catches_a_reverted_first_load_even_with_updated_inventory(self):
        named.install(self.layout.generate())
        config = self.layout.game / named.CONFIG
        config.write_bytes(archive(self.layout.old_config))
        receipt = self.layout.release / base.BUILD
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
            source = self.layout.game / old
            link = named.NAMED / new
            link.unlink()
            os.link(source, link)
            links[link] = source
        before = self.layout.inventory()
        candidate = self.layout.generate()
        saved = candidate.read_bytes()
        for _ in range(2):
            self.assertEqual(candidate, self.layout.generate())
            named.verify_candidate(candidate)
            named.install(candidate)
            receipt = named.check_installed()
            self.assertEqual("8d37293c26e7df29e0c1b0c0cd059ca9cfb6f2a6ec469f3c5f693758fcaa6da4",
                             receipt["eightUpdate"]["members"]["system.dat"])
            for link, source in links.items():
                self.assertTrue(link.samefile(source.with_name(link.name)))
            named.rollback(candidate)
            self.assertEqual(before, self.layout.inventory())
            self.assertTrue(all(link.samefile(source) for link, source in links.items()))
        # Keep the rollback seal intact if a changed input would reuse the run.
        self.layout.proof.write_bytes(b'{"different":true}')
        with self.assertRaises(ValueError):
            self.layout.generate()
        self.assertEqual(saved, candidate.read_bytes())
        self.assertEqual(before, self.layout.inventory())

    def test_only_genha_v2_media_may_replace_specific_retired_assets_during_refresh(self):
        codes = "0101 0102 0103 0104 0201 0202 0301 0401 0402 0501 0502 0503 0601 0602 0701 0702 0703 0801 0802 0901".split()
        common = {"C_GENHA.png": b"hud", "Genha_021_0001.png": b"keep", "BFE3_musi.ogg": b"shared"}
        old = {f"Genha{i}_v1.ogg": b"v1" for i in codes}
        old.update({"Genha_021_0002.png": b"2", "Genha_021_0003.png": b"3", "Genha.spm": b"v1"})
        self.layout.fixture("run_v1", extra={**common, **old})
        named.install(self.layout.generate())  # Synthetic fixture only.
        before = self.layout.inventory()
        new = {f"Genha{i}.ogg": b"v2" for i in codes}
        new["GenhaSilent.ogg"] = b"silent"
        voices = b"".join(k[:-4].encode() + b"\0" for k in new)
        new.update(common)
        new["Genha.spm"] = b"Genha_021_0001.png\0"
        self.layout.fixture("run_v2", voices + b"primary", new)
        self.assertIn("genha0101.ogg", named.inspect(self.layout.build)[2])
        for i, key in enumerate(("C_GENHA.png", "Genha_021_0001.png", "BFE3_musi.ogg", "Genha0104.ogg")):
            missing = {k: v for k, v in new.items() if k != key}
            self.layout.fixture(f"run_missing_{i}", voices + b"main", missing)
            with self.subTest(key=key), self.assertRaises(ValueError):
                named.inspect(self.layout.build)
        self.layout.fixture("run_old_spm", voices + b"main",
                     {**new, "Genha.spm": b"Genha_021_0002.png\0"})
        with self.assertRaises(ValueError):
            named.inspect(self.layout.build)
        self.layout.fixture("run_stale_voice", voices + b"Genha0101_v1\0", new)
        with self.assertRaises(ValueError):
            named.inspect(self.layout.build)
        self.assertEqual(before, self.layout.inventory())

    def test_identical_patch_preserves_file_identity_and_allows_rollback(self):
        named.install(self.layout.generate())
        before = self.layout.inventory()
        patch = self.layout.game / named.PATCH
        identity = patch.stat().st_ino
        self.layout.fixture("run_refresh")
        candidate = self.layout.generate()
        named.install(candidate)
        self.assertEqual(identity, patch.stat().st_ino)
        self.assertFalse((candidate.parent / "rollback/game" / named.PATCH).exists())
        named.rollback(candidate)
        self.assertEqual(before, self.layout.inventory())

    def legacy_layout(self, active):
        # A previous named release stored the spare files adjacent to game.
        receipt = named.check_installed()
        live = self.layout.game / named.PATCH
        parked = self.layout.release / named.PATCH
        other = archive({**self.layout.members, "BatVoice.grp": b"legacy table"})
        if active:
            live.rename(parked)
            live.write_bytes(other)
        else:
            parked.write_bytes(other)
        voice = (self.layout.game if active else self.layout.release) / named.VOICE
        voice.write_bytes(b"retired 04")
        script = self.layout.release / base.SWITCH
        script.write_bytes(b"old switch")
        receipt["tooruVoice"] = dict(defaultBank="TOORU.DAT", alternate=base.record(voice),
                                     alternateFile=named.VOICE, switchFile=base.SWITCH, switch=base.record(script))
        receipt["eightUpdate"].update(alternate=base.info(other), alternateVoiceSha256=base.info(b"legacy table")["sha256"])
        for i, case in enumerate(receipt["eightAcceptance"]["cases"].values()):
            case["alternate"] = bool(i)
        (self.layout.release / base.BUILD).write_bytes(base.jsonbytes(receipt))

    def test_migrate_active_or_parked_legacy_release_and_restore_exactly(self):
        named.install(self.layout.generate())
        self.legacy_layout(False)
        for active in (False, True):
            if active:
                (self.layout.release / named.VOICE).rename(self.layout.game / named.VOICE)
                live, parked = self.layout.game / named.PATCH, self.layout.release / named.PATCH
                temp = self.layout.root / "staging"
                live.rename(temp)
                parked.rename(live)
                temp.rename(parked)
            before = self.layout.inventory()
            self.layout.fixture(f"run_upgrade_{active}", b"upgraded")
            path = self.layout.generate()
            named.install(path)
            self.assertEqual({"game", base.BUILD, base.MANUAL}, {p.name for p in self.layout.release.iterdir()})
            self.assertFalse((self.layout.game / named.VOICE).exists())
            self.assertEqual(base.record(self.layout.main), named.check_installed()["gameFiles"][named.PATCH])
            named.rollback(path)
            self.assertEqual(before, self.layout.inventory())

    def test_reject_changed_legacy_files_before_migration(self):
        named.install(self.layout.generate())
        self.legacy_layout(False)
        self.layout.fixture("run_upgrade")
        for name in (base.SWITCH, named.VOICE, named.PATCH):
            path = self.layout.release / name
            original = path.read_bytes()
            path.write_bytes(b"unknown")
            with self.assertRaises(ValueError):
                self.layout.generate()
            self.assertEqual(path.read_bytes(), b"unknown")
            path.write_bytes(original)

    def test_refresh_rejects_exe_change_and_restores_after_interrupted_install(self):
        named.install(self.layout.generate())
        before = self.layout.inventory()
        self.layout.fixture("run_retry", b"new main")
        self.layout.exe.write_bytes(b"other exe")
        self.layout.seal()
        with self.assertRaisesRegex(ValueError, "EXE"):
            named.inspect(self.layout.build)
        self.layout.exe.write_bytes(b"eight exe")
        self.layout.seal()
        path = self.layout.generate()
        replace = base.replace_one

        def fail_patch(target, old, new):
            if target == self.layout.game / named.PATCH and new is not None:
                raise OSError("injected 05 failure")
            return replace(target, old, new)

        with patch.object(base, "replace_one", side_effect=fail_patch), self.assertRaisesRegex(OSError, "05 failure"):
            named.install(path)
        self.assertEqual(before, self.layout.inventory())
        named.install(path)
        installed = self.layout.inventory()
        (path.parent / "rollback/game" / named.PATCH).write_bytes(b"foreign")
        with self.assertRaises(ValueError):
            named.rollback(path)
        self.assertEqual(installed, self.layout.inventory())

    def test_reject_stale_stage_and_untested_or_unsafe_cases(self):
        before = self.layout.inventory()
        for new in named.RENAMES.values():
            staged = named.NAMED / new
            original = staged.read_bytes()
            staged.write_bytes(b"different")
            with self.assertRaisesRegex(ValueError, "Rename would change"):
                named.inspect(self.layout.build)
            staged.write_bytes(original)
        for cases in ([], ["normal8", "other"], ["normal8", "normal8"]):
            with self.assertRaises(ValueError):
                named.generate(self.layout.build, self.layout.guide, self.layout.proof, cases)
        path = self.layout.generate()
        for key, value in (("background_complete", False), ("game_files_after", {}), ("exit_code", 1),
                           ("external_write_count", 1), ("guard_violations", ["unsafe"]), ("manifest_sha256", "bad")):
            state = base.RUNTIME / "repeat8/state.json"
            original = state.read_bytes()
            state.write_bytes(base.jsonbytes({**base.load(state), key: value}))
            with self.assertRaises(ValueError):
                named.install(path)
            state.write_bytes(original)
        self.layout.proof.write_bytes(b'{"changed":true}')
        with self.assertRaisesRegex(ValueError, "changed"):
            named.install(path)
        self.assertEqual(before, self.layout.inventory())
        self.assertFalse((path.parent / "rollback").exists())

    def test_build_ownership_and_matching_attack_bytes(self):
        for key in ("packageKind", "sourceExeSha256"):
            self.layout.seal(**{key: "unknown"})
            with self.assertRaisesRegex(ValueError, "Unexpected eight"):
                named.inspect(self.layout.build)
        self.layout.seal()
        self.layout.build.write_bytes(self.layout.build.read_bytes() + b" ")
        with self.assertRaisesRegex(ValueError, "incomplete"):
            named.inspect(self.layout.build)
        self.layout.seal()
        (self.layout.assets / "Quwon.mek").write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "Loose bytes differ"):
            named.inspect(self.layout.build)

    def test_install_error_after_moves_and_after_writes_recovers_all_files(self):
        before = self.layout.inventory()
        path = self.layout.generate()
        move = named.move_file

        def fail_second_archive(src, dst, expected):
            if src == self.layout.game / trio.PATCH:
                raise OSError("injected partial move")
            move(src, dst, expected)

        with patch.object(named, "move_file", side_effect=fail_second_archive):
            with self.assertRaisesRegex(OSError, "partial move"):
                named.install(path)
        self.assertEqual(before, self.layout.inventory())
        with patch.object(named, "check_installed", side_effect=ValueError("injected verification")):
            with self.assertRaisesRegex(ValueError, "injected verification"):
                named.install(path)
        self.assertEqual(before, self.layout.inventory())
        named.install(path)
        installed = self.layout.inventory()
        with patch.object(trio, "check_installed", side_effect=ValueError("injected rollback")):
            with self.assertRaisesRegex(ValueError, "injected rollback"):
                named.rollback(path)
        self.assertEqual(installed, self.layout.inventory())
        named.rollback(path)
        self.assertEqual(before, self.layout.inventory())

    def test_candidate_config_and_archive_backup_tampering(self):
        path = self.layout.generate()
        named.install(path)
        installed = self.layout.inventory()
        for name in (*named.OLD_PATCH, "game/Config.pac"):
            file = path.parent / "rollback" / name
            original = file.read_bytes()
            file.write_bytes(b"tamper")
            with self.assertRaises(ValueError):
                named.rollback(path)
            self.assertEqual(installed, self.layout.inventory())
            file.write_bytes(original)
        path.write_bytes(path.read_bytes() + b" ")
        with self.assertRaisesRegex(ValueError, "Candidate changed"):
            named.rollback(path)
        self.assertEqual(installed, self.layout.inventory())

    def test_refuse_changed_config_or_pack_between_verification_and_publish(self):
        path = self.layout.generate()
        before = self.layout.inventory()
        verify = named.verify_candidate
        for source in (self.layout.config, self.layout.main):
            original = source.read_bytes()

            def replace_source(candidate):
                result = verify(candidate)
                source.write_bytes(b"untested")
                return result

            with patch.object(named, "verify_candidate", side_effect=replace_source):
                with self.assertRaisesRegex(ValueError, "Changed input"):
                    named.install(path)
            self.assertEqual(before, self.layout.inventory())
            self.assertFalse((path.parent / "rollback").exists())
            source.write_bytes(original)

    def test_install_failure_halfway_through_config_write_recovers_prior_layout(self):
        path = self.layout.generate()
        before = self.layout.inventory()
        replace_one = base.replace_one

        def fail_config(target, old, new):
            if target == self.layout.game / named.CONFIG:
                raise OSError("injected config error")
            return replace_one(target, old, new)

        with patch.object(base, "replace_one", side_effect=fail_config):
            with self.assertRaisesRegex(OSError, "injected config"):
                named.install(path)
        self.assertEqual(before, self.layout.inventory())
        self.assertEqual([], list((path.parent / "rollback").rglob(trio.PATCH)))
        named.install(path)
        named.rollback(path)
        self.assertEqual(before, self.layout.inventory())

    def test_destination_conflict_and_running_game_are_untouched(self):
        path = self.layout.generate()
        before = self.layout.inventory()
        with patch.object(base, "game_closed", side_effect=ValueError("open")):
            with self.assertRaisesRegex(ValueError, "open"):
                named.install(path)
        self.assertEqual(before, self.layout.inventory())
        (self.layout.game / "03ModBfe.pac").write_bytes(b"user file")
        changed = self.layout.inventory()
        with self.assertRaises(ValueError):
            named.install(path)
        self.assertEqual(changed, self.layout.inventory())


if __name__ == "__main__":
    unittest.main()

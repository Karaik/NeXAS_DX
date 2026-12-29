import tempfile
import unittest
import json
from pathlib import Path
from unittest.mock import patch

import pac
import publish
import runtime_report


class DeliveryTest(unittest.TestCase):
    def setUp(self):
        publish.WORK.mkdir(exist_ok=True, parents=True)
        self.scratch = tempfile.TemporaryDirectory(dir=publish.WORK)
        self.addCleanup(self.scratch.cleanup)
        self.root = Path(self.scratch.name)

    def test_trial_assets_match_real_overlay_and_corruption_is_detected(self):
        trial = publish.ROOT / "target/bfe-tmp/trial01"
        if not (trial / "Update5.pac").is_file():
            # A normal checkout has no retired Update5 trial. Exercise the same
            # PAC/loose comparison with a minimal independent mode-4 fixture.
            from .archives import archive
            trial = self.root / "trial"
            (trial / "assets").mkdir(parents=True)
            entries = {"Tooru.mek": b"pilot", "BatVoice.grp": b"voices"}
            for name, blob in entries.items():
                (trial / "assets" / name).write_bytes(blob)
            (trial / "Update5.pac").write_bytes(archive(entries))
        result = pac.compare_loose(trial / "Update5.pac", trial / "assets")
        self.assertIn("tooru.mek", result)
        self.assertIn("batvoice.grp", result)
        with self.assertRaises(ValueError):
            pac.compare_loose(trial / "Update5.pac", self.root)

    def test_preview_requires_the_same_actor_and_a_menu_start(self):
        state = dict(preview_menu_exited=True, menu_previews=[
            dict(meka=10, weapon=1, status="passed",
                 chain=dict(start=dict(meka=10, weapon=1, previewMode=1)))])
        self.assertEqual([(10, 1)], list(runtime_report.preview_keys(state)))
        state["menu_previews"][0]["chain"]["start"]["meka"] = 103
        with self.assertRaises(ValueError):
            list(runtime_report.preview_keys(state))

    def test_eight_roster_includes_every_initializer_without_counting_tooru_again(self):
        roster = runtime_report.expected("eight")
        self.assertEqual(205, len(roster))
        for actor, last in ((115, 24), (116, 32), (117, 29), (118, 14), (119, 24), (120, 40), (121, 16), (122, 18)):
            self.assertEqual(set(range(last + 1)), {w for a, w in roster if a == actor})
        original = runtime_report.expected()
        self.assertEqual(479, len(original))
        self.assertTrue(original.isdisjoint(roster))
        self.assertEqual(original | roster, runtime_report.expected("through-eight"))

    def test_persistent_last_item_requires_its_own_exit_before_changing_actor(self):
        row = dict(menuIndex=0, meka=105, weapon=16, status="lingering", confirmedBy="menu_exit",
                   chain=dict(start=dict(meka=105, weapon=16, requestSeq=3, actor="pilot", tick=10, previewMode=1),
                              release=dict(active=16, requestSeq=3, actor="pilot", tick=12, previewMode=1),
                              objects=dict(actor="pilot", tick=40, objects=[[5, 330]])))
        other = dict(menuIndex=1, meka=106, weapon=0, status="passed", chain=dict(match=dict(tick=50)))
        returned = dict(menuIndex=0, meka=105, trainingReady=True)
        state = dict(preview_menu_exited=True, background=dict(menuExits=[returned]), menu_previews=[row, other])
        self.assertEqual(len(list(runtime_report.persistent_previews(state))), 1)
        row["confirmedBy"] = "next_start"
        with self.assertRaises(ValueError):
            list(runtime_report.persistent_previews(state))
        row["confirmedBy"] = "menu_exit"
        returned["meka"] = 106
        with self.assertRaises(ValueError):
            list(runtime_report.persistent_previews(state))

    def test_ps2_previews_include_all_four_initializers_and_the_whole_127_id_roster(self):
        bonus = runtime_report.expected("neko")
        self.assertEqual({(m, w) for m in range(123, 127) for w in range(86)}, bonus)
        base = runtime_report.expected("through-eight")
        self.assertTrue(bonus.isdisjoint(base))
        self.assertEqual(1028, len(base | bonus))
        self.assertEqual(base | bonus, runtime_report.expected("all"))
        with self.assertRaises(ValueError):
            runtime_report.expected("unregistered")

    def test_named_packs_and_config_are_part_of_the_observed_identity(self):
        files = {"BaldrSky.exe": {"sha256": "game"}, "Config.pac": {"sha256": "config"},
                 "01ModBhe.pac": {"sha256": "base"}, "03ModBfe.pac": {"sha256": "tooru"},
                 "05ModBfe.pac": {"sha256": "current"}, "Update2.pac": {"sha256": "official"}}
        primary = runtime_report.identity_of(files)
        self.assertEqual({name: row["sha256"] for name, row in files.items()}, primary)
        for key in ("Config.pac", "05ModBfe.pac", "04ModBfe.pac"):
            self.assertNotEqual(primary, runtime_report.identity_of({**files, key: {"sha256": "changed"}}))

    def test_preview_and_combo_do_not_count_as_single_action_completion(self):
        path = self.root / "events.jsonl"
        observation = dict(valid=True, inputSha256="input", replaySha256="record",
                           inputFrames=180, epoch=dict(player="p1"))
        state = dict(background_rounds=[dict(roundId=1, observer=observation, lifecycleExited=True,
                                            initialState=dict(player=dict(meka=10)), naturallyClosed=True)])
        plan = dict(rounds=[dict(round_id=1, input_sha256="input", replay_sha256="record", frames=180,
                                 player_meka=10, equipment_ids=[0, 1])])
        start = dict(type="gameplay_start", actor="p1", meka=10, weapon=0, lastReplayFrame=30, previewMode=0)
        use = dict(type="combat_use", role="player", actor="p1", meka=10, active=0)
        hit = dict(type="combat_damage", role="enemy", lastReplayFrame=32, damage=90)

        def summarize(events):
            lines = [json.dumps({"message": {"payload": dict(event, roundId=1)}}) for event in events]
            path.write_text("\n".join(lines), encoding="utf-8")
            return list(runtime_report.combat(path, state, plan))

        self.assertFalse(summarize([use, dict(start, previewMode=1), hit]))
        self.assertFalse(summarize([use, start, hit, dict(start, weapon=1)]))
        self.assertEqual(90, summarize([use, start, hit])[0][1]["damage"])

    def test_interrupted_replacement_restores_changed_and_new_files(self):
        old = self.root / "old.dat"
        added = self.root / "new.dat"
        old.write_bytes(b"before")
        def broken():
            self.assertEqual(b"changed", old.read_bytes())
            self.assertEqual(b"created", added.read_bytes())
            raise ValueError("failed verification")
        with self.assertRaisesRegex(ValueError, "failed verification"):
            publish.replace_verified([(old, b"before", b"changed"), (added, None, b"created")], broken)
        self.assertEqual(b"before", old.read_bytes())
        self.assertFalse(added.exists())

    def test_unrelated_destination_is_never_replaced(self):
        existing = self.root / "manual"
        existing.write_bytes(b"user")
        with self.assertRaises(ValueError):
            publish.replace_verified([(existing, b"before", b"after")], lambda: None)
        self.assertEqual(b"user", existing.read_bytes())

    def test_one_overlay_and_rollback_without_switch_files(self):
        release = self.root / "fixture"
        game = release / "game"
        game.mkdir(parents=True)
        old = {publish.EXE: b"old", "Update3.pac": b"base", "Update4.pac": b"prior"}
        for name, data in old.items():
            (game / name).write_bytes(data)
        (release / publish.MANUAL).write_bytes(b"old guide")
        previous = dict(sourceBuild="old", entry="game/BaldrSky.exe", playerManual=publish.MANUAL,
                        manualSha256=publish.info(b"old guide")["sha256"],
                        gameFiles={k: publish.info(data) for k, data in old.items()},
                        fileCount=3, bytes=sum(map(len, old.values())))
        (release / publish.BUILD).write_bytes(publish.jsonbytes(previous))
        guide = self.root / "guide.md"
        evidence = self.root / "proof.json"
        guide.write_bytes(b"# Guide\r\n")
        evidence.write_bytes(b'{"tested":true}')
        sources = {key: self.root / key for key in ("exe", "overlay", "pac")}
        for key, path in sources.items():
            path.write_bytes(key.encode())
        build = self.root / "builds/run_01/build.json"
        build.parent.mkdir(parents=True)
        build.write_bytes(b"{}")
        runtime = self.root / "cases/demo"
        runtime.mkdir(parents=True)
        expected = dict(previous["gameFiles"])
        expected[publish.EXE] = publish.record(sources["exe"])
        expected[publish.DELTA] = publish.record(sources["overlay"])
        files = dict(case=str(runtime), game_files=expected)
        (runtime / "manifest.json").write_bytes(publish.jsonbytes(files))
        state = dict(**files, manifest_sha256=publish.record(runtime / "manifest.json")["sha256"],
                     status="exited", exit_code=0, guard_violations=[], background_complete=True,
                     external_write_count=0, game_files_after=expected)
        (runtime / "state.json").write_bytes(publish.jsonbytes(state))
        trial = self.root / "trial"
        trial.mkdir()
        with patch.multiple(publish, WORK=self.root / "candidates", RELEASE=release, BUILDS=build.parent.parent,
                            RUNTIME=runtime.parent,
                            game_closed=lambda: None, compare_sources=lambda *_: (sources, 1, {}, {})):
            candidate = publish.generate(build, trial, guide, evidence, ["demo"])
            self.assertEqual(publish.check_release(), previous)
            publish.verify_candidate(candidate)
            publish.install(candidate)
            self.assertEqual(publish.check_release()["sourceBuild"], "run_01")
            self.assertFalse((release / publish.SWITCH).exists())
            self.assertFalse((release / publish.VOICE).exists())
            self.assertEqual(publish.check_release()["tooruVoice"]["group"], 41)
            (release / "foreign").write_bytes(b"user")
            with self.assertRaises(ValueError):
                publish.rollback(candidate)
            (release / "foreign").unlink()
            publish.rollback(candidate)
            self.assertEqual(publish.check_release(), previous)
            self.assertEqual((game / publish.EXE).read_bytes(), b"old")
            self.assertFalse((game / publish.DELTA).exists())
            self.assertFalse((game / publish.VOICE).exists())


if __name__ == "__main__":
    unittest.main()

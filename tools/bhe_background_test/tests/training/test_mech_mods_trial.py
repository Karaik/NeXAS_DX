"""The v3 combat check requires normal replay playback, not just a menu selection."""
import unittest

from bhe_background_test.controller import make_templates_plan
from bhe_background_test.mech_mods_trial import GEAR, measure, requests, trials
from bhe_runtime_session import PROJECT_ROOT


class V3CombatTests(unittest.TestCase):
    def test_equipment_input_pairs_and_no_active_enemy(self):
        forms = make_templates_plan(PROJECT_ROOT / "target/bhe-tmp", requests())["templates"]
        self.assertEqual(len(GEAR), len(forms))
        plans = {f["replay_slot"]: f for f in forms}
        self.assertEqual({103, 114, 115, 121, 122}, {p["player_meka"] for p in forms})
        self.assertEqual(34, len(trials()))
        for row in trials():
            template = plans[row["template"]]
            self.assertEqual(0, template["enemy_cpu"])
            self.assertEqual(row["actor"], template["player_meka"])
            action = "".join(row["inputs"][-1][2])
            slot = {"A": 9, "B": 10, "C": 11, "AB": 12}[action]
            self.assertEqual(template["equipment_ids"][slot], row["weapon"])
            self.assertGreaterEqual(row["frames"] - row["fire"], 500)

    def test_a_button_or_a_damage_record_alone_cannot_confirm_activation(self):
        spec = trials()[0]
        job = dict(round_id=1, player_meka=103, enemy_cpu=0, enemy_meka=104, frames=720,
                   input_sha256="input", seed_sha256="seed", replay_sha256="native")
        row = dict(roundId=1, initialState=dict(player=dict(meka=103), target=dict(meka=104)),
                   lifecycleExited=True, exitState=dict(flagsExited=True, trainingReady=True),
                   naturallyClosed=True, naturalEnd=dict(player=dict(active=-1, control=0), tama=0, script=0),
                   observer=dict(valid=True, epoch=dict(player="p"), inputFrames=720, inputSha256="input",
                                 seedSha256="seed", replaySha256="native"))
        events = [dict(type="combat_damage", role="enemy", meka=104, actor="e", damage=30, hpAfter=250,
                       lastReplayFrame=44)]
        self.assertFalse(measure(spec, job, row, events)["activated"])
        events.append(dict(type="gameplay_start", actor="p", meka=103, weapon=2, previewMode=0, lastReplayFrame=30))
        self.assertFalse(measure(spec, job, row, events)["activated"])
        events += [dict(type="combat_use", role="player", actor="p", meka=103, active=2),
                   dict(type="gameplay_release_or_cancel", actor="p", meka=103, active=2)]
        self.assertTrue(measure(spec, job, row, events)["activated"])
        with self.assertRaises(ValueError):
            measure(spec, dict(job, enemy_cpu=3), row, events)

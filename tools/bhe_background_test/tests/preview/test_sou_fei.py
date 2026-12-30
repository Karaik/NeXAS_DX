"""Offline contracts for the Sou FEI controls. Only actual game evidence is used for delivery."""
import copy
from pathlib import Path
import sys
import unittest

TOOLS = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(TOOLS))
from bhe_background_test.controller import make_templates_plan
from bhe_background_test.driver import driver_source
from bhe_background_test.driver.bundle import components
from bhe_background_test.plans.preview import PreviewEvidence, make_preview_plan
from bhe_background_test.plans.sou_fei import FEI, charge_trials, full_trials, requests, sword_trials, trials
from bhe_background_test.reports.sou_fei import assess, compare_charges, retained_field


class SouFeiTest(unittest.TestCase):
    def test_all_ordinary_buttons_and_both_fc_boundaries(self):
        forms = requests()
        plan = make_templates_plan(TOOLS.parent / "target/bhe-init-runtime/empty/Save", forms)
        self.assertEqual(len(plan["templates"]), 17)
        self.assertTrue(all(r["enemy_cpu"] == 0 and r["player_meka"] == 113 for r in plan["templates"]))
        by_slot = {item["replay"]: item["equipment"] for item in forms}
        rows = trials()
        self.assertEqual(list(FEI), [r["weapon"] for r in rows if r["label"] == "fei"])
        self.assertEqual([138, 173], [r["weapon"] for r in rows if r["label"] == "fc"])
        for row in rows:
            gear = by_slot[row["template"]]
            self.assertIn(row["weapon"], gear)
            if row["label"] in ("fei", "restored"):
                _, _, key = row["inputs"][-1]
                self.assertEqual(row["weapon"], gear[9 + "ABC".index(key[0])])
        reset, control = [row for row in rows if row["label"] in ("reset", "control")]
        self.assertEqual(reset["inputs"][:-1], control["inputs"])
        self.assertEqual(reset["template"], control["template"])
        self.assertEqual(reset["inputs"][-1][-1], ["B", "C"])
        for follow in (row for row in rows if row["label"] == "follow"):
            self.assertEqual(by_slot[follow["template"]][11], 0)
        for slot, wrong in ((9, 138), (12, 137), (13, 152)):
            bad = copy.deepcopy(forms)
            bad[0]["equipment"][slot] = wrong
            with self.assertRaises(ValueError):
                make_templates_plan(TOOLS.parent / "target/bhe-init-runtime/empty/Save", bad)

    def test_sword_spacing_adds_only_normal_inputs_from_the_same_template(self):
        plan = sword_trials()
        template = requests()[0]
        self.assertEqual(template["equipment"][9], 37)
        self.assertEqual([x["round"] for x in plan], list(range(1, len(plan) + 1)))
        self.assertEqual({x["template"] for x in plan}, {template["replay"]})
        self.assertEqual({x["weapon"] for x in plan}, {37})
        self.assertEqual({x["inputs"][-1][1] - x["inputs"][-1][0] for x in plan}, {4, 50, 65, 125})
        for item in plan:
            self.assertEqual(item["inputs"][-1][-1], ["A"])
            self.assertLess(item["inputs"][-1][1], item["frames"])
        config = {"mode": "replay_batch", "rounds": [{"player_meka": 113, "equipment_ids": template["equipment"]}]}
        self.assertIn("observers/sou_fei.js", components(config))

    def test_full_charge_control_covers_ordinary_slots_and_separates_stagger_from_hp_loss(self):
        forms = requests(True)
        self.assertEqual(len(forms), 18)
        self.assertEqual(forms[-1]["equipment"][9:], [33, 55, 64, -1, 174])
        self.assertEqual([r["round"] for r in full_trials()], list(range(1, 71)))
        for trial in charge_trials():
            button = trial["inputs"][-1][2][0]
            self.assertEqual(trial["template"], forms[-1]["replay"])
            self.assertEqual(trial["weapon"], forms[-1]["equipment"][9 + "ABC".index(button)])
        related = [dict(weapon=s["weapon"], moves=[s["weapon"]], used=[s["weapon"]], released=[s["weapon"]],
                        ready=True, equipped=True, nativeClear=True, damage=1,
                        firstFrames=[s["inputs"][-1][0]]) for s in charge_trials()]
        strike = dict(weapon=37, initialDelta=[48, 0, 0], hold=4, reactions=[99], damage=0)
        charged = [dict(strike, hold=50, damage=1), dict(strike, hold=65, damage=2), dict(strike, hold=125, damage=3)]
        self.assertFalse(compare_charges([strike], charged, related)["swordStages"])
        strike["damage"] = 1
        self.assertTrue(all(compare_charges([strike], charged, related).values()))
        related[-1]["ready"] = False
        with self.assertRaises(ValueError):
            compare_charges([strike], charged, related)

    def test_only_the_two_native_persistent_proctors_get_special_preview_handling(self):
        plan = make_preview_plan(113, [102, 103, 121, 122, 206], track_lingering=True)
        self.assertEqual({"121": [3, 107], "122": [3, 143]}, plan["object_checks"])

    def test_only_the_exact_field_after_a_full_observation_window_counts(self):
        plan = make_preview_plan(113, [196, 198, 206, 208], track_lingering=True)
        self.assertEqual({"196": [5, 405], "198": [5, 406], "208": [4, 281]},
                         plan["object_checks"])
        tracker = PreviewEvidence(plan)
        chain = {"match": {"actor": "0x6"}, "release": {"tick": 100}}
        event = dict(actor="0x6", enemy="0x7", playerActive=-1, enemyActive=-1,
                     script=0, tama=1, objects=[[5, 405]], since=101, tick=461)
        self.assertTrue(tracker._persistent_observation(chain, 196, event))
        for bad in (dict(tick=460), dict(objects=[[5, 406]]), dict(since=99), dict(playerActive=196)):
            self.assertFalse(tracker._persistent_observation(chain, 196, dict(event, **bad)))

    def test_training_probe_is_passive_and_specific_to_the_fei_layout(self):
        rows = [{"player_meka": 113, "equipment_ids": requests()[13]["equipment"]}]
        plan = {"mode": "replay_batch", "rounds": rows}
        observer = "observers/sou_fei.js"
        self.assertIn(observer, components(plan))
        for token in ("writeU32", "writeS32", "writePointer", "writeByteArray", "Interceptor.replace"):
            self.assertNotIn(token, driver_source(observer))
        rows[0]["equipment_ids"][13] = -1
        self.assertNotIn(observer, components(plan))

    def test_a_buff_requires_the_same_object_at_the_end_and_clean_exit(self):
        spec = next(r for r in trials() if r["weapon"] == 196 and r["label"] == "fei")
        state = dict(naturalEnd=dict(tama=1, script=0, counter=480), exitState=dict(tama=0, script=0))
        samples = [dict(counter=i, objects=[[5, 405, 2]], player=dict(active=-1), tama=1) for i in [470, 475]]
        self.assertEqual(retained_field(spec, samples, state), [5, 405])
        self.assertIsNone(retained_field(dict(spec, label="follow"), samples, state))
        self.assertIsNone(retained_field(dict(spec, weapon=198), samples, state))
        self.assertIsNone(retained_field(spec, samples[:1], state))
        state["exitState"]["tama"] = 1
        self.assertIsNone(retained_field(spec, samples, state))

    def test_smoke_checks_do_not_substitute_for_activation_and_reset(self):
        rows = [dict(number=r["round"], kind=r["label"], weapon=r["weapon"], seed="same",
                     moves=[r["weapon"]], used=[r["weapon"]], released=[r["weapon"]], ready=True, equipped=True,
                     firstFrames=sorted(a for a, b, keys in r["inputs"] if keys[0] in "ABC"),
                     samples=1, initializer=None, objects=[], damage=1) for r in trials()]
        for item, obj in ((188, [5, 404]), (83, [120, 739]), (194, [120, 739]),
                          (197, [2, 237]), (201, [6, 428]), (203, [5, 304])):
            next(r for r in rows if r["weapon"] == item)["objects"] = [obj]
        for item in rows:
            if item["kind"] == "colleder":
                item.update(moves=[0, 182], used=[0, 182], released=[0, 182], damage=2)
            if item["kind"] == "follow":
                item.update(moves=[item["weapon"], 0], used=[item["weapon"], 0], released=[item["weapon"], 0], damage=2)
        solo, reset, control = [r for r in rows if r["kind"] in ("initializer", "reset", "control")]
        control["firstFrames"] = [30]
        solo["initializer"] = dict(voice=True, effect=True)
        self.assertFalse(assess(rows)["passed"])
        reset.update(moves=[0, 174, 0], used=[0, 174, 0], released=[0, 174, 0])
        self.assertTrue(assess(rows)["passed"])
        for key in ("moves", "used", "released", "ready", "equipped", "samples", "firstFrames"):
            wrong = copy.deepcopy(rows)
            wrong[7][key] = [] if isinstance(wrong[7][key], list) else False
            self.assertFalse(assess(wrong)["passed"], key)
        for weapon in (37, 177, 188, 83, 189, 192, 194, 201, 203):
            wrong = copy.deepcopy(rows)
            next(r for r in wrong if r["weapon"] == weapon)["damage"] = 0
            self.assertFalse(assess(wrong)["passed"])
        # A tap may only stagger. Only a verified attack with a positive HP loss can make up for it.
        rows[0]["damage"] = 0
        extras = [dict(rows[0], kind="sword", firstFrames=[s["inputs"][-1][0]],
                       initialDelta=[100, 0, 0], nativeClear=True) for s in sword_trials()]
        self.assertFalse(assess(rows, extras)["passed"])
        extras[1]["damage"] = 1
        self.assertTrue(assess(rows, extras)["passed"])
        extras[1]["seed"] = "other"
        with self.assertRaises(ValueError):
            assess(rows, extras)
        control["seed"] = "different"
        with self.assertRaises(ValueError):
            assess(rows)

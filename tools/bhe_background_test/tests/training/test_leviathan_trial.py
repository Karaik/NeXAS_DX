"""Offline Leviathan training contracts. All replay fixtures live under target."""
from copy import deepcopy
import json
from pathlib import Path
import struct
import subprocess
import sys
import tempfile
import unittest
import zlib

TOOLS = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(TOOLS))
from bhe_background_test import leviathan_trial as trial
from bhe_replay_input_fixture import HEADER, parse_replay


def sample(frame, phase, caster, victim, hp=3600):
    return dict(type="background_combat_sample", roundId=6, counter=frame,
                player=dict(xRaw=caster, yRaw=200, active=12, skill=24, meka=122, entry=phase, fcRaw=10000),
                target=dict(xRaw=victim, yRaw=200, meka=104, hp=hp))


def native_round():
    spec = trial.trials()[5]
    job = dict(round_id=6, replay_slot=6, player_meka=122, enemy_meka=104, enemy_cpu=0, frames=600,
               equipment_ids=trial.requests()[2]["equipment"], replay_sha256="file",
               input_sha256="input", seed_sha256="seed")
    observer = dict(inputSha256="input", seedSha256="seed", replaySha256="file", eventCount=4,
                    epoch=dict(player="player"), valid=True, inputFrames=600)
    row = dict(observer=observer, roundId=6, replaySlot=6, lifecycleExited=True, naturallyClosed=True,
               initialState=sample(0, 0, 0, 100), exitState=dict(trainingReady=True, flagsExited=True))
    events = [
        dict(type="combat_replay_input", roundId=6, roundEventSeq=1, frame=62, edge=0x300, held=0x300),
        dict(type="gameplay_start", roundId=6, roundEventSeq=2, previewMode=0,
             meka=122, actor="player", weapon=12, lastReplayFrame=62, fcRaw=20000),
        dict(type="combat_use", roundId=6, roundEventSeq=3, role="player",
             meka=122, actor="player", active=12, lastReplayFrame=62),
        sample(73, 3, 0, 220), sample(80, 3, 12, 164), sample(85, 3, 20, 140),
        dict(type="combat_damage", roundId=6, roundEventSeq=4, role="enemy", actor="target",
             meka=104, lastReplayFrame=86, damage=36000, hpAfter=-32400),
        sample(87, 5, 24, 132, 0)]
    return spec, job, row, events


def block(raw):
    packed = zlib.compress(raw)
    return struct.pack("<II", len(raw), len(packed)) + packed


class TrialTests(unittest.TestCase):
    def test_only_ordinary_input_changes_and_the_same_world_template_is_reused(self):
        temp = trial.session.PROJECT_ROOT / "target/bhe-tmp"
        temp.mkdir(exist_ok=True, parents=True)
        with tempfile.TemporaryDirectory(dir=temp) as folder:
            case = Path(folder)
            save = case / trial.SAVE
            save.mkdir(parents=True)
            plan = trial.make_templates_plan(save, trial.requests())
            self.assertEqual(len(plan["templates"]), 5)
            native, readbacks = {}, []
            for job in plan["templates"]:
                slot = job["replay_slot"]
                path = save / ("Replay%03d.dat" % slot)
                seed = bytearray(2732)
                struct.pack_into("<3I", seed, 4, job["player_meka"], 104, 68)
                struct.pack_into("<14i", seed, 1260, *job["equipment_ids"])
                data = HEADER + block(bytes(1112)) + block(seed) + block(bytes(32 * 8))
                path.write_bytes(data)
                native[slot] = parse_replay(data)
                readbacks.append(trial.validate_template(path, job))
            trial.session.write_json(case / "background-plan.json", plan)
            state = dict(status="exited", background_complete=True, background_plan=plan, template_readbacks=readbacks)
            trial.session.write_json(case / "state.json", state)
            destination = case / "trial"
            batch = trial.prepare_rounds(destination, case)
            self.assertEqual(len(batch["rounds"]), 13)
            for spec, job, path in zip(trial.trials(), batch["rounds"], trial.replay_paths(destination), strict=True):
                replay = parse_replay(path.read_bytes())
                self.assertEqual(native[spec["template"]].blocks[:2], replay.blocks[:2])
                self.assertEqual((spec["actor"], spec["weapon"]), (job["player_meka"], job["equipment_ids"][12]))
                self.assertEqual((0x300, 0x300), struct.unpack_from("<II", replay.blocks[2].decoded, spec["fire"] * 8))
                self.assertEqual(0, job["enemy_cpu"])
            state["template_readbacks"][0]["enemy_cpu"] = 3
            trial.session.write_json(case / "state.json", state)
            with self.assertRaises(ValueError):
                trial.read_templates(case)

    def test_long_beams_keep_the_same_inputs_and_do_not_repeat_unrelated_moves(self):
        normal = trial.trials()
        long_beams = trial.trials(True)
        self.assertEqual([(121, 12), (122, 13)], [(r['actor'], r['weapon']) for r in long_beams])
        for item, initial in zip(long_beams, (normal[0], normal[9]), strict=True):
            self.assertEqual(item['inputs'], initial['inputs'])
            self.assertEqual(item['template'], initial['template'])
            self.assertEqual(1800, item['frames'])
            self.assertEqual(600, initial['frames'])

    def test_batch_reads_only_a_live_target_or_corroborated_ko(self):
        src = (Path(__file__).resolve().parents[2] / 'driver/core/native.js').read_text(encoding="utf-8")
        helpers = src[src.index("function bgActorResult("):src.index("function bgBatchInitialized(")]
        probe = r"""
const assert = require("node:assert/strict");
const player=0x10000, target=0x20000, manager=0x30000, unit=0x40000, playerUnit=0x50000;
const memory=new Map([[0x86CF88,player],[0x86CE14,manager],[manager+0x144,target],
  [target+0x158,unit],[player+0x158,playerUnit],[playerUnit+0x2C,122],[unit+0x2C,104],
  [0x870CA0,480],[target+0x161C,3600]]);
const backgroundPlan={collect_all:true};
let gone=false;
function bgU32(n) {
  if(gone&&n>=target&&n<target+0x1940) throw Error('Read after exit');
  return memory.get(n)??0;
}
function bgGlobal(n) {
  return {n,isNull:()=>n===0,add:k=>bgGlobal(n+k),equals:p=>n===p.n,
    toString:()=>'0x'+n.toString(16),readU32:()=>bgU32(n),readS32:()=>bgU32(n)|0,
    readPointer:()=>bgPointer(n)};
}
function bgPointer(n) { return bgGlobal(bgU32(n)); }
const round={player_meka:122,enemy_cpu:0,round_id:3,enemy_meka:104,frames:600};
bgBindBatchVictim(round);
assert.equal(bgCombatSnapshot(true).target.hp,3600);
function leave(){gone=true;memory.set(manager+0x144,0);}
function restore(){gone=false;memory.set(manager+0x144,target);}
const ko={type:"combat_damage",role:"enemy",actor:"0x20000",meka:104,roundId:3,roundEventSeq:38,
          tick:1731,replayReadTick:1731,lastReplayFrame:159,lastReplayConsumer:"0x86f700",hp:-164,damage:210};
for(const invalid of [{meka:19},{roundId:2},{actor:"other"},{hp:10},{replayReadTick:0},{lastReplayFrame:600}]) {
  bheSingleReplayEnemyHp({...ko,...invalid});
  leave();assert.throws(()=>bgCombatSnapshot(true),/unavailable/);restore();
}
bheSingleReplayEnemyHp(ko);
bgCombatSnapshot(true); // any live recovery supersedes the earlier damage
leave();assert.throws(()=>bgCombatSnapshot(true),/unavailable/);restore();
bheSingleReplayEnemyHp(ko);
leave();
assert.equal(bgCombatSnapshot(true).targetKoObservation.frame,159);
assert.equal(bgCombatSnapshot(true).target,null);
assert.throws(()=>bgCombatSnapshot(),/unavailable/);
restore();assert.throws(()=>bgCombatSnapshot(true),/changed/);
bgBindBatchVictim({...round,enemy_cpu:1});
assert.equal(globalThis.bheSingleReplayEnemyHp,undefined);
"""
        run = subprocess.run(["node", "-"], input=helpers + probe, text=True, capture_output=True, timeout=15)
        self.assertEqual(0, run.returncode, run.stderr)

    def test_removal_requires_a_matching_enemy_knockout_and_is_not_an_idle_target(self):
        spec, job, row, events = native_round()
        ko = dict(actor='target', meka=104, frame=86, hp=-32400, seq=4)
        end = dict(counter=600, target=None, targetPresent=False, targetKoObservation=ko,
                   player=dict(active=-1, control=0), tama=0, script=0)
        row.update(naturalEnd=end, naturallyClosed=False)
        answer = trial.round_result(spec, job, row, events)
        self.assertTrue(answer['pullKO'])
        self.assertFalse(answer['naturallyClosed'])
        self.assertEqual(86, answer['firstKO'])
        self.assertEqual(600, answer['targetRemovedAtSample'])
        self.assertFalse(trial.session._collected_combat_closed(end, death=ko))
        with self.assertRaises(ValueError):
            trial.session._collected_combat_closed(end)
        for key in ('actor', 'frame', 'meka', 'seq', 'hp'):
            changed = dict(ko, **{key: 1})
            with self.subTest(key=key), self.assertRaises(ValueError):
                trial.round_result(spec, job, dict(row, naturalEnd=dict(end, targetKoObservation=changed)), events)
            with self.assertRaises(ValueError):
                trial.session._collected_combat_closed(end, death=changed)

    def test_movement_and_real_hp_subtraction_are_both_required(self):
        spec, job, row, events = native_round()
        result = trial.round_result(spec, job, row, events)
        self.assertTrue(result["hit"] and result["pullKO"])
        self.assertEqual(88, result["victimTravelInward"])
        self.assertFalse(result["closeKO"] or result["farSafe"])
        events[-2]["hpAfter"] = 1
        self.assertFalse(trial.round_result(spec, job, row, events)["pullKO"])
        events[-2]["hpAfter"] = 3600
        self.assertFalse(trial.round_result(spec, job, row, events)["hit"])

    def test_caster_approach_is_not_evidence_of_a_pull(self):
        samples = [sample(72, 3, 0, 200), sample(85, 3, 80, 200), sample(88, 5, 90, 200, 0)]
        result = trial.world_contact(samples, [dict(hpAfter=0, lastReplayFrame=87)], 3600)
        self.assertFalse(result["pullKO"])
        self.assertEqual(0, result["victimTravelInward"])

    def test_far_miss_requires_escape_branch_and_intact_hp(self):
        samples = [sample(72, 3, 0, 600), sample(120, 4, 70, 600)]
        self.assertTrue(trial.world_contact(samples, [], 3600)["farSafe"])
        self.assertFalse(trial.world_contact(samples[:1], [], 3600)["farSafe"])
        self.assertFalse(trial.world_contact(samples, [dict(hpAfter=3000, lastReplayFrame=74)], 3600)["farSafe"])
        samples[-1]["target"]["hp"] = 3000
        self.assertFalse(trial.world_contact(samples, [], 3600)["farSafe"])

    def test_wrong_ability_untrusted_event_order_or_early_damage_gets_no_credit(self):
        spec, job, row, events = native_round()
        for index, key, value in ((1, "weapon", 13), (2, "active", 7), (-2, "lastReplayFrame", 58)):
            changed = deepcopy(events)
            changed[index][key] = value
            self.assertFalse(trial.round_result(spec, job, row, changed)["hit"])
        with self.assertRaisesRegex(ValueError, "missing or mixed"):
            trial.round_result(spec, job, row, events[1:])
        job["input_sha256"] = "modified"
        with self.assertRaisesRegex(ValueError, "identity"):
            trial.round_result(spec, job, row, events)

    def test_all_five_fc_hits_and_three_world_ranges_are_required(self):
        rows = [dict(**spec, activated=True, hit=True) for spec in trial.trials()]
        self.assertFalse(trial.assess(rows)["passed"])
        rows[4]["closeKO"] = True
        rows[5]["pullKO"] = True
        rows[8].update(farSafe=True, hit=False)
        self.assertTrue(trial.assess(rows)["passed"])
        for r in rows[:2]:
            r["hit"] = False
        result = trial.assess(rows)
        self.assertEqual([[121, 12]], result["missingHits"])
        self.assertFalse(result["passed"])


if __name__ == "__main__":
    unittest.main()

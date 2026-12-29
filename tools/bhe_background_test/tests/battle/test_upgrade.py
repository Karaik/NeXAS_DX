"""Only simulated purchases, in-memory receipts and existing read-only samples."""
import copy
import json
from pathlib import Path
import subprocess
import sys
import unittest

TOOLS = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(TOOLS))
from bhe_background_test import controller, stage, upgrade


def snapshot(flags, coins, spent):
    return dict(live=[38, *flags], saved=[38, *flags], coins=coins, spent=spent,
                force=0, forceSpent=271, overKiller=42)


def receipts():
    events = []
    flags = [26] * 4
    coins = 4000
    before = snapshot(flags, coins, 100)
    events.append(dict(type='upgrade_open', before=before, prices=list(upgrade.PRICES)))
    for i, price in enumerate(upgrade.PRICES):
        flags[i] = 38
        coins -= price
        after = snapshot(flags, coins, 4100 - coins)
        events.append(dict(type='upgrade_change', id=307+i, before=before, after=after,
                           kind='buy', confirmed=True, payment=-price))
        before = after
    events.append(dict(type='upgrade_close', after=after))
    events.append(dict(type='upgrade_combat', after=after, hpMax=4000, boosterMax=6, player=0, outerMode=4))
    return events


class UpgradeTest(unittest.TestCase):
    def plan(self, mode='all'):
        return upgrade.load_plan(stage.DEFAULT_SPEC, 1, 0, mode, 120)

    def test_strict_stage_plan_keeps_purchase_and_replay_separate(self):
        plan = self.plan()
        self.assertEqual(upgrade.checked_plan(plan), plan)
        self.assertEqual(plan['stages'][0]['row'], 100)
        self.assertEqual(plan['upgradeMask'], 15)
        for change in (dict(mute=False), dict(upgrades=False), dict(upgradeMask=1), dict(upgradeMode='unknown'),
                       dict(replay_slot=1), dict(quickExit='on'), dict(survival=True), dict(frames=0)):
            with self.assertRaises(ValueError):
                upgrade.checked_plan({**plan, **change})
        with self.assertRaises(ValueError):
            controller.script_for_case(Path('unopened.exe'), Path('replay.dat'), plan)

    def test_only_the_requested_native_actions_and_no_writes(self):
        js = (Path(__file__).resolve().parents[2] / 'driver/battle/upgrade.js').read_text(encoding='utf-8')
        node = """
const assert=require('node:assert/strict');
assert.equal(upgradeMask([38,38,38,38,38]),15);
assert.equal(upgradeMask([38,38,42,38,42]),5);
assert.equal(upgradeMask([42,26,26,26,26]),0);
assert.throws(()=>upgradeMask([38,32,32,32,32]));
assert.deepEqual(upgradeNext([38,26,26,26,26],15,499),{id:307,kind:'deny'});
assert.deepEqual(upgradeNext([38,26,26,26,26],15,500),{id:307,kind:'buy'});
assert.deepEqual(upgradeNext([38,38,38,38,38],5,0),{id:308,kind:'toggle'});
assert.equal(upgradeNext([38,42,42,42,42],0,0),null);
assert.equal(upgradeNext([38,38,38,38,38],15,0),null);
"""
        run = subprocess.run(['node', '-'], input=js + node, capture_output=True, text=True, timeout=10)
        self.assertEqual(run.returncode, 0, run.stderr)
        self.assertNotIn('.writeU32(', js)
        self.assertNotIn('.writeS32(', js)
        self.assertNotIn('.writePointer(', js)
        executable = stage.GAME / 'BaldrSky.exe'
        if executable.is_file():
            source = controller.script_for_case(executable, None, self.plan())
            self.assertIn('function bgUpgradeUi(', source)
            self.assertNotIn('function survivalRow(', source)
            parsed = subprocess.run(['node', '--check', '-'], input=source, capture_output=True, text=True, timeout=10)
            self.assertEqual(parsed.returncode, 0, parsed.stderr)

    def test_cost_requires_confirmation_wallet_stat_and_combat_evidence(self):
        real = receipts()
        self.assertEqual(upgrade.validate(self.plan(), real)['debit'], 3000)
        for index in range(len(real)):
            with self.assertRaises(ValueError):
                upgrade.validate(self.plan(), real[:index]+real[index+1:])
        for index, field, value in ((1,'payment',0), (1,'confirmed',False), (3,'id',306),
                                    (6,'hpMax',3000), (6,'boosterMax',5), (6,'outerMode',3)):
            changed = copy.deepcopy(real)
            changed[index][field] = value
            with self.subTest(field=field), self.assertRaises(ValueError):
                upgrade.validate(self.plan(), changed)
        for field in ('coins', 'spent', 'force', 'forceSpent', 'overKiller'):
            changed = copy.deepcopy(real)
            changed[2]['after'][field] += 1
            with self.assertRaises(ValueError):
                upgrade.validate(self.plan(), changed)

    def test_insufficient_credit_requires_a_real_decline_and_an_unchanged_wallet(self):
        before = snapshot([26]*4, 499, 10)
        events = [dict(type='upgrade_open', before=before, prices=list(upgrade.PRICES)),
                  dict(type='upgrade_denied', id=307, before=before, after=before, message=True)]
        self.assertTrue(upgrade.validate(self.plan(), events)['denied'])
        for field, value in [('after',snapshot([38,26,26,26],0,509)),('message',False)]:
            with self.assertRaises(ValueError):
                upgrade.validate(self.plan(), [events[0],dict(events[1], **{field:value})])

    def test_restart_and_unpaid_switches(self):
        for mode, flags, hp, boost in [('readback',[38]*4,4000,6), ('half',[38,42,38,42],3000,5),
                                       ('off',[42]*4,2000,4)]:
            current = snapshot(flags, 400, 888)
            events = [dict(type='upgrade_open',before=current,prices=list(upgrade.PRICES)),
                      dict(type='upgrade_close',after=current),
                      dict(type='upgrade_combat',after=current,hpMax=hp,boosterMax=boost,player=0,outerMode=4)]
            self.assertEqual(upgrade.validate(self.plan(mode), events)['debit'], 0)
        with self.assertRaises(ValueError):
            upgrade.validate(self.plan('readback'), receipts())


if __name__ == '__main__':
    unittest.main()

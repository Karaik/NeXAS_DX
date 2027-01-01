"""Input validation and negative controls for isolated high-weapon trials."""
import struct
import unittest
from unittest.mock import patch

from bhe_background_test.driver.bundle import components
from bhe_background_test.driver import driver_source
from bhe_background_test.plans.replays import make_batch_plan
from bhe_background_test.plans.training import make_templates_plan
from bhe_background_test.plans.true_strikes import GEAR, requests, trials
from bhe_background_test.reports.strike_hell import check
from bhe_background_test.reports.true_strikes import in_front
from bhe_runtime_session import PROJECT_ROOT


class TrueStrikesPlanTest(unittest.TestCase):
    def test_ui_order_and_independent_opponents(self):
        forms = requests()
        plan = make_templates_plan(PROJECT_ROOT/'target/bhe-init-runtime/empty/Save', forms)
        self.assertEqual(len(plan['templates']), 6)
        self.assertIn('preview/opponent.js', components(plan))
        for item, request in zip(plan['templates'], forms, strict=True):
            self.assertEqual(item['training_opponent'], request['training_opponent'])
            self.assertEqual(item['equipment_ids'], request['equipment'])
        by_slot = {item['replay_slot']: item for item in plan['templates']}
        for row in trials():
            form = by_slot[row['template']]
            self.assertEqual(row['player'], form['player_meka'])
            self.assertEqual(form['enemy_cpu'], 3 if row['kind'] == 'counter' else 0)
            self.assertEqual(row['weapon'], form['equipment_ids'][9+'ABC'.index(row['inputs'][-1][-1][0])])
        for token in ('writeU32', 'writeS32', 'writePointer', 'Interceptor.replace'):
            self.assertNotIn(token, driver_source('observers/true_strikes.js'))

    def test_other_batches_never_admit_a_moving_enemy_or_an_unrelated_gear_set(self):
        files = [PROJECT_ROOT/'target/bhe-tmp'/f'Replay{i:03d}.dat' for i in (1, 2)]
        seed = bytearray(2732)
        struct.pack_into('<I', seed, 24, 3)
        struct.pack_into('<14i', seed, 1260, *([-1]*9 + list(GEAR[113]) + [-1, -1]))

        def parse(path):
            return dict(player_meka=113, enemy_meka=104, replay_slot=int(path.stem[6:]), frames=300), bytes(seed)

        with patch('bhe_background_test.plans.replays._read_replay_plan', side_effect=parse):
            with self.assertRaises(ValueError):
                make_batch_plan(files, collect_all=True)
            plan = make_batch_plan(files, collect_all=True, strike_trials=True)
            self.assertIn('observers/true_strikes.js', components(plan))
            struct.pack_into('<i', seed, 1260 + 4*9, 0)
            with self.assertRaises(ValueError):
                make_batch_plan(files, collect_all=True, strike_trials=True)

    def test_one_victim_one_tick_and_ordinary_hits_cannot_substitute_for_air_chain(self):
        attacker = dict(actor='0x1', meka=113, weapon=211, phase=2, frame=14, x=300, y=300, z=80, direction=0)
        victim = dict(actor='0x2', x=348, y=300, z=80, hp=1000, control=60, armor=[0, 0, 0])
        event = dict(counter=51, player=attacker, role='attack', before=dict(victim, z=140, hp=1100),
                     after=victim, mark=-0x4e59, start=-30, mid=-30)
        self.assertTrue(in_front(event))
        at_limit = dict(event, before=dict(victim, x=1020, hp=1100))
        timed = dict(at_limit, player=dict(attacker, phase=5), mark=-0x4e5a, start=-45, mid=-45)
        for hit, expected in ((at_limit, 0), (timed, 1),
                              (dict(timed, before=dict(timed["before"], z=81)), 0),
                              (dict(timed, mid=-30), 0), (dict(timed, mark=-0x4e59), 0)):
            self.assertEqual(check(113, 'air', [], [hit])['verified'], expected)
        self.assertFalse(in_front(dict(event, after=dict(victim, x=252))))
        samples = [dict(counter=i, player=dict(attacker, frame=i-37), victims=[victim]) for i in range(52, 62)]
        self.assertFalse(check(113, 'ground', samples, [event, event])['passed'])
        second = dict(event, before=dict(event['before'], actor='0x3'), after=dict(victim, actor='0x3'))
        self.assertFalse(check(113, 'ground', samples, [event, second])['passed'])
        self.assertFalse(check(113, 'air', samples, [event])['passed'])
        follow = dict(event, player=dict(attacker, weapon=0), counter=66, mark=100)
        samples += [dict(counter=i, player=follow['player'], victims=[victim]) for i in range(62, 66)]
        self.assertTrue(check(113, 'air', samples, [event, follow])['passed'])
        second_hit = dict(second, player=follow['player'], counter=66, mark=100)
        multiple = [dict(e, victims=[victim, second['after']]) for e in samples]
        self.assertTrue(check(113, 'ground', multiple, [event, second, follow, second_hit])['passed'])
        multiple[3]['victims'] = [victim, dict(second['after'], control=0)]
        self.assertFalse(check(113, 'ground', multiple, [event, second, follow, second_hit])['passed'])
        frozen = [dict(e, player=attacker) for e in samples]
        self.assertFalse(check(113, 'air', frozen, [event, follow])['passed'])
        self.assertFalse(check(113, 'air', samples[1:], [event, follow])['passed'])
        self.assertFalse(check(113, 'air', samples, [second, follow])['passed'])

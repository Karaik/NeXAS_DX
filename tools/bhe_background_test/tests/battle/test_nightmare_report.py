"""Synthetic fixtures only. No native session is created and no report is saved."""
from copy import deepcopy
from pathlib import Path
import struct
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[3]))
from bhe_background_test import nightmare_report as report


class NightmareReportTest(unittest.TestCase):
    def setUp(self):
        plan = report.load_plan(report.PROJECT, [150], 0, [0], 100)
        self.item = plan['stages'][0]
        self.spec = report.read(report.PROJECT)['stages'][149]
        self.music = [('empty', '', 0, 0)] * 125
        self.music[self.spec['bgm']] = ('STAGE', 'test', 123, 100)
        initial = [dict(slot=0, meka=0, actor='p', hp=2000, team=1)]
        actions = []
        for slot, e in enumerate(self.spec['opening'], 1):
            initial.append(dict(slot=slot, meka=e['mekaId'], actor=str(slot), hp=e['health'] * 10, team=2))
            actions.append(dict(slot=slot, actor=str(slot), meka=e['mekaId'], cpuTicks=100, profile=2,
                                attackChoices=1, starts=1, firstStart=241))
        self.result = dict(
            slot=150, row=249, rank=101, map=self.spec['mapId'], reason='returned_to_menu',
            menu=dict(row=249, count=256, title=self.spec['title'], rank=101, map=self.spec['mapId']),
            playerMeka=0, player='p', playerHp=0, initial=initial, activity=actions, enemyStarts=4,
            loads=[dict(entry=e, loaded=True, script='HellEX150.bin') for e in (1000, 1002)],
            firstCounter=181, lastCounter=615, endCounter=640, firstDamageCounter=270,
            playerDeathCounter=581, playerExitCounter=611, adjustedPositions=[],
            allOpeningCpuActive=True, selectedProfiles={}, reinforcements=[], observedHp={421: 1200},
            reserves=[dict(slot=100+i, meka=w['enemies'][0]['mekaId']) for i,w in enumerate(self.spec['waves'])],
            queue=[dict(slot=i, remaining=3, delay=0, accepted=True) for i in range(100, 104)],
            nightmareWaves=dict(violations=[], peakActive=4, peakCounted=4, frames=434, queueTicks=300, refills=[]),
            radar=dict(visible=True), music=dict(cue=self.spec['bgm'], playerCue=self.spec['bgm'],
                                                 length=125, file='STAGE', stream=True, loop=123))

    def test_icon_coverage_rejects_any_non_icon_byte_or_unexpected_preimage(self):
        # This is a historical icon-only equivalence contract. A runtime with new
        # camera or weapon instructions must never count as that old build.
        import hashlib
        from bhe_runtime_observer import PAGED_NEKO_EXE_SHA256
        root = report.ROOT / 'target'
        choices = [root / 'bhe-user-playable/game/BaldrSky.exe']
        choices.extend((root / 'bfe-second-tmp/named-delivery').glob('*/rollback/game/BaldrSky.exe'))
        receipt = root / 'bfe-neko-builds/latest.json'
        if receipt.is_file():
            choices.append(Path(report.read(receipt)['exe']))
        game = next((p.read_bytes() for p in choices if p.is_file()
                     and hashlib.sha256(p.read_bytes()).hexdigest() == PAGED_NEKO_EXE_SHA256), None)
        if game is None:
            self.skipTest("Requires the historical icon-only NIGHTMARE build")
        original = (report.ROOT / "src/main/resources/bsdx_game/BaldrSky.exe").read_bytes()
        pair = report.icon_builds(game, original)
        self.assertEqual(len(pair), 2)
        for offset in (0x220, 0x56ffc, 0x471480, 0x4714b0, 0x472600, 0x492660):
            with self.subTest(offset=offset):
                bad = bytearray(game)
                bad[offset] ^= 0x10
                with self.assertRaises(ValueError):
                    report.icon_builds(bytes(bad), original)
        with self.assertRaises(ValueError):
            report.icon_builds(game, game)

    def test_saved_history_keeps_loadouts_and_counts_the_very_last_battle(self):
        c = report.config
        head = c.STATS + 5 * 127 * 168
        def data(count):
            base = head + 4 + 5 * count * 80
            buf = bytearray(base + 127 * c.RECORD + 4)
            for pos, value in [(0, 0x4CEC), (c.STAT_LENGTH, 127 * 168), (head, count * 80)]:
                struct.pack_into('<I', buf, pos, value)
            for i in range(127):
                struct.pack_into('<I', buf, base + i * c.RECORD + 0x1080, 512)
            return base, buf
        _, old = data(372)
        base, new = data(514)
        last = base + 0x1084 + 2 * 511
        visit = head + 4 + (3 * 514 + 513) * 80 + 8
        new[last] = 1
        new[visit] = 1
        proof = report.check_history(old, new, [256], [513])
        self.assertEqual((372, 514, 2667), (proof['previousMaps'], proof['savedMaps'], proof['gearRows']))
        for pos in (visit, last, last - 512, base + 126 * c.RECORD + c.PRESETS[-1], head):
            bad = bytearray(new)
            bad[pos] ^= 1
            with self.subTest(pos=pos), self.assertRaises(ValueError):
                report.check_history(old, bad, [256], [513])

    def test_loss_before_and_after_death_and_no_synthetic_arrivals(self):
        row = dict(zip(report.COLUMNS, report.check_fight(self.spec, self.item, self.result, self.music, []), strict=True))
        self.assertEqual((row['stage'], row['survival'], row['exitDelay']), (250, 400, 30))
        self.assertEqual((row['lossAt240'], row['lossAt600']), (800, 2000))
        self.assertEqual((row['firstAttack'], row['firstDamage']), (60, 89))
        self.assertEqual((row['refills'], row['radar'], row['stream']), (0, True, True))

    def test_kiyoka_duel_requires_the_ps2_profile_and_no_additional_enemies(self):
        spec = report.read(report.PROJECT)['stages'][116]
        plan = report.load_plan(report.PROJECT, [117], 0, [0], 100)['stages'][0]
        self.music[120] = ('NXBF22', 'test', 123, 100)
        data = deepcopy(self.result)
        data.update(slot=117, row=216, map=511, radar=dict(visible=False), reserves=[], queue=[])
        data['menu'].update(row=216, map=511, title=spec['title'])
        data['music'].update(cue=120, playerCue=120, file='NXBF22')
        for load in data['loads']:
            load['script'] = 'HellEX117.bin'
        data['initial'] = data['initial'][:2]
        data['initial'][1].update(meka=124, hp=7000)
        data['activity'] = data['activity'][:1]
        data['activity'][0].update(meka=124, profile=3)
        data['nightmareWaves'].update(peakActive=1, peakCounted=1, queueTicks=0)
        report.check_fight(spec, plan, data, self.music, [])
        data['activity'][0]['profile'] = 2
        with self.assertRaisesRegex(ValueError, 'PS2'):
            report.check_fight(spec, plan, data, self.music, [])

    def test_v3_finale_uses_two_default_profiles_and_keeps_the_ps2_stand_in(self):
        spec = report.read(report.PROJECT)['stages'][134]
        plan = report.load_plan(report.PROJECT, [135], 0, [0], 100)['stages'][0]
        self.music[115] = ('NXBFHELL', 'test', 123, 100)
        data = deepcopy(self.result)
        data.update(slot=135, row=234, map=509, radar=dict(visible=False), reserves=[], queue=[], enemyStarts=3)
        data['menu'].update(row=234, map=509, title=spec['title'])
        data['music'].update(cue=115, playerCue=115, file='NXBFHELL')
        for load in data['loads']:
            load['script'] = 'HellEX135.bin'
        data['initial'] = data['initial'][:4]
        data['activity'] = data['activity'][:3]
        data['nightmareWaves'].update(peakActive=3, peakCounted=3, queueTicks=0)
        for i, (actor, hp, cpu) in enumerate(((122, 7200, 0), (114, 6500, 0), (125, 5200, 3))):
            data['initial'][i + 1].update(meka=actor, hp=hp)
            data['activity'][i].update(meka=actor, profile=cpu)
        report.check_fight(spec, plan, data, self.music, [])
        for i, wrong in enumerate((3, 3, 0)):
            bad = deepcopy(data)
            bad['activity'][i]['profile'] = wrong
            with self.assertRaisesRegex(ValueError, 'PS2'):
                report.check_fight(spec, plan, bad, self.music, [])

    def test_stock_decoy_is_not_a_reserve_and_cannot_bypass_the_last_56_cap(self):
        data, plan = deepcopy(self.result), deepcopy(self.item)
        plan['opening'][0]['mekaId'] = 19
        data['activity'][0].update(meka=19, weapons=[8, 15])
        data['initial'][1]['meka'] = 19
        data['reinforcements'] = [dict(slot=10000, meka=20, team=2, counter=500)]
        with self.assertRaisesRegex(ValueError, 'Unexpected reinforcement'):
            report.summarize_result(plan, data)
        data['menu']['row'] = data['row'] = plan['row'] = 193
        summary = report.summarize_result(plan, data)
        self.assertEqual([[10000, 20, 500]], summary['summons'])
        self.assertEqual([], summary['arrived'])
        data['activity'][0]['weapons'] = [8]
        with self.assertRaisesRegex(ValueError, 'Unexpected reinforcement'):
            report.summarize_result(plan, data)

    def test_rejects_bad_timings_media_or_reserves_and_active_input(self):
        for path, value in [(('waveTrial',), {'attempts': 5}), (('playerHp',), 1),
                            (('activity', 0, 'firstStart'), 240), (('beforeControl',), [{}]),
                            (('music', 'stream'), False), (('music', 'cue'), 0),
                            (('nightmareWaves', 'peakActive'), 5), (('nightmareWaves', 'violations'), [{}]),
                            (('queue', 0, 'delay'), 1), (('reserves', 2, 'meka'), self.result['reserves'][2]['meka'] + 1),
                            (('initial', 2, 'hp'), self.result['initial'][2]['hp'] - 1), (('observedHp',), {})]:
            bad = deepcopy(self.result)
            obj = bad
            for key in path[:-1]:
                obj = obj[key]
            obj[path[-1]] = value
            with self.subTest(path=path), self.assertRaises(ValueError):
                report.check_fight(self.spec, self.item, bad, self.music, [])
        with self.assertRaises(ValueError):
            report.check_fight(self.spec, self.item, self.result, self.music,
                               [dict(counter=240, victim={'team': 1}, damage=1)])


if __name__ == '__main__':
    unittest.main()

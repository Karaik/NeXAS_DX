"""Offline contracts for the managed initializer observations."""
from pathlib import Path
import struct
import sys
import unittest
import zlib

sys.path.insert(0, str(Path(__file__).resolve().parents[3]))
from bhe_background_test import INITIALIZER_VOICES
from bhe_background_test.initializer import ACTORS, GAME, encode_round, overlays, requests, scenarios
from bhe_background_test.reports.initializer import RADIAL, activation, paired_reset, valid, verify_controls
from bhe_replay_input_fixture import HEADER, parse_replay


class InitializerFixtureTest(unittest.TestCase):
    def test_overlays_use_one_cumulative_pack_and_reject_parked_variants(self):
        names = ['Config.pac', '01ModBhe.pac', '02ModBhe.pac', '03ModBfe.pac', '05ModBfe.pac']
        self.assertEqual(overlays(None), [GAME / name for name in names])
        candidate = GAME.parent.parent / 'candidate' / '05ModBfe.pac'
        self.assertEqual(overlays(candidate), [GAME / name for name in names[:-1]] + [candidate])
        for bad in (GAME / '04ModBfe.pac', GAME.parent / '05ModBfe.pac',
                    candidate.parent / 'alternate' / '05ModBfe.pac'):
            with self.assertRaises(ValueError):
                overlays(bad)

    def test_equipment_and_input_pairs(self):
        templates = requests(ACTORS)
        self.assertEqual(len(templates), 24)
        self.assertEqual([x['replay'] for x in templates], list(range(41, 65)))
        self.assertEqual(requests([113])[0]['equipment'], [-1] * 9 + [0, 1, 2, -1, 152])
        self.assertEqual(len(scenarios(ACTORS)), 78)
        self.assertEqual(len(scenarios(INITIALIZER_VOICES, solo=True)), 9)
        for actor, (arm, _, _) in INITIALIZER_VOICES.items():
            self.assertEqual(requests([actor])[0]['equipment'], [-1] * 9 + [0, 1, 2, -1, arm])
            rows = scenarios([actor])
            self.assertEqual(rows[0]['inputs'], [[30, 34, ['B', 'C']]])
            for key, positive, negative in zip('ABC', rows[1::2], rows[2::2], strict=True):
                self.assertEqual(positive['inputs'][:-1], negative['inputs'])
                self.assertEqual(positive['inputs'][-1][2], ['B', 'C'])
                self.assertEqual([x[2] for x in negative['inputs']], [['right'], [key], [key]])
        for actors in ([102], [104, 104], []):
            with self.assertRaises(ValueError):
                requests(actors)

    def test_input_replacement_preserves_native_seed(self):
        def block(data):
            packed = zlib.compress(data)
            return struct.pack('<II', len(data), len(packed)) + packed

        seed = bytearray(2732)
        struct.pack_into('<4I', seed, 0, 0, 104, 0, 68)
        struct.pack_into('<14i', seed, 1260, *requests([104])[0]['equipment'])
        original = HEADER + block(bytes(1112)) + block(seed) + block(bytes(30 * 8))
        replay = parse_replay(encode_round(original, scenarios([104])[0]['inputs']))
        self.assertEqual(parse_replay(original).blocks[:2], replay.blocks[:2])
        self.assertEqual(replay.frames, 600)
        self.assertTrue(any(replay.blocks[2].decoded))


class InitializerEvidenceTest(unittest.TestCase):
    def setUp(self):
        actor = dict(actor='0x20', meka=104, group=111, active=18, skill=31)
        self.start = dict(actor, tick=100, weapon=18, skill=0)
        clip = dict(actor=actor, association='actor', group=31, voiceNo=15, playSeq=3,
                    fileName='Tsukuyomi_a0116', tick=104, sample='0x40')
        work = dict(actor='0x20', meka=104, seq=1, manager='0x50')
        self.events = [
            dict(type='background_voice_request', line=1, tick=103, source='direct',
                 argsSigned=[3, 0, 31, 15, 0, 0], phase='enter', actor=actor),
            dict(clip, type='background_voice_clip', line=2, loaded=True),
            dict(clip, type='background_voice_audio', line=3, hresult=0, played=True, volume=-10000),
            dict(work, type='initializer_radial_work', line=4, tick=114, owner='0x20', arm=18,
                 group=111, skill=31, frame=14, counter=2, fields=list(RADIAL),
                 parameters=[0, 0, 100, 350, 300, 0, 700, 5, 156, 1, 0xffffff]),
            dict(actor, type='gameplay_release_or_cancel', line=5, tick=150),
            dict(work, type='initializer_radial_reset', line=6, tick=152, counter=0, parameters=[60, 0, 0]),
        ]

    def test_correlated_voice_and_effect(self):
        result = activation(self.start, self.events)
        self.assertTrue(valid(result))
        self.assertEqual(result['effect']['resetOffset'], 52)
        self.assertEqual(result['voice']['file'], 'Tsukuyomi_a0116')
        self.assertEqual(result['poses'], [])

    def test_same_button_reset_requires_the_negative_control_and_exact_timing(self):
        positive, negative = scenarios([104])[1:3]
        positive.update(starts=[0, 18, 0], frames=[30, 45, 70], seed='first',
                        activation=activation(self.start, self.events))
        negative.update(starts=[0], frames=[30], seed='first', activation=None)
        self.assertTrue(paired_reset(positive, negative))
        self.assertFalse(paired_reset(positive, dict(negative, starts=[0, 0])))
        self.assertFalse(paired_reset(dict(positive, frames=[30, 45, 71]), negative))
        with self.assertRaises(ValueError):
            paired_reset(positive, dict(negative, seed='different'))

    def test_partial_reset_success_does_not_pass_for_the_actor(self):
        rows = scenarios([104])
        for key, positive, negative in zip(range(3), rows[1::2], rows[2::2], strict=True):
            positive.update(starts=[key, 18, key], seed='first', activation=activation(self.start, self.events),
                            frames=sorted(start for start, _, _ in positive['inputs'][1:]))
            negative.update(starts=[key], frames=[30], seed='first', activation=None)
        self.assertTrue(verify_controls(rows))
        rows[3]['starts'] = [1, 18]
        self.assertFalse(verify_controls(rows))
        self.assertEqual([x['pairedReset'] for x in rows[1::2]], [True, False, True])

    def test_mismatched_playback_timing_owner_and_cleanup(self):
        for index, change in [(0, dict(tick=102)), (0, dict(source='random')),
                              (1, dict(loaded=False)), (2, dict(sample='0x41')),
                              (2, dict(volume=0)), (2, dict(hresult=-1)),
                              (3, dict(owner='0x21')), (3, dict(frame=18)), (3, dict(tick=120)),
                              (3, dict(fields=[0] * 12)), (4, dict(meka=105)),
                              (5, dict(seq=2)), (5, dict(counter=1)), (5, dict(tick=120))]:
            with self.subTest(index=index, change=change):
                events = self.events.copy()
                events[index] = dict(events[index], **change)
                self.assertFalse(valid(activation(self.start, events)))
        with self.assertRaises(ValueError):
            activation(dict(self.start, group=112), self.events)

    def test_sprite_observation_uses_real_changes_on_this_actor_only(self):
        pose = dict(type='initializer_sprite', actor='0x20', meka=104, group=111,
                    skill=31, arm=18, frame=4, motion=8, pose=0, sprite=11, flags=0)
        events = self.events + [dict(pose, tick=104, line=7), dict(pose, tick=105, line=8),
                                dict(pose, tick=107, line=9, actor='0x21', sprite=12),
                                dict(pose, tick=110, line=10, pose=1, sprite=13)]
        changes = activation(self.start, events)['poses']
        self.assertEqual([(x['offset'], x['sprite']) for x in changes], [(4, 11), (10, 13)])


if __name__ == '__main__':
    unittest.main()

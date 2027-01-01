"""Only external BFE inputs are read. No game, extraction or asset rebuild."""
import json
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from prepare import DISC, Disc
from ps2_hell.inspect_source import inspect
from ps2_hell.arenas import _reader, terrain

STAGE = Path(__file__).resolve().parents[3] / 'src/main/resources/stage'


@unittest.skipUnless(DISC.is_dir(), 'Requires the local SLPM-65904 disc')
class EncounterTests(unittest.TestCase):
    def test_map_music_order_spawns_and_life_gauges_match_source(self):
        campaign = json.loads((STAGE / 'nightmare.json').read_bytes())['stages']
        catalog = json.loads((STAGE / 'bfe/decisions.json').read_bytes())
        actors = {row['sourceId']: row['actorId'] for row in catalog}
        with Disc(DISC) as image:
            cpus, rows = inspect(image)
        self.assertEqual(set(cpus), set(actors))
        self.assertEqual([13, 17, 29, 30, 35], [s['stage'] for s in rows])
        for original in rows:
            number = original['stage']
            stage = campaign[number + 99]
            with self.subTest(number=number):
                self.assertEqual(number + 100, stage['slot'])
                self.assertEqual((original['map'], original['music']), (stage['mapId'], stage['bgm']))
                if number == 35:
                    # The older Tooru-first scene is still imported byte-for-byte.
                    stage = json.loads((STAGE.parents[2] / 'test/resources/stage/legacy-235.json').read_bytes())
                    self.assertEqual(number + 100, stage['slot'])
                    self.assertEqual((original['map'], original['music']), (stage['mapId'], stage['bgm']))
                cx, cy = stage['centerX'], stage['centerY']
                self.assertEqual(original['player'], (cx, cy + 400))
                opening = stage['opening']
                reserve = [u for w in stage['waves'] for u in w['enemies']]
                self.assertEqual([actors[e['unit']] for e in original['enemies']],
                                 [e['mekaId'] for e in opening + reserve])
                self.assertLessEqual(len(opening), 4)
                self.assertEqual(1 if number == 13 else 0, len(reserve))
                for i, enemy in enumerate(opening):
                    self.assertIn((cx + enemy['x'], cy + enemy['y']), original['points'])
                    self.assertEqual(original['enemies'][i]['bars'] * 100, enemy['health'])
                if reserve:
                    self.assertEqual((3, 0), (stage['waves'][0]['remaining'], stage['waves'][0]['delay']))
                    self.assertLessEqual(abs(reserve[0]['health'] * 13 - original['enemies'][-1]['bars'] * 1000), 6)


    def test_v3_111_uses_the_same_field_and_music_with_a_different_formation(self):
        row = json.loads((STAGE / 'nightmare.json').read_bytes())['stages'][134]
        self.assertEqual(('電子の世界で悪夢をみた', '……。', 101, 509, 115, 0, 120, []),
                         tuple(row[k] for k in ('title', 'description', 'level', 'mapId', 'bgm',
                                                'playerEnergy', 'enemyAttackPercent', 'waves')))
        cx, cy = row['centerX'], row['centerY']
        self.assertEqual((1552, 1216), (cx, cy))
        positions = [(e['mekaId'], cx + e['x'], cy + e['y'], e['health'], e['energy']) for e in row['opening']]
        self.assertEqual([(122, 1552, 1156, 720, 0), (114, 1402, 1266, 650, 0),
                          (125, 1702, 1266, 520, 0)], positions)
        with Disc(DISC) as image:
            field = terrain(_reader(image)('09_01_00.MAP'))
        self.assertTrue(field.open_at(cx, cy + 400))
        for _, x, y, _, _ in positions:
            self.assertTrue(field.open_at(x, y))


if __name__ == '__main__':
    unittest.main()

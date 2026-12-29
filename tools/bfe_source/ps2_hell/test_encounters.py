"""Only external BFE inputs are read. No game, extraction or asset rebuild."""
import json
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from prepare import DISC, Disc
from ps2_hell.inspect_source import inspect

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


if __name__ == '__main__':
    unittest.main()

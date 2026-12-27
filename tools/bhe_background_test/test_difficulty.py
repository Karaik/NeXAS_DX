"""Check the scoring policy without substituting fixture numbers for live observations."""
import unittest
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from bhe_background_test.difficulty import metrics, score, rate


class RatingTest(unittest.TestCase):
    def sample(self):
        return dict(survival=2000, damage600=700, launchers=2, starts600=16, firstDamage=114)

    def test_longer_survival_alone_does_not_make_an_encounter_harder(self):
        sample = self.sample()
        baseline = score(2100, [sample] * 3)
        for key, value in (("survival", 3000), ("damage600", 100), ("launchers", 0),
                           ("starts600", 8), ("firstDamage", 200)):
            easy = score(2100, [dict(sample, **{key: value})] * 3)
            self.assertLess(easy, baseline, key)
        self.assertGreater(score(2700, [sample] * 3), baseline)
        self.assertEqual(score(2100, [sample, sample, dict(sample, survival=30000)]), baseline)

    def test_no_fake_measurements_and_no_unpaired_data(self):
        sample = self.sample()
        with self.assertRaises(ValueError):
            score(2200, [sample])
        with self.assertRaises(ValueError):
            score(2200, [dict(sample, launchers=None)] * 3)
        with self.assertRaises(ValueError):
            score(2200, [dict(sample, damage600=-20)] * 3)
        with self.assertRaises(ValueError):
            rate([dict(slot=1, mapId=372, level=70, opening=[])], [])
        with self.assertRaises(ValueError):
            metrics(dict(firstCounter=181, playerMeka=1), {})
        with self.assertRaises(ValueError):
            metrics(dict(firstCounter=181, playerMeka=0, playerDeathCounter=None), {})

    def test_sampled_trial_does_not_invent_full_resolution_data(self):
        actors = [dict(team=1, hp=2000, meka=0, actor="p")]
        row = dict(firstCounter=181, playerMeka=0, playerDeathCounter=1981, playerHp=0, initial=actors, player="p",
                   activity=[dict(firstStart=241, starts=4) for _ in range(4)], allOpeningCpuActive=True)
        sampled = metrics(row, {781: 1550})
        self.assertEqual(sampled, dict(survival=1800, damage600=450, firstDamage=None, starts600=None, launchers=None))
        with self.assertRaises(ValueError):
            metrics(row, {})
        for unit in row["activity"]:
            unit.update(openingStarts=3, distantStarts=1)
        row.update(firstDamageCounter=272, hpAt600=1550)
        exact = metrics(row, {})
        self.assertEqual(exact, dict(survival=1800, damage600=450, firstDamage=91, starts600=12, launchers=4))
        row["activity"][0]["firstStart"] = 239
        with self.assertRaises(ValueError):
            metrics(row, {})

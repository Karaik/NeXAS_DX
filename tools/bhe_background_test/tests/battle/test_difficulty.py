"""Check the scoring policy without substituting fixture numbers for live observations."""
import unittest
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[3]))
from bhe_background_test.difficulty import metrics, score, rate


class RatingTest(unittest.TestCase):
    def sample(self):
        return dict(survival=2000, damage600=700, distantActors=2, distinctStarts=16, damage240=350)

    def test_longer_survival_alone_does_not_make_an_encounter_harder(self):
        sample = self.sample()
        baseline = score(2100, [sample] * 3)
        for key, value in (("survival", 3000), ("damage600", 100), ("distantActors", 0),
                           ("distinctStarts", 8), ("damage240", 100)):
            easy = score(2100, [dict(sample, **{key: value})] * 3)
            self.assertLess(easy, baseline, key)
        self.assertGreater(score(2700, [sample] * 3), baseline)
        self.assertEqual(score(2100, [sample, sample, dict(sample, survival=30000)]), baseline)

    def test_no_fake_measurements_and_no_unpaired_data(self):
        sample = self.sample()
        self.assertEqual(score(2200, [sample]), score(2200, [sample] * 3))
        with self.assertRaises(ValueError):
            score(2200, [])
        with self.assertRaises(ValueError):
            score(2200, [dict(sample, distantActors=None)])
        with self.assertRaises(ValueError):
            score(2200, [dict(sample, damage600=-20)] * 3)
        with self.assertRaises(ValueError):
            rate([dict(slot=1, mapId=372, level=70, opening=[])], [])
        with self.assertRaises(ValueError):
            metrics(dict(firstCounter=181, playerMeka=1), {})
        with self.assertRaises(ValueError):
            metrics(dict(firstCounter=181, playerMeka=0, playerDeathCounter=None), {})

    def test_corrected_inputs_replace_only_the_stages_with_genha(self):
        from bhe_background_test.difficulty import replace_genha
        rows = [dict(slot=n, opening=[dict(mekaId=actor)]) for n, actor in enumerate((103, 115, 124), 1)]
        original = {1: "A", 2: "old", 3: "B"}
        self.assertEqual(replace_genha(rows, original, {2: "fixed"}), {1: "A", 2: "fixed", 3: "B"})
        for invalid in ({}, {3: "wrong"}, {1: "extra", 2: "fixed"}):
            with self.assertRaises(ValueError):
                replace_genha(rows, original, invalid)
        self.assertEqual("old", original[2])

    def test_sampled_trial_does_not_invent_full_resolution_data(self):
        actors = [dict(team=1, hp=2000, meka=0, actor="p")]
        row = dict(firstCounter=181, playerMeka=0, playerDeathCounter=1981, playerHp=0, initial=actors, player="p",
                   activity=[dict(firstStart=241, starts=4) for _ in range(4)], allOpeningCpuActive=True)
        samples = {181 + i: (2000 - i // 2, {2, 3}) for i in range(120, 601, 120)}
        starts = [(250, 1, 4), (285, 1, 4), (317, 2, 10), (782, 3, 5)]
        sampled = metrics(row, samples, starts)
        self.assertEqual(sampled, dict(survival=1800, damage600=300, damage240=120, distinctStarts=2, distantActors=2))
        with self.assertRaises(ValueError):
            metrics(row, {})
        row.update(firstDamageCounter=272, hpAt600=1700)
        self.assertEqual(sampled, metrics(row, samples, starts))
        row["activity"][0]["firstStart"] = 239
        with self.assertRaises(ValueError):
            metrics(row, {})

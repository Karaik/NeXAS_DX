"""Fixed controls for the four PS2 role checks."""
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from bhe_background_test.specialties import requests, scripts


class RoleChecks(unittest.TestCase):
    def test_selects_gear_and_schedules_real_buttons_only(self):
        templates = requests()
        self.assertEqual(len(templates), 4)
        self.assertEqual({r['actor'] for r in templates}, {123, 124, 125, 126})
        self.assertEqual(len({r['replay'] for r in templates}), 4)
        probes = scripts(templates)
        self.assertEqual(len(probes), 12)
        for job, spec in zip(templates, (probes[i:i+3] for i in range(0, 12, 3)), strict=True):
            self.assertEqual(job['equipment'][9:12], [s['weapon'] for s in spec])
            self.assertEqual(job['equipment'][:9] + job['equipment'][12:], [-1] * 11)
            for i, row in enumerate(spec):
                self.assertEqual(row["actor"], job["actor"])
                self.assertEqual(row["inputs"][-1], [30, 34, ["ABC"[i]]])
                self.assertEqual(set(k for _, _, keys in row["inputs"] for k in keys) - {"right"}, {"ABC"[i]})

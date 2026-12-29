import unittest

from bhe_background_test.driver import driver_source
from bhe_background_test.driver.bundle import components, render


class BundleTest(unittest.TestCase):
    def test_isolated_scripts_use_a_closed_ordered_list(self):
        for mode, extras, last in (
                ('hell_stages', {'survival': True}, 'battle/survival.js'),
                ('hell_stages', {'waveTrial': True}, 'battle/stage.js'),
                ('hell_stages', {'scoreTrial': True}, 'battle/stage.js'),
                ('hell_friendlies', {}, 'preview/voice.js'),
                ('menu_preview', {}, 'core/native.js')):
            plan = dict(mode=mode, **extras)
            files = list(components(plan))
            with self.subTest(mode=plan):
                self.assertEqual('core/policy.js', files[0])
                self.assertEqual(last, files[-1])
                self.assertEqual(len(files), len(set(files)))
                self.assertEqual('battle/wave_trial.js' in files, bool(plan.get('waveTrial') or plan.get('scoreTrial')))
                self.assertEqual('observers/opening_camera.js' in files,
                                 mode == 'hell_stages' and 'survival' not in plan)
                self.assertTrue(render(plan).endswith('})();\n'))

    def test_not_a_general_file_loader(self):
        for path in ('../controller.py', '../driver/core/native.js', 'bundle.py'):
            with self.subTest(path=path), self.assertRaises((ValueError, FileNotFoundError)):
                driver_source(path)

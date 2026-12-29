import unittest

from bhe_background_test.reports.opening_camera import summarize, visible


def frame(left, scale, duration=60, target=250):
    return {'axes': [[0, 0, duration, 1, 0, scale, target]], 'viewport': [left, 0, left+800, 800, 800, 800],
            'units': [[0, 0, 400, 400, 0], [1, 18, 30, 400, 0], [2, 18, 1400, 500, 60]]}


class OpeningCameraTest(unittest.TestCase):
    def test_world_height_and_real_aspect_ratio(self):
        sample = frame(0, 256)
        sample['units'][1][3:] = [40, 0]  # inside the square, outside the picture
        sample['units'][2][2:] = [790, 760, 180]
        self.assertEqual([2], visible(sample, {1: 18, 2: 18}))
        with self.assertRaises(ValueError):
            visible(sample, {1: 19})

    def test_cut_between_identical_machines_and_handoff(self):
        samples = [frame(0, 768, target=256), frame(0, 256), frame(0, 256), frame(0, 256),
                   frame(900, 256), frame(900, 256), frame(0, 255, duration=24, target=256)]
        item = {'row': 179, 'opening': [{'mekaId': 18}, {'mekaId': 18}]}
        result = summarize(samples, item)
        self.assertEqual(2, result['distinct'])
        self.assertEqual(1, result['simultaneous'])
        self.assertEqual([2, 2], result['perSlot'])
        for bad in (samples[1:], samples[:-1], samples[:3] + samples[-1:]):
            with self.assertRaises(ValueError):
                summarize(bad, item)


if __name__ == '__main__':
    unittest.main()

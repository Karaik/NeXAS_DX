import unittest

from prepare import DISC, Disc
from prepare_art import extract


class ArtTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        with Disc(DISC) as disc:
            cls.art = extract(disc)

    def test_story_and_mecha_cutouts_keep_their_source_resolution(self):
        for name, size in (("TOORU_STORY.png", (168, 216)), ("TOORU_STAND.png", (510, 448)),
                           ("TOORU_MEKA_SOURCE.png", (594, 410))):
            image = self.art[name]
            self.assertEqual(size, image.size)
            self.assertEqual((0, 255), image.getextrema()[3])
        self.assertEqual(0, self.art["TOORU_MEKA_SOURCE.png"].getpixel((276, 295))[3])
        self.assertEqual(255, self.art["TOORU_STAND.png"].getpixel((300, 127))[3])

    def test_gauge_and_message_fit_kou_source_rectangles(self):
        for name, width, height in (("MG_Tooru.png", 51, 20), ("SG_Tooru.png", 35, 15), ("M_Tooru.png", 92, 36)):
            image = self.art[name]
            self.assertEqual((width + 2, height + 2), image.size)
            self.assertEqual((0, 255), image.getextrema()[3])
            self.assertIsNone(image.crop((width, 0, width + 2, height + 2)).getbbox())
            self.assertIsNone(image.crop((0, height, width, height + 2)).getbbox())
            self.assertEqual(255, image.getpixel((width // 2, height // 2))[3])
        self.assertLessEqual(max(ext[1] for ext in self.art["M_Tooru.png"].getextrema()[:3]), 127)
        self.assertGreater(self.art["MG_Tooru.png"].getextrema()[0][1], 220)

    def test_two_machine_icons_have_transparent_gutters(self):
        image = self.art["C_TOORU.png"]
        self.assertEqual((58, 36), image.size)
        for rect in ((0, 0, 30, 34), (32, 0, 56, 27)):
            tile = image.crop(rect)
            self.assertEqual((0, 255), tile.getextrema()[3])
            pixels = (tile.getpixel((x, y)) for x in range(tile.width) for y in range(tile.height))
            self.assertGreater(sum(1 for r, g, b, a in pixels if b > r + 25 and a > 160), 12)
        for rect in ((30, 0, 32, 36), (56, 0, 58, 36), (0, 34, 30, 36), (32, 27, 56, 36)):
            self.assertIsNone(image.crop(rect).getbbox())


if __name__ == "__main__":
    unittest.main()

"""Only an exact optional BFE_HELL suffix on the designated actors is reversible."""
import struct
import unittest

from campaign.profiles import AI_NAME, BFE_NAME, check_ai, original_mek


def profile(name):
    def event(kind):
        common = struct.pack("<H6Ih26ih2i2h", kind, 20, 0, 0, 0, 0, 0,
                             kind, 8, 0, 500, 0, 100, *([0] * 21), 1, 0, 0, 0, 0)
        return common + bytes(48 if kind == 1 else 4)
    return name + struct.pack("<I", 2) + event(1) + event(2)


def actor(*extra):
    tables = struct.pack("<I", 1 + len(extra)) + b"DEFAULT\0DEFAULT\0" + bytes(4) + b"".join(extra)
    head = struct.pack("<6I", 24, 28, 32, 36, 36 + len(tables), 40 + len(tables))
    return head + b"bodypair" + struct.pack("<I", 1) + tables + b"vocal-and-art"


class ProfileTest(unittest.TestCase):
    def test_reverse_one_or_two_tables_leaving_every_other_byte(self):
        old = actor()
        for tail in ((profile(AI_NAME),), (profile(AI_NAME), profile(BFE_NAME))):
            self.assertEqual(old, original_mek('kiyoka.mek', actor(*tail), len(old)))

    def test_reject_foreign_duplicate_or_partial_table(self):
        a, b = profile(AI_NAME), profile(BFE_NAME)
        for key, suffix in [('kiyoka.mek', a + b + b), ('kiyoka.mek', a + a), ('kiyoka.mek', b + a),
                            ('kiyoka.mek', a + b[:-1]), ('kou.mek', a + b), ('kiyoka.mek', a + b + bytes(1))]:
            with self.subTest(key=key, size=len(suffix)), self.assertRaises(ValueError):
                check_ai(suffix, 1, key)

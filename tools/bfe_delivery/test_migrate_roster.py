import struct
import unittest
import zlib

import migrate_roster as migration


class UpgradeTest(unittest.TestCase):
    def setUp(self):
        m = migration
        self.prefix = struct.pack("<I", 101) + bytes(8 * 10 + 4 + 8)
        self.old = bytearray(m.STATS + 5 * m.BEFORE * 168)
        self.start = len(self.old)
        struct.pack_into("<I", self.old, 0, 0x4CEC)
        struct.pack_into("<I", self.old, m.STAT_LENGTH, 168 * m.BEFORE)
        struct.pack_into("<I", self.old, m.SELECTED, 35)
        self.factory = bytearray(struct.pack("<15I", 14, *([2] * 14)))
        for i in range(m.AFTER):
            gear = (1,) + (-1,) * 13 if i == 35 else m.EMPTY
            self.factory += m.GEAR.pack(*gear)
            if i >= m.BEFORE:
                continue
            row = bytearray(m.RECORD)
            struct.pack_into("<I", row, 0x1080, 512)
            for offset in m.PRESETS:
                m.GEAR.pack_into(row, offset, *gear)
            self.old += row
        self.old += bytes(4)

    def packed(self):
        b = zlib.compress(self.old)
        return self.prefix + struct.pack("<II", len(self.old), len(b)) + b

    def test_move_all_stat_tables_presets_and_working_row_without_clobbering_original(self):
        m = migration
        manual = (2,) + (-1,) * 13
        for offset in (4, m.PRESETS[5]):
            m.GEAR.pack_into(self.old, self.start + 35 * m.RECORD + offset, *manual)
        for group in range(5):
            self.old[m.STATS + (group*m.BEFORE + 35)*168] = 50 + group
        source = self.packed()
        prefix, new = m.unpack_config(m.migrate(source, self.factory))
        self.assertEqual(self.prefix, prefix)
        self.assertEqual(122, m.integer(new, m.SELECTED))
        self.assertEqual(source, self.packed())
        for group in range(5):
            self.assertEqual(50 + group, new[m.STATS + (group*m.AFTER + 122)*168])
            self.assertEqual(0, new[m.STATS + (group*m.AFTER + 35)*168])
        pos = m.equipment_start(new, m.AFTER)
        for offset in (4, m.PRESETS[5]):
            self.assertEqual(manual, m.GEAR.unpack_from(new, pos + 122*m.RECORD + offset))
            self.assertEqual((1,) + (-1,) * 13, m.GEAR.unpack_from(new, pos + 35*m.RECORD + offset))
        self.assertEqual(m.EMPTY, m.GEAR.unpack_from(new, pos + 122*m.RECORD + m.PRESETS[3]))
        for i in set(range(m.BEFORE)) - set(m.FROM):
            self.assertEqual(self.old[self.start + i*m.RECORD:self.start + (i+1)*m.RECORD],
                             new[pos + i*m.RECORD:pos + (i+1)*m.RECORD])

    def test_123_to_127_preserves_prior_ids_and_seeds_new_presets(self):
        m = migration
        before = m.APPENDED
        old = bytearray(self.old[:m.STATS])
        struct.pack_into("<I", old, m.STAT_LENGTH, 168 * before)
        for group in range(5):
            for actor in range(before):
                old.extend(bytes([group, actor]) * 84)
        records = []
        for actor in range(before):
            record = bytearray(m.RECORD)
            struct.pack_into("<i", record, 4, actor)
            struct.pack_into("<I", record, 0x1080, 512)
            records.append(bytes(record))
        self.old = old + b"".join(records) + bytes(4)
        gear = tuple(range(12)) + (64, 85)
        for actor in range(before, m.AFTER):
            m.GEAR.pack_into(self.factory, 60 + actor * m.GEAR.size, *gear)
        _, new = m.unpack_config(m.migrate(self.packed(), self.factory))
        self.assertEqual(35, m.integer(new, m.SELECTED))
        start = m.equipment_start(new, m.AFTER)
        self.assertEqual(b"".join(records), new[start:start + before * m.RECORD])
        for group in range(5):
            pos = m.STATS + group * m.AFTER * 168
            self.assertEqual(old[m.STATS + group * before * 168:m.STATS + (group + 1) * before * 168],
                             new[pos:pos + before * 168])
            self.assertEqual(bytes(4 * 168), new[pos + before * 168:pos + m.AFTER * 168])
        for actor in range(before, m.AFTER):
            for offset in m.PRESETS:
                self.assertEqual(gear, m.GEAR.unpack_from(new, start + actor * m.RECORD + offset))

    def test_unknown_shapes_and_a_second_upgrade_are_rejected(self):
        m = migration
        good = self.packed()
        for bad in (b"", good[:-3], good+b"x", m.migrate(good, self.factory)):
            with self.assertRaises((ValueError, zlib.error)):
                m.migrate(bad, self.factory)
        self.old[-4] = 1
        with self.assertRaises(ValueError):
            m.migrate(self.packed(), self.factory)

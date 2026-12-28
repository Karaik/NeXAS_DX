"""Ordinary Survival data only. No desktop, process creation or private save access."""
from pathlib import Path
import struct
import unittest

from pac import Archive
from contextlib import ExitStack

import nightmare_survival as survival


ROOT = Path(__file__).resolve().parents[2]
GAME = ROOT / 'target/bhe-user-playable/game'
STOCK = ROOT / 'src/main/resources/game/bsdx/dat'


class SurvivalTablesTest(unittest.TestCase):
    def stock(self):
        return {name: (STOCK / name).read_bytes() for name in survival.MEMBERS}

    def test_keep_every_stock_row_and_use_the_ordinary_profiles(self):
        expected = set(range(103, 127))
        stock = self.stock()
        amended = survival.compile_tables(stock, False)
        self.assertEqual({'SurvivalMap.dat', 'SurvivalMekaMain.dat', 'SurvivalMekaZako.dat'}, amended.keys())
        for name, count in (('SurvivalMekaMain.dat', 24), ('SurvivalMekaZako.dat', 86)):
            before = survival.rows(stock[name], 6)
            now = survival.rows(amended[name], 6)
            self.assertEqual(len(now), count + 24)
            self.assertEqual(before, [row for row in now if row[0] < 103])
            self.assertEqual([i % 4 for i, row in enumerate(now) if row[0] < 103],
                             [i % 4 for i in range(count)])
            added = [row for row in now if row[0] >= 103]
            self.assertEqual({row[0] for row in added}, expected)
            self.assertTrue(all(row[1:4] == (0, 0, 1) and 0 < row[4] <= 999 for row in added))
        # Main table slots and the 0x601AE0 cost filters are order-sensitive.
        main = survival.rows(amended['SurvivalMekaMain.dat'], 6)
        self.assertEqual(main[:6], survival.rows(stock['SurvivalMekaMain.dat'], 6)[:6])
        self.assertGreater(min(row[4] for row in main if row[0] in (121, 122)), 45)

    def test_first_six_floors_and_every_map_in_one_rotation(self):
        # 0x602EF0 uses five fights per map. Keep DX's first map and the relative
        # order of all 373 rows, including intentional repeated maps.
        stock = self.stock()
        old = survival.rows(stock['SurvivalMap.dat'], 1)
        for gates, force, total in ((False, False, 112), (True, False, 114), (True, True, 119)):
            pack = survival.compile_tables(stock, gates, force)
            maps = survival.rows(pack['SurvivalMap.dat'], 1)
            self.assertEqual(old, [v for v in maps if v[0] < 372])
            self.assertEqual(len(maps), 373 + total)
            self.assertEqual(len({n for n, in maps if n >= 372}), total)
            expected = set(range(506, 508)) if gates else set()
            if force:
                expected.update(range(509, 514))
                self.assertEqual([(509, 26), (510, 106), (511, 191), (512, 271), (513, 356)],
                                 [(item, i * 5 + 1) for i, (item,) in enumerate(maps) if item >= 509])
                self.assertEqual(sorted(survival._arenas(gates)), [v for v, in maps if 372 <= v < 509])
            self.assertEqual(expected, {n for n, in maps if n >= 506})
            self.assertEqual([10, 10, 10, 10, 10, 373], [maps[i // 5][0] for i in range(6)])
            self.assertEqual(pack, survival.compile_tables(pack, gates, force))
            self.assertTrue(all(a < 372 or b < 372 for (a,), (b,) in zip(maps, maps[1:])))
            # The first six stages take the even Zako rows >= 8 on floors
            # 1/4/6, with a CPU surcharge of 3 and a 20/21/22 budget.
            zako = survival.rows(pack['SurvivalMekaZako.dat'], 6)
            selected = [r for i, r in enumerate(zako) if i % 2 == 0 and 8 <= r[4]][:3]
            self.assertEqual([65, 77, 103], [r[0] for r in selected])
            self.assertTrue(all(row[4] + 3 <= 20 + i for i, row in enumerate(selected)))

    def test_foreign_table_bad_schema_or_partial_previous_installation_is_rejected(self):
        for name in survival.MEMBERS:
            source = self.stock()
            for data in (source[name][:-1], bytes(4) + source[name][4:], source[name] + bytes(24)):
                with self.subTest(name=name), self.assertRaises(ValueError):
                    survival.compile_tables({**source, name: data}, False)
            mixed = survival.compile_tables(source, False)
            mixed[name] = source[name]
            with self.assertRaises(ValueError):
                survival.compile_tables(mixed, False)
        self.assertEqual(survival.compile_tables(self.stock(), True),
                         survival.compile_tables(survival.compile_tables(self.stock(), False), True))

    def test_rejects_bad_spawn_or_underrun_before_install(self):
        f = survival.check_spawn
        # Header + 10x2 tile grid + camera rectangles + point groups.
        blob = b'MAPDATA\0' + struct.pack('<ii', 10, 2) + bytes(200)
        data = blob + struct.pack('<5i', 0, 0, 1, 80, 16)
        self.assertEqual((80, 16), f(data, 'sample'))
        for malformed in (b'', data[:-1], data[:-8] + struct.pack('<ii', 36, 16),
                          data[:135] + b'\x03' + data[136:]):
            with self.assertRaises(ValueError):
                f(malformed, 'sample')

    @unittest.skipUnless((GAME / '05ModBfe.pac').is_file(), 'Requires the mounted 127-unit mod')
    def test_live_pack_has_24_players_24_active_default_cpus_and_all_supported_radars(self):
        result = survival.collect(GAME)
        with ExitStack() as stack:
            maps = Archive(GAME / '05ModBfe.pac', stack)
            gates = 'r_bhe_mapb06_hellgate02.spm' in maps.members
            force = 'bfe_09_01_00.map' in maps.members
            self.assertEqual(survival.compile_tables(self.stock(), gates, force), result)
            self.assertEqual((487 if gates else 485) + 5 * force, len(survival.rows(result['SurvivalMap.dat'], 1)))


if __name__ == '__main__':
    unittest.main()

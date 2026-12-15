"""Offline acceptance tests. Run python -B tools/test_bhe_runtime_sampler.py."""
import sys
sys.dont_write_bytecode = True
import copy
import ctypes
import json
import os
from pathlib import Path
import struct
import tempfile
import unittest
from unittest.mock import patch

try:
    import bhe_runtime_sampler as s
except ImportError:
    s = None

ROOT = Path(__file__).resolve().parents[1]


class Memory:
    def __init__(self):
        self.data = {}
        self.after = None

    def put(self, address, value, fmt="<I"):
        for n, byte in enumerate(struct.pack(fmt, value)):
            self.data[address + n] = byte

    def read(self, address, size):
        if self.after:
            self.after(address, size)
        try:
            return bytes(self.data[address + n] for n in range(size))
        except KeyError:
            raise OSError("short/unreadable fixture") from None


def fixture():
    m = Memory()
    # Hand-authored actor, vector, gravity, target and empty list memory.
    for base, size in ((0x10000, 0x1940), (0x20000, 0x1940),
                       (0x30000, 0x30), (0x40000, 0x30),
                       (0x50000, 0x30), (0x60000, 0x30), (0x70000, 0x30)):
        for address in range(base, base + size):
            m.data[address] = 0
    for actor in (0x10000, 0x20000):
        m.put(actor + 0x158, 0x30000)
        m.put(actor + 0x14a4, 0x40000)
        m.put(actor + 0x1880, 0x60000)
        m.put(actor + 0x161c, 2000)
        m.put(actor + 0x1618, 3000)
    m.put(0x3002c, 109)
    m.put(0x40014, 0x50000)
    m.put(0x4001c, 2357248)
    m.put(0x50020, 51200)
    m.put(0x114b8, 0x20000)
    m.put(0x879a5c, 7)
    m.put(0x86cf88, 0x10000)
    m.put(0x870c9d, 1, "<B")  # fixed object 0x86f700 + 0x159d
    m.put(0x870ca0, 0)
    m.put(0x86ce88, 0x70000)
    m.put(0x70000, 0x70000)
    m.put(0x70004, 0x70000)
    for address in (0x86ce8c, 0x86cea8, 0x8750e8, 0x8750f4, 0x8750f8):
        m.put(address, 0)
    return m


def cool_gain_fixture():
    m = fixture()
    m.put(0x3002c, 113)
    # ICE first in the ring to exercise parent resolution independent of traversal order.
    actors = [(0x90000, 543, 0xa0000, 0x10000, 5, 0),
              (0xa0000, 542, 0x10000, 0x10000, 1, -1073741614),
              (0xb0000, 543, 0xe0000, 0x10000, 6, 0),
              (0xc0000, 543, 0, 0x10000, 7, 0),
              (0xd0000, 542, 0x20000, 0x20000, 1, -13),
              (0xe0000, 544, 0x10000, 0x10000, 0, 0)]
    nodes = [0x71000 + 0x10 * n for n in range(len(actors))]
    m.put(0x86ce8c, len(nodes))
    m.put(0x70000, nodes[0])
    m.put(0x70004, nodes[-1])
    for i, (actor, skill, parent, root, phase, scalar) in enumerate(actors):
        node = nodes[i]
        m.put(node, nodes[i + 1] if i + 1 < len(nodes) else 0x70000)
        m.put(node + 4, nodes[i - 1] if i else 0x70000)
        m.put(node + 8, actor)
        m.data.update(dict.fromkeys(range(actor + 0x1480, actor + 0x17b4), 0))
        for offset, value in ((0x15b8, 5), (0x15bc, skill), (0x14ac, parent), (0x14c4, root),
                              (0x15c0, phase), (0x15c4, phase), (0x1480, 8), (0x15ec, 67), (0x15e0, 1)):
            m.put(actor + offset, value)
        m.put(actor + 0x17b0, scalar, '<i')
    return m


def projectile_fixture():
    m = fixture()
    specs = [(5, 545)] * 4 + [(1, 13)] * 2 + [(4, 317), (7, 323)]
    actors = [0x90000 + 0x10000 * i for i in range(len(specs))]
    nodes = [0x71000 + 0x10 * i for i in range(len(specs))]
    m.put(0x86ce8c, len(nodes)); m.put(0x70000, nodes[0]); m.put(0x70004, nodes[-1])
    for i, ((group, skill), actor, node) in enumerate(zip(specs, actors, nodes)):
        manager, gravity = 0x200000 + 0x100 * i, 0x300000 + 0x100 * i
        # Deliberately provide only legal shared projectile fields, not Meka's larger actor_row area.
        m.data.update(dict.fromkeys(range(actor + 0x1480, actor + 0x17b4), 0))
        m.data.update(dict.fromkeys(range(manager, manager + 0x40), 0))
        m.data.update(dict.fromkeys(range(gravity, gravity + 0x24), 0))
        m.put(node, nodes[i + 1] if i + 1 < len(nodes) else 0x70000)
        m.put(node + 4, nodes[i - 1] if i else 0x70000); m.put(node + 8, actor)
        for offset, value in ((0x1480, 15), (0x14a4, manager), (0x14ac, 0x10000), (0x14c4, 0x10000),
                              (0x158c, 1), (0x15b8, group), (0x15bc, skill), (0x15c0, 2), (0x15c4, 2),
                              (0x15ec, 67), (0x15f4, 15), (0x1608, 17), (0x1758, 32768), (0x1744, 184320)):
            m.put(actor + offset, value)
        for offset, value in ((0xa0, 207), (0xa4, -3), (0xa8, 28)):
            m.put(actor + offset, value, '<i')
        m.put(manager + 0x14, gravity)
        for offset, value in ((0x1c, 207 * 1024), (0x20, -3 * 1024), (0x24, 28 * 1024),
                              (0x28, -32768), (0x2c, 1024), (0x30, -102)):
            m.put(manager + offset, value, '<i')
        m.put(gravity + 0x10, -102, '<i'); m.put(gravity + 0x20, 51200)
    return m


class FakeClock:
    def __init__(self, memory=None, sequence=()):
        self.now = 0.0
        self.memory = memory
        self.sequence = iter(sequence)
        self.sleeps = []

    def time(self):
        return self.now

    def sleep(self, seconds):
        self.sleeps.append(seconds)
        self.now += seconds
        if self.memory:
            value = next(self.sequence, None)
            if value is not None:
                counter, active = value
                self.memory.put(0x870ca0, counter)
                self.memory.put(0x870c9d, active, "<B")


class SamplerTests(unittest.TestCase):
    def setUp(self):
        self.assertIsNotNone(s, "runtime sampler implementation missing")

    def test_integer_reads_stay_32_bit_and_short_reads_fail(self):
        m = Memory()
        m.put(0x10000, 0xffffffff)
        r = s.Reader(m.read)
        self.assertEqual(r.u32(0x10000), 4294967295)
        self.assertEqual(r.i32(0x10000), -1)
        with self.assertRaises(OSError):
            s.Reader(lambda a, n: b"\0").u32(0x10000)
        with self.assertRaises(ValueError):
            r.u32(0x100000000)

    def test_snapshot_reads_primary_hp_and_fixed_replay_object(self):
        row = s.snapshot(s.Reader(fixture().read), 109)
        self.assertEqual((row["counter"], row["hp"], row["maxHp"]), (0, 2000, 3000))
        self.assertEqual((row["positionXRaw"], row["gravityRaw"]), (2357248, 51200))
        self.assertEqual(row["target"]["actor"], "0x20000")
        self.assertEqual(row["globalFlagsRaw"], {"0x8750e8": 0, "0x8750f4": 0, "0x8750f8": 0})

    def test_actor_geometry_reads_actual_rock_height_and_separate_native_clocks(self):
        m = fixture()
        for offset, value in ((0x1608, 41), (0x15f0, 91), (0x15f4, 15), (0x5a0, 15),
                              (0x1480, 16), (0x15bc, 143), (0x15c0, 1), (0x15c4, 1), (0xa8, 28)):
            m.put(0x10000 + offset, value)
        m.put(0x21608, 67)
        m.put(0x200a8, 7)
        m.put(0x40024, -5120, '<i')
        try:
            row = s.snapshot(s.Reader(m.read), 109, actor_geometry=True)
        except TypeError as exc:
            self.fail(f'Actor geometry snapshot unavailable: {exc}')
        self.assertEqual((row['rock'], row['target']['actor']), ('0x20000', '0x20000'))
        self.assertEqual((row['bodyHeight'], row['z'], row['target']['bodyHeight'], row['target']['z']),
                         (41, 28, 67, 7))
        self.assertEqual((row['wazaClock'], row['blockClock'], row['slot15Clock'], row['clock']), (91, 15, 15, 16))
        self.assertEqual(row['positionZRaw'], -5120)
        legacy = s.snapshot(s.Reader(m.read), 109)
        self.assertNotIn('bodyHeight', legacy)
        self.assertNotIn('blockClock', legacy)
        m.put(0x114b8, 0)
        row = s.snapshot(s.Reader(m.read), 109, actor_geometry=True)
        self.assertEqual(row['rock'], '0x0')
        self.assertIsNone(row['target'])

    def test_actor_geometry_rejects_changed_rock_geometry_and_phase_with_stable_tick(self):
        for address, value in ((0x114b8, 0), (0x11608, 50), (0x115f4, 16), (0x105a0, 16), (0x100a8, 29)):
            with self.subTest(address=address):
                m = fixture()
                m.after = lambda a, n: m.put(address, value) if a == 0x20000 else None
                try:
                    with self.assertRaises(s.SampleRejected):
                        s.snapshot(s.Reader(m.read), 109, actor_geometry=True)
                except TypeError as exc:
                    self.fail(f'Guarded actor geometry unavailable: {exc}')

    def test_actor_geometry_late_attach_retains_rows_and_reports_missed_counters(self):
        m = fixture(); m.put(0x870ca0, 7)
        clock = FakeClock(m, [(9, 1), (10, 0)])
        try:
            result = s.sample(s.Reader(m.read), meka=109, actor_geometry=True, end_counter=10,
                              wait_seconds=1, play_seconds=1, clock=clock.time, sleep=clock.sleep)
        except TypeError as exc:
            self.fail(f'Actor geometry capture unavailable: {exc}')
        self.assertEqual([r['counter'] for r in result['rows']], [7, 9, 10])
        self.assertEqual(result['missingCounterRanges'], [[0, 6], [8, 8]])
        self.assertTrue(result['complete'])
        self.assertFalse(result['allCountersObserved'])
        self.assertIn('bodyHeight', result['rows'][0]['target'])

    def test_projectile_geometry_caps_selected_types_without_losing_ring_totals(self):
        memory = projectile_fixture()
        memory.put(0x90000 + 0x14B8, 0x20000)
        memory.put(0x90000 + 0x1500, 0x30000)
        try:
            row = s.snapshot(s.Reader(memory.read), 109, actor_geometry=True,
                             projectiles=((5, 545), (1, 13), (4, 317)))
        except TypeError as exc:
            self.fail(f'Projectile geometry capture unavailable: {exc}')
        self.assertEqual(row['tama'], 8)
        self.assertEqual(row['tamaGroups'], {'5/545': 4, '1/13': 2, '4/317': 1, '7/323': 1})
        samples = row['projectileSamples']
        self.assertEqual(set(samples), {'5/545', '1/13', '4/317'})
        self.assertEqual((samples['5/545']['count'], samples['5/545']['sampled'], samples['5/545']['omitted']), (4, 2, 2))
        self.assertEqual((samples['1/13']['sampled'], samples['4/317']['sampled']), (2, 1))
        first = dict(zip(s.PROJECTILE_COLUMNS, samples['5/545']['actors'][0]))
        self.assertEqual((first['actor'], first['directParent'], first['root'], first['actorType']),
                         (0x90000, 0x10000, 0x10000, 1))
        self.assertEqual((first['rock'], first['moveTarget']), (0x20000, 0x30000))
        self.assertEqual((first['entry'], first['block'], first['clock'], first['lifetimeClock'], first['blockClock']), (2, 2, 15, 67, 15))
        self.assertEqual((first['x'], first['y'], first['z'], first['bodyHeight']), (207, -3, 28, 17))
        self.assertEqual((first['moveXRaw'], first['moveYRaw'], first['moveZRaw'], first['skillSpeedRaw']), (-32768, 1024, -102, 32768))
        self.assertEqual((first['positionZRaw'], first['vzRaw'], first['gravityRaw']), (28672, -102, 51200))
        legacy = s.snapshot(s.Reader(projectile_fixture().read), 109, actor_geometry=True)
        self.assertNotIn('projectileSamples', legacy)
        self.assertEqual(len(legacy['watchedTama']), 1)

    def test_projectile_geometry_rejects_torn_parent_phase_and_native_movement(self):
        for address, value, fmt in ((0x914ac, 0x20000, '<I'), (0x915c0, 3, '<I'), (0x200028, -123, '<i')):
            with self.subTest(address=address):
                m = projectile_fixture(); reads = []
                def mutate(where, size):
                    if where == 0x91480:
                        reads.append(1)
                        if len(reads) == 2: m.put(address, value, fmt)
                m.after = mutate
                try:
                    with self.assertRaises(s.SampleRejected):
                        s.snapshot(s.Reader(m.read), 109, actor_geometry=True, projectiles=((5, 545),))
                except TypeError as exc:
                    self.fail(f'Guarded projectile geometry unavailable: {exc}')

    def test_projectile_selection_has_small_fixed_bounds_and_reports_frame_gaps(self):
        for types in (((1, 1),) * 2, ((1, 1), (1, 2), (1, 3), (1, 4)), ((-1, 2),), ((True, 2),)):
            with self.subTest(types=types):
                try:
                    with self.assertRaises(ValueError):
                        s.sample(s.Reader(projectile_fixture().read), actor_geometry=True, projectiles=types)
                except TypeError as exc:
                    self.fail(f'Bounded projectile selection unavailable: {exc}')
        try:
            with self.assertRaises(ValueError):
                s.sample(s.Reader(projectile_fixture().read), projectiles=((5, 545),))
        except TypeError as exc:
            self.fail(f'Projectile mode validation unavailable: {exc}')
        m = projectile_fixture(); clock = FakeClock(m, [(2, 0)])
        result = s.sample(s.Reader(m.read), meka=109, actor_geometry=True, projectiles=((5, 545),), end_counter=2,
                          wait_seconds=1, play_seconds=1, clock=clock.time, sleep=clock.sleep)
        self.assertEqual(result['projectileSampling']['limitPerType'], 2)
        self.assertEqual(result['projectileColumns'], s.PROJECTILE_COLUMNS)
        self.assertEqual(result['missingCounterRanges'], [[1, 1]])
        self.assertEqual(result['rows'][0]['projectileSamples']['5/545']['omitted'], 2)
        self.assertLess(len(json.dumps(result).encode()), 20000)

    def test_zero_heat_keeps_cooling_and_actor_input_diagnostics_distinct(self):
        m = fixture()
        # Native 61E310 reads cooling state independently of heat, and consumes
        # actor input copied by 6221E0. Do not infer these fields from replay.
        m.put(0x118e8, 3)
        m.put(0x11910, 0)
        m.put(0x1160c, 7)
        m.put(0x115ac, 0x80000100)
        m.put(0x115b0, 0x80000040)
        m.put(0x21910, 1200)
        row = s.snapshot(s.Reader(m.read), 109)
        self.assertEqual((row["heatRaw"], row.get("heatState"), row.get("hitstop")),
                         (0, 3, 7))
        self.assertEqual((row.get("actualEdge"), row.get("actualHeld")),
                         (0x80000100, 0x80000040))
        self.assertEqual((row["target"]["heatRaw"], row["target"].get("heatState"),
                          row["target"].get("actualEdge")), (1200, 0, 0))

    def test_snapshot_rejects_changed_tick_counter_player_and_active(self):
        for address, value, fmt in ((0x879a5c, 8, "<I"), (0x870ca0, 1, "<I"),
                                    (0x86cf88, 0x20000, "<I"), (0x870c9d, 0, "<B")):
            with self.subTest(address=address):
                m = fixture()
                m.after = lambda a, n: m.put(address, value, fmt) if a == 0x10000 else None
                with self.assertRaises(s.SampleRejected):
                    s.snapshot(s.Reader(m.read), 109)
        with self.assertRaises(s.SampleRejected):
            s.snapshot(s.Reader(fixture().read), 113)

    def test_ring_validates_closure_and_tracks_watched_actor(self):
        m = fixture()
        m.put(0x86ce8c, 1)
        m.put(0x70000, 0x71000)
        m.put(0x70004, 0x71000)
        for offset, value in ((0, 0x70000), (4, 0x70000), (8, 0x10000)):
            m.put(0x71000 + offset, value)
        m.put(0x115b8, 1)
        m.put(0x115bc, 215)
        m.put(0x115ec, 17)
        m.put(0x114ac, 0x20000)
        m.put(0x114c4, 0x20000)
        groups, watched = s.read_tama(s.Reader(m.read))
        self.assertEqual(groups, {"1/215": 1})
        self.assertEqual((watched[0]["lifetimeClock"], watched[0]["parent"]), (17, "0x20000"))

    def test_cool_gain_links_only_its_own_body_and_ice_and_keeps_signed_scalar(self):
        m = cool_gain_fixture()
        try:
            row = s.snapshot(s.Reader(m.read), 113, cool_gain=(5, 542, 543))
        except TypeError as exc:
            self.fail(f'Cool Gain snapshot unavailable: {exc}')
        self.assertEqual((row['tick'], row['counter'], row['tama']), (7, 0, 6))
        self.assertEqual(row['bodies'], [[0xa0000, 0x10000, 0x10000, 1, 1, 8, 67, -1073741614, 1]])
        self.assertEqual(row['linkedIce'], [[0x90000, 0xa0000, 0x10000, 5, 5, 8, 67, 0, 1]])
        self.assertEqual([(item[0], item[1]) for item in row['unlinkedIce']],
                         [(0xb0000, 0xe0000), (0xc0000, 0)])
        m.put(0x3002c, 109)
        with self.assertRaises(s.SampleRejected):
            s.snapshot(s.Reader(m.read), 113, cool_gain=(5, 542, 543))

    def test_cool_gain_rejects_torn_projectile_ring_and_frame(self):
        for mutation in ('scalar', 'tick', 'counter', 'ring'):
            with self.subTest(mutation=mutation):
                m = cool_gain_fixture()
                hits = []
                def mutate(address, size):
                    if address != 0xa0000 + 0x1480:
                        return
                    hits.append(1)
                    if len(hits) == 2:
                        target, value = {'scalar': (0xa0000 + 0x17b0, 9), 'tick': (0x879a5c, 8),
                                         'counter': (0x870ca0, 7), 'ring': (0x86ce8c, 0)}[mutation]
                        m.put(target, value)
                m.after = mutate
                with self.assertRaises(s.SampleRejected):
                    try:
                        s.snapshot(s.Reader(m.read), 113, cool_gain=(5, 542, 543))
                    except TypeError as exc:
                        self.fail(f'Guarded Cool Gain snapshot unavailable: {exc}')

    def test_cool_gain_late_attach_reports_missing_counters_and_keeps_partial_rows(self):
        m = cool_gain_fixture()
        m.put(0x870ca0, 7)
        clock = FakeClock(m, [(9, 1), (10, 0)])
        try:
            result = s.sample(s.Reader(m.read), meka=113, cool_gain=(5, 542, 543), end_counter=10,
                              wait_seconds=1, play_seconds=1, clock=clock.time, sleep=clock.sleep)
        except TypeError as exc:
            self.fail(f'Cool Gain capture unavailable: {exc}')
        self.assertEqual([row['counter'] for row in result['rows']], [7, 9, 10])
        self.assertEqual(result['missingCounterRanges'], [[0, 6], [8, 8]])
        self.assertEqual(result['acceptedRows'], 3)
        self.assertTrue(result['complete'])
        self.assertFalse(result.get('allCountersObserved', True))
        self.assertNotIn('hp', result['rows'][0])

    def test_cool_gain_refuses_counters_past_the_prepared_replay(self):
        m = cool_gain_fixture()
        clock = FakeClock(m, [(11, 0)])
        result = s.sample(s.Reader(m.read), meka=113, cool_gain=(5, 542, 543), end_counter=10,
                          wait_seconds=1, play_seconds=1, clock=clock.time, sleep=clock.sleep)
        self.assertFalse(result['complete'])
        self.assertEqual(result['status'], 'counter_out_of_range')
        self.assertEqual([r['counter'] for r in result['rows']], [0])
        self.assertEqual(result['missingCounterRanges'], [[1, 10]])

    def test_ring_refuses_short_corrupt_cyclic_invalid_and_oversize(self):
        for kind in ("short", "prev", "cycle", "null", "oversize", "early", "changed"):
            with self.subTest(kind=kind):
                m = fixture()
                m.put(0x86ce8c, 1)
                m.put(0x70000, 0x71000)
                m.put(0x70004, 0x71000)
                for offset, value in ((0, 0x70000), (4, 0x70000), (8, 0x10000)):
                    m.put(0x71000 + offset, value)
                if kind == "short":
                    del m.data[0x71008]
                elif kind == "prev":
                    m.put(0x71004, 0x72000)
                elif kind == "cycle":
                    m.put(0x71000, 0x71000)
                elif kind == "null":
                    m.put(0x70000, 0)
                elif kind == "oversize":
                    m.put(0x86ce8c, 5000)
                elif kind == "early":
                    m.put(0x70000, 0x70000)
                elif kind == "changed":
                    m.after = lambda a, n: m.put(0x86ce8c, 2) if a == 0x115b8 else None
                with self.assertRaises((s.SampleRejected, OSError, ValueError)):
                    s.read_tama(s.Reader(m.read))

    def test_complete_run_latest_row_and_no_extra_input_frames_claim(self):
        m = fixture()
        clock = FakeClock(m, [(0, 1), (1, 1), (2, 0)])
        def advance(seconds):
            clock.sleep(seconds)
            m.put(0x1161c, 1999)
        result = s.sample(s.Reader(m.read), meka=109, end_counter=2,
                          wait_seconds=1, play_seconds=1, clock=clock.time, sleep=advance)
        self.assertTrue(result["complete"])
        self.assertEqual(result["status"], "complete")
        self.assertEqual(result["acceptedRows"], 3)
        self.assertEqual(result["rows"][0]["hp"], 1999)
        self.assertEqual([r["counter"] for r in result["rows"]], [0, 1, 2])
        self.assertTrue(all(t >= .005 for t in clock.sleeps))

    def test_snapshot_advance_updates_terminal_last_counter(self):
        m = fixture()
        clock = FakeClock(m, [(479, 1)])
        tick_reads = []
        def advance_between_probe_and_snapshot(address, size):
            if address == 0x879a5c:
                tick_reads.append(1)
                if len(tick_reads) == 5:
                    m.put(0x870ca0, 480)
                    m.put(0x870c9d, 0, "<B")
        m.after = advance_between_probe_and_snapshot
        result = s.sample(s.Reader(m.read), end_counter=480, wait_seconds=1, play_seconds=1,
                          clock=clock.time, sleep=clock.sleep)
        self.assertEqual((result["status"], result["complete"], result["lastCounter"]),
                         ("complete", True, 480))
        self.assertEqual([row["counter"] for row in result["rows"]], [0, 480])

    def test_regressive_terminal_snapshot_is_rejected_before_retention(self):
        m = fixture()
        clock = FakeClock(m, [(500, 1)])
        tick_reads = []
        def regress_between_probe_and_snapshot(address, size):
            if address == 0x879a5c:
                tick_reads.append(1)
                if len(tick_reads) == 5:
                    m.put(0x870ca0, 480)
                    m.put(0x870c9d, 0, "<B")
        m.after = regress_between_probe_and_snapshot
        result = s.sample(s.Reader(m.read), end_counter=480, wait_seconds=1, play_seconds=1,
                          clock=clock.time, sleep=clock.sleep)
        self.assertEqual((result["status"], result["complete"], result["lastCounter"]),
                         ("replay_reset", False, 0))
        self.assertEqual([row["counter"] for row in result["rows"]], [0])
        self.assertEqual(result["replayReset"],
                         {"stage": "snapshot", "previousCounter": 500, "counter": 480})

    def test_start_timeout_play_timeout_and_rejected_attempt_are_distinct(self):
        m = fixture()
        m.put(0x870c9d, 0, "<B")
        clock = FakeClock()
        result = s.sample(s.Reader(m.read), meka=109, end_counter=2,
                          wait_seconds=.01, play_seconds=.01, clock=clock.time, sleep=clock.sleep)
        self.assertEqual((result["status"], result["started"], result["complete"]),
                         ("start_timeout", False, False))
        m.put(0x870c9d, 1, "<B")
        clock = FakeClock()
        result = s.sample(s.Reader(m.read), meka=113, end_counter=2,
                          wait_seconds=.01, play_seconds=.01, clock=clock.time, sleep=clock.sleep)
        self.assertEqual(result["status"], "play_timeout")
        self.assertEqual(result["readErrors"][0]["counter"], 0)
        self.assertEqual(result["acceptedRows"], 0)

    def test_row_and_error_bounds_fail_without_partial_success(self):
        for expected_meka, sequence in ((109, [(1, 1), (2, 0)]), (113, [])):
            m = fixture()
            clock = FakeClock(m, sequence)
            result = s.sample(s.Reader(m.read), meka=expected_meka, end_counter=2,
                              wait_seconds=1, play_seconds=1, max_rows=1, max_errors=1,
                              clock=clock.time, sleep=clock.sleep)
            self.assertEqual(result["status"], "limit_exceeded")
            self.assertFalse(result["complete"])
            self.assertLessEqual(len(result["rows"]), 1)
            self.assertLessEqual(len(result["readErrors"]), 1)


    def test_total_retained_bytes_stop_sampling_before_large_output(self):
        m = fixture()
        clock = FakeClock(m, [(1, 1), (2, 0)])
        result = s.sample(s.Reader(m.read), meka=109, end_counter=2,
                          wait_seconds=1, play_seconds=1, max_bytes=100,
                          clock=clock.time, sleep=clock.sleep)
        self.assertEqual(result["status"], "limit_exceeded")
        self.assertFalse(result["complete"])
        self.assertEqual(result["acceptedRows"], 0)

    def test_guard_failure_retains_prior_samples_and_marks_process_error(self):
        m = fixture()
        clock = FakeClock()
        calls = []
        def guard():
            calls.append(1)
            if len(calls) > 1:
                raise ValueError("identity changed")
        result = s.sample(s.Reader(m.read), end_counter=2, wait_seconds=1, play_seconds=1,
                          guard=guard, clock=clock.time, sleep=clock.sleep)
        self.assertEqual((result["status"], result["acceptedRows"], result["complete"]),
                         ("process_error", 1, False))
        self.assertEqual(result["failure"], "identity changed")

class CaseTests(unittest.TestCase):
    def setUp(self):
        self.assertIsNotNone(s, "runtime sampler implementation missing")
        self.temp = tempfile.TemporaryDirectory(prefix="sampler-test-", dir=ROOT / "target/bhe-playable-runtime")
        self.case = Path(self.temp.name)
        self.env = patch.dict(os.environ, {"TEMP": str(self.case), "TMP": str(self.case), "TMPDIR": str(self.case)})
        self.env.start()
        (self.case / "game").mkdir()
        self.exe = self.case / "game/BaldrSky.exe"
        self.exe.write_bytes(b"fixture-only")
        self.state = {"case": str(self.case), "status": "running", "process":
                      {"pid": 123, "creation_filetime": 456, "image": str(self.exe)}}
        self.save()
        self.hash = patch.object(s, "file_record", return_value={"sha256": s.EXPECTED_SHA})
        self.hash.start()

    def tearDown(self):
        self.hash.stop()
        self.env.stop()
        self.temp.cleanup()

    def save(self):
        (self.case / "state.json").write_text(json.dumps(self.state), encoding="utf-8")

    def test_case_paths_terminal_state_identity_and_hash_refused(self):
        self.assertEqual(s.load_case(self.case)[0], self.case)
        for invalid in (ROOT, self.case / "..", "../escape", "CON"):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                s.load_case(invalid)
        for key, value in (("status", "stopped"), ("case", str(ROOT)), ("terminal", True),
                           ("owned_process_exit_confirmed", True), ("exit_code", 0)):
            original = copy.deepcopy(self.state)
            self.state[key] = value
            self.save()
            with self.assertRaises(ValueError):
                s.load_case(self.case)
            self.state = original
        self.save()
        with patch.object(s, "file_record", return_value={"sha256": "wrong"}), self.assertRaises(ValueError):
            s.load_case(self.case)
        for changes in ({"pid": 124}, {"creation_filetime": 457}, {"image": str(ROOT / "wrong.exe")}):
            live = dict(self.state["process"], **changes)
            with self.assertRaises(ValueError):
                s.verify_identity(self.state["process"], live)

    def test_cool_gain_profile_is_scoped_to_the_selected_mode(self):
        current = 'bc7e33c962a697c30d4c6f2684350c8a9a0a6fac16066a55dd1a1e1b2bc24ce9'
        with patch.object(s, 'file_record', return_value={'sha256': current}):
            with self.assertRaises(ValueError):
                s.load_case(self.case)
            try:
                self.assertEqual(s.load_case(self.case, cool_gain=True)[0], self.case)
            except TypeError as exc:
                self.fail(f'Cool Gain case validation unavailable: {exc}')
        with self.assertRaises(ValueError):
            s.load_case(self.case, cool_gain=True)

    def test_cool_gain_cli_binds_single_sou_replay_and_keeps_resource_identity(self):
        import io
        import zlib
        from contextlib import redirect_stdout, redirect_stderr
        from bhe_background_test.controller import make_plan
        save = self.case / 'docs/GIGA/BALDRSKY_DIVEX/Save'
        save.mkdir(parents=True)
        seed = bytearray(2732)
        struct.pack_into('<3I', seed, 4, 113, 0, 68)
        def block(raw):
            data = zlib.compress(raw)
            return struct.pack('<II', len(raw), len(data)) + data
        replay = save / 'Replay031.dat'
        replay.write_bytes(struct.pack('<II', 104, 3852) + block(bytes(1112)) + block(seed) + block(bytes(120 * 8)))
        plan = make_plan(replay)
        (self.case / 'background-plan.json').write_text(json.dumps(plan), encoding='utf-8')
        pac = {'size': 14, 'sha256': '1' * 64}
        (self.case / 'manifest.json').write_text(json.dumps({
            'pac_sources': ['Update3.pac'], 'game_files': {'Update3.pac': pac}}), encoding='utf-8')
        m = cool_gain_fixture()
        clock = FakeClock(m, [(119, 1), (120, 0)])
        real_sample = s.sample
        def timed_sample(reader, **kwargs):
            return real_sample(reader, **kwargs, clock=clock.time, sleep=clock.sleep)
        with (patch.object(s, 'file_record', return_value={'sha256': s.COOL_GAIN_EXE_SHA256}),
              patch.object(s, 'NativeProcess') as process, patch.object(s, 'sample', side_effect=timed_sample),
              redirect_stdout(io.StringIO()), redirect_stderr(io.StringIO())):
            process.return_value.__enter__.return_value.read = m.read
            args = ['--case', str(self.case), '--cool-gain', '5', '542', '543']
            self.assertEqual(s.main(args + ['--output', 'ice.json']), 0)
            capture = json.loads((self.case / 'ice.json').read_text(encoding='utf-8'))
            self.assertEqual(capture['replaySource']['plan'], plan)
            self.assertEqual(capture['replaySource']['manifestPacs'], {'Update3.pac': pac})
            self.assertEqual(capture['expectedExeSha256'], s.COOL_GAIN_EXE_SHA256)
            self.assertEqual(capture['requested']['endCounter'], 120)
            self.assertEqual(capture['missingCounterRanges'], [[1, 118]])
            self.assertEqual(capture['rows'][0]['bodies'][0][7], -1073741614)
            plan['input_sha256'] = '2' * 64
            (self.case / 'background-plan.json').write_text(json.dumps(plan), encoding='utf-8')
            self.assertEqual(s.main(args + ['--output', 'changed.json']), 1)
            process.assert_called_once()

    def test_actor_geometry_cli_reuses_prepared_replay_identity_without_relaxing_default(self):
        import io
        import zlib
        from contextlib import redirect_stdout, redirect_stderr
        from bhe_background_test.controller import make_plan
        save = self.case / 'docs/GIGA/BALDRSKY_DIVEX/Save'; save.mkdir(parents=True)
        seed = bytearray(2732); struct.pack_into('<3I', seed, 4, 113, 0, 68)
        def block(raw):
            compressed = zlib.compress(raw)
            return struct.pack('<II', len(raw), len(compressed)) + compressed
        replay = save / 'Replay032.dat'
        replay.write_bytes(struct.pack('<II', 104, 3852) + block(bytes(1112)) + block(seed) + block(bytes(120 * 8)))
        plan = make_plan(replay)
        (self.case / 'background-plan.json').write_text(json.dumps(plan), encoding='utf-8')
        pac = {'size': 14, 'sha256': '1' * 64}
        (self.case / 'manifest.json').write_text(json.dumps({
            'pac_sources': ['Update3.pac'], 'game_files': {'Update3.pac': pac}}), encoding='utf-8')
        m = fixture(); m.put(0x3002c, 113); m.put(0x11608, 41)
        clock = FakeClock(m, [(119, 1), (120, 0)])
        real_sample = s.sample
        def timed_sample(reader, **kwargs):
            return real_sample(reader, **kwargs, clock=clock.time, sleep=clock.sleep)
        with (patch.object(s, 'file_record', return_value={'sha256': s.COOL_GAIN_EXE_SHA256}),
              patch.object(s, 'NativeProcess') as process, patch.object(s, 'sample', side_effect=timed_sample),
              redirect_stdout(io.StringIO()), redirect_stderr(io.StringIO())):
            process.return_value.__enter__.return_value.read = m.read
            args = ['--case', str(self.case), '--actor-geometry']
            try:
                code = s.main(args + ['--output', 'geometry.json'])
            except SystemExit as exc:
                self.fail(f'Actor geometry CLI unavailable: {exc}')
            self.assertEqual(code, 0)
            capture = json.loads((self.case / 'geometry.json').read_text(encoding='utf-8'))
            self.assertEqual(capture['replaySource']['plan'], plan)
            self.assertEqual(capture['expectedExeSha256'], s.COOL_GAIN_EXE_SHA256)
            self.assertEqual(capture['requested']['meka'], 113)
            self.assertEqual(capture['rows'][0]['bodyHeight'], 41)
            self.assertEqual(capture['missingCounterRanges'], [[1, 118]])
            self.assertLess((self.case / 'geometry.json').stat().st_size, 30000)
            m = projectile_fixture(); m.put(0x3002c, 113)
            clock = FakeClock(m, [(119, 1), (120, 0)])
            process.return_value.__enter__.return_value.read = m.read
            try:
                code = s.main(args + ['--projectile', '5', '545', '--projectile', '1', '13',
                                      '--projectile', '4', '317', '--output', 'projectiles.json'])
            except SystemExit as exc:
                self.fail(f'Projectile CLI unavailable: {exc}')
            self.assertEqual(code, 0)
            sampled = json.loads((self.case / 'projectiles.json').read_text(encoding='utf-8'))
            self.assertEqual(sampled['projectileSampling']['types'], [[5, 545], [1, 13], [4, 317]])
            self.assertEqual(sampled['rows'][0]['projectileSamples']['5/545']['omitted'], 2)
            self.assertLess((self.case / 'projectiles.json').stat().st_size, 30000)
            with self.assertRaises(ValueError):
                s.load_case(self.case)
            self.assertEqual(s.main(args + ['--meka', '109', '--output', 'wrong-meka.json']), 1)
            self.assertEqual(s.main(args + ['--end-counter', '121', '--output', 'wrong-length.json']), 1)
            plan['input_sha256'] = '2' * 64
            (self.case / 'background-plan.json').write_text(json.dumps(plan), encoding='utf-8')
            self.assertEqual(s.main(args + ['--output', 'changed-input.json']), 1)
            self.assertEqual(process.call_count, 2)
        with patch.object(s, 'NativeProcess') as process, redirect_stdout(io.StringIO()), redirect_stderr(io.StringIO()):
            self.assertEqual(s.main(args + ['--output', 'old-exe.json']), 1)
            process.assert_not_called()

    def test_output_exclusive_safe_basename_and_byte_bound(self):
        for name in ("../a.json", "a/b.json", "C:a.json", "CON.json", "state.json", "a.json:stream"):
            with self.subTest(name=name), self.assertRaises(ValueError):
                s.output_path(self.case, name)
        path = s.output_path(self.case, "sample.json")
        s.write_exclusive(path, {"complete": False})
        before = path.read_bytes()
        with self.assertRaises(FileExistsError):
            s.write_exclusive(path, {})
        self.assertEqual(path.read_bytes(), before)
        self.assertFalse(before.startswith(b"\xef\xbb\xbf"))
        self.assertNotIn(b"\n", before.replace(b"\r\n", b""))
        with self.assertRaises(ValueError):
            s.write_exclusive(self.case / "large.json", {"x": "x" * 50}, max_bytes=20)
        self.assertFalse((self.case / "large.json").exists())

    def test_cli_final_identity_failure_preserves_rows_and_writes_failure(self):
        from contextlib import redirect_stdout, redirect_stderr
        import io
        m = fixture()
        clock = FakeClock(m, [(1, 1), (2, 0)])
        real_sample = s.sample
        class Process:
            def __init__(self):
                self.calls = 0
            def __enter__(self):
                return self
            def __exit__(self, *args):
                pass
            def read(self, address, size):
                return m.read(address, size)
            def require_live_identity(self):
                self.calls += 1
                if self.calls == 4:
                    raise ValueError("final identity mismatch")
        def timed_sample(reader, **kwargs):
            return real_sample(reader, **kwargs, clock=clock.time, sleep=clock.sleep)
        with patch.object(s, "NativeProcess", return_value=Process()), patch.object(s, "sample", side_effect=timed_sample):
            with redirect_stdout(io.StringIO()), redirect_stderr(io.StringIO()):
                code = s.main(["--case", str(self.case), "--output", "cli.json", "--end-counter", "2"])
        result = json.loads((self.case / "cli.json").read_text(encoding="utf-8"))
        self.assertEqual((code, result["status"], result["complete"], result["acceptedRows"]),
                         (1, "process_error", False, 3))
        self.assertEqual(result["failure"], "final identity mismatch")

    @unittest.skipUnless(os.name == "nt", "Windows-specific open-denial retry")
    def test_transient_state_open_denial_retries_only_windows_permission_or_sharing(self):
        original_open = Path.open
        for code in (None, 5, 32, 33):
            with self.subTest(winerror=code):
                clock, attempts = FakeClock(), []
                denied = PermissionError(13, "owned fixture state open denied")
                if code is not None:
                    denied.winerror = code
                def open_state(path, *args, **kwargs):
                    attempts.append(1)
                    if len(attempts) <= 2:
                        raise denied
                    return original_open(path, *args, **kwargs)
                with patch.object(Path, "open", autospec=True, side_effect=open_state), \
                        patch.object(s.time, "monotonic", side_effect=clock.time), \
                        patch.object(s.time, "sleep", side_effect=clock.sleep):
                    self.assertEqual(s.read_case_state(self.case / "state.json"), self.state)
                self.assertEqual((len(attempts), len(clock.sleeps)), (3, 2))
                self.assertTrue(all(0 < delay <= .025 for delay in clock.sleeps))

    @unittest.skipUnless(os.name == "nt", "Windows-specific open-denial retry")
    def test_permanent_state_open_denial_is_bounded_and_other_errors_immediate(self):
        for code in (5, 32, 33, 2, 112):
            with self.subTest(winerror=code):
                clock = FakeClock()
                denied = PermissionError(13, "owned fixture state open denied") if code in (5, 32, 33) else OSError(5, "unrelated I/O")
                denied.winerror = code
                with patch.object(Path, "open", autospec=True, side_effect=denied) as opened, \
                        patch.object(s.time, "monotonic", side_effect=clock.time), \
                        patch.object(s.time, "sleep", side_effect=clock.sleep):
                    with self.assertRaises(s.CaseStateError) as raised:
                        s.read_case_state(self.case / "state.json")
                self.assertIs(raised.exception.__cause__, denied)
                if code in (5, 32, 33):
                    self.assertGreater(len(clock.sleeps), 0)
                    self.assertLessEqual(opened.call_count, 41)
                    self.assertLessEqual(sum(clock.sleeps), 1.000001)
                else:
                    self.assertEqual((opened.call_count, len(clock.sleeps)), (1, 0))

    @unittest.skipUnless(os.name == "nt", "requires native Windows sharing denial")
    def test_real_exclusive_file_handle_causes_open_retry_then_recovers(self):
        from ctypes import wintypes
        kernel = ctypes.WinDLL("kernel32", use_last_error=True)
        kernel.CreateFileW.argtypes = [wintypes.LPCWSTR, wintypes.DWORD, wintypes.DWORD,
                                      ctypes.c_void_p, wintypes.DWORD, wintypes.DWORD, wintypes.HANDLE]
        kernel.CreateFileW.restype = wintypes.HANDLE
        kernel.CloseHandle.argtypes = [wintypes.HANDLE]
        kernel.CloseHandle.restype = wintypes.BOOL
        path = self.case / "state.json"
        held = kernel.CreateFileW(str(path), 0x40000000, 0, None, 3, 0x80, None)
        self.assertNotEqual(held, ctypes.c_void_p(-1).value)
        released = []
        def release_fixture_handle(seconds):
            self.assertGreater(seconds, 0)
            self.assertLessEqual(seconds, .025)
            kernel.CloseHandle(held)
            released.append(1)
        try:
            with patch.object(s.time, "sleep", side_effect=release_fixture_handle):
                self.assertEqual(s.read_case_state(path), self.state)
            self.assertEqual(len(released), 1)
        finally:
            if not released:
                kernel.CloseHandle(held)

    def test_state_read_bounds_invalid_json_and_terminal_state_remain_failures(self):
        path = self.case / "state.json"
        for invalid in (b"x" * (1024 * 1024 + 1), b"{", b"[]", b"\xff"):
            with self.subTest(size=len(invalid)):
                path.write_bytes(invalid)
                with patch.object(s.time, "sleep") as sleep:
                    with self.assertRaises(s.CaseStateError):
                        s.read_case_state(path)
                    sleep.assert_not_called()
        self.state["status"] = "stopped"
        self.save()
        with self.assertRaises(s.CaseStateError):
            s.load_case(self.case)

    def test_state_read_error_is_not_retried_and_closes_stream(self):
        denied = PermissionError(13, "read failed after successful open")
        class Stream:
            def __init__(self):
                self.closed = False
            def __enter__(self):
                return self
            def read(self, size):
                raise denied
            def __exit__(self, *args):
                self.closed = True
        stream = Stream()
        with patch.object(Path, "open", return_value=stream) as opened, patch.object(s.time, "sleep") as sleep:
            with self.assertRaises(s.CaseStateError) as raised:
                s.read_case_state(self.case / "state.json")
        self.assertIs(raised.exception.__cause__, denied)
        self.assertTrue(stream.closed)
        self.assertEqual(opened.call_count, 1)
        sleep.assert_not_called()

    def test_cli_guards_pinned_process_every_loop_and_reads_state_only_at_boundaries(self):
        from contextlib import redirect_stdout, redirect_stderr
        import io
        for final_state in ("complete", "terminal", "identity"):
            with self.subTest(final_state=final_state):
                m = fixture()
                clock = FakeClock(m, [(1, 1), (2, 0)])
                real_sample, reads = s.sample, []
                class Process:
                    def __init__(self):
                        self.calls = 0
                    def __enter__(self):
                        return self
                    def __exit__(self, *args):
                        pass
                    def read(self, address, size):
                        return m.read(address, size)
                    def require_live_identity(self):
                        self.calls += 1
                        if self.calls <= 3:
                            self_test.assertEqual(len(reads), 1)
                self_test = self
                process = Process()
                def state_read(path):
                    reads.append(path)
                    if len(reads) == 2 and final_state == "terminal":
                        return dict(self.state, status="stopped")
                    if len(reads) == 2 and final_state == "identity":
                        return dict(self.state, process=dict(self.state["process"], creation_filetime=999))
                    return self.state
                def timed_sample(reader, **kwargs):
                    return real_sample(reader, **kwargs, clock=clock.time, sleep=clock.sleep)
                name = f"boundary-{final_state}.json"
                with patch.object(s, "NativeProcess", return_value=process), \
                        patch.object(s, "read_case_state", side_effect=state_read), \
                        patch.object(s, "sample", side_effect=timed_sample):
                    with redirect_stdout(io.StringIO()), redirect_stderr(io.StringIO()):
                        code = s.main(["--case", str(self.case), "--output", name, "--end-counter", "2"])
                result = json.loads((self.case / name).read_text(encoding="utf-8"))
                self.assertEqual(len(reads), 2)
                self.assertEqual(result["acceptedRows"], 3)
                if final_state != "complete":
                    self.assertEqual((code, result["status"], result["complete"]), (1, "case_state_error", False))
                    self.assertIn("terminal case" if final_state == "terminal" else "identity mismatch", result["failure"])
                    self.assertEqual(process.calls, 4)
                else:
                    self.assertEqual((code, result["status"], result["complete"]), (0, "complete", True))
                    self.assertEqual(process.calls, 5)

    def test_reparse_case_is_refused(self):
        with patch.object(Path, "is_symlink", return_value=True), self.assertRaises(ValueError):
            s.load_case(self.case)


class NativeTests(unittest.TestCase):
    def test_open_uses_read_only_bits_and_identity_failure_closes_handle(self):
        self.assertIsNotNone(s, "runtime sampler implementation missing")
        class Kernel:
            def __init__(self):
                self.access = None
                self.closed = []
            def OpenProcess(self, access, inherit, pid):
                self.access = access
                return 12
            def CloseHandle(self, handle):
                self.closed.append(handle)
        kernel = Kernel()
        identity = {"pid": 123, "creation_filetime": 456, "image": "wrong.exe"}
        with patch.object(s.NativeProcess, "current_identity", return_value=dict(identity, pid=124)):
            with self.assertRaises(ValueError):
                with s.NativeProcess(identity, kernel=kernel):
                    self.fail("identity mismatch must refuse")
        self.assertEqual(kernel.access, 0x1010)
        self.assertEqual(kernel.closed, [12])


if __name__ == "__main__":
    unittest.main()
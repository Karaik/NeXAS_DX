"""Execute the 1.08 #669 queue and the ordinary actor count in Unicorn, not a game.

Records, unit objects, map point, teams and knockouts are synthetic. Registration,
the queue loop, the per-row threshold check and CMeka's actual list insertion use
the local EXE's instructions. No process, save, graphics or sound is created.
"""
from hashlib import sha256
import json
from pathlib import Path
import struct
import unittest

try:
    import unicorn as uc
    from unicorn.x86_const import (UC_X86_REG_EAX as EAX, UC_X86_REG_ECX as ECX,
                                 UC_X86_REG_EIP as EIP, UC_X86_REG_ESP as ESP,
                                 UC_X86_REG_EBP as EBP)
except ImportError:
    uc = None


ROOT = Path(__file__).resolve().parents[2]
IMAGES = [ROOT / 'target/bhe-user-playable/game/BaldrSky.exe',
          ROOT / 'src/main/resources/bsdx_game/BaldrSky.exe']
IMAGE = next((p for p in IMAGES if p.is_file()), None)
# Only these 1.08 code fragments are loaded from the user's local game.
# The same blocks occur in both the stock image and the paged mod.
RANGES = (
    (0x402550, 0x402599), (0x464380, 0x46438b), (0x5e1970, 0x5e1a10),
    (0x5e1cf0, 0x5e1e09), (0x5ef0d0, 0x5ef2d5), (0x5ef3e0, 0x5ef54d),
    (0x5ef820, 0x5ef8a9), (0x60c070, 0x60c0b3), (0x61fa70, 0x61fbd9),
    (0x62010c, 0x620122), (0x62c6c0, 0x62c753), (0x62d430, 0x62d457),
    (0x62d7e6, 0x62d7f3), (0x65b1e0, 0x65b298), (0x65b3b4, 0x65b3cf),
    (0x670890, 0x6708ce), (0x673210, 0x67321b),
)
DIGEST = '150c5a18b6e5e1979bd1bd6696c3650c1afabdb8e48d38b0ce4902bf722b5db9'
REGISTER, TICK, COUNT, PENDING, END = 0x673210, 0x5ef3e0, 0x5e1cf0, 0x5ef4c0, 0x5e1dd0
UNITS, ACTORS, FREEZE = 0x86ce20, 0x86ce58, 0x86cd4c
QUEUE = 0x200000
SLOTS = (100, 101, 102, 103)


class NightmareDefinitionTest(unittest.TestCase):
    def test_last_56_keep_the_cap_and_ps2_fights_do_not_gain_unrelated_reserves(self):
        project = json.loads((ROOT / 'src/main/resources/stage/nightmare.json').read_bytes())
        fights = [row for row in project['stages'] if row['slot'] > 100]
        self.assertEqual(list(range(101, 157)), [row['slot'] for row in fights])
        originals = {213: (4, 1), 217: (1, 0), 229: (2, 0), 230: (2, 0), 235: (3, 0)}
        for stage in fights:
            number = stage['slot'] + 100
            opening, reserves = originals.get(number, (4, 4))
            with self.subTest(stage=number):
                self.assertEqual(opening, len(stage['opening']))
                self.assertEqual([(3, 0, 1)] * reserves, [
                    (w['remaining'], w['delay'], len(w['enemies'])) for w in stage['waves']])
                opponents = stage['opening'] + [w['enemies'][0] for w in stage['waves']]
                self.assertEqual(opening + reserves, len({enemy['mekaId'] for enemy in opponents}))
                self.assertLessEqual(opening, 4)
                self.assertEqual(101, stage['level'])


@unittest.skipUnless(uc and IMAGE, 'Needs Unicorn and a local DiveX 1.08 game')
class NativeQueueTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        data = IMAGE.read_bytes()
        cls.parts = {a: data[a - 0x400c00:z - 0x400c00] for a, z in RANGES}
        if sha256(b''.join(cls.parts.values())).hexdigest() != DIGEST:
            raise ValueError('Unknown DX queue implementation')

    def setUp(self):
        self.vm = vm = uc.Uc(uc.UC_ARCH_X86, uc.UC_MODE_32)
        vm.mem_map(0, 0xc00000)
        for start, data in self.parts.items():
            vm.mem_write(start, data)
        self.heap = 0x300000
        self.comparisons = []
        self.arrivals = []
        for pc in (0x679348, 0x679a92, 0x437910, 0x461150, 0x614ef0, 0x61fbd9,
                   0x65b298, 0x62d457, 0x5ef21a, 0x5ef458, 0x67961e):
            vm.hook_add(uc.UC_HOOK_CODE, self.boundary, begin=pc, end=pc)
        # Native vector proxies and list sentinels. Reserve space for all four #669 rows.
        self.put(0x86cddc, QUEUE)
        self.put(QUEUE+4, 0x201000, 0, 0, 0x202000, 0x202000, 0x202010)
        self.put(0x201000, QUEUE+4)
        self.put(0x86cd1c, 256)
        self.put(0x86cf70, 0x210000)
        self.put(0x210000+3164, 1)
        self.put(0x210000+448, 0x212000, 0x212008)
        self.put(0x212000, 900, 1200)
        self.put(0x86cde4, 0x220000)
        self.put(0x220000+16, 0x221000, 0x221000+3*28)
        self.put(0x221000+28, 1)
        self.put(0x221000+56, 2)
        self.put(0x7f12ac+0x130, 0x464380)  # CMeka::isDead, only when unit flag 0x20 is set
        for address in (UNITS, ACTORS):
            proxy, head = self.alloc(4), self.alloc(12)
            self.put(proxy, address)
            self.put(head, head, head)
            self.put(address, proxy, 0, 0, 0, 0, head, 0)
        self.units = {}
        for slot in (0, 1, 2, 3, 4, *SLOTS):
            unit = self.units[slot] = self.alloc(140)
            self.put(unit+32, slot, -1, 1 if slot == 0 else 2, 103+slot%10)
            self.put(0x203000, unit)
            node = self.call(0x402550, UNITS, self.get(UNITS+20), self.get(self.get(UNITS+20)+4), 0x203000)
            self.put(self.get(node+4), node)
            self.put(self.get(UNITS+20)+4, node)
            if slot < 100:
                self.call(0x62d430, unit, 900, 1200, 0, 0)
        self.assertEqual(self.call(COUNT), 4)

    def alloc(self, size):
        address = self.heap
        self.heap += (size+15) & ~15
        return address

    def put(self, address, *values):
        self.vm.mem_write(address, struct.pack('<' + 'I'*len(values), *(n & 0xffffffff for n in values)))

    def get(self, address):
        return struct.unpack('<I', self.vm.mem_read(address, 4))[0]

    def call(self, pc, this=0, *args):
        stack, stop = 0x1e0000, 0x1f0000
        self.put(stack, stop, *args)
        self.vm.reg_write(ECX, this)
        self.vm.reg_write(ESP, stack)
        self.vm.emu_start(pc, stop, count=50000)
        self.assertEqual(self.vm.reg_read(EIP), stop)
        return self.vm.reg_read(EAX)

    def boundary(self, vm, pc, size, data):
        read, write = vm.reg_read, vm.reg_write
        stack = read(ESP)

        def finish(clear=0, result=0):
            write(EAX, result)
            write(ESP, stack+4+clear)
            write(EIP, self.get(stack))

        if pc == 0x679348:  # malloc
            finish(result=self.alloc(self.get(stack+4)))
        elif pc == 0x679a92:  # fixed map point
            finish()
        elif pc == 0x437910:  # resource lookup
            finish(4, 0x204000)
        elif pc == 0x461150:  # graphics parameters
            finish()
        elif pc == 0x614ef0:  # base actor writes its supplied team and default HP
            self.put(read(ECX)+0x1594, self.get(stack+12))
            self.put(read(ECX)+0x161c, 1000)
            finish(12)
        elif pc == 0x61fbd9:  # CMeka already linked by 61FB45..61FB7A, skip graphics initialization
            write(EBP, self.get(stack))
            write(ESP, stack+4)
            write(EIP, 0x62010c)
        elif pc == 0x65b298:  # return the newly linked actor without rendering
            write(EIP, 0x65b3b4)
        elif pc == 0x62d457:  # attach actor pointer and skip stats/AI setup
            self.put(read(EBP), read(EAX))
            write(EIP, 0x62d7e6)
        elif pc == 0x5ef21a:  # observer after deployment, skip audio and effects
            self.arrivals.append(self.get(read(EAX)+0x1590))
            write(EIP, 0x5ef2d0)
        elif pc == 0x5ef458:  # CMP with the next queue row's threshold
            self.comparisons.append(read(EAX))
        else:
            self.fail(f'Invalid native iterator at {self.get(stack):x}')

    def enqueue(self, limits=(3, 3, 3, 3), delay=0):
        for slot, limit in zip(SLOTS, limits, strict=True):
            entry = self.call(REGISTER, 0, limit, delay, slot, -999, 0, 0)
            self.assertEqual([self.get(entry+i) for i in (0, 4, 8, 12, 36)], [0, 1, delay, limit, slot])
        self.assertEqual(self.call(PENDING, QUEUE), 4)

    def remove(self, slot):
        # Model only the external knockout: remove exactly one live CMeka
        # from the real linked-list layout used by 5E1CF0.
        actor = self.get(self.units[slot]+4)
        node = self.get(actor+0x1830)
        self.assertEqual(self.get(node+8), actor)
        after, before = self.get(node), self.get(node+4)
        self.put(before, after)
        self.put(after+4, before)
        self.put(ACTORS+24, self.get(ACTORS+24)-1)

    def tick(self):
        self.arrivals.clear()
        self.comparisons.clear()
        self.call(TICK, QUEUE)
        return self.call(COUNT)

    def test_one_slot_vacated_replenishes_one_within_that_update(self):
        self.enqueue()
        self.assertEqual(self.tick(), 4)
        self.assertEqual(self.arrivals, [])
        self.assertEqual(self.comparisons, [4])
        for old, new in zip((1, 2, 3, 4), SLOTS):
            self.remove(old)
            self.assertEqual(self.tick(), 4)
            self.assertEqual(self.arrivals, [new])
            self.assertEqual(self.comparisons, [3, 4] if new < 103 else [3])
            self.assertEqual(self.call(PENDING, QUEUE), 103-new)
            self.assertEqual(self.tick(), 4)
            self.assertEqual(self.arrivals, [])

    def test_simultaneous_losses_only_fill_vacancies(self):
        self.enqueue()
        self.remove(2)
        self.remove(4)
        self.assertEqual(self.tick(), 4)
        self.assertEqual(self.comparisons, [2, 3, 4])
        self.assertEqual(self.arrivals, [100, 101])

    def test_a_single_group_with_timer_followers_would_overfill(self):
        self.enqueue((3, 99, 99, 99))
        self.remove(1)
        self.assertEqual(self.tick(), 7)
        self.assertEqual(self.arrivals, list(SLOTS))
        self.assertEqual(self.comparisons, [3, 4, 5, 6])

    def test_zero_hp_stays_counted_until_removal_for_normal_units(self):
        self.enqueue()
        self.put(self.get(self.units[1]+4)+0x161c, 0)
        self.assertEqual(self.tick(), 4)
        self.assertEqual(self.arrivals, [])
        self.put(self.units[1]+24, 0x20)
        self.assertEqual(self.tick(), 4)
        self.assertEqual(self.arrivals, [100])

    def test_pause_and_delay_block_queue_progress(self):
        self.enqueue(delay=1)
        self.remove(1)
        self.put(FREEZE, 1)
        self.assertEqual(self.tick(), 3)
        self.assertEqual(self.comparisons, [])
        self.put(FREEZE, 0)
        self.assertEqual(self.tick(), 3)
        self.assertEqual(self.arrivals, [])
        self.assertEqual(self.tick(), 4)
        self.assertEqual(self.arrivals, [100])

    def test_no_premature_win_between_the_two_groups(self):
        self.enqueue()
        for slot in (1, 2, 3, 4):
            self.remove(slot)
        self.assertEqual(self.call(END, 0, 0) & 255, 0)
        self.assertEqual(self.tick(), 4)
        self.assertEqual(self.arrivals, list(SLOTS))
        for slot in SLOTS:
            self.remove(slot)
        self.assertEqual(self.call(END, 0, 0) & 255, 1)

"""Offline DiveX 1.08 map-history regression checks (python -B test_map_stats.py).

Run the local EXE's constructor, visit counters, unlock test and save loops inside Unicorn.
Only malloc, the two non-map constructors and stream I/O are stand-ins.
Synthetic saves and alternate row counts exist only in the emulator.
"""
from hashlib import sha256
from pathlib import Path
import struct
import unittest

try:
    import unicorn as uc
    from unicorn.x86_const import (UC_X86_REG_EAX as EAX, UC_X86_REG_EBX as EBX,
                                  UC_X86_REG_ECX as ECX,
                                  UC_X86_REG_ESI as ESI, UC_X86_REG_EDI as EDI,
                                  UC_X86_REG_EBP as EBP, UC_X86_REG_EIP as EIP,
                                  UC_X86_REG_ESP as ESP)
except ImportError:
    uc = None


ROOT = Path(__file__).resolve().parents[4]
IMAGES = [p for p in (ROOT / 'target/bhe-user-playable/game/BaldrSky.exe',
                      ROOT / 'src/main/resources/bsdx_game/BaldrSky.exe') if p.is_file()]
# Five independent vectors. Each contains one 80-byte row per MapGroup ID.
OLD, BHE, CURRENT = 372, 509, 514
WIDTH, GROUPS, GUARD = 80, 5, 0xdecafbad
STACK, OWNER, STAGE = 0x200000, 0x210000, 0x220000
ALLOC_ROWS, FILE_DELTA = 0x457bfc, 0x400c00
RANGES = (
    (0x457b61, 0x457c19), (0x45b400, 0x45b469), (0x45a290, 0x45a425),
    (0x457e00, 0x457e44), (0x458fd0, 0x45900b), (0x458c80, 0x458cae),
    (0x4586d0, 0x458700), (0x679ac0, 0x679b3a),
    (0x454afd, 0x454b72), (0x45303d, 0x4530ba), (0x453760, 0x4537c7),
    (0x5fcc01, 0x5fcc22), (0x5f6223, 0x5f6243), (0x60121b, 0x60123b),
)
DIGEST = '450e26dcdf2db7a22799bf5d02c112504872c6b9b5af38a22bc90ff953f22980'


@unittest.skipUnless(uc and IMAGES, 'Needs Unicorn and a local DiveX 1.08 game')
class MapStatsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.images = {}
        for path in IMAGES:
            data = bytearray(path.read_bytes())
            rows = struct.unpack_from('<I', data, ALLOC_ROWS - FILE_DELTA)[0]
            # Roster size and map count are independently patched immediates.
            # Check every other byte before emulating either local build.
            roster = data[0x457b9b - FILE_DELTA]
            data[0x457b9b - FILE_DELTA] = 0
            struct.pack_into('<I', data, ALLOC_ROWS - FILE_DELTA, 0)
            parts = {a: data[a - FILE_DELTA:z - FILE_DELTA] for a, z in RANGES}
            if (roster not in (103, 127) or rows not in (OLD, BHE, CURRENT)
                    or sha256(b''.join(parts.values())).hexdigest() != DIGEST):
                raise ValueError(f'Unknown DX map history implementation: {path}')
            cls.images[path] = (parts, roster, rows)

    def put(self, address, value):
        self.vm.mem_write(address, struct.pack('<I', value & 0xffffffff))

    def get(self, address):
        return struct.unpack('<I', self.vm.mem_read(address, 4))[0]

    def boundary(self, vm, pc, size, data):
        stack = vm.reg_read(ESP)
        first = self.get(stack + 4)
        clear = result = 0
        if pc == 0x679348:  # malloc; poison the heap so zero fill must come from DX
            self.assertEqual(self.length, first)
            result = 0x300000 + len(self.bases) * 0x10000
            self.bases.append(result)
            vm.mem_write(result, b'\xcc' * first)
            self.put(result - 4, GUARD)
            self.put(result + first, GUARD)
        elif pc in (0x45b260, 0x45b330):  # meka and weapon histories
            clear = 4 + (168 if pc == 0x45b260 else 208)
        elif pc == 0x454989:
            self.rejected = True
            vm.emu_stop()
            return
        elif pc == 0x76c5d0:  # read a group from the in-memory fixture
            source = self.pending.pop(0)
            self.assertEqual(len(source), self.get(stack + 8))
            vm.mem_write(first, source)
            clear = 8
        elif pc == 0x76c8b0:  # write the size of one group in bytes
            self.headers.append(first)
            clear = 4
        elif pc == 0x76c4a0:
            length = self.get(stack + 8)
            self.assertEqual(self.length, length)
            self.saved.append(bytes(vm.mem_read(first, length)))
            clear = 8
        else:
            self.fail(f'Unexpected vector error at {self.get(stack):x}')
        vm.reg_write(EAX, result)
        vm.reg_write(ESP, stack + 4 + clear)
        vm.reg_write(EIP, self.get(stack))

    def construct(self, rows, path=None):
        parts, roster, _ = self.images[path or IMAGES[0]]
        self.vm = vm = uc.Uc(uc.UC_ARCH_X86, uc.UC_MODE_32)
        vm.mem_map(0, 0xd00000)
        for pc, code in parts.items():
            vm.mem_write(pc, bytes(code))
        vm.mem_write(0x457b9b, bytes([roster]))
        self.put(ALLOC_ROWS, rows)
        self.length = rows * WIDTH
        self.bases, self.headers, self.saved = [], [], []
        self.rejected = False
        for pc in (0x679348, 0x45b260, 0x45b330, 0x454989, 0x76c5d0, 0x76c8b0, 0x76c4a0, 0x67961e):
            vm.hook_add(uc.UC_HOOK_CODE, self.boundary, begin=pc, end=pc)
        vm.reg_write(ESP, STACK)
        vm.reg_write(EBX, OWNER)
        vm.mem_write(STACK, b'\xcc' * 512)
        vm.emu_start(0x457b61, 0x457c19, count=200000)
        self.assertEqual(vm.reg_read(EIP), 0x457c19)
        self.assertEqual(vm.reg_read(ESP), STACK)
        self.assertEqual(len(self.bases), GROUPS)
        for index, base in enumerate(self.bases):
            vector = OWNER + 0x51ec + index * 24
            self.assertEqual((self.get(vector), self.get(vector + 4)), (base, base + self.length))
            self.assertEqual(bytes(vm.mem_read(base, self.length)), bytes(self.length))
        self.check_guards()

    def check_guards(self):
        for base in self.bases:
            self.assertEqual((self.get(base - 4), self.get(base + self.length)), (GUARD, GUARD))

    def test_local_image_allocations(self):
        for path, (_, _, rows) in self.images.items():
            with self.subTest(path=path, rows=rows):
                self.construct(rows, path)

    def test_hell_battle_and_survival_use_the_full_map_id(self):
        # The old allocation is deliberately followed by scratch RAM in the VM
        # so the first invalid write is observable without a real heap overrun.
        for rows in (OLD, CURRENT):
            self.construct(rows)
            vm, base = self.vm, self.bases[0]
            self.put(0x86ce00, STAGE)
            self.put(0x86cdc8, base)
            for start, end, addend in ((0x5fcc01, 0x5fcc22, EBX),
                                       (0x5f6223, 0x5f6243, EDI),
                                       (0x60121b, 0x60123b, ESI)):
                outside = []
                for reg in (EBX, EDI, EBP, ESI):
                    vm.reg_write(reg, int(reg == addend))
                for map_id in range(-1, CURRENT):
                    self.put(STAGE + 0x38, map_id)
                    target = base + map_id * WIDTH + 8
                    before = self.get(target)
                    vm.emu_start(start, end, count=32)
                    self.assertEqual(vm.reg_read(EIP), end)
                    self.assertEqual(self.get(target), before + int(map_id >= 0))
                    if map_id >= 0:
                        address = vm.reg_read(EAX)
                        self.assertEqual(address, target)
                        if address >= base + self.length:
                            outside.append(map_id)
                self.assertEqual(outside, list(range(rows, CURRENT)))
            self.check_guards()

    def test_unlock_looks_for_a_visit_in_any_group(self):
        self.construct(CURRENT)

        def unlocked(map_id):
            stop = 0x1f0000
            self.put(STACK, stop)
            self.put(STACK + 4, map_id)
            self.vm.reg_write(ESP, STACK)
            self.vm.reg_write(ECX, OWNER)
            self.vm.emu_start(0x453760, stop, count=256)
            self.assertEqual(self.vm.reg_read(EIP), stop)
            return self.vm.reg_read(EAX) & 255

        self.assertEqual(unlocked(220), 1)  # stock exception, even on a fresh save
        for map_id in (219, OLD - 1, OLD, BHE - 1, BHE, CURRENT - 1):
            for base in self.bases:
                self.assertEqual(unlocked(map_id), 0)
                self.put(base + WIDTH * map_id + 8, 1)
                self.assertEqual(unlocked(map_id), 1)
                self.put(base + WIDTH * map_id + 8, 0)
        self.check_guards()

    def test_save_migration_and_downgrade(self):
        for old, new in ((OLD, CURRENT), (BHE, CURRENT), (CURRENT, CURRENT),
                         (CURRENT, CURRENT + 1), (CURRENT, BHE), (CURRENT, OLD)):
            with self.subTest(old=old, new=new):
                self.construct(new)
                vm = self.vm
                sources = [bytes([index + 1]) * (old * WIDTH) for index in range(GROUPS)]
                self.pending = sources.copy()
                vm.reg_write(ESI, OWNER)
                vm.reg_write(EAX, old * WIDTH)
                vm.emu_start(0x454afd, 0x454b72, count=5000)
                self.check_guards()
                self.assertEqual(self.rejected, old > new)
                if old > new:
                    self.assertEqual(self.pending, sources)
                    continue
                self.assertEqual(vm.reg_read(EIP), 0x454b72)
                self.assertEqual(self.pending, [])
                expected = [s + bytes((new - old) * WIDTH) for s in sources]
                for base, group in zip(self.bases, expected, strict=True):
                    self.assertEqual(bytes(vm.mem_read(base, self.length)), group)
                # Record a Hell visit to the last imported map before saving.
                self.put(0x86ce00, STAGE)
                self.put(0x86cdc8, self.bases[-1])
                self.put(STAGE + 0x38, CURRENT - 1)
                vm.reg_write(EBX, 1)
                vm.reg_write(EDI, 0)
                vm.emu_start(0x5fcc01, 0x5fcc22, count=32)
                offset = (CURRENT - 1) * WIDTH + 8
                last = bytearray(expected[-1])
                last[offset] += 1
                expected[-1] = bytes(last)
                vm.reg_write(ESI, OWNER)
                vm.emu_start(0x45303d, 0x4530ba, count=5000)
                self.assertEqual(vm.reg_read(EIP), 0x4530ba)
                self.assertEqual(self.headers, [new * WIDTH])
                self.assertEqual(self.saved, expected)
                self.check_guards()


if __name__ == '__main__':
    unittest.main()

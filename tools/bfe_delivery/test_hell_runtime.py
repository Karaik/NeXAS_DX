"""Cross-check the native CPU opening and tail rows against the emitted bytecode."""
from pathlib import Path
import struct
import unittest
import sys

from test_selector import uc, number

BASE = 0xce1440
SOURCE = Path(__file__).with_name("hell_runtime.asm")
RESOURCE = SOURCE.resolve().parents[2] / "src/main/resources/exe/hell_runtime.hex"
CODE = bytes.fromhex(RESOURCE.read_text("ascii"))
GATE, WINS, ATTEMPTS, COPY_PLUGINS, EXIT_TIMER, SAVE_PLUGIN = struct.unpack_from("<6I", CODE)


def assemble():
    import keystone
    asm = keystone.Ks(keystone.KS_ARCH_X86, keystone.KS_MODE_32)
    source = "\n".join(line.partition(";")[0].strip() for line in SOURCE.read_text("utf-8").splitlines())
    return bytes(asm.asm(source, addr=BASE)[0])


@unittest.skipUnless(uc, "Unicorn 2.x is required for x86 menu tests")
class TestRuntime(unittest.TestCase):
    def setUp(self):
        machine = self.machine = uc.Uc(uc.UC_ARCH_X86, uc.UC_MODE_32)
        machine.mem_map(0x200000, 0xb00000)
        machine.mem_write(BASE, CODE)
        self.stack, self.stop = 0x320000, 0x380000
        self.reg = uc.x86_const

    def put(self, address, value):
        self.machine.mem_write(address, number(value))

    def test_opening_is_local_to_added_hell_enemies(self):
        machine, r = self.machine, self.reg
        def delayed(actor, counter, team=2, mode=6, recording=1):
            self.put(0x86cd58, mode)
            self.put(0x86cd5c, 4)
            self.put(0x870c9c, recording)
            self.put(0x870ca0, counter)
            self.put(0x360004, 0x370000)
            self.put(0x371594, team)
            self.put(0x370158, 0x375000)
            self.put(0x37502c, actor)
            self.put(self.stack, self.stop)
            machine.reg_write(r.UC_X86_REG_ECX, 0x360000)
            machine.reg_write(r.UC_X86_REG_ESP, self.stack)
            machine.emu_start(GATE, self.stop, count=45)
            if machine.reg_read(r.UC_X86_REG_EIP) == self.stop:
                self.assertEqual(machine.reg_read(r.UC_X86_REG_ESP), self.stack + 12)
                self.assertEqual(machine.reg_read(r.UC_X86_REG_EAX), 0xffffffff)
                return True
            return False

        self.machine.mem_write(0x660120, b"\xeb\xfe")
        for actor in range(103, 127):
            self.assertTrue(delayed(actor, 182))
            self.assertTrue(delayed(actor, 240, recording=256))
            self.assertFalse(delayed(actor, 241))
            self.assertFalse(delayed(actor, 182, team=1))
            self.assertFalse(delayed(actor, 182, mode=2))
            self.assertFalse(delayed(actor, 182, recording=0))
        self.put(0x86cf88, 0x390000)
        self.put(0x3714b8, 0x390000)
        self.put(0x39161c, 1)
        self.assertFalse(delayed(117, 2000))
        self.put(0x39161c, 0)
        self.assertFalse(delayed(117, 2000))
        self.put(0x8755ac, 0x26)
        self.assertTrue(delayed(117, 2000))
        self.put(0x86cd24, 2)
        self.put(0x8701d4, 0x4e580100)
        self.assertFalse(delayed(117, 2000, recording=256))
        self.put(0x8755ac, 0x2a)
        self.put(0x8701d4, 0x4e580104)
        self.assertTrue(delayed(117, 2000, recording=256))
        self.put(0x86cd24, 0)
        self.put(0x8755ac, 0x26)
        self.put(0x3714b8, 0x395000)
        self.assertFalse(delayed(117, 2000))
        self.assertFalse(delayed(102, 182))
        self.assertFalse(delayed(127, 182))

    def test_native_quick_exit_toggle_defaults_and_scope(self):
        machine, r = self.machine, self.reg

        def invoke(entry, actor=0x390000):
            self.put(self.stack, self.stop)
            machine.reg_write(r.UC_X86_REG_ESI, actor)
            machine.reg_write(r.UC_X86_REG_ESP, self.stack)
            machine.emu_start(entry, self.stop, count=100)
            self.assertEqual(machine.reg_read(r.UC_X86_REG_EIP), self.stop)
            return machine.reg_read(r.UC_X86_REG_EAX)

        for previous, expected in ((0, 0x26), (0x20, 0x26), (0x26, 0x26), (0x2a, 0x2a)):
            self.put(0x872f54, previous)
            invoke(COPY_PLUGINS, 0x872a8c)
            self.assertEqual(machine.reg_read(r.UC_X86_REG_ECX), 307)
            self.assertEqual(machine.mem_read(0x872f54, 4), number(expected))
        self.put(0x872f58, 0x13572468)
        for block, active, expected in ((0x8750e4, 0x2a, 0x2a), (0x8750e4, 0x26, 0x26),
                                        (0x8750e4, 0x12a, 0x26), (0x874400, 0x2a, 0x26)):
            self.put(0x872f54, 0x26)
            self.put(0x390210, block)
            self.put(block + 1224, active)
            self.assertEqual(invoke(SAVE_PLUGIN), 8)
            self.assertEqual(machine.mem_read(0x872f54, 4), number(expected))
            self.assertEqual(machine.mem_read(0x872f58, 4), number(0x13572468))
        self.put(0x86cf88, 0x390000)
        for enabled, hp, expected in [(False, 0, 77), (True, 1, 77), (True, 0, 0xfffffc19)]:
            self.put(0x8755ac, 0x26 if enabled else 0x2a)
            self.put(0x39161c, hp)
            self.put(0x391618, 2000)
            self.put(0x391908, 77)
            self.assertEqual(invoke(EXIT_TIMER), expected)
        self.put(0x391908, 77)
        self.put(0x86cd58, 2)
        self.assertEqual(invoke(EXIT_TIMER), 77)
        self.put(0x86cd58, 6)
        self.put(0x86cd23, 1)
        self.assertEqual(invoke(EXIT_TIMER), 77)
        self.put(0x86cd23, 0)
        self.put(0x3918a4, 20)
        self.assertEqual(invoke(EXIT_TIMER), 77)
        self.put(0x3918a4, 121)
        self.put(0x391618, 0)
        self.assertEqual(invoke(EXIT_TIMER), 77)
        self.put(0x391618, 2000)
        self.put(0x391908, 0xfffffc1a)  # -998 is another native removal reason
        self.assertEqual(invoke(EXIT_TIMER), 0xfffffc1a)
        self.put(0x391908, 77)
        self.put(0x86cf88, 0x370000)
        self.assertEqual(invoke(EXIT_TIMER), 77)

    def test_replay_tail_remembers_exit_without_moving_gear_or_changing_live_preferences(self):
        machine, r = self.machine, self.reg
        save_seed, = struct.unpack_from("<I", CODE, 24)
        self.assertIn(save_seed, range(BASE + 28, BASE + len(CODE)))
        self.assertLessEqual(len(CODE), 0x600 - 0x440)
        seed = self.stack + 0x14  # CALL entered with ESP one word below the native function
        pilot = 0x390000
        self.put(0x86cf88, pilot)
        self.put(pilot + 0x1618, 2000)
        self.put(pilot + 0x161c, 0)
        self.put(0x86cd58, 6)
        self.put(0x872f54, 0x126)
        raw = bytes(i % 251 for i in range(2732))

        def call(ip):
            self.put(self.stack, self.stop)
            machine.reg_write(r.UC_X86_REG_ESP, self.stack)
            machine.emu_start(ip, self.stop, count=512)
            self.assertEqual(self.stop, machine.reg_read(r.UC_X86_REG_EIP))
            self.assertEqual(self.stack + 4, machine.reg_read(r.UC_X86_REG_ESP))

        def timer(player, playback, marker):
            self.put(0x8755ac, player)
            self.put(0x86cd24, playback)
            self.put(0x8701d4, marker)
            self.put(pilot + 0x1908, 77)
            machine.reg_write(r.UC_X86_REG_ESI, pilot)
            call(EXIT_TIMER)
            self.assertEqual(machine.mem_read(0x8755ac, 4), number(player))
            self.assertEqual(machine.mem_read(0x872f54, 4), number(0x126))
            return machine.reg_read(r.UC_X86_REG_EAX)

        for choice in (0x26, 0x2a):
            self.put(0x8755ac, choice)
            self.put(seed + 2732, 0x13572468)
            machine.mem_write(seed, raw)
            machine.mem_write(0x8750e4, raw[0:1224])
            machine.reg_write(r.UC_X86_REG_ECX, 306)
            machine.reg_write(r.UC_X86_REG_ESI, 0x8750e4)
            call(save_seed)
            marker = 0x4e580100 | (choice & 4)
            expected = raw[:36] + raw[:1224] + raw[1260:-4] + number(marker)
            self.assertEqual(expected, machine.mem_read(seed, 2732))
            self.assertEqual(number(0x13572468), machine.mem_read(seed + 2732, 4))
            self.assertEqual(0, machine.reg_read(r.UC_X86_REG_ECX))
            self.assertEqual(seed + 1260, machine.reg_read(r.UC_X86_REG_EDI))
            for live in (0x26, 0x2a):
                for playback in (1, 2, 3, 4):
                    self.assertEqual(timer(live, playback, marker), 0xfffffc19 if choice & 4 else 77)
                    for legacy in (0, 4, 0xffffffff, 0x4e580204):
                        self.assertEqual(timer(live, playback, legacy), 77)
                self.assertEqual(timer(live, 0, marker), 0xfffffc19 if live & 4 else 77)

    def test_extra_scores_are_sums_of_persisted_player_words(self):
        machine, r = self.machine, self.reg
        self.put(0x875f54, 0x400000)
        self.put(0x875f58, 0x400000 + 4336 * 127)
        for getter, offset, expected in ((WINS, 4224, 9), (ATTEMPTS, 4248, 17)):
            for actor in range(127):
                vector = 0x400000 + 4336 * actor + offset
                array = 0x500000 + (actor * 2 + (getter == WINS)) * 512
                self.put(vector + 12, array)
                self.put(vector + 16, array + (512 if actor != 35 else 4))
                machine.mem_write(array, struct.pack("<256H", *([expected if actor in (35, 126) else 0] * 256)))
            for row in (139, 149, 199, 255, 256, 0xffffffff):
                machine.reg_write(r.UC_X86_REG_EBP, self.stack)
                machine.reg_write(r.UC_X86_REG_ESP, self.stack - 4)
                self.put(self.stack + 4, self.stop)
                self.put(self.stack + 8, row)
                machine.emu_start(getter, self.stop, count=4096)
                self.assertEqual(machine.reg_read(r.UC_X86_REG_EIP), self.stop)
                self.assertEqual(machine.reg_read(r.UC_X86_REG_EAX), expected if row < 256 else 0)


class SourceTest(unittest.TestCase):
    def test_rebuild(self):
        try:
            self.assertEqual(assemble(), CODE)
        except ImportError:
            self.skipTest("Keystone is required for the native source comparison")


if __name__ == "__main__":
    if sys.argv[1:] == ["--assemble"]:
        text = assemble().hex()
        RESOURCE.write_bytes("".join(text[i:i + 96] + "\r\n" for i in range(0, len(text), 96)).encode("ascii"))
    else:
        unittest.main()

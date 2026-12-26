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
GATE, WINS, ATTEMPTS = struct.unpack_from("<3I", CODE)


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
        self.assertFalse(delayed(102, 182))
        self.assertFalse(delayed(127, 182))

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

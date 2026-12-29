"""Run with python -B tools/bfe_delivery/runtime/test_selector.py.

The game and production builds do not need an assembler. To regenerate the
textual Java resource after editing selector.asm, pass --assemble (Keystone
0.9.2). The native tests also require Unicorn 2.x and never launch the game.
"""
from pathlib import Path
import struct
import sys
import unittest

SOURCE = Path(__file__).with_name("selector.asm")
RESOURCE = SOURCE.resolve().parents[3] / "src/main/resources/exe/selector.hex"
BASE = 0xce1000
PROGRAM = bytes.fromhex(RESOURCE.read_text("ascii"))
ENTRIES = struct.unpack_from("<10I", PROGRAM)


def assemble():
    import keystone
    asm = keystone.Ks(keystone.KS_ARCH_X86, keystone.KS_MODE_32)
    source = "\n".join(line.partition(";")[0].strip() for line in SOURCE.read_text("utf-8").splitlines())
    return bytes(asm.asm(source, addr=BASE)[0])


def regenerate():
    text = assemble().hex()
    RESOURCE.write_bytes("".join(text[i:i + 96] + "\r\n" for i in range(0, len(text), 96)).encode("ascii"))


try:
    import unicorn as uc
    from unicorn.x86_const import (UC_X86_REG_EAX as EAX, UC_X86_REG_EBX as EBX, UC_X86_REG_ECX as ECX,
                                   UC_X86_REG_EIP as EIP, UC_X86_REG_ESP as ESP)
except ImportError:
    uc = None


def number(value):
    return struct.pack("<I", value)


@unittest.skipUnless(uc, "Unicorn 2.x is required for x86 menu tests")
class TestSelector(unittest.TestCase):
    # Recreate just this routine's contracts. No copyrighted game image is distributed.
    SYS, ITEMS, TABLE, STACK, STOP = 0x300000, 0x310000, 0x350000, 0x360000, 0x370000

    def setUp(self):
        machine = self.machine = uc.Uc(uc.UC_ARCH_X86, uc.UC_MODE_32)
        machine.mem_map(0x200000, 0xb00000)
        machine.mem_write(BASE, PROGRAM)
        machine.mem_write(0x728290, b"\xc3")  # input buffers are populated by the test
        self.put(0xbe8634, 1)
        self.put(0x879a0c, self.SYS)
        self.put(0x879a10, 64)
        self.put(0xbf228c, self.TABLE)
        for i in range(94):
            p = self.item(i)
            self.put(self.TABLE + 12 * (697 + i), p)
            self.put(p, 0x7e8194)
            self.put(p + 0x9c, 697 + i)
            self.put(p + 0x154, 310 + i % 10 * 50)
            self.put(p + 0x1a0, i + 33)
        self.put(BASE, 94)
        self.put(self.SYS + 0x24, self.item(0))

    def item(self, i):
        return self.ITEMS + i * 0x200

    def put(self, address, value):
        self.machine.mem_write(address, number(value))

    def read(self, address):
        return struct.unpack("<I", self.machine.mem_read(address, 4))[0]

    def run_entry(self, index, stop, *args):
        self.machine.reg_write(ESP, self.STACK)
        self.machine.reg_write(EBX, self.SYS)
        self.machine.mem_write(self.STACK, b"".join(number(n) for n in (self.STOP, *args)))
        self.machine.emu_start(ENTRIES[index], stop, count=10000)
        self.assertEqual(self.machine.reg_read(EIP), stop)

    def test_all_movements_on_every_built_roster(self):
        for size in (82, 85, 88, 90, 94):
            self.put(BASE, size)
            for i in range(size):
                column = list(range(i % 10, size, 10))
                start = i - i % 10
                row = list(range(start, min(start + 10, size)))
                self.put(self.SYS + 0x24, self.item(i))
                for direction, ring in enumerate((column, column, row, row)):
                    expected = ring[(ring.index(i) + (1 if direction % 2 else -1)) % len(ring)]
                    args = (direction,) if direction < 2 else (self.SYS, direction, 1, 58, 0, 1, 1, 0, 0)
                    self.run_entry(4 if direction < 2 else 9, 0x798540, *args)
                    self.assertEqual(self.machine.reg_read(ECX), self.SYS)
                    self.assertEqual(self.read(self.machine.reg_read(ESP) + 4), 697 + expected,
                                     (size, i, direction))

    def test_page_masks_and_identity(self):
        for index in (0, 93, 70, 69):
            self.machine.reg_write(EAX, index)
            self.run_entry(8, self.STOP)
            for i in range(94):
                p = self.item(i)
                active = (index < 70) == (i < 70)
                self.assertEqual(self.read(p + 0x148), 58 if active else 0xffffffff)
                self.assertEqual(self.read(p + 0x14c), 64 if active else 0)
                self.assertEqual(self.read(p + 0xa0), self.read(p + 0x154) + (0 if active else 1600))
                self.assertEqual(self.read(p + 0x1a0), i + 33)

    def test_dispatch_is_local_to_this_picker(self):
        for i in (0, 69, 70, 89, 92, 93):
            self.machine.mem_write(0x7aa9f4 + 40 + i, b"\x19")
            for enabled, actor, result in [(1, True, 11), (0, True, 25), (1, False, 25)]:
                self.put(0xbe8634, enabled)
                self.put(self.item(i), 0x7e8194 if actor else 0x7ef000)
                self.machine.reg_write(EAX, 40 + i)
                self.run_entry(5, self.STOP)
                self.assertEqual(self.machine.reg_read(EAX), result)

    def test_page_keys_wheel_and_tabs_do_not_confirm_an_actor(self):
        for start in (0, 9, 69, 70, 93):
            on_first = start < 70
            for key, value in [(0x877159, 128), (0x877161, 128), (0x876f84, 120), (0x876f7f, 1)]:
                self.put(self.SYS + 0x24, self.item(start))
                self.put(self.item(0) + 0x14c, 64 if on_first else 0)
                self.put(0x876f8c, 170 if on_first else 85)
                self.put(0x876f88, 463)
                self.machine.mem_write(key, bytes([value]))
                self.run_entry(6, 0x798540)
                self.assertEqual(self.read(self.machine.reg_read(ESP) + 4), 697 + start % 10 + (70 if on_first else 0))
                self.assertEqual(self.machine.mem_read(key, 1), bytes(1))

    def test_screen_change_returns_control_to_the_native_handlers(self):
        self.put(0xbe8634, 0)
        self.run_entry(4, 0x798f40, 0)
        self.run_entry(9, 0x798c40, self.SYS, 2)
        self.machine.mem_write(0x877159, b"\x80")
        self.run_entry(6, self.STOP)
        self.assertEqual(self.machine.mem_read(0x877159, 1), b"\x80")


class TestSource(unittest.TestCase):
    def test_rebuild(self):
        try:
            self.assertEqual(assemble(), PROGRAM)
        except ImportError:
            self.skipTest("Keystone is required to reassemble selector.asm")


if __name__ == "__main__":
    if sys.argv[1:] == ["--assemble"]:
        regenerate()
    else:
        unittest.main()

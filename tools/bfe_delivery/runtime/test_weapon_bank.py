"""Exercise player table allocation boundaries and DX's actual scrolling and usage paths.

Unicorn runs only instructions from the reviewed local 1.08 image and our
read-only extension. No game window, save directory or user input is involved.
"""
from pathlib import Path
import json
import struct
import unittest

from .test_hell_runtime import BASE, CODE
from .test_selector import uc

ROOT = Path(__file__).resolve().parents[3]
STOCK = ROOT / "src/main/resources/ida-reverse/BaldrSky.exe"
LATEST = ROOT / "target/bfe-neko-builds/latest.json"
TEMPLATE, SIZE_AX, SIZE_DI, LOAD_ROWS, LOAD_USAGE, HISTORY, RESUME = struct.unpack_from("<7I", CODE, 13 * 4)
RETURN, SP = 0x401000, 0x10078000
GEAR, PLAYER, SCENE, MEK, STATS, USAGE, STATUS, SAVE, LIST, SCROLL = (
    0x10000000 + i * 0x10000 for i in range(10))


class PlayerTables(unittest.TestCase):
    def setUp(self):
        self.m = uc.Uc(uc.UC_ARCH_X86, uc.UC_MODE_32)
        self.m.mem_map(0x400000, 0x900000)
        self.m.mem_map(GEAR, 0x100000)
        self.m.mem_write(BASE, CODE)
        self.r = uc.x86_const

    def write(self, at, *values):
        self.m.mem_write(at, struct.pack(f"<{len(values)}I", *(i & 0xffffffff for i in values)))

    def read(self, at):
        return struct.unpack("<I", self.m.mem_read(at, 4))[0]

    def reg(self, name):
        return self.m.reg_read(getattr(self.r, "UC_X86_REG_" + name))

    def call(self, start, end=RETURN, **registers):
        self.write(SP, RETURN)
        for name, value in dict(ESP=SP, **registers).items():
            self.m.reg_write(getattr(self.r, "UC_X86_REG_" + name), value)
        self.m.emu_start(start, end, count=12000)
        self.assertEqual(self.reg("EIP"), end, hex(self.reg("EIP")))


@unittest.skipUnless(uc, "Unicorn 2.x required")
class WeaponBankTest(PlayerTables):
    def test_native_save_prefix_is_consistent_for_header_bounds_and_payload(self):
        for size in (0, 1, 152, 153, 154, 211, 256):
            for entry, register in ((SIZE_AX, "EAX"), (SIZE_DI, "EDI")):
                self.call(entry, **{register: size})
                self.assertEqual(self.reg("ECX"), min(size, 153) * 96)
                self.assertEqual(self.reg(register), size)
                self.assertEqual(self.reg("ESP"), SP + 4)

    def templates(self, length):
        self.write(0x86ce04, SCENE)
        self.write(SCENE + 0x10, PLAYER, PLAYER + 4)
        self.write(PLAYER, MEK)
        self.write(MEK + 0x6c, MEK + 0x1000, MEK + 0x1000 + length * 4)
        for i in (153, 154, 255):
            item = MEK + i * 256
            self.write(MEK + 0x1000 + 4 * i, item)
            self.write(item + 0x68, i + 1, i + 3)

    def test_old_saves_rebuild_only_complete_extended_vectors(self):
        for identity in (0, 113):
            self.write(0x86cd54, identity)
            for template in (153, 155):
                self.templates(template)
                for size in (153, 210, 256):
                    self.write(SAVE + 0x52f8, STATUS, STATUS + size * 96)
                    self.write(SAVE + 0x5374, USAGE, USAGE + size * 4)
                    self.m.mem_write(STATUS, b"\xad" * (257 * 96))
                    self.m.mem_write(USAGE, b"\x7e" * (257 * 4))
                    self.call(LOAD_ROWS, ESI=SAVE, EDI=9876, EBX=LIST)
                    self.assertEqual((self.reg("ECX"), self.reg("EDI"), self.reg("EBX")), (STATUS, 9876, LIST))
                    self.call(LOAD_USAGE, EBX=SAVE, EDI=4567, EBP=LIST)
                    self.assertEqual((self.reg("EDX"), self.reg("EDI"), self.reg("EBP")), (USAGE, 4567, LIST))
                    for i in range(257):
                        row, count = b"\xad" * 96, b"\x7e" * 4
                        if size == 256 and 153 <= i < 256:
                            row = bytearray(96)
                            struct.pack_into("<I", row, 0, i)
                            count = bytes(4)
                        self.assertEqual(self.m.mem_read(STATUS + 96*i, 96), row, i)
                        self.assertEqual(self.m.mem_read(USAGE + 4*i, 4), count, i)

    def test_resume_uses_the_player_read_after_the_equipment_block(self):
        self.write(0x875fa0, STATUS, STATUS + 256*96)
        self.write(STATUS + 25*96 + 8, 36, 10, 11)
        self.write(STATUS + 53*96 + 8, 30, 10, 12)
        self.templates(256)
        for actor in (113, 0, 113):
            self.write(0x86cd54, actor)
            self.call(RESUME, 0x5e1060, ECX=PLAYER)
            self.assertEqual(self.reg("ESP"), SP)
            self.assertEqual(self.read(STATUS + 255*96 + 16), 258)
            self.assertEqual(self.read(STATUS + 255*96 + 4), 0 if actor else 2)
            for dst, src in ((153, 25), (154, 53)):
                self.assertEqual(self.read(STATUS + dst*96 + 4), 0 if actor else 2)
                self.assertEqual(self.m.mem_read(STATUS + dst*96 + 8, 12),
                                 self.m.mem_read(STATUS + src*96 + 8, 12))

    def test_template_and_development_statistics_are_distinct(self):
        self.templates(256)
        self.write(0x86cd54, 0)
        for i in (0, 152, 153, 154, 155, 210, 255):
            self.call(TEMPLATE, 0x4566ce if i < 153 else 0x45679d, ECX=STATUS, EDI=i*96, ESI=i)
            if i < 153:
                self.assertEqual(self.reg("ECX"), SCENE)
            else:
                self.assertEqual(self.read(STATUS + 96*i + 16), i+3 if i in (153, 154, 255) else 0)
            self.write(GEAR+0x50, i)
            self.write(SCROLL, LIST)
            # Original CMeka::isPlayerKou() would return true for this mock.
            self.write(LIST+0x140, 0x410000)
            self.m.mem_write(0x410000, b"\xb8\x01\x00\x00\x00\xc3")
            self.call(HISTORY, ECX=SCROLL, ESI=GEAR)
            self.assertEqual(self.reg("EAX"), int(i < 153))


@unittest.skipUnless(uc and STOCK.is_file(), "Local DiveX 1.08 and Unicorn required")
class NativeWeaponTest(PlayerTables):
    @classmethod
    def setUpClass(cls):
        cls.stock = STOCK.read_bytes()

    def install(self, image):
        # Map only raw PE section data. The zero-filled tail is already mapped.
        pe = struct.unpack_from("<I", image, 0x3c)[0]
        count = struct.unpack_from("<H", image, pe+6)[0]
        table = pe + 24 + struct.unpack_from("<H", image, pe+20)[0]
        self.assertEqual(struct.unpack_from("<I", image, pe+52)[0], 0x400000)
        for i in range(count):
            va, size, offset = struct.unpack_from("<3I", image, table + i*40 + 12)
            if size:
                self.m.mem_write(0x400000 + va, image[offset:offset+size])

    def test_every_last_page_button_and_the_empty_row(self):
        self.install(self.stock)
        self.write(0x875fa0, STATUS, STATUS + 256*96)
        items = LIST + 0x1000
        self.write(SP+0x34, LIST)
        for count in (153, 154, 211, 213, 256):
            self.write(items, *range(count), -1)
            self.write(LIST+0x488, items, items + (count+1)*4)
            for cols in (1, 2, 3):
                self.call(0x4bedf9, 0x4bee0f, EDI=LIST, EBP=cols-1)
                total = self.reg("EAX")
                self.assertEqual(total, (count+cols)//cols)
                self.write(SCROLL+0xd8, total)
                self.write(SCROLL+0x18c, 999, 20)
                self.call(0x467bdb, 0x467c15, ESI=SCROLL, EBX=0)
                offset = self.read(SCROLL+0x18c)
                self.assertEqual(offset, total - 20)
                self.write(0x877454, offset)
                for row in range(20):
                    self.write(SP+0x14, 374+row)
                    for col in range(cols):
                        k = (offset+row)*cols + col
                        self.call(0x4bfba0, 0x4bfdc5 if k > count else 0x4bfc55, EAX=cols, ECX=col)
                        if k <= count:
                            self.assertEqual(self.reg("EDI"), STATUS+96*k if k < count else 0)

    def test_unmodified_dx_bounds_checks_still_reject_the_first_missing_row(self):
        self.install(self.stock)
        for n in (153, 211, 256):
            self.write(0x875fa0, STATUS, STATUS + n*96)
            self.write(0x87601c, USAGE, USAGE + n*4)
            self.call(0x4bfc1d, 0x4bfc55, ESI=n-1)
            self.assertEqual(self.reg("EDI"), STATUS+(n-1)*96)
            self.call(0x4bfc1d, 0x4bfc40, ESI=n)
            self.write(SP+4, n)
            self.call(0x65b450, 0x65b465, ECX=0x876010)

    @unittest.skipUnless(LATEST.is_file(), "Run the local Neko build first")
    def test_built_exe_uses_real_native_counters_and_leaves_no_history_overrun(self):
        image = Path(json.loads(LATEST.read_bytes())["exe"]).read_bytes()
        self.assertEqual(image[0x492a40:0x492a40+len(CODE)], CODE, "Rebuild Neko for this test")
        self.install(image)
        self.write(PLAYER, 0x7f12ac)
        self.write(PLAYER+0x1834, MEK)
        self.write(0x86cd58, 6)
        self.write(0x86cdd4, SCENE)
        self.write(0x86cdcc, STATS)
        self.write(GEAR+4, SCENE, PLAYER)
        self.write(SCENE+160, 1)
        self.write(0x87601c, USAGE, USAGE + 4*256)
        self.write(0x875fa0, STATUS, STATUS + 96*256)
        for actor, length in ((0, 155), (0, 256), (113, 213), (113, 256)):
            self.write(PLAYER+0x18a4, actor)
            self.write(MEK+108, MEK+0x1000, MEK+0x1000+4*length)
            for k in (0, 152, 153, 154, length-1):
                self.m.mem_write(STATS, bytes(256*208))
                self.m.mem_write(USAGE, bytes(256*4))
                self.write(GEAR+0x50, k)
                self.write(SP+4, 1)
                self.call(0x607c00, ECX=GEAR)
                self.call(0x607b60, ECX=GEAR)
                self.call(0x608442, 0x60856e, ESI=GEAR, EDI=0, EBP=220)
                self.assertEqual(self.read(USAGE + 4*k), 1)
                self.assertEqual(self.read(STATS + 208*k), int(actor == 0 and k < 153))
                self.assertEqual(self.m.mem_read(STATS+153*208, 103*208), bytes(103*208))


if __name__ == "__main__":
    unittest.main()

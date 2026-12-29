"""Compare the two actual native 1.08 camera functions before and after the MOD.

The emulated scene only implements the native interpolation getter. Both versions
are read from local files. No live process, window, GPU or save is involved.
"""
from pathlib import Path
import json
import struct
import unittest

from .test_hell_runtime import BASE, CODE
from .test_selector import uc


ROOT = Path(__file__).resolve().parents[3]
RECEIPT = ROOT / "target/bfe-neko-builds/latest.json"
STOCK = ROOT / "src/main/resources/ida-reverse/BaldrSky.exe"


@unittest.skipUnless(uc and RECEIPT.is_file() and STOCK.is_file(), "Local runtime, original 1.08 and Unicorn required")
class NativeFollowTest(unittest.TestCase):
    CAMERA, PLAYER, SCENE, MAP, TABLE = 0x320000, 0x330000, 0x340000, 0x350000, 0x360000
    STACK, STOP = 0x380000, 0x390000

    @classmethod
    def setUpClass(cls):
        cls.stock = STOCK.read_bytes()
        pointer = json.loads(RECEIPT.read_bytes())
        cls.built = Path(pointer['exe']).read_bytes()
        if cls.built[0x492a40:0x492a40+len(CODE)] != CODE:
            raise AssertionError('Rebuild Neko to test the current camera runtime')

    @staticmethod
    def put(m, address, *values):
        m.mem_write(address, struct.pack(f"<{len(values)}I", *(x & 0xffffffff for x in values)))

    def scene(self, program):
        m = uc.Uc(uc.UC_ARCH_X86, uc.UC_MODE_32)
        m.mem_map(0x200000, 0xb00000)
        for start, end in ((0x45caa0, 0x45cbee), (0x4465b0, 0x44666d)):
            m.mem_write(start, program[start - 0x400c00:end - 0x400c00])
        if program is self.built:
            m.mem_write(BASE, CODE)
        # Interpolator::value() returns the stored target for a settled scene.
        self.put(m, self.TABLE + 12, self.TABLE + 32)
        m.mem_write(self.TABLE + 32, bytes.fromhex("8b4118c3"))
        self.put(m, 0x879a0c, self.SCENE)
        for offset in (692, 720, 992, 1020):
            self.put(m, self.SCENE + offset, self.TABLE)
        self.put(m, 0x86cf7c, self.CAMERA)
        self.put(m, self.CAMERA + 256, self.PLAYER)
        self.put(m, 0x86cf88, self.PLAYER)
        self.put(m, self.PLAYER + 0x161c, 2000)
        self.put(m, 0x86ce14, 0x310000)
        self.put(m, 0x86cf70, self.MAP)
        self.put(m, self.MAP + 3084, 0, 16, 2000, 1800)
        self.put(m, 0x86cd58, 6, 4)
        self.put(m, 0x870c9c, 1)
        self.switch(m, 0)
        return m

    def switch(self, m, mask):
        self.put(m, 0x8755c0, *(0x26 if mask & (1 << bit) else 0x2a for bit in range(4)))

    def invoke(self, m, ip, obj, arg=None):
        r = uc.x86_const
        self.put(m, self.STACK, self.STOP, arg or 0)
        m.reg_write(r.UC_X86_REG_ECX, obj)
        m.reg_write(r.UC_X86_REG_ESP, self.STACK)
        for reg in (r.UC_X86_REG_EBX, r.UC_X86_REG_ESI, r.UC_X86_REG_EDI):
            m.reg_write(reg, 12480)
        m.emu_start(ip, self.STOP, count=512)
        self.assertEqual(self.STOP, m.reg_read(r.UC_X86_REG_EIP))
        self.assertEqual(self.STACK + (4 if arg is None else 8), m.reg_read(r.UC_X86_REG_ESP))
        for reg in (r.UC_X86_REG_EBX, r.UC_X86_REG_ESI, r.UC_X86_REG_EDI):
            self.assertEqual(12480, m.reg_read(reg))
        return struct.unpack("<i", struct.pack("<I", m.reg_read(r.UC_X86_REG_EAX)))[0]

    def distance(self, m, current, d, *, instant=False, special=0, frozen=0):
        self.put(m, self.SCENE + 716, current)
        self.put(m, self.SCENE + 744, current)
        self.put(m, self.CAMERA + 292, special, d)
        self.put(m, 0x86cd4c, frozen)
        self.invoke(m, 0x45caa0, self.CAMERA, int(instant))
        self.assertEqual(bytes(4), m.mem_read(self.CAMERA + 292, 4))
        x, = struct.unpack('<I', m.mem_read(self.SCENE + 716, 4))
        y, = struct.unpack('<I', m.mem_read(self.SCENE + 744, 4))
        self.assertEqual(x, y)
        return x

    def vertical(self, m, scale, desired_center, position_y, height):
        self.put(m, self.SCENE + 744, scale)
        self.put(m, self.SCENE + 1044, desired_center - 300)
        self.put(m, self.PLAYER + 164, position_y, height)
        return self.invoke(m, 0x4465b0, self.SCENE) + 300

    def test_native_interpolation_and_final_clamp_match_with_both_controls_off(self):
        old, new = self.scene(self.stock), self.scene(self.built)
        for scale in (160, 176, 192, 224, 256, 320, 512):
            for d in (-1, 50, 490, 640, 800, 1300):
                for arg in ({}, dict(instant=True), dict(special=512), dict(frozen=1)):
                    self.assertEqual(self.distance(old, scale, d, **arg), self.distance(new, scale, d, **arg))
            for y in (-480, 0, 300, 1000, 1680, 2000):
                self.assertEqual(self.vertical(old, scale, y, 250, 960), self.vertical(new, scale, y, 250, 960))

    def test_both_modes_converge_and_switch_off_returns_to_original_scale(self):
        new = self.scene(self.built)
        for mode, outer in ((6, 4), (3, 1)):
            self.put(new, 0x86cd58, mode, outer)
            self.put(new, 0x310100, 2 if outer == 1 else 0)
            initial = 256
            for active, expected in ((3, 192), (5, 160), (3, 192), (1, 256), (5, 160), (4, 256), (0, 256)):
                self.switch(new, active)
                for _ in range(120):
                    initial = self.distance(new, initial, 640)
                self.assertEqual(expected, initial)

    def test_high_airborne_player_is_inside_the_actual_view_then_original_limits_return(self):
        new = self.scene(self.built)
        for scale in (160, 192, 256, 320, 398, 640, 682, 1024):
            half = 76800 // scale
            for desired, y, z in ((-200, 320, 660), (100, 1340, 1147), (1650, 1750, 640), (1800, 1450, 1200)):
                self.switch(new, 0)
                native = self.vertical(new, scale, desired, y, z)
                self.switch(new, 8)
                actual = self.vertical(new, scale, desired, y, z)
                self.assertLessEqual(abs(y - z - actual), half // 2)
                self.switch(new, 0)
                self.assertEqual(native, self.vertical(new, scale, desired, y, z))
        self.switch(new, 8)
        self.assertEqual(316, self.vertical(new, 256, -480, 230, 0))
        self.assertEqual(1500, self.vertical(new, 256, 1900, 1580, 0))

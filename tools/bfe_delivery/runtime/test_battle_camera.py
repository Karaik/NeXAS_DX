"""Execute the emitted camera entries with synthetic battle and legacy save states."""
import struct
import unittest

from .test_hell_runtime import BASE, CODE, CAMERA_AIRBORNE, CAMERA_DISTANCE, COPY_PLUGINS, SAVE_PLUGIN
from .test_selector import uc


@unittest.skipUnless(uc, "Unicorn 2.x is required for x86 menu tests")
class BattleCameraTest(unittest.TestCase):
    CAMERA, PLAYER, STACK, STOP = 0x340000, 0x370000, 0x320000, 0x380000
    ON, OFF = 0x26, 0x2a

    def put(self, address, *values):
        self.machine.mem_write(address, struct.pack(f"<{len(values)}I", *(x & 0xffffffff for x in values)))

    def values(self, address, count=1):
        return struct.unpack(f"<{count}i", self.machine.mem_read(address, count * 4))

    def setUp(self):
        self.machine = uc.Uc(uc.UC_ARCH_X86, uc.UC_MODE_32)
        self.machine.mem_map(0x200000, 0xb00000)
        self.machine.mem_write(BASE, CODE)
        self.reg = uc.x86_const
        self.put(0x86cf7c, self.CAMERA)
        self.put(0x86ce14, 0x360000)
        self.put(0x86cf88, self.PLAYER)
        self.put(self.CAMERA + 256, self.PLAYER)
        self.put(self.PLAYER + 0x161c, 2000)
        self.put(0x86cd58, 6, 4)
        self.put(0x870c9c, 1)
        self.put(0x8755c0, self.ON, self.OFF, self.ON, self.ON)

    def invoke(self, entry, end=None, *, target=256, half=300, immediate=False):
        m, r = self.machine, self.reg
        self.put(self.STACK, self.STOP, 0, 0, 0, int(immediate))
        m.reg_write(r.UC_X86_REG_EAX, half)
        m.reg_write(r.UC_X86_REG_EBX, 0)
        m.reg_write(r.UC_X86_REG_ECX, 123)
        m.reg_write(r.UC_X86_REG_EDX, 456)
        m.reg_write(r.UC_X86_REG_ESI, target)
        m.reg_write(r.UC_X86_REG_EDI, self.CAMERA)
        m.reg_write(r.UC_X86_REG_ESP, self.STACK)
        m.emu_start(entry, end or self.STOP, count=256)
        self.assertEqual(m.reg_read(r.UC_X86_REG_EIP), end or self.STOP)
        self.assertEqual(m.reg_read(r.UC_X86_REG_ESP), self.STACK if end else self.STACK + 4)
        if entry in (CAMERA_DISTANCE, CAMERA_AIRBORNE):
            self.assertEqual(m.reg_read(r.UC_X86_REG_ECX), 123)
            self.assertEqual(m.reg_read(r.UC_X86_REG_EDX), 456)
            self.assertEqual(m.reg_read(r.UC_X86_REG_EDI), self.CAMERA)
        return m.reg_read(r.UC_X86_REG_ESI), m.reg_read(r.UC_X86_REG_EAX)

    def scale(self, base=256, immediate=False):
        return self.invoke(CAMERA_DISTANCE, 0x45cba9 if immediate else 0x45cb54,
                           target=base, immediate=immediate)[0]

    def center(self, native, height, y, half=300):
        self.put(self.PLAYER + 0xa4, y, height)
        esi, value = self.invoke(CAMERA_AIRBORNE, target=native, half=half)
        self.assertEqual(native, esi)
        self.assertEqual((y, height), self.values(self.PLAYER + 0xa4, 2))
        return struct.unpack("<i", struct.pack("<I", value))[0] + 300

    def test_exact_native_return_after_switching_and_clearing_both_options(self):
        for mode, outer in ((6, 4), (3, 1)):
            self.put(0x86cd58, mode, outer)
            self.put(0x360100, 2 if outer == 1 else 0)
            for original in range(192, 321):
                self.put(0x8755c0, self.ON, self.ON, self.OFF)
                self.assertEqual(max(176, original * 3 // 4), self.scale(original))
                self.put(0x8755c0, self.ON, self.OFF, self.ON)
                expected = max(160, original * 5 // 8)
                for _ in range(2):
                    self.assertEqual(expected, self.scale(original))
                self.assertLessEqual(204800 // expected, 1280)
                self.assertLessEqual(153600 // expected, 960)
                self.put(0x8755c0, self.OFF, self.OFF, self.ON)
                self.assertEqual(original, self.scale(original))
                self.put(0x8755c0, self.ON, self.OFF, self.OFF)
                self.assertEqual(original, self.scale(original))
                self.put(0x8755c0, self.OFF, self.OFF, self.OFF)
                self.assertEqual(original, self.scale(original))

    def test_replay_previews_training_and_non_battle_modes_are_untouched(self):
        for mode, outer in ((0, 4), (0, 1), (2, 1), (2, 4), (6, 3), (3, 4), (6, 1), (6, 0)):
            self.put(0x86cd58, mode, outer)
            self.assertEqual(256, self.scale())
            self.assertEqual(400, self.center(400, 900, 600))
        self.put(0x86cd58, 6, 4)
        for address, disabled in ((0x86ce14, 0), (0x360100, 1), (0x86cd23, 1), (0x86cd24, 1), (0x870c9c, 0), (0x870c9d, 1),
                                  (0x86cf88, 0), (0x86cf7c, 0), (self.PLAYER + 0x161c, 0)):
            before = self.values(address)[0]
            self.put(address, disabled)
            self.assertEqual(256, self.scale())
            self.assertEqual(400, self.center(400, 900, 600))
            self.put(address, before)
        self.assertEqual(256, self.scale(immediate=True))
        self.put(self.CAMERA + 0x124, 512)
        self.assertEqual(384, self.scale(384))

    def test_survival_only_activates_after_drop_in_and_before_result(self):
        self.put(0x86cd58, 3, 1)
        for phase in (0, 1, 3, 4):
            self.put(0x360100, phase)
            self.assertEqual(256, self.scale())
            self.assertEqual(300, self.center(300, 500, 300, 80))
        self.put(0x360100, 2)
        self.assertEqual(160, self.scale())
        self.assertEqual(-160, self.center(300, 500, 300, 80))

    def test_air_guard_handles_the_top_clamp_without_changing_position_or_zoom(self):
        self.put(0x8755c0, self.OFF, self.OFF, self.OFF, self.ON)
        self.assertEqual(256, self.scale())
        self.assertEqual(900, self.center(900, 0, 240))
        self.assertEqual(900, self.center(900, 400, 1300))
        self.assertEqual(298, self.center(300, 1, 120))
        for half in (240, 300, 400, 480):
            for y, altitude in ((200, 600), (1340, 1147), (2500, 1000), (3400, 700)):
                chosen = self.center(half, altitude, y, half)
                self.assertLessEqual(abs(y - altitude - chosen), half // 2 + 1)
        self.put(0x8755cc, self.OFF)
        self.assertEqual(300, self.center(300, 600, 200))
        self.put(0x8755c0, self.ON, self.ON, self.OFF)
        self.assertEqual(192, self.scale())
        self.assertEqual(300, self.center(300, 600, 200))

    def test_air_guard_survives_combo_closeups_without_overriding_the_move_zoom(self):
        # At 320 the native auto-camera stops zooming in. Actual hit reactions in
        # Hell 188 reached 682. The dedicated distance preset leaves these shots alone.
        self.put(self.CAMERA + 0x124, 512)
        for scale in (321, 398, 512, 640, 682, 1024):
            half = 76800 // scale
            self.assertEqual(scale, self.scale(scale))
            self.put(0x8755cc, self.ON)
            corrected = self.center(half + 16, 660, 320, half)
            self.assertLessEqual(abs(-340 - corrected), half // 2)
            self.put(0x8755cc, self.OFF)
            self.assertEqual(half + 16, self.center(half + 16, 660, 320, half))

    def test_old_saves_default_to_off_and_new_choices_survive_the_second_load(self):
        for initial in (0x20, 0, 0x1a, 0xffffffff):
            self.put(0x872f54, self.OFF, self.ON, self.OFF, self.ON, self.OFF, *([initial] * 4), 12345)
            self.invoke(COPY_PLUGINS, target=0x872a8c)
            self.assertEqual((self.OFF, self.ON, self.OFF, self.ON, self.OFF), self.values(0x872f54, 5))
            self.assertEqual((self.OFF,) * 4 + (12345,), self.values(0x872f68, 5))
        self.put(self.CAMERA + 0x210, 0x8750e4)
        for state in ((self.ON, self.ON, self.OFF, self.ON), (self.ON, self.OFF, self.ON, self.OFF),
                      (self.OFF,) * 4):
            self.put(0x8755c0, *state)
            self.invoke(SAVE_PLUGIN, target=self.CAMERA)
            self.invoke(COPY_PLUGINS, target=0x872a8c)
            self.assertEqual(state + (12345,), self.values(0x872f68, 5))

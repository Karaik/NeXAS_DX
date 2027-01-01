"""Only the two new WAZ armor values may bypass DX's normal armor calculation."""
import math
import struct
import unittest

from .test_hell_runtime import CODE
from .test_selector import uc
from .test_weapon_bank import GEAR, MEK, PLAYER, SCENE, SP, STOCK, PlayerTables

BREAK, PULL, SPHERE, AIR = struct.unpack_from("<4I", CODE, 20 * 4)


@unittest.skipUnless(uc, "Unicorn 2.x required")
class TrueStrikesTest(PlayerTables):
    def test_only_tagged_damage_removes_all_three_layers(self):
        for tag in (0, 100, 300, 1000, -999, -0x4e57, -0x4e58, -0x4e59, -0x4e5a, -0x4e5b):
            for hp in (0, 1, 150, 275):
                tagged = tag in (-0x4e58, -0x4e59, -0x4e5a)
                self.write(SP + 0x10, hp)
                self.write(SP + 0x18, GEAR)
                self.write(GEAR + 40, tag)
                self.write(SP + 0x34, 123)
                self.write(SP + 0x48, 65)
                self.write(PLAYER + 0x1938, 42, 600, 800, 900, 43)
                self.call(BREAK, 0x6230c9 if tagged else 0x622fe9, ESI=PLAYER, EDI=hp)
                self.assertEqual(self.read(SP + 0x20), 1)
                self.assertEqual(self.read(SP + 0x10), hp)
                self.assertEqual(self.read(PLAYER + 0x1938), 42)
                self.assertEqual(self.read(PLAYER + 0x1948), 43)
                self.assertEqual(self.read(SP + 0x48), 0 if tagged else 65)
                for i, original in enumerate((600, 800, 900)):
                    self.assertEqual(self.read(PLAYER + 0x193c + i*4), 0 if tagged else original)

    def test_sphere_is_symmetric_in_world_xyz_and_keeps_native_attack_windows(self):
        self.write(SCENE + 4, GEAR)
        self.write(SP + 4, SCENE+32, SCENE+36, SCENE+40)
        self.write(SCENE+32, PLAYER, MEK)
        self.write(PLAYER+0xa0, 1000, 800, 350)
        self.write(GEAR+40, -0x4e58)
        self.call(SPHERE, 0x64b000, ECX=SCENE)
        self.assertEqual(self.reg("ESP"), SP)
        for tag, radius in ((-0x4e59, 240), (-0x4e5a, 720)):
            self.write(GEAR+40, tag)
            # Include the 3/4/5 diagonal exactly on the sphere and both sides of each cap.
            offsets = [0, *(sign*d for d in (radius*3//5, radius*4//5, radius, radius+1)
                            for sign in (-1, 1))]
            for dx in offsets:
                for dy in offsets:
                    for dz in offsets:
                        pos = (1000+dx, 800+dy, 350+dz)
                        self.write(MEK+0xa0, *pos)
                        self.write(SCENE+40, 0, 0, 0)
                        self.call(SPHERE, ECX=SCENE, ESI=7, EDI=8, EBX=9)
                        hit = dx*dx + dy*dy + dz*dz <= radius**2
                        self.assertEqual(self.reg("EAX"), hit, (tag, dx, dy, dz))
                        self.assertEqual((self.reg("ESI"), self.reg("EDI"), self.reg("EBX"), self.reg("ESP")),
                                         (7, 8, 9, SP+16))
                        effect = tuple(v & 0xffffffff for v in (pos[0]*1024, pos[1]*1024, (pos[2]+16)*1024))
                        self.assertEqual(struct.unpack("<3I", self.m.mem_read(SCENE+40, 12)),
                                         effect if hit else (0, 0, 0))

    @unittest.skipUnless(STOCK.is_file(), "Local DiveX 1.08 required")
    def test_air_window_uses_native_victim_history_and_releases_without_persisting_gravity(self):
        stock = STOCK.read_bytes()
        self.m.mem_write(0x60d6c0, stock[0x60d6c0 - 0x400c00:0x60d790 - 0x400c00])
        self.write(0x86cf88, PLAYER)
        self.write(PLAYER + 0x154, SCENE)
        self.write(PLAYER + 0x161c, 2000)
        self.write(PLAYER + 0xa0, 900, 600)
        self.write(MEK + 0x161c, 1000)
        self.write(MEK + 0x18ec, 60)
        self.write(0x8b9a68, 1024)
        self.write(PLAYER + 5436, SCENE+0x200)
        self.write(SCENE+0x200, PLAYER+5436)
        self.write(PLAYER + 5456, SCENE+0x300)
        self.write(SCENE+0x300, SCENE+0x400)
        self.write(SCENE+0x400, SCENE+0x300, SCENE+0x300, SCENE+0x500)
        self.write(SCENE+0x500, MEK, 0, 0, 1)
        self.write(GEAR+0x14, GEAR+0x100)
        self.write(GEAR+0x120, 51200)

        def held(actor, group, weapon, *, height=160, clock=23, phase=2, hits=1):
            self.write(PLAYER+0xa8, height)
            self.write(PLAYER+0x15b8, group)
            self.write(PLAYER+0x15c4, phase)
            self.write(PLAYER+0x18dc, weapon)
            self.write(PLAYER+0x1480, clock)
            self.write(SCENE+0x110, hits)
            self.write(SCENE+0x500+12, hits)
            self.write(GEAR+0x1c, 70, 71, 72, 73, 74)
            self.write(GEAR+0x30, -222)
            self.write(GEAR+0x110, -999)
            self.call(AIR, 0x614c93, EDI=actor, EBP=GEAR, ESI=73)
            self.assertEqual(self.reg("ESP"), SP)
            self.assertEqual((self.reg("EDI"), self.reg("ESI")), (actor, 73))
            self.assertEqual(self.read(GEAR+0x120), 51200)
            self.assertEqual(self.read(GEAR+0x110) == 0, self.read(GEAR+0x30) == 0)
            return self.read(GEAR+0x30) == 0

        for group, weapon in ((9, 153), (120, 211)):
            for actor in (PLAYER, MEK):
                self.assertTrue(held(actor, group, weapon))
                self.assertTrue(held(actor, group, weapon, clock=42))
                self.assertTrue(held(actor, group, weapon, phase=5, clock=42))
                self.assertFalse(held(actor, group, weapon, phase=5, clock=43))
                self.assertFalse(held(actor, group, weapon, phase=6))
                for change in (dict(clock=43), dict(hits=0), dict(height=0), dict(phase=3), dict(phase=0)):
                    self.assertFalse(held(actor, group, weapon, **change))
                self.assertFalse(held(actor, group, weapon+1))
            # Keep the countering pilot aloft during its actual windup.
            # An unstruck bystander still drops, as does a whiff after frame 22.
            self.assertTrue(held(PLAYER, group, weapon, phase=1, clock=5, hits=0))
            self.assertTrue(held(PLAYER, group, weapon, phase=4, clock=5, hits=0))
            self.assertFalse(held(MEK, group, weapon, phase=4, clock=5))
            self.assertTrue(held(PLAYER, group, weapon, phase=2, clock=22, hits=0))
            self.assertFalse(held(MEK, group, weapon, phase=1, clock=5))
            self.assertFalse(held(MEK, group, weapon, phase=2, clock=22, hits=0))
            self.assertFalse(held(MEK+0x3000, group, weapon))
            self.assertTrue(held(MEK, group, weapon))
            self.assertEqual(struct.unpack("<5I", self.m.mem_read(GEAR+0x1c, 20)),
                             (948*1024, 600*1024, 160*1024, 0, 0))
            self.assertFalse(held(MEK, group, weapon, height=0))
            self.assertEqual(self.read(GEAR+0x1c), 948*1024)
            for field in (MEK+0x161c, MEK+0x18ec, PLAYER+0x161c):
                previous = self.read(field)
                self.write(field, 0)
                self.assertFalse(held(MEK, group, weapon))
                self.assertEqual(self.read(GEAR+0x1c), 70)
                self.write(field, previous)
            self.assertFalse(held(MEK, group, weapon, clock=43))
            self.assertEqual(self.read(GEAR+0x1c), 70)

    @unittest.skipUnless(STOCK.is_file(), "Local DiveX 1.08 required")
    def test_gather_uses_each_victim_and_native_pixel_and_floor_conversion(self):
        stock = STOCK.read_bytes()
        for start, end in ((0x60c760, 0x60c805), (0x60bfa0, 0x60c000)):
            self.m.mem_write(start, stock[start - 0x400c00:end - 0x400c00])
        self.write(SP + 0x18, GEAR)
        self.write(SP + 0x20, 1)
        self.write(SP + 0x1ec, SCENE)
        self.write(SP + 0x1f0, 4444)
        self.write(SCENE, PLAYER)
        self.write(PLAYER + 0xa0, 600, 500, 60)
        for degrees in (0, 45, 90, 180, 270, 315, 360):
            angle = degrees * 65536 // 360 % 65536
            dx = round(math.cos(math.radians(degrees)) * 1024)
            dy = round(math.sin(math.radians(degrees)) * 1024)
            self.write(0x8b9a68 + 4*angle, dx)
            self.write(0x879a68 + 4*angle, dy)
            self.write(PLAYER + 0x16b4, degrees * 1024)
            for tag in (-0x4e58, 300, -0x4e59, -0x4e5a):
                self.write(GEAR+40, tag)
                for n in range(4):
                    victim = MEK + n*8192
                    previous = (123*n, 456*n, 100*n)
                    self.write(victim + 0xa0, *previous)
                    self.write(victim + 0x14a4, victim + 0x1c00)
                    self.write(victim + 0x1768, 30*n)
                    self.call(PULL, 0x623886, ESI=victim, EBP=777)
                    self.assertEqual(self.reg("ESP"), SP)
                    self.assertEqual((self.reg("ECX"), self.reg("EDX"), self.reg("EBP")), (1, 4444, 777))
                    target = (600 + (dx*48 >> 10), 500 + (dy*48 >> 10), max(60, 30*n))
                    actual = struct.unpack("<3I", self.m.mem_read(victim + 0xa0, 12))
                    self.assertEqual(actual, target if tag in (-0x4e59, -0x4e5a) else previous)
                    if tag in (-0x4e59, -0x4e5a):
                        self.assertEqual(struct.unpack("<3I", self.m.mem_read(victim + 0x166c, 12)),
                                         tuple(k*1024 for k in target))
                self.assertEqual(self.read(PLAYER + 0xa0), 600)


if __name__ == "__main__":
    unittest.main()

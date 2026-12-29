"""Rebuild and validate the player Leviathan action graph against all three inputs."""
import struct
import unittest

from pilots.leviathan.actions import (DEST, DISC, SPRITES, WORK, LeviathanActions, overlay, ren_special,
                               stages)
from pilots.leviathan.tuning import MOVEMENT, is_movement
from prepare import Disc, json_bytes, transcode
from pilots.second.verify_actions import emitters, opening, parts, units
from pilots.trio.actions import Codecs, bfe_waz, effect_target, glist, objects, read_json, references
from pilots.trio.catalog import title
from pilots.trio.tuning import damage_list, hits


class LeviathanActionsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        roots = stages()
        cls.paths = overlay(*roots)
        cls.codec = Codecs(WORK)
        cls.dx = cls.codec.decode(cls.paths)
        cls.actions = LeviathanActions(cls.dx, *roots, DISC)
        cls.meta, cls.files = cls.actions.build()
        cls.sounds = {}
        cls.meta["se"] = cls.actions.sounds.render(cls.sounds)
        cls.fx = cls.actions.fx

    def skill(self, name, i):
        return self.files[name + ".waz"]["skillList"][12 + i]

    def shot(self, i):
        group, seq = self.fx.tcache[i]
        return self.fx.SH[group]["skillList"][seq]

    def test_disc_order_independent_fc_and_initializer(self):
        with Disc(DISC) as image:
            members = {m.name: m for m in image.allpac()}
            for name, count, fc, prefix in (("Leviathan", 16, [12, 13], "BLV"),
                                            ("Leviathan2", 18, [12, 13, 14], "BL2")):
                entry = self.meta["characters"][name.lower()]
                source = bfe_waz.named(image.read(members[name.upper() + ".WAZ"]))
                arsenal = entry["weapons"]
                self.assertEqual(count, len(arsenal))
                self.assertEqual([title(s) for s in source], [w["name"] for w in arsenal])
                self.assertEqual([name.upper()] * count, [w["source"] for w in arsenal])
                self.assertEqual(list(range(count)), [w["sourceIndex"] for w in arsenal])
                self.assertEqual([prefix + f"{i:03}" for i in range(count)], [w["code"] for w in arsenal])
                self.assertEqual(fc, [i for i, w in enumerate(arsenal) if w["fc"]])
                self.assertEqual(fc[0], entry["fc"])
                self.assertEqual(12, len(set(entry["loadout"])))
                self.assertFalse(any(arsenal[i]["fc"] for i in entry["loadout"]))
                skills = self.files[entry["file"]]["skillList"]
                self.assertEqual(self.dx["Tooru.waz"]["skillList"][:12], skills[:12])
                self.assertEqual(12 + count, entry["initializer"])
                self.assertEqual(13 + count, len(skills))
                self.assertEqual("イニシャライザ", skills[-1]["skillNameJapanese"])
                self.assertEqual({86}, {o["actionGroupNumber"] for o in objects(skills[-1], 0)})
                for i, w in enumerate(arsenal, 12):
                    self.assertEqual((i, w["name"], w["code"]), (w["skill"], skills[i]["skillNameJapanese"],
                                                                  skills[i]["skillNameEnglish"]))
                    self.assertTrue(all(g in (2, 4, 6) for g, _ in references(skills[i])))
                    self.assertEqual({-1}, {o["spmFileSequence"] for o in objects(skills[i], 0)})

    def test_ground_and_air_openings_and_cancels(self):
        for name, entry in self.meta["characters"].items():
            spm = read_json(SPRITES / name.upper() / (name.title() + ".spm.json"))
            for i, w in enumerate(entry["weapons"]):
                with self.subTest(mech=name, move=w["name"]):
                    skill = self.skill(name.title(), i)
                    self.assertTrue(0 < w["heat"] <= (80 if w["fc"] else 20))
                    self.assertLessEqual(w["heatMin"], w["heat"])
                    if w["name"] in MOVEMENT:
                        self.assertEqual(0, w["power"])
                        self.assertTrue(is_movement(w, skill))
                        continue
                    self.assertGreater(w["power"], 0)
                    for ground in (True, False):
                        self.assertLessEqual(opening(skill, spm, ground), 14 if w["fc"] else 9)
                    if not w["fc"]:
                        self.assertTrue(any(h["selfStunFrame"] == 1 for h in hits(skill))
                                        or any(o["int4"] == 1 for o in objects(skill, 47)))

    def test_four_distinct_movement_routes_and_traps(self):
        for name, side, trap in (("Leviathan", 15, 14), ("Leviathan2", 17, 16)):
            for i, angle, speed, rise in ((4, 0, 16, True), (10, 0, 16, False), (11, 0, 0, True),
                                          (side, 90, 16, False), (trap, 0, -15 if trap == 16 else 0,
                                                                   trap == 14)):
                skill = self.skill(name, i)
                self.assertEqual(1, sum(effect_target(o) == self.fx.tcache[335] for o in emitters(skill)))
                travel, recovery = map(units, skill["phasesInfo"][-2:])
                self.assertEqual([angle, 0], travel[15][0]["bsdxInfoCollectionList"][0]["paramList"])
                self.assertEqual((speed, speed), (travel[18][0]["int2"], travel[18][0]["int5"]))
                self.assertEqual(rise, travel[19][0]["int2"] > 0)
                self.assertEqual(1, recovery[47][0]["int4"])
            field, shadow = emitters(self.skill(name, trap))
            self.assertEqual(self.fx.tcache[372], effect_target(field))
            for event in (field, shadow):
                self.assertEqual([0, 0], parts(event)[7]["bsdxInfoCollectionList"][0]["intList3"])
                self.assertFalse({8, 9, 10, 32, 33}.intersection(parts(event)))
        self.assertEqual(96, next(objects(self.shot(335), 1))["int5"])
        self.assertEqual([self.fx.tcache[373]] * 5, [effect_target(o) for o in emitters(self.shot(372))])
        self.assertGreater(damage_list(next(hits(self.shot(373))))[0], 0)

    def test_laser_roots_and_three_directions(self):
        for i, number, length in ((3, 102, 36), (13, 112, 66), (15, 86, 34)):
            skill = self.skill("Leviathan2", i)
            rays = [o for o in emitters(skill) if effect_target(o)[0] == 6]
            self.assertEqual(3 if i == 15 else 1, len(rays))
            angles = sorted(parts(o)[22]["bsdxInfoCollectionList"][0]["paramList"][0] for o in rays)
            self.assertEqual([-12, 0, 12] if i == 15 else [0], angles)
            for event in rays:
                root = self.fx.SH[6]["skillList"][effect_target(event)[1]]
                self.assertEqual(f"BFE_LINE{number:03}_ROOT", root["skillNameEnglish"])
                expiry, = [e for e in objects(root, 71) if e["bsdxInfoCollectionList1"][0]["typeList"] == [0]]
                self.assertEqual(length - 1, expiry["startFrame"])
                parent, = emitters(root)
                beam = self.fx.SH[6]["skillList"][effect_target(parent)[1]]
                self.assertEqual(f"BFE_LINE{number:03}_PARENT", beam["skillNameEnglish"])
                self.assertGreater(damage_list(next(hits(beam)))[0], 0)

    def test_trap_arms_at_body_contact_and_only_the_discharge_can_hit(self):
        setup, pulse, expiry = map(units, self.shot(372)["phasesInfo"])
        close = setup[71][0]["bsdxInfoCollectionList1"][0]
        self.assertEqual([2, 3, 6, 2], close["typeList"])
        # R4 的甲在双方贴身后仍有 60 像素中心距，100 像素的起始位置应留在圈外。
        self.assertTrue(60 < close["paramList"][0] < 100)
        self.assertNotIn(41, setup)
        self.assertNotIn(41, expiry)
        self.assertEqual({201}, {o["actionGroupNumber"] for o in pulse[0]})
        for slot in (41, 42):
            strike, = pulse[slot]
            self.assertEqual((0, 11), (strike["startFrame"], strike["endFrame"]))
        self.assertEqual((60, 1), (damage_list(pulse[41][0])[0], pulse[41][0]["hitCount"]))
        self.assertEqual((15, 2), (damage_list(next(hits(self.shot(373))))[0],
                                   next(hits(self.shot(373)))["hitCount"]))
        self.assertEqual([26, 30], [damage_list(hit)[0] for hit in hits(self.shot(342))])

    def test_fc_routes_and_limited_volley_sizes(self):
        world = self.skill("Leviathan2", 12)
        pull, finish = hits(world)
        self.assertEqual((0, 0, 6), (damage_list(pull)[0], pull["minDamage"], pull["hitCount"]))
        recoil = [u["data"] for u in pull["ceventHitUnitList"] if u["unitSlotNum"] in (17, 18, 19, 20)]
        self.assertEqual(4, len(recoil))
        for variant in recoil:
            self.assertNotEqual(5, variant["int1"])
            self.assertLess(variant["int8"], 0)
            self.assertGreater(variant["int9"], 0)
            direction, = [v["data"]["bsdxInfoCollectionList"][0] for v in variant["ceventNokezoriUnitList"]
                          if v["unitSlotNum"] == 8]
            self.assertEqual(([1], [0, 0], [9, 0]),
                             (direction["typeList"], direction["intList3"], direction["intList4"]))
        self.assertEqual((500, 450), (damage_list(finish)[0], finish["minDamage"]))
        close, miss = units(world["phasesInfo"][3])[71]
        self.assertEqual([80], close["bsdxInfoCollectionList1"][0]["paramList"])
        self.assertEqual([5], close["bsdxInfoCollectionList2"][0]["paramList"])
        self.assertEqual([4], miss["bsdxInfoCollectionList2"][0]["paramList"])
        for name, circle in (("Leviathan", 13), ("Leviathan2", 14)):
            for i, count in ((0, 8), (1, 8), (5, 4), (6, 5), (8, 10), (9, 4), (circle, 32)):
                self.assertEqual(count, sum(parts(o)[4]["int5"] for o in emitters(self.skill(name, i))))
        for group in (4, 6):
            for skill in self.fx.appended[group]:
                for hit in hits(skill):
                    self.assertTrue(0 < hit["minDamage"] <= damage_list(hit)[0])
                    self.assertTrue(1 <= hit["hitCount"] <= 12)
                    if hit["hitCount"] > 1:
                        self.assertGreaterEqual(hit["hitInterval"], 5)

    def test_finite_turns_and_no_orphan_phases(self):
        actions = [s for c in self.meta["characters"].values() for s in self.files[c["file"]]["skillList"][12:-1]]
        for extra in self.fx.appended.values():
            actions.extend(extra)
        for skill in actions:
            active, done = set(), set()

            def visit(index):
                if index in done:
                    return
                self.assertNotIn(index, active, skill["skillNameJapanese"])
                active.add(index)
                for event in units(skill["phasesInfo"][index])[71]:
                    self.assertLess(event["endFrame"], 550)
                    dest = event["bsdxInfoCollectionList2"][0]
                    if dest["typeList"] == [0, 1]:
                        visit(dest["paramList"][0])
                active.remove(index)
                done.add(index)

            visit(0)
            self.assertEqual(set(range(skill["phaseQuantity"])), done, skill["skillNameJapanese"])

    def test_output_prefixes_and_disc_sounds(self):
        self.assertEqual((DEST / "actions.json").read_bytes(), json_bytes(self.meta))
        encoded = self.codec.encode(self.files)
        self.assertEqual(5, len(encoded))
        for name, content in encoded.items():
            self.assertEqual((DEST / name).read_bytes(), content, name)
        for name in self.meta["shared"]:
            self.assertTrue(encoded[name].startswith(self.paths[name].read_bytes()), name)
        self.assertEqual({2: 9, 4: 18, 6: 12}, {i: len(a) for i, a in self.fx.appended.items() if a})
        start = len(glist(self.dx["SeGroup.grp"])[37]["seItems"])
        self.assertEqual(list(range(start, start + 4)), [s["index"] for s in self.meta["se"]])
        self.assertEqual(["beam03", "beam04", "meka02", "renSp"], [s["name"] for s in self.meta["se"]])
        for name, content in self.sounds.items():
            self.assertTrue(name.startswith("BFE5_"))
            self.assertEqual((DEST / name).read_bytes(), content)
        with Disc(DISC) as image:
            self.assertEqual(self.sounds["BFE5_renSp.ogg"], transcode(ren_special(image))[0])
        se = [struct.unpack_from("<ii", bytes(v & 255 for v in data))
              for event in objects(self.skill("Leviathan2", 12), 52) for data in event["byteDataList"]]
        self.assertIn((37, start + 3), se)


if __name__ == "__main__":
    unittest.main()

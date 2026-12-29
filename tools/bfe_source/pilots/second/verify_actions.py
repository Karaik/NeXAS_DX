"""Rebuild and verify the second BFE action pack. Run with python -B."""
import sys
import unittest

from prepare import DISC, Disc, json_bytes
from pilots.second.actions import DEST, SPRITES, WORK, SecondActions, overlay, stages
from pilots.second.catalog import BASES
from pilots.trio.actions import Codecs, bfe_waz, effect_target, glist, objects, read_json
from pilots.trio.catalog import title
from pilots.trio.tuning import damage_list, hits


OUTPUT = DEST


def units(phase):
    return {u["unitQuantity"]: u["skillInfoObjectList"] for u in phase["skillUnitCollection"]}


def emitters(skill):
    return [o for o in objects(skill, 48) if effect_target(o)[0] in (4, 6)]


def parts(event):
    return {x["unitSlotNum"]: x["data"] for x in event["ceventEffectUnitList"]}


def opening(skill, spm, grounded):
    """Earliest attack box or shot on a close-target route. Excludes travel."""
    seen = set()
    elapsed = index = 0
    while index not in seen:
        seen.add(index)
        events = units(skill["phasesInfo"][index])
        first = [o["startFrame"] for o in events.get(48, []) if effect_target(o)[0] in (4, 6)]
        for hit in events.get(41, []):
            for pose in events.get(0, []):
                begin = max(hit["startFrame"], pose["startFrame"])
                if begin > min(hit["endFrame"], pose["endFrame"]):
                    continue
                anim = spm["animData"][pose["actionGroupNumber"]]
                page = anim["patData"][pose["actionNumber"]]["pageNo"][0]
                if all(spm["pageData"][page + i]["hitFlag"] & 1 for i in range(8)):
                    first.append(begin)
        routes = []
        for event in events[71]:
            condition = event["bsdxInfoCollectionList1"][0]["typeList"]
            if condition in ([0], [2, 3, 6, 2]) or (condition == [2, 7, 16] and grounded):
                routes.append((event["startFrame"], event["bsdxInfoCollectionList2"][0]))
        if first and (not routes or min(first) <= min(f for f, _ in routes)):
            return elapsed + min(first)
        if not routes:
            break
        frame, route = min(routes, key=lambda x: x[0])
        if route["typeList"] != [0, 1]:
            break
        index = route["paramList"][0]
        elapsed += frame + 1
    raise AssertionError(f"No attack in {skill['skillNameJapanese']} at phase {index}")


class SecondActionsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        tooru, trio = stages()
        cls.paths = overlay(tooru, trio)
        cls.codec = Codecs(WORK)
        cls.dx = cls.codec.decode(cls.paths)
        cls.actions = SecondActions(cls.dx, tooru, trio, DISC)
        cls.meta, cls.files = cls.actions.build()
        cls.sounds = {}
        cls.meta["se"] = cls.actions.sounds.render(cls.sounds)
        cls.fx = cls.actions.fx

    def skill(self, name, index):
        return self.files[name + ".waz"]["skillList"][12 + index]

    def shot(self, index):
        group, seq = self.fx.tcache[index]
        return self.fx.SH[group]["skillList"][seq]

    def test_disc_inventory_and_merged_tukina(self):
        sizes = {"quwon": (14, 2, "BQW"), "ayane": (24, 3, "BAY"), "tukina": (40, 6, "BTK")}
        with Disc(DISC) as image:
            files = {f.name: f for f in image.allpac()}
            for name, (amount, supers, prefix) in sizes.items():
                entry = self.meta["characters"][name]
                arsenal = entry["weapons"]
                originals = {}
                for src in BASES:
                    if src.split("_")[0] == name.upper():
                        for skill in bfe_waz.named(image.read(files[src + ".WAZ"])):
                            originals[title(skill)] = (skill["index"], skill["header"]["group"] == 1)
                self.assertEqual(originals, {w["name"]: (w["sourceIndex"], w["fc"]) for w in arsenal})
                self.assertEqual((amount, supers), (len(arsenal), sum(w["fc"] for w in arsenal)))
                self.assertEqual([prefix + f"{i:03}" for i in range(amount)], [w["code"] for w in arsenal])
                self.assertEqual(12, len(set(entry["loadout"])))
                self.assertFalse(any(arsenal[i]["fc"] for i in entry["loadout"]))
                self.assertTrue(arsenal[entry["fc"]]["fc"])
        variants = self.meta["characters"]["tukina"]["weapons"]
        self.assertEqual([7, 11, 13], [w["sourceIndex"] for w in variants if w["source"] == "TUKINA_B"])
        self.assertEqual(3, len(emitters(self.skill("Tukina", 17))))

    def test_ground_and_air_openings_with_actual_boxes(self):
        for name, entry in self.meta["characters"].items():
            spm = read_json(SPRITES / name.upper() / (name.title() + ".spm.json"))
            skills = self.files[entry["file"]]["skillList"]
            self.assertEqual(self.dx["Tooru.waz"]["skillList"][:12], skills[:12])
            self.assertEqual(len(skills) - 1, entry["initializer"])
            self.assertEqual("イニシャライザ", skills[-1]["skillNameJapanese"])
            self.assertEqual({86}, {o["actionGroupNumber"] for o in objects(skills[-1], 0)})
            self.assertEqual(90, entry["weapons"][0]["power"])
            for i, w in enumerate(entry["weapons"], 12):
                action = skills[i]
                with self.subTest(name=w["name"]):
                    self.assertEqual((i, w["name"], w["code"]), (w["skill"], action["skillNameJapanese"],
                                                                 action["skillNameEnglish"]))
                    self.assertGreater(w["power"], 0)
                    self.assertLessEqual(w["heat"], 80 if w["fc"] else 20)
                    for ground in (True, False):
                        self.assertLessEqual(opening(action, spm, ground), 14 if w["fc"] else 9)

    def test_normal_skills_permit_cancel(self):
        for entry in self.meta["characters"].values():
            for w in entry["weapons"]:
                if w["fc"]:
                    continue
                skill = self.files[entry["file"]]["skillList"][w["skill"]]
                if w["kind"] == 1:
                    self.assertTrue(any(o["int4"] == 1 for o in objects(skill, 47)), w["name"])
                else:
                    attacks = [skill]
                    for event in emitters(skill):
                        group, seq = effect_target(event)
                        attacks.append(self.fx.SH[group]["skillList"][seq])
                    self.assertTrue(any(h["selfStunFrame"] == 1 for a in attacks for h in hits(a)), w["name"])

    def test_bounded_projectiles_and_hit_counts(self):
        for group in (4, 6):
            for skill in self.fx.appended[group]:
                for hit in hits(skill):
                    self.assertTrue(0 < hit["minDamage"] <= damage_list(hit)[0], skill["skillNameJapanese"])
                    self.assertTrue(1 <= hit["hitCount"] <= 12, skill["skillNameJapanese"])
                    if hit["hitCount"] > 1:
                        self.assertGreaterEqual(hit["hitInterval"], 5)
        for idx in (177, 186):
            for phase in self.shot(idx)["phasesInfo"][:2]:
                timer = units(phase)[71][0]["bsdxInfoCollectionList1"][0]
                self.assertEqual([2, 0, 1, 3], timer["typeList"])
                self.assertLessEqual(timer["paramList"][0], 140)
        for skill in (self.skill("Tukina", 9), self.shot(308), self.shot(376)):
            self.assertLess(sum(max(o["endFrame"] for o in units(ph)[71]) + 1
                                for ph in skill["phasesInfo"]), 550)

    def test_no_unbounded_branches(self):
        skills = [s for c in self.meta["characters"].values() for s in self.files[c["file"]]["skillList"][12:]]
        for group in self.fx.appended.values():
            skills.extend(group)
        for skill in skills:
            path, complete = set(), set()

            def visit(index):
                if index in complete:
                    return
                self.assertNotIn(index, path, skill["skillNameJapanese"])
                path.add(index)
                for event in units(skill["phasesInfo"][index])[71]:
                    test = event["bsdxInfoCollectionList1"][0]["typeList"]
                    if test == [2, 0, 0, 2]:
                        continue  # finite counter exhausted
                    target = event["bsdxInfoCollectionList2"][0]
                    if target["typeList"] == [0, 1]:
                        visit(target["paramList"][0])
                    if test == [2, 0, 1, 3] and event["startFrame"] == 0:
                        break  # absolute lifetime expired
                path.remove(index)
                complete.add(index)

            for turn in range(skill["phaseQuantity"]):
                visit(turn)

    def test_carrier_line_routes_and_aim(self):
        for index, key in [(247, "248"), (398, "098"), (399, "400")]:
            line, = [effect_target(o) for o in emitters(self.shot(index)) if effect_target(o)[0] == 6]
            action = self.fx.SH[6]["skillList"][line[1]]
            self.assertEqual("BFE_LINE" + key + "_PARENT", action["skillNameEnglish"])
            self.assertTrue(list(hits(action)))
        for i, count in [(35, 4), (36, 1), (37, 12)]:
            shots = emitters(self.skill("Tukina", i))
            self.assertEqual(count, len(shots))
            for event in shots:
                data = parts(event)
                self.assertEqual([1, 0], data[7]["bsdxInfoCollectionList"][0]["intList3"])
                if i in (36, 37):
                    self.assertFalse({8, 9, 10}.intersection(data))
                elif i == 35:
                    self.assertGreater(data[10]["int6"], 0)

    def test_spiral_only_continues_after_contact(self):
        skill = self.skill("Ayane", 22)
        rush, spin, finish = hits(skill)
        attack = units(skill["phasesInfo"][3])
        self.assertEqual([rush], attack[41])
        contact, timeout = attack[71]
        self.assertEqual([2, 6, 0, 0], contact["bsdxInfoCollectionList1"][0]["typeList"])
        self.assertEqual([4], contact["bsdxInfoCollectionList2"][0]["paramList"])
        self.assertEqual([6], timeout["bsdxInfoCollectionList2"][0]["paramList"])
        self.assertEqual((1, 6, 1), tuple(h["hitCount"] for h in (rush, spin, finish)))
        self.assertGreaterEqual(spin["endFrame"] - spin["startFrame"], spin["hitInterval"] * 5)
        for hit in (rush, spin):
            for u in hit["ceventHitUnitList"]:
                if u["unitSlotNum"] in (17, 18, 19, 20):
                    self.assertEqual((0, 0, 0), tuple(u["data"][k] for k in ("short1", "int8", "int10")))
        last, = [u["data"] for u in finish["ceventHitUnitList"] if u["unitSlotNum"] == 17]
        self.assertGreater(last["int10"], 0)

    def test_cage_returns_without_rebalancing_swing_mine(self):
        single = self.skill("Ayane", 20)
        self.assertEqual({self.fx.tcache[247]}, {effect_target(o) for o in emitters(single)})
        self.assertEqual([35, 35, 35, 45], [damage_list(h)[0] for h in hits(self.shot(247))])
        shots = emitters(self.skill("Ayane", 23))
        self.assertEqual(10, len(shots))
        target, = {effect_target(o) for o in shots}
        self.assertNotEqual(target, self.fx.tcache[247])
        cage = self.fx.SH[target[0]]["skillList"][target[1]]
        self.assertEqual("BFE4_CAGE", cage["skillNameEnglish"])
        self.assertGreater(next(objects(cage, 17))["int5"], next(objects(self.shot(247), 17))["int5"])
        self.assertEqual([effect_target(o) for o in emitters(self.shot(247))],
                         [effect_target(o) for o in emitters(cage)])

    def test_electric_line_parents_and_children_can_hit(self):
        parents = set()
        for index, count, sprite in ((16, 1, 27), (23, 1, 87), (34, 4, 87)):
            shots = emitters(self.skill("Tukina", index))
            self.assertEqual(count, len(shots))
            self.assertTrue(all((shot["int1"], shot["int2"]) == (1, 1) for shot in shots))
            self.assertNotIn(23, parts(shots[0]))  # straight ahead
            self.assertEqual([0, 0], parts(shots[0])[7]["bsdxInfoCollectionList"][0]["intList3"])
            dest, = {effect_target(o) for o in shots}
            parents.add(dest)
            parent = self.fx.SH[dest[0]]["skillList"][dest[1]]
            strike, = hits(parent)
            spawn, = emitters(parent)
            self.assertEqual((1, 2), (spawn["int1"], spawn["int2"]))
            child = self.fx.SH[6]["skillList"][effect_target(spawn)[1]]
            self.assertEqual({sprite}, {o["actionGroupNumber"] for o in objects(child, 0)})
            end, = [o["startFrame"] for o in objects(parent, 71)
                    if o["bsdxInfoCollectionList1"][0]["typeList"] == [0]]
            self.assertLessEqual((strike["hitCount"] - 1) * strike["hitInterval"], end)
            self.assertLessEqual(end, 65)
        self.assertEqual(3, len(parents))

    def test_vertical_beam_and_accelerating_orbs(self):
        # A beam with no slot 19 would exhaust its timer in mid-air.
        for index in (0, 1):
            normal = units(self.shot(254)["phasesInfo"][index])
            super_beam = units(self.shot(252)["phasesInfo"][index])
            self.assertEqual(normal[19], super_beam[19])
            self.assertLess(min(o["int5"] for o in super_beam[19]), 0)
        orbs = emitters(self.skill("Tukina", 38))
        self.assertEqual(4, len(orbs))
        self.assertEqual({-36, -12, 12, 36}, {parts(o)[14]["int5"] for o in orbs})
        for shot in orbs:
            data = parts(shot)
            self.assertFalse({32, 33, 34}.intersection(data))
            self.assertEqual([0, 0], data[7]["bsdxInfoCollectionList"][0]["intList3"])
            self.assertEqual(20, data[11]["int5"])

    def test_normal_and_fc_arrows_have_distinct_damage(self):
        single, = emitters(self.skill("Tukina", 21))
        volley = emitters(self.skill("Tukina", 22))
        self.assertEqual(self.fx.tcache[310], effect_target(single))
        self.assertEqual([10, 10, 10], [parts(o)[4]["int5"] for o in volley])
        target, = {effect_target(o) for o in volley}
        self.assertNotEqual(effect_target(single), target)
        burst = self.fx.SH[target[0]]["skillList"][target[1]]
        self.assertEqual([10, 10, 9], [damage_list(h)[0] for h in hits(burst)])
        self.assertEqual([65, 65, 55], [damage_list(h)[0] for h in hits(self.shot(310))])

    def test_output_prefixes_and_sounds(self):
        self.assertEqual((OUTPUT / "actions.json").read_bytes(), json_bytes(self.meta))
        originals = {name: (OUTPUT / name).read_bytes() for name in self.files}
        encoded = self.codec.encode(self.files)
        self.assertEqual(6, len(encoded))
        for name, content in encoded.items():
            self.assertEqual(originals[name], content, name)
        for name in self.meta["shared"]:
            self.assertTrue(encoded[name].startswith(self.paths[name].read_bytes()), name)
        start = len(glist(self.dx["SeGroup.grp"])[37]["seItems"])
        self.assertEqual(list(range(start, start + 11)), [s["index"] for s in self.meta["se"]])
        self.assertTrue("field06" in self.actions.sounds.existing)
        self.assertEqual(11, len(self.sounds))
        for name, content in self.sounds.items():
            self.assertTrue(name.startswith("BFE4_"))
            self.assertEqual((OUTPUT / name).read_bytes(), content)


if __name__ == "__main__":
    if "--preview" in sys.argv:
        sys.argv.remove("--preview")
        OUTPUT = WORK
    unittest.main()

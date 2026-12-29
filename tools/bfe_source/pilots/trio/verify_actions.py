"""Integration checks for the BFE trio. Run with python -B run.py trio verify_actions."""
import sys
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory

from prepare import DISC, Disc, json_bytes
from pilots.trio.actions import Actions, Codecs, DEST, baseline, bfe_waz, effect_target, objects, sources
from pilots.trio.catalog import ROSTER, title
from pilots.trio.tuning import compress_event
from pilots.trio.codecs import WORK


OUTPUT = DEST


def opening(skill, ground):
    """First damaging event or projectile emission along a close-target route.

    Frame-zero ground/air dispatchers consume one frame here. This is a static
    budget, excluding missile travel, target movement, and actual engine timing.
    """
    index = elapsed = 0
    visited = set()
    while index not in visited:
        visited.add(index)
        phase = skill["phasesInfo"][index]
        units = {u["unitQuantity"]: u["skillInfoObjectList"] for u in phase["skillUnitCollection"]}
        active = list(units.get(41, []))
        active.extend(o for o in units.get(48, []) if (effect_target(o) or (-1,))[0] in (4, 6))
        if active:
            return elapsed + min(x["startFrame"] for x in active)
        routes = []
        for event in units[71]:
            condition = event["bsdxInfoCollectionList1"][0]["typeList"]
            if condition in ([0], [2, 3, 6, 2]) or (condition == [2, 7, 16] and ground):
                routes.append((event["startFrame"], event["bsdxInfoCollectionList2"][0]))
        if not routes:
            raise AssertionError(f"Unable to resolve {skill['skillNameJapanese']} phase {index}")
        frame, route = min(routes, key=lambda x: x[0])
        if route["typeList"] != [0, 1]:
            return None
        index = route["paramList"][0]
        elapsed += frame + 1
    raise AssertionError(f"Loop before first attack {skill['skillNameJapanese']}")


class CodecStorageTest(unittest.TestCase):
    def test_only_requested_outputs_survive_a_round_trip_or_failed_job(self):
        WORK.mkdir(parents=True, exist_ok=True)
        with TemporaryDirectory(dir=WORK) as tmp:
            codec = Codecs.__new__(Codecs)
            codec.work = folder = Path(tmp)
            source = folder / "source.waz"
            source.write_bytes(b"input")
            reserved = folder / "example.waz.json"
            reserved.write_bytes(b"unrelated file")

            def conversion(jobs):
                for *_, dest in jobs:
                    self.assertTrue(dest.resolve().is_relative_to(folder))
                    dest.write_bytes(b'{"kind": 7}' if dest.suffix == ".json" else b"validated")

            codec.run = conversion
            result = codec.decode({"example.waz": source})
            self.assertEqual({"example.waz": {"kind": 7}}, result)
            self.assertEqual({"example.waz": b"validated"}, codec.encode(result))

            def failed(jobs):
                conversion(jobs)
                raise RuntimeError("interrupted conversion")

            codec.run = failed
            with self.assertRaises(RuntimeError):
                codec.encode(result)
            self.assertEqual(b"unrelated file", reserved.read_bytes())
            self.assertEqual({source, reserved}, set(folder.iterdir()))


class TrioActionsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.codec = Codecs()
        cls.base = baseline()
        cls.dx = cls.codec.decode(sources(cls.base))
        cls.actions = Actions(cls.dx, cls.base, DISC)
        cls.meta, cls.files = cls.actions.build()
        cls.sound_files = {}
        cls.meta["se"] = cls.actions.sounds.render(cls.sound_files)

    def test_equipment_covers_every_unique_disc_move(self):
        with Disc(DISC) as disc:
            all_files = {m.name: m for m in disc.allpac()}
            for name, (_, alt, _, _) in ROSTER.items():
                equipment = self.meta["characters"][name.lower()]["weapons"]
                originals = {}
                for src in filter(None, (name, alt)):
                    for skill in bfe_waz.named(disc.read(all_files[src + ".WAZ"])):
                        originals.setdefault(title(skill), (src, skill["index"], skill["header"]["group"] == 1))
                self.assertEqual(len(originals), len(equipment))
                self.assertEqual(originals, {w["name"]: (w["source"], w["sourceIndex"], w["fc"])
                                             for w in equipment})

    def test_startups_heat_and_shield(self):
        attacks = supers = 0
        for entry in self.meta["characters"].values():
            skills = self.files[entry["file"]]["skillList"]
            self.assertEqual(90, entry["weapons"][0]["power"])
            for weapon in entry["weapons"]:
                action = skills[weapon["skill"]]
                self.assertEqual(weapon["name"], action["skillNameJapanese"])
                self.assertEqual(weapon["code"], action["skillNameEnglish"])
                self.assertLessEqual(weapon["heat"], 80 if weapon["fc"] else 24)
                if weapon["name"] == "シールド":
                    self.assertIsNone(opening(action, True))
                    self.assertTrue(any(x["int4"] > 0 for x in objects(action, 36)))
                    continue
                attacks += 1
                supers += weapon["fc"]
                for ground in (True, False):
                    with self.subTest(name=weapon["name"], ground=ground):
                        self.assertLessEqual(opening(action, ground), 14 if weapon["fc"] else 9)
        self.assertEqual((84, 12), (attacks, supers))

    def test_shapes_and_timing(self):
        for duration in range(1, 25):
            length, patterns = compress_event(30, [(0, 0, 20), (1, 21, 21), (2, 22, 29)], duration)
            self.assertEqual(max(3, duration), length)
            self.assertEqual([0, 1, 2], [i for i, _, _ in patterns])
            self.assertEqual(list(range(length)), [f for _, a, b in patterns for f in range(a, b + 1)])
        for entry in self.meta["characters"].values():
            skills = self.files[entry["file"]]["skillList"]
            self.assertEqual(skills[:12], self.dx["Tooru.waz"]["skillList"][:12])
            self.assertEqual(entry["initializer"], len(skills) - 1)
            for skill in skills[12:]:
                for turn, ph in enumerate(skill["phasesInfo"]):
                    for unit in ph["skillUnitCollection"]:
                        if unit["unitQuantity"] != 71:
                            continue
                        for event in unit["skillInfoObjectList"]:
                            if event["bsdxInfoCollectionList1"][0]["typeList"] == [2, 7, 16]:
                                self.assertNotEqual([turn], event["bsdxInfoCollectionList2"][0]["paramList"])

    def test_generated_files_and_inherited_actions(self):
        def verify(name, data):
            self.assertEqual((OUTPUT / name).read_bytes(), data, name)

        verify("actions.json", json_bytes(self.meta))
        # PortTool writes its round trip in WORK. Read the independent preview
        # before encoding so the codec cannot accidentally verify its own output.
        original = {name: (OUTPUT / name).read_bytes() for name in self.files}
        encoded = self.codec.encode(self.files)
        self.assertEqual(6, len(encoded))
        self.assertEqual(7, len(self.sound_files))
        for name, output in encoded.items():
            self.assertEqual(original[name], output, name)
        for name, output in self.sound_files.items():
            verify(name, output)
        for name in self.meta["shared"]:
            previous = (self.base / name).read_bytes()
            self.assertTrue(encoded[name].startswith(previous), name)

    def test_downward_beam_retires_on_every_fall_branch(self):
        # The r1 preview hung in the falling carrier after 75 seconds.
        def transitions(index, turn):
            _, seq = self.actions.fx.tcache[index]
            phase = self.files["Tama04.waz"]["skillList"][seq]["phasesInfo"][turn]
            return next(u["skillInfoObjectList"] for u in phase["skillUnitCollection"]
                        if u["unitQuantity"] == 71)

        # Verify the ground/wall/impact routes as well as the no-contact timeout
        # for both the downward beam and the original bomb-dropping bit.
        for index, fall in ((319, 3), (51, 2)):
            checks = transitions(index, fall)
            self.assertGreaterEqual(len(checks), 6)
            for event in checks:
                target = event["bsdxInfoCollectionList2"][0]
                self.assertEqual(([0, 1], [fall + 1]), (target["typeList"], target["paramList"]))
            self.assertEqual([0], checks[-1]["bsdxInfoCollectionList1"][0]["typeList"])
            self.assertLess(checks[-1]["endFrame"], 180)
            burst, = transitions(index, fall + 1)
            self.assertEqual([0, 2], burst["bsdxInfoCollectionList2"][0]["typeList"])
            self.assertLess(burst["endFrame"], 30)
        for event in transitions(266, 0):
            self.assertEqual([0, 2], event["bsdxInfoCollectionList2"][0]["typeList"])
            self.assertLess(event["endFrame"], 210)

    def test_persistent_projectile_timeouts(self):
        for index, maximum in ((316, 120), (318, 400), (321, 220), (322, 300), (331, 230), (391, 300)):
            _, seq = self.actions.fx.tcache[index]
            skill = self.files["Tama04.waz"]["skillList"][seq]
            timers = 0
            for phase in skill["phasesInfo"]:
                changes = next(u["skillInfoObjectList"] for u in phase["skillUnitCollection"]
                               if u["unitQuantity"] == 71)
                for event in changes:
                    check = event["bsdxInfoCollectionList1"][0]
                    if check["typeList"] != [2, 0, 1, 3]:
                        continue
                    if index != 391:
                        self.assertIs(event, changes[0])
                    self.assertLessEqual(check["paramList"][0], maximum)
                    timers += 1
            self.assertGreater(timers, 0, skill["skillNameJapanese"])
            if index == 331:
                self.assertEqual(3, list(objects(skill, 41))[-1]["hitCount"])

    def test_no_unbounded_turn_cycles_after_timeout(self):
        # A long-lived projectile may loop on purpose. Once the absolute timer
        # and finite loop counters expire, no contact branch may re-enter an
        # earlier turn indefinitely. Check every possible entry, including
        # turns entered only through an air or range condition.
        skills = [s for c in self.meta["characters"].values()
                  for s in self.files[c["file"]]["skillList"][12:]]
        skills.extend(self.actions.fx.appended[4])
        for skill in skills:
            path, complete = set(), set()

            def visit(index):
                if index in complete:
                    return
                self.assertNotIn(index, path, f"Unbounded repeat in {skill['skillNameJapanese']}")
                path.add(index)
                phase = skill["phasesInfo"][index]
                changes = next(u["skillInfoObjectList"] for u in phase["skillUnitCollection"]
                               if u["unitQuantity"] == 71)
                for event in changes:
                    test = event["bsdxInfoCollectionList1"][0]["typeList"]
                    if test == [2, 0, 0, 2]:
                        continue
                    target = event["bsdxInfoCollectionList2"][0]
                    if target["typeList"] == [0, 1]:
                        visit(target["paramList"][0])
                    if test == [2, 0, 1, 3] and event["startFrame"] == 0:
                        break
                path.remove(index)
                complete.add(index)

            for turn in range(skill["phaseQuantity"]):
                visit(turn)

    def test_bachelor_emitter_poses(self):
        actions = self.files["Bachelor.waz"]["skillList"]
        for index, count in ((6, 5), (14, 1), (23, 4)):
            emitters = [o for o in objects(actions[12 + index], 48) if effect_target(o)[0] == 4]
            self.assertEqual(count, len(emitters))
            for event in emitters:
                data = {part["unitSlotNum"]: part["data"] for part in event["ceventEffectUnitList"]}
                if index == 6:
                    self.assertEqual([0, 1], data[7]["bsdxInfoCollectionList"][0]["intList3"])
                else:
                    self.assertFalse({11, 32}.intersection(data))

    def test_trace_regressions(self):
        # R2 trajectories had a -68 px lateral offset on the wire mine and
        # grounded projectiles leaving the attack state after just one frame.
        def skill(tama):
            _, seq = self.actions.fx.tcache[tama]
            return self.files["Tama04.waz"]["skillList"][seq]

        for mech, index, origin in [("Genha", 22, [0, 0]), ("Bachelor", 10, [1, 0])]:
            move = self.files[mech + ".waz"]["skillList"][index + 12]
            emitter, = [o for o in objects(move, 48) if effect_target(o)[0] == 4]
            attrs = {u["unitSlotNum"]: u["data"] for u in emitter["ceventEffectUnitList"]}
            self.assertEqual(origin, attrs[7]["bsdxInfoCollectionList"][0]["intList3"])
            self.assertEqual(0, emitter["startFrame"])
            self.assertTrue(any(x["int4"] == 1 for x in objects(move, 47)))
        for index in (37, 282):
            changes = list(objects(skill(index), 71))
            self.assertFalse(any(c["bsdxInfoCollectionList1"][0]["typeList"] == [2, 7, 16]
                                 for c in changes))
            self.assertGreaterEqual(next(objects(skill(index), 41))["endFrame"], 48)
        self.assertIn(169, {o["actionGroupNumber"] for o in objects(skill(282), 0)})
        self.assertTrue(all(o["int2"] == 0 and o["int5"] == 0 for o in objects(skill(319), 18)))
        self.assertTrue(all(o["hitCount"] == 2 for o in objects(skill(266), 41)))
        self.assertLessEqual(max(abs(o["int2"]) for o in objects(skill(321), 18)), 4)

    def test_downward_beam_reaches_the_emission_turn(self):
        flight = self.files["Tama04.waz"]["skillList"]
        carrier = flight[self.actions.fx.tcache[319][1]]
        for turn, phase in enumerate(carrier["phasesInfo"][:2]):
            routes = next(u["skillInfoObjectList"] for u in phase["skillUnitCollection"]
                          if u["unitQuantity"] == 71)
            for event in routes:
                target = event["bsdxInfoCollectionList2"][0]
                self.assertEqual(([0, 1], [turn + 1]), (target["typeList"], target["paramList"]))
        shots = next(u["skillInfoObjectList"] for u in carrier["phasesInfo"][2]["skillUnitCollection"]
                     if u["unitQuantity"] == 48)
        self.assertIn(self.actions.fx.tcache[266], {effect_target(o) for o in shots})
        beam = flight[self.actions.fx.tcache[266][1]]
        self.assertTrue(list(objects(beam, 41)))
        self.assertEqual(-144, next(objects(beam, 19))["int5"])

    def test_separate_carriers(self):
        bachelor = self.files["Bachelor.waz"]["skillList"]
        flight = self.files["Tama04.waz"]["skillList"]
        single = self.actions.fx.tcache[321]
        ring = (4, len(flight) - 1)
        self.assertNotEqual(single, ring)
        for index, count, ref, limit in ((14, 1, single, 220), (23, 4, ring, 106)):
            targets = [effect_target(x) for x in objects(bachelor[12 + index], 48)]
            self.assertEqual([ref] * count, targets)
            carrier = flight[ref[1]]
            checks = [x["bsdxInfoCollectionList1"][0] for x in objects(carrier, 71)]
            self.assertEqual([[limit]] * 3, [c["paramList"] for c in checks if c["typeList"] == [2, 0, 1, 3]])
            self.assertIn(self.actions.fx.tcache[37], {effect_target(x) for x in objects(carrier, 48)})
        bazooka = flight[self.actions.fx.tcache[320][1]]
        self.assertEqual([0, 62, 124], [x["startFrame"] for x in objects(bazooka, 48)
                                       if effect_target(x) == self.actions.fx.tcache[15]])


if __name__ == "__main__":
    if "--preview" in sys.argv:
        sys.argv.remove("--preview")
        OUTPUT = WORK
    unittest.main()

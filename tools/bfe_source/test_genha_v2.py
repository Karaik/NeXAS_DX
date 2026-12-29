"""Verify the assembled player against the original v2 donor, including every recursive child."""
from copy import deepcopy
from pathlib import Path
import struct
import unittest

from prepare import ROOT
from prepare_genha import DEST, SOURCE, prepare
from pilots.trio.codecs import Codecs, read_json


FILES = {2: "Tama02.waz", 4: "Tama04.waz", 6: "Laser.waz"}
FIRST = {2: 115, 4: 192, 6: 205}


def nodes(value):
    if isinstance(value, dict):
        yield value
        for item in value.values():
            yield from nodes(item)
    if isinstance(value, list):
        for item in value:
            yield from nodes(item)


def clean(value):
    for item in nodes(value):
        item.pop("offset", None)
    return value


class GenhaV2Test(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.out = Path(read_json(ROOT / "target/bfe-eight-builds/latest.json")["assetRoot"])
        codec = Codecs(ROOT / "target/bfe-second-tmp/genha-check")
        files = ("Genha.mek", "Genha.waz", "SeGroup.grp", *FILES.values())
        cls.source = codec.decode({name: DEST / name for name in files})
        cls.result = codec.decode({name: cls.out / name for name in files})
        cls.start = {}
        for group, filename in FILES.items():
            donor = cls.source[filename]["skillList"]
            actual = cls.result[filename]["skillList"]
            cls.start[group] = len(actual) - (len(donor) - FIRST[group])
        cls.first_se = len(cls.result["SeGroup.grp"]["seList"][37]["seItems"]) - 2

    def test_source_is_the_verified_upstream_release(self):
        self.assertEqual(63, prepare(SOURCE, DEST, True))
        for source in DEST.iterdir():
            if source.suffix.lower() not in (".png", ".ogg", ".spm"):
                continue
            self.assertEqual(source.read_bytes(), (self.out / source.name).read_bytes(), source.name)

    def normalize_action(self, action):
        # Reverse just the relocation, then compare every other field in the
        # parsed skill. This covers input conditions, heat, damage and timing.
        actual = clean(deepcopy(action))
        for item in nodes(actual):
            if "wazFileNo" in item:
                g, n = item["wazFileNo"], item["wazSequenceNo"]
                # Validate the actual destination before reversing the mapping.
                # A stale donor index would otherwise compare equal to itself.
                if (g, n) in ((0, 98), (0, 104), (6, 67)):
                    continue
                self.assertIn(g, FILES, (g, n))
                self.assertIn(n, range(self.start[g], len(self.result[FILES[g]]["skillList"])),
                              f"Unrelocated Genha action {g}:{n} in {actual['skillNameJapanese']}")
                item["wazSequenceNo"] = FIRST[g] + n - self.start[g]
            if item.get("spmFileSequence") == 152:
                item["spmFileSequence"] = 134
            if item.get("slotNum") not in (52, 53) or "byteDataList" not in item:
                continue
            for raw in item["byteDataList"]:
                g, n = struct.unpack("<ii", bytes(x & 255 for x in raw[:8]))
                if item["slotNum"] == 53:
                    self.assertEqual(42, g)
                    g, n = 6, 109 + n
                elif g == 37 and n >= self.first_se:
                    n = 168 + n - self.first_se
                raw[:8] = struct.unpack("<8b", struct.pack("<ii", g, n))
        return actual

    def test_all_37_player_actions_and_24_children_match_with_no_foreign_tail(self):
        src, dst = (m["Genha.waz"]["skillList"] for m in (self.source, self.result))
        self.assertEqual((37, 37), (len(src), len(dst)))
        # Use the Japanese names to find each donor action independently of
        # the release's row permutation. The first twelve are basic motions.
        normalized = [self.normalize_action(a) for a in dst]
        self.assertEqual(clean(deepcopy(src[:12])), normalized[:12])
        by_name = {s["skillNameJapanese"]: s for s in normalized[12:]}
        self.assertEqual(25, len(by_name))
        # The assembled DX initializer adds the same 3-frame burst as the
        # other playable imports. Keep all original gameplay comparisons.
        units = by_name["イニシャライザ"]["phasesInfo"][0]["skillUnitCollection"]
        added, = [u for u in units if u["unitQuantity"] == 64]
        burst, = added["skillInfoObjectList"]
        self.assertEqual((14, 16, 29), (burst["startFrame"], burst["endFrame"], burst["typeId"]))
        self.assertEqual([0, 0, 0, 100, 0, 700, 5, 156, 1, 255, 255, 255],
                         [burst[f"int{i}"] for i in range(1, 13)])
        units.remove(added)
        for s in src[12:]:
            self.assertEqual(clean(deepcopy(s)), by_name[s["skillNameJapanese"]], s["skillNameJapanese"])
        reached = set()
        queue = list(src)
        while queue:
            for ref in nodes(queue.pop()):
                if "wazFileNo" not in ref:
                    continue
                g, n = ref["wazFileNo"], ref["wazSequenceNo"]
                if (g, n) in reached or (g, n) in ((0, 98), (0, 104), (6, 67)):
                    continue
                self.assertIn(g, FILES)
                self.assertGreaterEqual(n, FIRST[g])
                reached.add((g, n))
                queue.append(self.source[FILES[g]]["skillList"][n])
        self.assertEqual(24, len(reached))
        for g, file in FILES.items():
            # The boss pass now rebuilds the EIGHT prefix beside this run
            # from full-scale inputs. Do not compare it to the old 3/8 preset.
            old = (self.out.parents[1] / "boss/leviathan/actions" / file).read_bytes()
            self.assertTrue((self.out / file).read_bytes().startswith(old), file)
            actual = self.result[file]["skillList"][self.start[g]:]
            donor = self.source[file]["skillList"][FIRST[g]:]
            self.assertEqual(set(range(FIRST[g], FIRST[g] + len(donor))), {n for i, n in reached if i == g})
            for a, b in zip(donor, actual, strict=True):
                self.assertEqual(clean(deepcopy(a)), self.normalize_action(b), a["skillNameEnglish"])

    def test_native_movement_loadout_ai_and_voice_indices(self):
        src, dst = (m["Genha.mek"] for m in (self.source, self.result))
        self.assertEqual(dict(src["mekBasicInfo"], wazFileSequence=122, spmFileSequence=152), dst["mekBasicInfo"])
        self.assertEqual(src["mekPairBlock"], dst["mekPairBlock"])
        new = {m["weaponName"]: int(i) for i, m in dst["mekWeaponInfoMap"].items()}
        mapping = {int(i): new[m["weaponName"]] for i, m in src["mekWeaponInfoMap"].items()}
        self.assertEqual([*range(17), 22, 17, 18, 19, 20, 21, 23, 24], list(mapping.values()))
        for old, idx in mapping.items():
            spec = dict(src["mekWeaponInfoMap"][str(old)], wazSequence=12 + idx)
            self.assertEqual(clean(spec), clean(deepcopy(dst["mekWeaponInfoMap"][str(idx)])))
        ai = deepcopy(src["mekAiInfoList"])
        for event in nodes(ai):
            if "mekWeaponInfoMapNo" in event:
                event["mekWeaponInfoMapNo"] = mapping[event["mekWeaponInfoMapNo"]]
        self.assertEqual(clean(ai), clean(deepcopy(dst["mekAiInfoList"])))
        voice = deepcopy(src["mekVoiceInfo"])
        voice["version"] = 42
        for item in nodes(voice):
            if "groupId" in item:
                item["groupId"] -= 109
        self.assertEqual(voice, dst["mekVoiceInfo"])


if __name__ == "__main__":
    unittest.main()

"""Local-only tests for the pinned kit, the combat cache and v3 table comparison."""
from copy import deepcopy
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from johalon import pinned
from johalon.combat_check import compare_actor
import mech_mods as bundle
from verify_mech_mods import compare


class MechModInputsTest(unittest.TestCase):
    def test_only_reviewed_source_files_are_copied(self):
        self.assertEqual(len(set(pinned.FILES)), len(pinned.FILES))
        for name in pinned.FILES:
            self.assertTrue(name == "LICENSE" or Path(name).suffix in {".json", ".java", ".py"})
            self.assertFalse(Path(name).is_absolute())
            self.assertNotIn("..", Path(name).parts)
        with tempfile.TemporaryDirectory(dir=bundle.TARGET) as tmp:
            root = Path(tmp)
            data = {n: b"first\nsecond\n" for n in pinned.FILES}
            checksum = pinned.signature(data)
            self.assertEqual(checksum, pinned.signature({n: b"first\r\nsecond\r\n" for n in data}))
            with patch.object(pinned, "CODE_SHA", checksum):
                pinned.write_sources(root, data)
                self.assertEqual(data, pinned.sources(root))
                changed = root / "tools/mech_build.py"
                changed.write_bytes(b"edited")
                with self.assertRaises(ValueError):
                    pinned.write_sources(root, data)
                self.assertEqual(changed.read_bytes(), b"edited")
                with self.assertRaises(ValueError):
                    pinned.sources(root)

    def test_unrecognized_generated_inputs_are_kept(self):
        with tempfile.TemporaryDirectory(dir=bundle.TARGET) as tmp:
            file = Path(tmp) / "Genha.waz"
            file.write_bytes(b"manual edit")
            with self.assertRaises(ValueError):
                bundle.inventory(file.parent)
            self.assertEqual(b"manual edit", file.read_bytes())

    def test_comparison_uses_names_without_losing_index_or_multiple_hit_order(self):
        fields = ["No", "Name", "Hits"]
        expected = [["0", "A", "1\n2"], ["1", "B", "3"], ["2", "A", "4"]]
        actual = [["0", "B", "3"], ["1", "A", "1<br>2"], ["2", "A", "4"]]
        with patch("verify_mech_mods.reference", return_value=(fields, expected)):
            self.assertEqual(3, compare("X", fields, actual))
            for bad in (["0", "B", "9"], ["0", "C", "3"], ["1", "B", "3"]):
                with self.assertRaises(ValueError):
                    compare("X", fields, [bad, *actual[1:]])
            with self.assertRaises(ValueError):
                compare("X", fields, [actual[0], ["1", "A", "2<br>1"], actual[2]])

    @unittest.skipUnless(bundle.CACHE.is_dir(), "Prepare v3 inputs first")
    def test_materialized_combat_set_has_no_menu_dll_or_audio(self):
        files = bundle.inventory(bundle.CACHE)
        self.assertEqual(159, len(files))
        self.assertEqual({"tooru.mek", "genha.mek", "leviathan.mek"},
                         {name for name in files if name.endswith(".mek")})
        self.assertFalse(any(name.startswith(("select", "yuki")) for name in files))


class CombatComparisonTest(unittest.TestCase):
    @staticmethod
    def actor(names, attacks):
        gear = {str(i): dict(weaponName=title, weaponDescription=title, wazSequence=12 + i, heatMaxConsumption=5)
                for i, title in enumerate(names)}
        events = [dict(type=1)] + [dict(mekWeaponInfoMapNo=i, activationProbability=300, conditions=[0, 1])
                                    for i in attacks]
        return dict(mekBasicInfo=dict(baseHealth=600, permanentArmor=1), mekWeaponInfoMap=gear,
                    mekAiInfoList=[dict(aiTypeEnglish="DEFAULT", cpuEventList=events),
                                   dict(aiTypeEnglish="TAKKLE_ONLY", cpuEventList=[])])

    def test_reika_skips_only_two_exclusive_attacks_and_reindexes_every_other_rule(self):
        original = self.actor(["星", "糸", "月", "永遠の世界"], [1, 0, 2, 1, 3])
        reika = self.actor(["月", "星"], [1, 0])
        reika["mekAiInfoList"].append(dict(aiTypeEnglish="HELL_EX"))
        before = deepcopy(original)
        checked = compare_actor("Leviathan", original, reika)
        self.assertEqual(["糸", "糸", "永遠の世界"], checked["profiles"]["DEFAULT"]["removedAttacks"])
        self.assertEqual(3, checked["profiles"]["DEFAULT"]["events"])
        self.assertEqual(before, original)
        with self.assertRaises(ValueError):
            compare_actor("Leviathan2", original, reika)
        with self.assertRaises(ValueError):
            compare_actor("Leviathan", original, self.actor(["星", "月", "糸"], [0, 1]))

    def test_stat_weapon_and_cpu_changes_cannot_hide_behind_an_unchanged_table_length(self):
        original = self.actor(["星", "月"], [1, 0])
        for item, key in [("basic", "permanentArmor"), ("gear", "heatMaxConsumption"),
                          ("gear", "wazSequence"), ("rule", "mekWeaponInfoMapNo"),
                          ("rule", "conditions"), ("rule", "activationProbability")]:
            with self.subTest(field=key):
                altered = deepcopy(original)
                target = dict(basic=altered["mekBasicInfo"], gear=altered["mekWeaponInfoMap"]["0"],
                              rule=altered["mekAiInfoList"][0]["cpuEventList"][1])
                target[item][key] = 0
                with self.assertRaises(ValueError):
                    compare_actor("Leviathan2", original, altered)
        missing = deepcopy(original)
        missing["mekAiInfoList"].pop()
        with self.assertRaises(ValueError):
            compare_actor("Leviathan2", original, missing)
        invalid = self.actor(["星", "月"], [1, 8])
        with self.assertRaises(ValueError):
            compare_actor("Genha", invalid, original)

    def test_same_title_levels_keep_their_order_and_only_curated_descriptions_may_change(self):
        base = self.actor(["ローキック", "追尾弾", "追尾弾"], [1, 2])
        game = deepcopy(base)
        game["mekWeaponInfoMap"]["0"]["weaponDescription"] = "足元を払う下段蹴り。倒れた相手にも届くので、起き上がる前に追撃できる。"
        self.assertEqual([0], compare_actor("Tooru", base, game)["localDescriptions"])
        with self.assertRaises(ValueError):
            compare_actor("Genha", base, game)
        game["mekAiInfoList"][0]["cpuEventList"].reverse()
        with self.assertRaises(ValueError):
            compare_actor("Tooru", base, game)


if __name__ == "__main__":
    unittest.main()

"""Offline contracts for the managed EIGHT boss upgrades. No game or PS2 disc required."""
from copy import deepcopy
from types import SimpleNamespace
import unittest

from pilots.leviathan.finishers import PULL_RECT, center_finish, pull_field, pull_pages, tenfold_projectiles, units
from pilots.trio.tuning import damage_list, hits


def hit(power, minimum, count=1, interval=0):
    field = dict(typeList=[0], paramList=[power])
    return dict(attackTargetType=1, hitCount=count, hitInterval=interval, minDamage=minimum,
                ceventHitUnitList=[dict(unitSlotNum=6, data=dict(bsdxInfoCollectionList=[field]))])


def phase(**slots):
    return dict(skillUnitCollection=[dict(unitQuantity=int(key), skillInfoObjectList=events)
                                     for key, events in slots.items()])


def world_fixture():
    pull = hit(0, 0, 6, 6)
    for slot in (17, 18, 19, 20):
        angle = dict(typeList=[1], intList4=[9, 0])
        direction = dict(unitSlotNum=8, data=dict(bsdxInfoCollectionList=[angle]))
        recoil = dict(int1=int(slot >= 19), int8=-6, ceventNokezoriUnitList=[direction])
        pull["ceventHitUnitList"].append(dict(unitSlotNum=slot, data=recoil))
    close = dict(bsdxInfoCollectionList1=[dict(typeList=[2, 3, 6, 2], paramList=[130])],
                 bsdxInfoCollectionList2=[dict(paramList=[5])])
    timeout = dict(bsdxInfoCollectionList2=[dict(paramList=[4])])
    sprite = dict(actionGroupNumber=139, actionNumber=0)
    phases = [phase() for _ in range(7)]
    phases[3] = phase(**{"0": [sprite], "41": [pull], "71": [close, timeout]})
    phases[5] = phase(**{"0": [sprite.copy()], "41": [hit(750, 675)]})
    return dict(phasesInfo=phases, skillNameJapanese="永遠の世界")


def private_fc_graph():
    beam = dict(skillNameEnglish="BFE_LINE112_PARENT", phasesInfo=[phase(**{"41": [hit(74, 66, 12, 5)]})])
    burst = dict(skillNameEnglish="BFE_TAMA341", phasesInfo=[phase(**{"41": [hit(68, 61), hit(22, 20)]})])
    ordinary = dict(skillNameEnglish="BFE_TAMA334", phasesInfo=[phase(**{"41": [hit(36, 13)]})])
    parent = dict(skillNameEnglish="beam root", links=[(6, 2)])
    fx = SimpleNamespace(SH={6: dict(skillList=[{}]), 4: dict(skillList=[{}])}, LF=6,
                         tcache={341: (4, 2)}, appended={6: [parent, beam], 4: [ordinary, burst]})
    files, manifest = {}, dict(characters={})
    for key in ("leviathan", "leviathan2"):
        files[key] = dict(skillList=[dict(links=[(6, 1)]), dict(links=[(4, 2)]), dict(links=[(4, 1)])])
        manifest["characters"][key] = dict(file=key, weapons=[
            dict(name="安らぎの歌", skill=0, fc=True), dict(name="輪廻", skill=1, fc=True), dict(name="光", skill=2, fc=False)])
    return fx, manifest, files, lambda node: node.get("links", [])


class BossFcTest(unittest.TestCase):
    def test_pull_pages_share_art_but_never_widen_the_finisher(self):
        area = dict(left=-132, top=-90, right=132, bottom=96)
        pages = [dict(hitFlag=7, chipData=[dict(imageNo=i)],
                      hitRects=[dict(unk0=n, hitRect=area.copy()) for n in (1, 2, 3)])
                 for i in range(368)]
        anims = [{} for _ in range(147)]
        anims[139] = dict(numPat=1, animRotateDirection=3, patData=[dict(pageNo=[280])])
        spm = dict(pageData=pages, animData=anims)
        original = deepcopy(spm)
        pull_pages(spm)
        self.assertEqual(pages[:368], original["pageData"])
        self.assertEqual(anims[:147], original["animData"])
        self.assertEqual((376, 148, [368]), (spm["numPageData"], spm["numAnimData"], anims[-1]["patData"][0]["pageNo"]))
        for i in range(8):
            self.assertEqual(pages[280 + i]["chipData"], pages[368 + i]["chipData"])
            self.assertEqual([PULL_RECT] * 3, [h["hitRect"] for h in pages[368 + i]["hitRects"]])
        with self.assertRaises(ValueError):
            pull_pages(spm)

    def test_outer_field_stays_harmless_and_the_original_miss_never_finishes(self):
        world = world_fixture()
        item = dict(skill=0, name="永遠の世界", fc=True)
        meta = dict(characters=dict(leviathan2=dict(file="ren", weapons=[item])))
        close, missed = deepcopy(units(world["phasesInfo"][3], 71))
        pull_field(world)
        center_finish(meta, {"ren": dict(skillList=[world])})
        self.assertEqual([close, missed], units(world["phasesInfo"][3], 71))
        pull, finish = hits(world)
        self.assertEqual(([0], 0, 10, 4), (damage_list(pull), pull["minDamage"], pull["hitCount"], pull["hitInterval"]))
        self.assertEqual([-18] * 4, [r["data"]["int8"] for r in pull["ceventHitUnitList"][1:]])
        self.assertEqual(147, units(world["phasesInfo"][3], 0)[0]["actionGroupNumber"])
        self.assertEqual(139, units(world["phasesInfo"][5], 0)[0]["actionGroupNumber"])
        self.assertEqual((1, 7500, 1), (finish["hitCount"], finish["minDamage"], finish["attackTargetType"]))
        self.assertEqual(dict(typeList=[2], paramList=[1000]),
                         finish["ceventHitUnitList"][0]["data"]["bsdxInfoCollectionList"][0])

    def test_unknown_distance_or_new_damage_on_pull_rejects_build(self):
        world = world_fixture()
        units(world["phasesInfo"][3], 71)[0]["bsdxInfoCollectionList1"][0]["paramList"] = [990]
        with self.assertRaises(ValueError):
            pull_field(world)
        world = world_fixture()
        damage_list(next(hits(world)))[0] = 100
        with self.assertRaises(ValueError):
            pull_field(world)

    def test_only_new_beam_and_burst_receive_tenfold_damage(self):
        fx, manifest, files, refs = private_fc_graph()
        old = deepcopy(fx)
        tenfold_projectiles(fx, manifest, files, refs)
        self.assertEqual(old.SH, fx.SH)
        self.assertEqual(old.appended[4][0], fx.appended[4][0])
        self.assertEqual(old.appended[6][0], fx.appended[6][0])
        for group, values in ((4, [(680, 610, 1), (220, 200, 1)]), (6, [(740, 660, 12)])):
            self.assertEqual(values, [(damage_list(h)[0], h["minDamage"], h["hitCount"])
                                      for h in hits(fx.appended[group][1])])

    def test_new_indirect_caller_in_an_ordinary_weapon_blocks_boost(self):
        fx, manifest, files, refs = private_fc_graph()
        fx.appended[4][0]["links"] = [(6, 1)]
        original = deepcopy(fx)
        with self.assertRaisesRegex(ValueError, "Unexpected Leviathan projectile consumer"):
            tenfold_projectiles(fx, manifest, files, refs)
        self.assertEqual(original, fx)


if __name__ == "__main__":
    unittest.main()

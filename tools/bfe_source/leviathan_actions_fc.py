"""Boss-only FC changes for the two EIGHT-stage Leviathans."""
from copy import deepcopy

from prepare import require
from trio_actions_tuning import damage_list, hits


# The original open-shell pose is shared with 輪廻. Duplicate only the eight
# directional page records for the harmless pull. All drawing chips point to
# the same image atlas. The close hit still uses the original body-sized pose.
SHELL = 139
PULL = 147
PULL_RECT = dict(left=-280, top=-220, right=280, bottom=220)
CENTER_DISTANCE = 130


def pull_pages(spm):
    pages, animations = spm["pageData"], spm["animData"]
    require(len(pages) == 368 and len(animations) == PULL, "Unexpected Leviathan2 sprite layout")
    pose = deepcopy(animations[SHELL])
    require(pose["numPat"] == 1 and pose["patData"][0]["pageNo"] == [280]
            and pose["animRotateDirection"] == 3, "Unexpected open-shell pose")
    pose["animName"] = "BFE079_PULL\r"
    pose["patData"][0]["pageNo"] = [len(pages)]
    copies = deepcopy(pages[280:288])
    for page in copies:
        contact = page["hitRects"][:3]
        require(page["hitFlag"] & 7 == 7 and [r["unk0"] for r in contact] == [1, 2, 3]
                and all(r["hitRect"] == dict(left=-132, top=-90, right=132, bottom=96) for r in contact),
                "Unknown open-shell contact area")
        for area in contact:
            area["hitRect"] = PULL_RECT.copy()
    pages.extend(copies)
    animations.append(pose)
    spm.update(numPageData=len(pages), numAnimData=len(animations))


def units(phase, slot):
    row, = [u for u in phase["skillUnitCollection"] if u["unitQuantity"] == slot]
    return row["skillInfoObjectList"]


def pull_field(skill):
    phases = skill["phasesInfo"]
    require(skill["skillNameJapanese"] == "永遠の世界" and len(phases) == 7,
            "Expected Ren's seven-phase FC")
    pull, finish = hits(skill)
    close, missed = units(phases[3], 71)
    check = close["bsdxInfoCollectionList1"][0]
    require(check["typeList"] == [2, 3, 6, 2] and check["paramList"] == [CENTER_DISTANCE]
            and close["bsdxInfoCollectionList2"][0]["paramList"] == [5]
            and missed["bsdxInfoCollectionList2"][0]["paramList"] == [4],
            "Unexpected close / miss branch")
    require(units(phases[3], 41) == [pull] and units(phases[5], 41) == [finish]
            and pull["attackTargetType"] == finish["attackTargetType"] == 1
            and damage_list(pull) == [0] and pull["minDamage"] == 0
            and (pull["hitCount"], pull["hitInterval"]) == (6, 6)
            and finish["hitCount"] == 1, "Unexpected pull and finish contacts")
    # Keep the 42-frame timeout, movement, height and visual effects. Four
    # native recoil modes cover ground, air, landing and knocked-down targets.
    recoil = [u for u in pull["ceventHitUnitList"] if u["unitSlotNum"] in (17, 18, 19, 20)]
    require(sorted(u["unitSlotNum"] for u in recoil) == [17, 18, 19, 20], "Missing pull directions")
    for record in recoil:
        variant = record["data"]
        direction, = [u["data"]["bsdxInfoCollectionList"][0] for u in variant["ceventNokezoriUnitList"]
                      if u["unitSlotNum"] == 8]
        require(variant["int8"] == -6 and variant["int1"] != 5 and direction["typeList"] == [1]
                and direction["intList4"] == [9, 0], "Expected inward radial recoil")
    sprites = units(phases[3], 0)
    require(sprites and all(e["actionGroupNumber"] == SHELL and e["actionNumber"] == 0
                            for e in sprites + units(phases[5], 0)), "Unexpected FC shell pose")
    for sprite in sprites:
        sprite["actionGroupNumber"] = PULL
    pull.update(hitCount=10, hitInterval=4)
    for record in recoil:
        record["data"]["int8"] = -18


def center_finish(manifest, files):
    # The common graph verifier accepts literal damage only. Once it has
    # verified the original attack areas and references, specialize just P5.
    row = manifest["characters"]["leviathan2"]
    item, = [w for w in row["weapons"] if w["name"] == "永遠の世界" and w["fc"]]
    world = files[row["file"]]["skillList"][item["skill"]]
    finish, = units(world["phasesInfo"][5], 41)
    require(world["skillNameJapanese"] == item["name"] and damage_list(finish) == [750]
            and finish["minDamage"] == 675 and finish["attackTargetType"] == 1
            and finish["hitCount"] == 1, "Changed contact finisher")
    field, = [u["data"]["bsdxInfoCollectionList"][0] for u in finish["ceventHitUnitList"]
              if u["unitSlotNum"] == 6]
    # DX 1.08 622C03 -> 63FB49: damage type 2 takes a percentage of the
    # victim's current HP. Use the normal hit pipeline, including invincibility
    # and scripted protections. Never write HP or apply this to the outer field.
    floor = damage_list(finish)[0] * 10
    field.update(typeList=[2], paramList=[1000])
    finish["minDamage"] = floor
    item.update(power=floor, victimHpPercent=1000,
                description="外殻を開き、周囲の敵を引き寄せる。殻の間近まで引き込むと、相手の残り耐久力に応じた致命の一撃を放つ。")


def tenfold_projectiles(fx, manifest, files, references):
    """Only modify the new burst shell and the beam parent after proving their callers."""
    additions = {(group, i): skill for group, skills in fx.appended.items() if skills
                 for i, skill in enumerate(skills, len(fx.SH[group]["skillList"]))}
    beam, = [key for key, skill in additions.items()
             if key[0] == fx.LF and skill["skillNameEnglish"] == "BFE_LINE112_PARENT"]
    burst = tuple(fx.tcache[341])
    targets = {"安らぎの歌": beam, "輪廻": burst}
    require(burst in additions and burst != beam, "Missing private boss FC projectile")
    for row in manifest["characters"].values():
        seen = set()
        for item in row["weapons"]:
            root = files[row["file"]]["skillList"][item["skill"]]
            reachable, pending = set(), list(references(root))
            while pending:
                key = pending.pop()
                if key not in additions or key in reachable:
                    continue
                reachable.add(key)
                pending.extend(references(additions[key]))
            expected = targets.get(item["name"]) if item["fc"] else None
            require(reachable.intersection(targets.values()) == ({expected} if expected else set()),
                    "Unexpected Leviathan projectile consumer " + item["name"])
            if expected:
                seen.add(expected)
        require(seen == {beam, burst}, "Incomplete shared Leviathan FC routes")
    for key, expected in ((beam, [(74, 66, 12)]), (burst, [(68, 61, 1), (22, 20, 1)])):
        contacts = list(hits(additions[key]))
        require([(damage_list(h)[0], h["minDamage"], h["hitCount"]) for h in contacts] == expected,
                "Unexpected boss FC power or hit count")
        for hit in contacts:
            damage_list(hit)[0] *= 10
            hit["minDamage"] *= 10

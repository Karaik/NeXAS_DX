"""Player timing, movement and raw damage for the two Leviathan WAZ files."""
from copy import deepcopy

from prepare import require
from pilots.second.tuning import profile
from pilots.trio.actions import effect_target, objects
from pilots.trio.tuning import (apply_direct, configure_tama as trio_tama, hits, timing_limits,
                                 tune_projectile)


MOVEMENT = {"無", "幻", "夢", "揺"}


def player_move(skill, item):
    p, name = skill["phases"], item["name"]
    if name in MOVEMENT or name == "惑":
        # The CPU teleports 500 pixels in one 30Hz tick. Give the player a
        # visible travel window and a cancel on reappearance in both routes.
        travel, recovery = p[-2:]
        require(travel["events"][0]["anim"] == 86, name)
        travel["events"][0]["wait"] = [3, 3]
        speed = {500: 32, 0: 0, -300: -30}[travel["speed"]["init"][0]]
        travel["speed"].update(init=[speed, speed], final=[speed, speed])
        if travel["jump"]["min_height"][0]:
            travel["jump"].update(min_height=[0, 0], x_start=[8, 8])
        if name == "揺":
            travel["move_dir"].update(type=1, flags=0, init=[90, 90], final=[90, 90])
        recovery["flags"] = (recovery["flags"] & ~128) | 64
    elif name in ("星", "月"):
        # Keep the air shortcut and landing strike. Prevent the dash from
        # travelling the entire width of the field before the shock wave.
        p[0]["jump"]["x_start"] = [4, 4]
        if name == "月":
            p[0]["events"][0]["wait"] = [2, 2]
        p[2]["speed"].update(init=[12, 12], final=[0, 0], step=[768, 768])
        p[2]["events"][0]["wait"] = [12, 12]
        p[3]["fire"].update(count=[8, 8, 0], angle_corr=[0, 359, 45 * 256])
    elif name in ("虹", "雷", "殻", "闇", "魂", "糸"):
        ticks = {"虹": 17, "雷": 11, "殻": 6, "闇": 12, "魂": 16, "糸": 16}[name]
        p[0]["events"][1]["wait"] = [ticks, ticks]
        if name == "雷":
            p[0]["fire"].update(angle_corr=[-36, 36, 72 * 256], angle_rand=[8, 8, 0])
        elif name == "闇":
            p[0]["fire"].update(loops=5, interval=[2, 2, 0], angle_rand=[60, 60, 0],
                                 pos_corr=[40, 40, 0])
        elif name == "魂":
            p[0]["fire"]["interval"] = [3, 3, 0]
    elif name == "光":
        p[0]["fire"].update(angle_rand=[24, 24, 0], interval=[2, 2, 0])
    elif name == "永遠の世界":
        p[3]["events"][0]["wait"] = [20, 20]
        # The enlarged body cannot approach closer than its radius plus
        # the opponent's. Keep the original close/finish branch accessible.
        p[3]["p_dist_in"] = 130 if item.get("boss") else 80
        p[3]["speed"].update(init=[8, 8], final=[4, 4])
        for i in (3, 5):
            p[i]["fire"].update(loops=5 if i == 3 else 4, interval=[2, 2, 0], count=[2, 2, 0])
        p[5]["events"][0]["wait"] = [10, 10]
    elif name == "安らぎの歌":
        p[0]["fire"].update(loops=2, interval=[0, 0, 0])
        p[1]["fire"].update(loops=2, interval=[0, 0, 0])
        p[0]["events"][1]["wait"] = [2, 2]
        p[1]["events"][0]["wait"] = [2, 2]
        p[2]["events"][0]["wait"] = [32, 32]
    elif name == "輪廻":
        p[3]["events"][0]["wait"] = [24, 24]
        p[3]["fire"].update(loops=8, interval=[2, 2, 0], angle_rand=[45, 45, 0])
        p[4]["fire"].update(count=[16, 16, 0], angle_corr=[0, 359, 5760])


def limits(skill, item):
    result = timing_limits(skill, item, {"殻"})
    p = skill["phases"]
    if item["name"] in ("星", "月"):
        for i in (0, 1):
            result[id(p[i]["events"][0])] = 3
        result[id(p[2]["events"][0])] = 24
        result[id(p[3]["events"][0])] = 10
    if item["name"] == "安らぎの歌":
        result[id(p[0]["events"][0])] = 4
        result[id(p[0]["events"][1])] = 4
        result[id(p[1]["events"][0])] = 4
    if item["name"] == "永遠の世界":
        for e in p[4]["events"]:
            result[id(e)] = 6
    return result


def configure_tama(tama):
    # Reuse the trio's visible trajectory and impact conversion for 282.
    trio_tama(tama)
    tama[335]["phases"][0]["events"][0]["zoom"].update(init=[96, 96], final=[96, 96])
    for index, phase, event, wait in (
            (267, 0, 0, 20), (334, 0, 0, 12), (334, 1, 0, 28), (334, 2, 0, 24),
            (337, 0, 0, 50), (337, 2, 0, 14), (337, 2, 1, 12), (338, 1, 0, 12),
            (342, 0, 1, 14), (342, 1, 0, 24), (372, 1, 0, 16), (372, 2, 0, 8)):
        tama[index]["phases"][phase]["events"][event]["wait"] = [wait, wait]
    for index, phase, loops, interval in ((267, 0, 5, 2), (337, 2, 5, 2), (372, 1, 5, 2)):
        tama[index]["phases"][phase]["fire"].update(loops=loops, interval=[interval, interval, 0])
    tama[334]["phases"][3]["fire"]["count"] = [4, 4, 0]
    tama[334]["phases"][1]["p_dist_in"] = 88
    # PS2 ground-relative sentinels are absolute offsets on the DX emitter.
    tama[267]["phases"][0]["fire"]["height_corr"] = [0, 0, 0]
    # DX stops the two bodies 60 px apart. The original 50 px trigger never
    # fired against a stationary opponent even at point blank. Keep the
    # training start (100 px) outside the trap and retain its timed expiry.
    tama[372]["phases"][0]["p_dist_in"] = 72
    # Each bolt used to jump up to 300 px away before gaining an attack
    # area. Keep all five within the warning field's 64-px radius.
    tama[372]["phases"][1]["fire"]["count"] = [1, 1, 0]
    tama[373]["phases"][0]["speed"].update(init=[12, 12], final=[12, 12])
    tama[373]["phases"][0]["events"][0]["wait"] = [0, 0]
    # Particle bursts use fast, invisible dispersal before the visible event.
    for i, velocity in ((336, 46), (338, 24)):
        tama[i]["phases"][0]["speed"].update(init=[velocity, velocity], final=[velocity, velocity])
    # The four orbiting fields reach a 4x sprite scale in the source.
    # Match the player's scale so the bursts don't obscure the entire shell.
    for phase in tama[342]["phases"]:
        for event in phase["events"]:
            zoom = event["zoom"]
            for key in ("init", "final", "step"):
                zoom[key] = [round(x * 3 / 8) if x > 0 else x for x in zoom[key]]
    for phase in tama[342]["phases"][1:]:
        phase["fire"]["count"] = [4, 4, 0]


def is_movement(item, action):
    return (item["name"] in MOVEMENT and item["kind"] == 2
            and any(o["int4"] == 1 for o in objects(action, 47))
            and any(o["int2"] or o["int5"] for slot in (18, 19) for o in objects(action, slot)))


def tune_direct(skill, item):
    name = item["name"]
    profiles = {"星": (125,), "月": (95,), "殻": (32,), "永遠の世界": (0, 500)}
    apply_direct(skill, item, profiles.get(name, ()), name == "殻")
    if name == "殻":
        hit, = hits(skill)
        hit.update(hitCount=3, hitInterval=5)
    if name == "永遠の世界":
        # The zero-damage pull (source flag 0x20) remains a setup for the
        # close branch. Do not retain the CPU's 6240-power minimum damage.
        pull, finish = hits(skill)
        pull.update(hitCount=6, hitInterval=6, minDamage=0)
        # The generic non-damaging hit sets all four recoil modes to 5
        # (disabled). Keep zero damage, but apply inward motion using the
        # DX radial object-to-victim direction and a negative velocity.
        for unit in pull["ceventHitUnitList"]:
            slot = unit["unitSlotNum"]
            if slot not in (17, 18, 19, 20):
                continue
            recoil = unit["data"]
            require(recoil["int1"] == 5, "Unexpected non-damaging recoil mode")
            recoil.update(int1=1 if slot >= 19 else 0, int3=8, int4=8, int8=-6, int9=50, int10=0)
            direction, = [v["data"]["bsdxInfoCollectionList"][0] for v in recoil["ceventNokezoriUnitList"]
                          if v["unitSlotNum"] == 8]
            direction.update(typeList=[1], paramList=[], intList3=[0, 0], intList4=[9, 0])
        finish.update(hitCount=1, hitInterval=0)


def tune_emitters(skill, item):
    name = item["name"]
    for event in objects(skill, 48):
        if effect_target(event)[0] != 4:
            continue
        parts = event["ceventEffectUnitList"]
        data = {x["unitSlotNum"]: x["data"] for x in parts}
        if name in MOVEMENT or name in ("惑", "星", "月", "輪廻", "永遠の世界"):
            # The shell, shock waves and storm all originate at the body.
            # Discard inherited scatter, hardpoint and grenade arc parameters.
            for slot in (7, 25):
                if slot in data:
                    data[slot]["bsdxInfoCollectionList"][0]["intList3"] = [0, 0]
            parts[:] = [x for x in parts if x["unitSlotNum"] not in (8, 9, 10, 32, 33)]
    if name == "糸":
        # The generic laser chain represents one root. SPR slot 81 and the
        # source WAZ launch three beams. Give each a distinct sprite direction
        # so the parent and tip follow their own root instead of overlapping.
        emit, = [u["skillInfoObjectList"] for p in skill["phasesInfo"] for u in p["skillUnitCollection"]
                 if u["unitQuantity"] == 48]
        root, = [o for o in emit if effect_target(o)[0] == 6]
        for angle in (-12, 12):
            side = deepcopy(root)
            direction, = [x["data"]["bsdxInfoCollectionList"][0] for x in side["ceventEffectUnitList"]
                          if x["unitSlotNum"] == 22]
            require(direction["typeList"] == [3, 0], "Unexpected thread direction")
            direction["paramList"] = [angle, 0]
            emit.append(side)


def trap_discharge(fx):
    """The visible ground ring supplies the first hit. Keep the five narrow follow-up bolts."""
    def private(index):
        group, seq = fx.tcache[index]
        return fx.appended[group][seq - len(fx.SH[group]["skillList"])]

    field, bolt = private(372), private(373)
    # Slot 201 already has a 128 x 64 attack box in the original SPR.
    # Enable it only on the first three patterns of the discharge. Never
    # attach a hit to the waiting phase or the harmless timeout.
    pulse = field["phasesInfo"][1]["skillUnitCollection"]
    require(not any(u["unitQuantity"] in (41, 42) for u in pulse), "Unexpected trap contact")
    contacts = [deepcopy(u) for u in bolt["phasesInfo"][1]["skillUnitCollection"]
                if u["unitQuantity"] in (41, 42)]
    require([u["unitQuantity"] for u in contacts] == [41, 42], "Missing bolt contact pair")
    for unit in contacts:
        event, = unit["skillInfoObjectList"]
        event.update(startFrame=0, endFrame=11)
    pulse.extend(contacts)
    pulse.sort(key=lambda unit: unit["unitQuantity"])
    profile(field, [60])


def tune_projectiles(fx, manifest, files):
    # Raw damage before DiveX's player multiplier. All repeat contacts and
    # emitters are finite, including the virus children and the FC volleys.
    profiles = {
        267: [(6, 3)], 282: [12, 10], 334: [20, 20, 20, (8, 2)],
        337: [38, (12, 2), 25], 338: [10, 8], 339: [14],
        # At body contact only two of the four orbs usually connect (38 HP
        # on the old profile). Aim for a light opener without adding hits.
        340: [28, 28, 14], 341: [38, 12], 342: [26, (30, 2)], 373: [(15, 2)],
    }
    for index, (group, seq) in fx.tcache.items():
        action = fx.appended[group][seq - len(fx.SH[group]["skillList"])]
        if index == 282:
            tune_projectile(action, index)  # Keep the trio's ground-wave landing fix.
        profile(action, profiles.get(index, ()), index == 341)
    trap_discharge(fx)
    for line in fx.appended[fx.LF]:
        values = {"BFE_LINE102_PARENT": [(23, 6)], "BFE_LINE086_PARENT": [(12, 5)],
                  "BFE_LINE112_PARENT": [(45, 12)]}
        key = line["skillNameEnglish"]
        profile(line, values.get(key, ()), key == "BFE_LINE112_PARENT")

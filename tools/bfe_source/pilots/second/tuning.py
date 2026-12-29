"""Player timings and pre-bonus hit power for the second BFE roster."""
from copy import deepcopy

from prepare import require
from pilots.trio.actions import effect_target, objects, set_effect_target
from pilots.trio.tuning import apply_direct, damage_list, hits, timing_limits


# Direct hit events, in DX turn order (including separate air branches).
DIRECT = {
    "QUWON": {0: (60,), 1: (120,), 2: (85,), 3: (110,), 4: (155,), 5: (75, 215)},
    "AYANE": {0: (60,), 1: (100,), 2: (165,), 3: (85,), 4: (200,), 5: (40, 40), 9: (535,)},
    "AYANE_BOSS": {0: (80,), 1: (95,), 2: (55, 50), 3: (85, 85, 55), 4: (155,),
                   5: (165, 165), 6: (85,), 12: (80, 52, 150)},
    "TUKINA": {0: (60,), 1: (80,), 2: (30,), 3: (120, 120), 9: (100,)},
    "TUKINA_A": {0: (60,), 1: (80,), 2: (70,), 3: (100,), 4: (90,), 5: (45, 35)},
    "TUKINA_BOSS": {0: (115,), 1: (190,), 2: (55,), 3: (220,)},
}
OPENERS = {"膝蹴り", "弾き飛ばし", "薙刀", "パンチ", "ライトタックル", "突き", "袈裟斬り",
           "斬り上げ", "飛び斬り上げ", "ストライクソード", "スラッシュソード", "スイングパーム",
           "ダウンチョップ", "ライズハンド", "ダブルライズハンド", "トゥスラッシュ", "スタンガン"}


def player_move(skill, item):
    phases, name = skill["phases"], item["name"]
    if name == "ずっこけ":
        # Keep the landing route and cap the fallback for a missed contact.
        phases[1]["events"][0]["wait"] = [28, 28]
    elif name == "拡散ビーム":
        # The CPU fires directly sideways. Sweep the fan towards the centre
        # so each of the five pairs crosses the player's forward arc.
        phases[1]["fire"].update(angle_corr=[-24, 24, 48 * 256], angle_rand=[18, 18, 0])
    elif name == "双龍砲":
        phases[1]["fire"]["angle_corr"] = [-8, 8, 16 * 256]
    elif name in ("ホーミングレーザー", "スターダストレーザー"):
        phases[2]["fire"]["interval"] = [3, 3, 0]
    elif name == "刀神舞闘斬":
        phases[4]["events"][0]["wait"] = [3, 3]
    elif name == "螺旋襲":
        # R1's single travelling hit sent the opponent 140 px away before
        # the second tick. Brake only on contact, spin for two revolutions
        # and reserve the launch for the finish. A miss goes to recovery.
        rush = phases[3]
        require(len(phases) == 5 and rush["events"][0]["anim"] == 69, "Spiral rush layout")
        spin, finish = deepcopy(rush), deepcopy(rush)
        phases[4:4] = [spin, finish]
        skill["header"].update(phase_count=7)
        skill["header"]["alg_list"][:7] = range(7)
        rush.update(go_hit_mech=4, go_end=6, go_anim_end=6)
        rush["speed"].update(init=[32, 32], final=[20, 20])
        rush["events"][0]["wait"] = [15, 15]
        for phase, wait in ((spin, 15), (finish, 3)):
            phase["speed"].update(init=[0, 0], final=[0, 0])
            phase["events"][0].update(wait=[wait, wait], se_play=-1)
        for phase in (rush, finish):
            phase["hit"]["hits_mech"] = 1
        finish["noke_mech"].update(speed_init=24, launch=4)
    elif name == "ファットボール":
        # The CPU's radial volley left the four slow orbs facing away from
        # a frontal target. Keep the four independent, accelerating paths.
        phases[2]["fire"].update(angle_corr=[-36, 36, 24 * 256], height_corr=[20, 20, 0])


def limits(skill, item):
    result = timing_limits(skill, item, OPENERS)
    phases = skill["phases"]
    if item["name"] in ("斬り上げ", "飛び斬り上げ"):
        # Only the last of the five patterns of anim 61 has a hit box.
        result[id(phases[0]["events"][0])] = 6
        result[id(phases[1]["events"][0])] = 10
    elif item["name"] == "対地レーザーバルカン":
        # Four take-off poses + two short phases + ground/air dispatch.
        for event in phases[0]["events"]:
            result[id(event)] = 1
    elif item["name"] == "揺らぐ籠":
        result[id(phases[0]["events"][0])] = 6
    elif item["name"] in ("太極波", "メテオアロー", "フルプラズマコレダー"):
        # Single cast or three volleys at 4F spacing; the CPU holds the pose
        # for another 60-100 frames after the final shot.
        result[id(phases[2]["events"][0])] = 24 if item["name"] == "メテオアロー" else 44
    return result


def hold_target(hit):
    # Do not transfer dash momentum or launch the target between ticks.
    # The final strike keeps the original knockback and down behaviour.
    for unit in hit["ceventHitUnitList"]:
        if unit["unitSlotNum"] in (17, 18, 19, 20):
            unit["data"].update(short1=0, int3=18, int4=20, int7=0, int8=0, int10=0)


def tune_direct(skill, item):
    expected = DIRECT.get(item["source"], {}).get(item["sourceIndex"], ())
    apply_direct(skill, item, expected, item["name"] in OPENERS)
    if item["name"] == "螺旋襲":
        rush, spin, finish = hits(skill)
        require(rush["hitCount"] == finish["hitCount"] == 1, "Spiral contact branch")
        spin.update(hitCount=6, hitInterval=5)
        for hit in (rush, spin):
            hold_target(hit)
            hit.update(int15=2, int16=2)
    elif item["name"] == "シールドチャージ":
        hit, = hits(skill)
        hit.update(hitCount=4, hitInterval=6)


def electric_lines(skill, wire, storm):
    # The donor electric effects used random headings and a visual parent.
    # Use Kou's クォウトワイヤー line spawn, anchored at the character.
    # Thunderstorm sends one arm in each direction, including straight ahead.
    events, = [u["skillInfoObjectList"] for p in skill["phasesInfo"] for u in p["skillUnitCollection"]
               if u["unitQuantity"] == 48 and any(effect_target(e)[0] == 6 for e in u["skillInfoObjectList"])]
    source, = [e for e in events if effect_target(e)[0] == 6]
    correction, = [p for p in source["ceventEffectUnitList"] if p["unitSlotNum"] == 23]
    require(source["startFrame"] == source["endFrame"] == 0, "Electric cast timing")
    events.remove(source)
    for angle in ((0, 90, 180, -90) if storm else (0,)):
        spawn = deepcopy(wire)
        set_effect_target(spawn, effect_target(source))
        spawn["int3"] = source["int3"]
        parts = spawn["ceventEffectUnitList"]
        for part in parts:
            if part["unitSlotNum"] in (7, 25):
                part["data"]["bsdxInfoCollectionList"][0]["intList3"] = [0, 0]
        if angle:
            # Match both the vector and the sprite, as the parent can take
            # its facing from the travel direction on subsequent frames.
            for slot, desc in ((14, "発射方向：全体補正"), (23, "ｽﾌﾟﾗｲﾄ：方向補正")):
                delta = deepcopy(correction)
                delta.update(ceventEffectUnitQuantity=slot, unitSlotNum=slot, description=desc)
                delta["data"].update(int2=angle, int3=0, int5=angle, int6=0)
                parts.append(delta)
            parts.sort(key=lambda p: p["unitSlotNum"])
        events.append(spawn)


def tune_emitters(skill, item, wire):
    name = item["name"]
    if name in ("プラズマコレダー", "フルプラズマコレダー", "サンダーストーム"):
        electric_lines(skill, wire, name == "サンダーストーム")
        return
    for event in objects(skill, 48):
        if effect_target(event)[0] != 4:
            continue
        parts = event["ceventEffectUnitList"]
        data = {x["unitSlotNum"]: x["data"] for x in parts}
        if name in ("スタンガン", "プラズマアロー", "メテオアロー"):
            # Stun follows the hit opponent. The arrows return to the marked
            # point after rising, so use the same target as Satellite Laser.
            for slot in (7, 25):
                if slot in data:
                    data[slot]["bsdxInfoCollectionList"][0]["intList3"] = [1, 0]
        if name in ("炎の雨", "多弾頭ミサイルポッド"):
            data[7]["bsdxInfoCollectionList"][0]["intList3"] = [0, 1]
        if name in ("揺らぐ籠", "スィングマイン"):
            data[7]["bsdxInfoCollectionList"][0]["intList3"] = [0, 0]
        if name == "揺らぐ籠":
            # Keep the ten radial launch angles but let the mines steer
            # before they leave the close target behind.
            data[31].update(int2=12, int5=12)
            parts[:] = [p for p in parts if p["unitSlotNum"] != 33]
        if name in ("高精度サテライトレーザー", "スターダストレーザー"):
            # Keep the 150 px scatter on the area volley. Stardust's donor
            # placed each column 40 px past the target in the R1 trace.
            parts[:] = [p for p in parts if p["unitSlotNum"] not in (8, 9, 10)]
        if name == "スターダストレーザー":
            # Use the same static emitter flags as the precise satellite.
            event["int3"] = 0
        if name == "ファットボール":
            # The boss muzzle is 116 px high. Emit at the body's ground
            # origin plus the volley height instead of inheriting its arc.
            data[7]["bsdxInfoCollectionList"][0]["intList3"] = [0, 0]
            parts[:] = [p for p in parts if p["unitSlotNum"] not in (32, 33, 34)]
        if name in ("炎の雨", "プラズマアロー", "ウェイブホーミングミサイル"):
            # These donor templates add a grenade arc to a projectile which
            # already carries its own ascent or homing trajectory.
            parts[:] = [p for p in parts if p["unitSlotNum"] not in (32, 33)]


def configure_tama(tama):
    for carrier, child in ((247, 248), (399, 400)):
        fire, = [p["fire"] for p in tama[carrier]["phases"] if p["fire"]["tama"] == child]
        require(fire["fire_type"] == 2, f"Unexpected line root {carrier}")
        fire["fire_type"] = 0
    # 999 ticks is the disc's wait-for-parent flag. Bound the charging turn
    # even if DX does not see a parent change (e.g. a cancelled weapon).
    tama[308]["phases"][0]["events"][1]["wait"] = [10, 10]
    tama[247]["phases"][0]["events"][0]["wait"] = [16, 16]
    tama[247]["phases"][2]["events"][0]["wait"] = [30, 30]
    tama[278]["phases"][1]["events"][0]["wait"] = [20, 20]
    # Super Satellite's negative initial velocity was dropped by the DX
    # converter, leaving no vertical events. Reuse the two working descent
    # curves of Satellite Laser, keeping the super's own impact and blast.
    for index in (0, 1):
        require(tama[252]["phases"][index]["events"][0]["anim"] == 30, "Super satellite layout")
        tama[252]["phases"][index]["jump"] = deepcopy(tama[254]["phases"][index]["jump"])
    # Nine accelerating contacts. Allow the initial approach to reach the
    # far target, then bound each re-acquisition and retain the fade route.
    for i, phase in enumerate(tama[376]["phases"][:9]):
        require(phase["go_end"] == 10, "Fat Ball timeout")
        phase["events"][0]["wait"] = [35, 35] if not i else [18, 18]
        phase["move_dir"]["step"] = [6144, 6144]
    launch = tama[376]["phases"][0]
    launch["jump"].update(x_start=[0, 0], min_height=[0, 0])
    launch["speed"].update(init=[16, 16], final=[12, 12])
    # Keep the particle bursts distinct from actual strikes. The CPU stream
    # can otherwise request hundreds of cosmetic children per cast.
    tama[281]["phases"][0]["fire"].update(loops=12, interval=[1, 1, 0])
    for index in (398, 399):
        charge, beam, burst = tama[index]["phases"]
        charge["events"][1]["wait"] = [14, 14]
        charge["fire"].update(loops=8, interval=[1, 1, 0])
        burst["fire"].update(loops=6, interval=[1, 1, 0])
        if index == 399:
            beam["events"][1]["wait"] = [60, 60]


# A profile lists each converted hit event once, not every possible contact.
# A pair specifies (raw power, maximum contacts); singletons are single hits.
PROJECTILES = {
    9: [7], 22: [(8, 2)], 48: [45, 45, 45, 35], 49: [20, 20, 20, 14],
    177: [18, 18, (9, 2)], 186: [19, 19, 14], 204: [35], 208: [34, 26],
    211: [9], 214: [(10, 2), (9, 2)], 247: [35, 35, 35, 45],
    251: [(8, 2)], 252: [(6, 2), (6, 2), 14], 253: [24, 24, 24, (9, 2)],
    254: [(15, 2), (15, 2), 42], 261: [35], 262: [42], 263: [42], 264: [21],
    265: [32], 273: [(10, 5)], 274: [36, 36, (14, 2)],
    275: [60, (14, 2)], 276: [28, 12], 277: [7, (5, 3)], 278: [62, (14, 2)],
    279: [70, (21, 4)], 280: [(8, 3)], 281: [(55, 2), 230], 293: [(9, 4)],
    308: [22, (20, 3), (18, 4)], 309: [13], 310: [65, 65, 55],
    311: [38], 312: [38], 313: [38], 314: [38], 315: [65],
    376: [14] * 9 + [85], 398: [(10, 3), (8, 3), (9, 2)], 399: [(10, 3), (9, 5), (9, 2)],
}
LINES = {
    "072_PARENT": [6], "072_TIP": [(36, 2), (36, 2)], "248_PARENT": [(12, 3)],
    "076_PARENT": [(22, 6)], "094_PARENT": [(26, 6)], "098_PARENT": [(21, 5)],
    "400_PARENT": [(24, 6)],
}


def profile(skill, values, fc=False):
    for hit, entry in zip(hits(skill), values, strict=True):
        power, count = entry if isinstance(entry, tuple) else (entry, 1)
        damage_list(hit)[0] = power
        hit.update(hitCount=count, hitInterval=max(5, hit["hitInterval"]) if count > 1 else 0,
                   startComboCorrection=0 if fc else min(hit["startComboCorrection"], 12),
                   midComboCorrection=0, endCorrection=0 if fc else min(hit["endCorrection"], 5),
                   minDamage=max(1, round(power * (0.9 if fc else 0.35))))


def tune_projectiles(fx, manifest, files):
    for index, (group, seq) in fx.tcache.items():
        action = fx.appended[group][seq - len(fx.SH[group]["skillList"])]
        profile(action, PROJECTILES.get(index, ()), index in (251, 252, 281, 376, 399))
        if index == 376:
            for hit in list(hits(action))[:-1]:
                hold_target(hit)
        if index == 252:
            # Leave each target in reach of the next marked column.
            for hit in hits(action):
                hold_target(hit)
                hit.update(int15=0, int16=0)
        if index in (177, 186):
            for ph in action["phasesInfo"][:2]:
                changes, = [u["skillInfoObjectList"] for u in ph["skillUnitCollection"]
                            if u["unitQuantity"] == 71]
                changes.sort(key=lambda e: e["bsdxInfoCollectionList1"][0]["typeList"] != [2, 0, 1, 3])
    for line in fx.appended[fx.LF]:
        key = line["skillNameEnglish"].removeprefix("BFE_LINE")
        fc = line["skillNameJapanese"].startswith("フル")
        if key == "080_PARENT":
            profile(line, [(45, 12)] if fc else [(20, 8)], fc)
        else:
            profile(line, LINES.get(key, ()), key == "400_PARENT")
        if key in ("076_PARENT", "080_PARENT"):
            # Restrict the line to the discharge, even when the owner
            # cancels. The copied line can otherwise linger for 179 frames.
            last = 41 if key == "076_PARENT" else 61 if fc else 45
            changes, = [u["skillInfoObjectList"] for u in line["phasesInfo"][0]["skillUnitCollection"]
                        if u["unitQuantity"] == 71]
            changes.append(fx.lib.change([], "end", last, last))
            for hit in hits(line):
                hold_target(hit)
                hit.update(hitInterval=5, int15=0, int16=0)
        if key in ("076_CHILD", "080_CHILD"):
            # Excess random deviation at every joint can turn even the
            # first segment away from the target.
            for turn in objects(line, 9):
                turn.update(int5=-4, int6=8)
        if key == "076_PARENT":
            # The lightning is the sole contact for this melee technique.
            # It needs the same on-hit cancel as a direct strike.
            for hit in hits(line):
                hit["selfStunFrame"] = 1
    # The single arrow hits hard. Sharing that hit with the FC's thirty
    # arrows would overwhelm every other FC. Give that volley its own copy.
    group, seq = fx.tcache[310]
    additions = fx.appended[group]
    start = len(fx.SH[group]["skillList"])
    arrow = deepcopy(additions[seq - start])
    arrow.update(skillNameJapanese="メテオアロー：連射（ＢＦ４）", skillNameEnglish="BFE4_METEOR")
    profile(arrow, [10, 10, 9], True)
    target = group, start + len(additions)
    additions.append(arrow)
    equipment = manifest["characters"]["tukina"]["weapons"]
    move, = [w for w in equipment if w["name"] == "メテオアロー"]
    for event in objects(files["Tukina.waz"]["skillList"][move["skill"]], 48):
        if effect_target(event) == (group, seq):
            set_effect_target(event, target)
    split_cage(fx, manifest, files)


def split_cage(fx, manifest, files):
    # Swing Mine and the FC share TAMA 247 on disc. Give only the FC a
    # tighter return arc and short, non-launching explosions so the other
    # nine mines can still catch up. Keep the original tether and timeout.
    group, seq = fx.tcache[247]
    additions = fx.appended[group]
    start = len(fx.SH[group]["skillList"])
    mine = deepcopy(additions[seq - start])
    mine.update(skillNameJapanese="揺らぐ籠：機雷（ＢＦ４）", skillNameEnglish="BFE4_CAGE")
    profile(mine, [18, 18, 18, 38], True)
    for hit in hits(mine):
        hold_target(hit)
        hit.update(int15=0, int16=0)
    steering, = objects(mine, 17)
    steering.update(int2=180, int5=180)
    flight = mine["phasesInfo"][0]
    for unit in flight["skillUnitCollection"]:
        if unit["unitQuantity"] == 18:
            speed, = unit["skillInfoObjectList"]
            speed.update(int2=14, int5=12)
    target = group, start + len(additions)
    additions.append(mine)
    entry = manifest["characters"]["ayane"]
    move, = [w for w in entry["weapons"] if w["name"] == "揺らぐ籠"]
    shots = [e for e in objects(files[entry["file"]]["skillList"][move["skill"]], 48)
             if effect_target(e) == (group, seq)]
    require(len(shots) == 10, "Cage volley")
    for event in shots:
        set_effect_target(event, target)

"""Player timing and damage profiles, in DiveX frames and pre-player-bonus power."""
from copy import deepcopy

from prepare import require


# Direct hit power by original WAZ index. Tuples follow the converted turns,
# including the ground and air branches which may be emitted in a different order.
# Tooru's installed v1.1.0 jab / straight / upper are 60 / 80 / 70. One player
# hit by a character other than Kou displays floor(raw * 1.5) before corrections.
DIRECT = {
    "GENHA": {
        0: (60,), 1: (80,), 2: (60, 45), 3: (90, 65, 14), 4: (155,), 5: (110,), 6: (180,),
        7: (110,), 8: (21,), 9: (25, 25), 15: (100,), 17: (105, 12, 65, 240),
        18: (150, 15, 135), 20: (120,),
    },
    "YAGISAWA": {
        0: (60,), 1: (80,), 2: (140,), 3: (105,), 4: (95,), 5: (100,), 6: (170,),
        7: (65, 45), 8: (125,), 9: (50,), 10: (15,), 11: (95, 25, 45, 50),
        12: (130,), 13: (26, 26), 14: (110, 100), 15: (130,), 16: (55,),
        22: (135,), 23: (68, 68, 68, 68, 195),
    },
    "YAGISAWA_MOGI": {1: (155,), 6: (100,), 7: (160,), 8: (85,), 11: (90,)},
    "BACHELOR": {0: (60,), 1: (80,), 2: (100,), 3: (150,), 4: (90, 85)},
    "BACHELOR_BOSS": {2: (135,), 3: (155,)},
}

# Keep short punches and launchers inexpensive to chain. Heavy finishers retain
# an end-of-technique penalty, like Tooru's blade and heavy melee loadout.
OPENERS = {"突き", "地獄突き", "昇天撃", "昇天跳撃", "短打", "肘戟", "浮身掌", "居合連脚",
           "連拳撃", "手刀", "水平チョップ", "掃腿"}

# Bullet profiles by disc TAMA.DAT index. Most use the converter's /4 rule.
# A TAMA shared by normal and FC moves keeps one hit profile. FC density is
# controlled by its own shot count and angles.
PROJECTILE = {
    12: (60,), 15: (60, 15), 51: (22, 12, 22, 40), 54: (40, 20),
    153: (10,), 160: (38,), 190: (10,), 207: (100, 100, 24),
    282: (30, 30), 283: (24, 24), 284: (32,), 285: (95,), 286: (22,),
    288: (72,), 289: (18, 18, 210), 305: (115,), 306: (15, 115),
    316: (30, 30, 10, 30), 317: (30, 30, 30, 10), 318: (30, 30, 30, 10),
    331: (0, 0, 0, 25, 66), 332: (34,), 333: (225, 225),
}


def hits(skill):
    for phase in skill["phasesInfo"]:
        for unit in phase["skillUnitCollection"]:
            if unit["unitQuantity"] == 41:
                yield from unit["skillInfoObjectList"]


def damage_list(hit):
    unit, = [u for u in hit["ceventHitUnitList"] if u["unitSlotNum"] == 6]
    info, = unit["data"]["bsdxInfoCollectionList"]
    require(info["typeList"] == [0] and len(info["paramList"]) == 1, "Expected raw BFE hit power")
    return info["paramList"]


def tune_direct(skill, item):
    expected = DIRECT[item["source"]].get(item["sourceIndex"], ())
    # Genha's shooting poses inherit a 50-point test hit. The corresponding
    # original sprites only mark the muzzle, with no attack rectangle.
    if item["source"] == "GENHA" and not expected:
        for ph in skill["phasesInfo"]:
            ph["skillUnitCollection"] = [u for u in ph["skillUnitCollection"]
                                         if u["unitQuantity"] not in (41, 42)]
    apply_direct(skill, item, expected, item["name"] in OPENERS)


def apply_direct(skill, item, expected, opener):
    for hit, power in zip(hits(skill), expected, strict=True):
        damage_list(hit)[0] = power
        if item["fc"]:
            start, end, floor = 0, 0, 0.9
        elif opener:
            start, end, floor = (8 if power <= 60 else 10), 0, 0.15
        else:
            start, end, floor = (12 if power < 120 else 20), 7, 0.45
        hit.update(startComboCorrection=start, midComboCorrection=0, endCorrection=end,
                   minDamage=max(1, round(power * floor)))
        # A few enemy blows freeze both combatants for up to 60F. Match the
        # jab/uppercut hit stops without modifying the launch or recoil data.
        hold = 16 if item["fc"] else (8 if opener else 12)
        for field in ("int15", "int16"):
            hit[field] = min(hold, hit[field])
        if item["kind"] == 2:
            hit["selfStunFrame"] = 1


def tune_emitters(skill, item):
    """Keep firing offsets tied to the source pose instead of Kou's other hand or bomb arc."""
    beam = item["name"] == "五連装ビームガン"
    contact = item["name"] in ("ビット：コンタクトボム", "リングビット：コンタクトボム")
    wire = item["name"] == "ワイヤーマイン"
    downward = item["name"] == "ビット：真下レーザー"
    sticky = item["name"] in ("ビット：吸着マイン", "リングビット：吸着マイン")
    if not (beam or contact or wire or downward or sticky):
        return
    for phase in skill["phasesInfo"]:
        for unit in phase["skillUnitCollection"]:
            if unit["unitQuantity"] != 48:
                continue
            for event in unit["skillInfoObjectList"]:
                parts = event["ceventEffectUnitList"]
                data = {part["unitSlotNum"]: part["data"] for part in parts}
                if data[3].get("wazFileNo") != 4:
                    continue
                if sticky:
                    # The outside hardpoint and the original broad spread
                    # pushed both approach paths past a nearby single target.
                    data[7]["bsdxInfoCollectionList"][0]["intList3"] = [0, 0]
                elif wire:
                    # Kou's mine hardpoint 10 was 68 px off the firing axis on
                    # Genha. Launch the normal mine from the body centre.
                    source = data[7]["bsdxInfoCollectionList"][0]
                    require(source["intList3"] == [0, 10], "Wire mine hardpoint")
                    source["intList3"] = [0, 0]
                elif downward:
                    # The donor's random departure direction pointed away from
                    # the opponent. Mark its position once (as Satellite Laser
                    # does), rise there and fire vertically. No lock after cast.
                    source = data[7]["bsdxInfoCollectionList"][0]
                    require(source["intList3"] == [0, 0], "Downward bit hardpoint")
                    source["intList3"] = [1, 0]
                    parts[:] = [p for p in parts if p["unitSlotNum"] not in (14, 25, 32)]
                elif beam:
                    # Kou's double submachine gun fires from the off hand. The
                    # five-shot pose uses the same primary muzzle as Handgun.
                    source = data[7]["bsdxInfoCollectionList"][0]
                    require(source["intList3"] == [0, 2], "Five-shot muzzle")
                    source["intList3"] = [0, 1]
                else:
                    # Kou's bombing bit flies overhead. The contact bit's hit
                    # and the detached charge both operate at ground level.
                    require(data[11]["int5"] == 50 and data[32]["int5"] == 16, "Contact bit height")
                    parts[:] = [p for p in parts if p["unitSlotNum"] not in (11, 32)]


def tune_projectile(skill, index):
    profile = PROJECTILE.get(index)
    if profile is not None:
        for hit, power in zip(hits(skill), profile, strict=True):
            damage_list(hit)[0] = power
    for hit in hits(skill):
        power = damage_list(hit)[0]
        if not power:
            continue
        # A single projectile may hit at every re-entry. Never exceed a raw
        # uncorrected hit even on enemy data with unusual minimum damage.
        hit["minDamage"] = min(power, max(hit["minDamage"], round(power * 0.35)))
        if index in (288, 289, 306, 332, 333):
            hit.update(startComboCorrection=0, endCorrection=0, minDamage=round(power * 0.9))
        if index == 12:
            hit.update(minDamage=30, endCorrection=0)
    if index == 331:
        # Six attack passes precede a 46-frame explosion. Unlimited re-hits
        # on its final frame group made this normal summon exceed its FC.
        explosion = list(hits(skill))[-1]
        require(explosion["hitCount"] == -1, "Virus explosion")
        explosion["hitCount"] = 3
    if index in (37, 282):
        # Both projectiles already travel at Z=0. The converter broadens
        # go_obstacle to include landing and would retire them on the second
        # frame. Keep the two native wall/obstacle transitions intact.
        for ph in skill["phasesInfo"]:
            for unit in ph["skillUnitCollection"]:
                if unit["unitQuantity"] == 71:
                    events = unit["skillInfoObjectList"]
                    events[:] = [e for e in events
                                 if e["bsdxInfoCollectionList1"][0]["typeList"] != [2, 7, 16]]
    if index == 319:
        # Deployment is a warning, not a contact attack. Keep the original
        # fall and impact hits after the beam sequence.
        for ph in skill["phasesInfo"][:3]:
            ph["skillUnitCollection"] = [u for u in ph["skillUnitCollection"] if u["unitQuantity"] != 41]
    if index == 266:
        # A carrier fires up to four beams. Limit each to two ticks.
        for hit in hits(skill):
            hit.update(hitCount=2, hitInterval=8)
        # Slot 11 holds the emission point relative to the bit. The original
        # bit sits 176 px above ground, put the damage centre 32 px above it.
        height, = [o for p in skill["phasesInfo"] for u in p["skillUnitCollection"]
                   if u["unitQuantity"] == 19 for o in u["skillInfoObjectList"]]
        height.update(int2=-144, int5=-144)
    if index in (316, 318, 321, 322, 331):
        # A persistent contact or range trigger can win over the lifetime
        # test on every frame. Test the absolute clock before those branches.
        for ph in skill["phasesInfo"]:
            for unit in ph["skillUnitCollection"]:
                if unit["unitQuantity"] == 71:
                    unit["skillInfoObjectList"].sort(key=lambda obj:
                        obj["bsdxInfoCollectionList1"][0]["typeList"] != [2, 0, 1, 3])


def configure_tama(tama):
    # Bakuretsusen (282) had a transparent four-frame lead-in and only two
    # two-frame hit windows. In DiveX the wave passed the close target before
    # it could hit. Show the same character's Ichijin wave and let each of the
    # five shots carry its two original hits through flight and impact.
    lead, flight, impact = tama[282]["phases"]
    require([p["events"][0]["anim"] for p in (lead, flight, impact)] == [29, 29, 29],
            "Bakuretsusen projectile layout")
    lead["events"][0]["wait"] = [0, 0]
    lead["speed"].update(init=[8, 8], final=[8, 8])
    wave = flight["events"][0]
    wave.update(anim=169, anim_type=2, wait=[24, 24])
    wave["zoom"].update(init=[192, 192], final=[192, 192])
    flight["speed"].update(init=[20, 20], final=[20, 20])
    flight["go_hit_mech"] = 2
    impact["events"][0].update(anim=142, anim_type=1, wait=[100, 100])
    impact["speed"].update(init=[0, 0], final=[0, 0])
    tama[282]["header"]["loops"] = []
    # The PS2 downward beam bit copied its attack's "enter the fall" branches
    # onto the fall itself. DX checks impact and wall contact before landing.
    # Restarting turn 3 at F0 can thus keep a grounded bit alive indefinitely.
    # Follow the sibling bombing bit (51) into its terminal burst on contact.
    fall, burst = tama[319]["phases"][3:]
    require(fall["events"][0]["anim_type"] == 3 and burst["events"][0]["anim"] == 48,
            "Downward bit fall/burst layout")
    for key in ("go_obstacle", "go_hit_mech", "go_hit_weapon"):
        require(fall[key] == 3, f"Unexpected falling bit {key}")
        fall[key] = 4
    for phase in tama[319]["phases"][:4]:
        phase["speed"].update(init=[0, 0], final=[0, 0], step=[0, 0])
    # Deployment turns have no direct strike. A remaining-hit test on a turn
    # with zero strikes immediately skips to falling (r3 trace 443: 0 -> 3).
    # Enter the fall only after finishing the beam loop.
    for phase in tama[319]["phases"][:3]:
        phase.update(go_hit_mech=-99, go_hit_weapon=-99, go_obstacle=-99)
    tama[266]["phases"][0]["jump"]["min_height"] = [1, 1]
    # Keep the original burst and spread. Missed insects should disappear
    # once they have traversed the arena, including after a long hit stop.
    tama[391]["header"]["action_counter"] = 150
    # The CPU's 350-tick summon delay exceeds a whole 650-frame player
    # preview. Preserve its six attack passes and the terminal detonation.
    tama[331]["header"]["action_counter"] = 115
    # The ring version dispatches four carriers. Limit the mine's loiter time
    # so the last contact charge also expires within a player demonstration.
    tama[321]["header"]["action_counter"] = 110
    # Keep the satellites in a close orbit. In r2 the first bomb detached
    # from a carrier already 387 px to the side and later ones exceeded 900.
    for phase in tama[321]["phases"][:2]:
        phase["speed"].update(init=[4, 4], final=[4, 4], step=[0, 0])
    tama[321]["phases"][2]["events"][0]["wait"] = [3, 3]
    tama[37]["phases"][1]["events"][0]["wait"] = [65, 65]
    # The detached charge inherits the orbiting bit's tangential direction.
    # Aim once on detachment, then continue on a straight path.
    direction = tama[37]["phases"][0]["move_dir"]
    require(direction["type"] == 1 and not direction["flags"], "Contact charge heading")
    direction["type"] = 2
    # Absorption bit emits the sticky mine only on a successful intercept.
    # The original 999-tick standby outlasts the whole DX carrier. Acquire
    # again after a short patrol instead of idling until its timeout.
    patrol = tama[318]["phases"][1]
    require(patrol["go_dist_in"] == 2, "Absorption bit interception")
    patrol["events"][0]["wait"] = [12, 12]
    for phase in tama[318]["phases"][:2]:
        phase["p_dist_in"] = 260
    tama[318]["phases"][2]["move_dir"].update(flags=3, step=[2048, 2048])
    # Each of the two bazooka bits fired at 0/62/124/186/248. End after
    # three volleys, keeping the direct and explosion powers unchanged.
    tama[320]["phases"][1]["events"][0]["wait"] = [70, 70]
    # These are encounter timers at 30 Hz. Shortening deployment does not
    # shorten the firing event. Keep the two parallel-laser speeds distinct.
    for index, wait in {316: 12, 317: 10, 318: 12, 320: 12, 323: 12, 324: 15,
                        325: 9, 404: 10, 409: 12, 410: 12}.items():
        event = tama[index]["phases"][0]["events"][0]
        require(event["anim_type"] in (0, 2), f"Unexpected deployment event {index}")
        event["wait"] = [wait, wait]
    # An enemy bit that times out before getting close should start shooting
    # anyway, rather than silently destroying itself in long-range combat.
    gatling = tama[316]["phases"][0]
    require(gatling["go_end"] == 2, "Gatling timeout")
    gatling.update(go_end=1, go_anim_end=1)
    # A 999-repeat stream originally ended on touching a wall. Use a finite
    # wave for the playable version, including its reflected path.
    for phase in tama[283]["phases"]:
        phase["fire"].update(loops=9, interval=[3, 3, 0])
    tama[322]["phases"][1]["fire"]["loops"] = 60


def player_move(source, item):
    skill = deepcopy(source)
    if item["name"] == "オーバーヘッドキック":
        # BFE skips an airborne hold when entering it on the ground. DX's
        # landing condition would restart that turn on every grounded frame.
        require(skill["phases"][3]["go_land"] == 3, "Overhead kick landing")
        skill["phases"][3]["go_land"] = 4
    elif item["name"] == "斬手":
        # At point blank the launch plus retained descent momentum carried
        # the entire strike behind the target. Brake during the aerial cut.
        rise, step, cut = skill["phases"][:3]
        rise["jump"]["x_start"] = [3, 3]
        step["speed"].update(init=[12, 12], final=[4, 4])
        cut["speed"].update(init=[0, 0], final=[0, 0])
    elif item["name"] == "ワイヤーマイン":
        # The CPU mine's random direction spans 359 degrees. The normal shot
        # now goes forward. Death's Hand retains its radial spread.
        skill["phases"][1]["fire"]["angle_rand"] = [0, 0, 0]
    elif item["name"] == "爆裂扇":
        # Five projectiles spaced 24 degrees apart need a 96-degree arc.
        skill["phases"][1]["fire"]["angle_corr"] = [-48, 48, 24 * 256]
    elif item["name"] in ("ビット：吸着マイン", "リングビット：吸着マイン"):
        fire = skill["phases"][1]["fire"]
        fire["angle_corr"] = [-45, 45, 30 * 256] if fire["count"][0] == 4 else [-30, 30, 60 * 256]
        fire["angle_rand"] = [0, 0, 0]
    elif item["name"] == "翻身裏蹴り":
        skill["phases"][0]["speed"].update(init=[14, 14], final=[4, 4])
    elif item["name"] == "断空脚":
        # Preserve its rising trajectory, but leave a contact window against
        # a grounded opponent before the kick reaches its apex.
        kick = skill["phases"][1]
        kick["speed"]["init"] = [44, 44]
        kick["jump"]["x_start"] = [3, 3]
    elif item["name"] == "五連神舞":
        # Keep the miss branch, but let the first blow reach a dashing target.
        test = skill["phases"][3]
        require(test["go_dist_in"] == 5, "Five-strike range check")
        test["p_dist_in"] = max(132, test["p_dist_in"])
        test["p_dist_out"] = test["p_dist_in"] + 1
    elif item["name"] in ("神・棘", "ゴキブリ大量繁殖弾", "死神の手"):
        phase, = [p for p in skill["phases"] if p["fire"]["tama"] >= 0]
        interval = {"神・棘": 2, "ゴキブリ大量繁殖弾": 0, "死神の手": 1}[item["name"]]
        phase["fire"]["interval"] = [interval, interval, 0]
    return skill


def timing_limits(skill, item, openers=OPENERS):
    """Return event budgets before conversion so every time-based DX slot
    (facing, movement, hit, cancel, transitions, and sound) remains synchronized.
    Never truncate firing, looping or landing waits on an active attack.
    """
    events = [event for phase in skill["phases"] for event in phase["events"]]
    active = [i for i, e in enumerate(events) if e["attack_rects"] or e["flags"] & 8]
    if not active:
        return {id(events[0]): 4, id(events[-1]): 6}
    opener = item["name"] in openers
    budget = 14 if item["fc"] else 4 if opener else 8
    count = active[0]
    limits = {}
    for i, event in enumerate(events):
        if event["anim_type"] in (3, 4):
            continue
        if i < count:
            limits[id(event)] = max(2, budget // count)
        elif i > active[-1]:
            limits[id(event)] = 10 if item["fc"] else 6 if opener else 8
        elif item["name"] == "五連神舞":
            limits[id(event)] = 8 if i in active else 3
    return limits


def compress_event(length, patterns, limit):
    if length <= limit:
        return length, patterns
    if not patterns:
        return limit, None
    # Preserve the sequence, including the last pose. At least one frame
    # remains for each pattern. Round cumulative rather than individual waits.
    length_out = max(len(patterns), limit)
    cursor, out = 0, []
    for i, (pattern, _, end) in enumerate(patterns):
        next_frame = max(cursor + 1, round((end + 1) * length_out / length))
        next_frame = min(next_frame, length_out - (len(patterns) - i - 1))
        out.append((pattern, cursor, next_frame - 1))
        cursor = next_frame
    require(cursor == length_out, "Bad timing map")
    return cursor, out

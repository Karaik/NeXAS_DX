"""Sou 113 uses the normal DX A/B/C slots for FEI. No injection of armor, charge or positions."""
from pathlib import Path
import shutil

import bhe_runtime_session as session
from bhe_background_test.controller import make_batch_plan, make_templates_plan, validate_template
from bhe_background_test.initializer import SAVE, encode_round, read, require

FEI = range(175, 211)
INITIALIZER = 174
# Sword and lock-on missile are ordinary attacks. Keep them separate from SP_LOCK.
LOADOUT = (37, *FEI, 83)
ACTOR = 113
FIRST_REPLAY = 64
STARTER = (len(LOADOUT) + 2) // 3
FIELDS = ((196, 198), (206, 208))
COLLEDER = STARTER + 1 + len(FIELDS)
CHARGE = COLLEDER + 1


def requests(compare_charges=False):
    sets = [list(LOADOUT[i:i + 3]) for i in range(0, len(LOADOUT), 3)]
    sets[-1] += [-1] * (3 - len(sets[-1]))
    sets.append([0, 1, 2])
    sets.extend([a, b, 0] for a, b in FIELDS)
    sets.append([0, 182, 1])
    if compare_charges:
        sets.append([33, 55, 64])
    return [dict(actor=ACTOR, replay=FIRST_REPLAY + n,
                 equipment=[-1] * 9 + row + [{0: 138, STARTER - 1: 173}.get(n, -1),
                                              INITIALIZER if n in (STARTER, CHARGE) else -1])
            for n, row in enumerate(sets)]


def trials():
    result = []

    def add(template, weapon, ranges, label, frames=480):
        result.append(dict(template=template, weapon=weapon, inputs=ranges, label=label,
                           frames=frames, round=len(result) + 1))

    for index, weapon in enumerate(LOADOUT):
        template, button = divmod(index, 3)
        # Leave space for the sight and front dash. A longer hold exercises the
        # input-dependent phases of the thruster, gyro and shield.
        approach = [] if weapon in (181, 83, 194) else [[6, 24, ["right"]]]
        start = 30
        if weapon in (83, 194, 197, 200, 201, 207):
            # At the default 100-unit spacing the sight passes the target.
            # Walk back, release the direction, then use the matching normal slot.
            approach, start = [[6, 39, ["left"]]], 55
        # The laser and ray terminate on release. Give the beam time to reach the target.
        stop = start + (90 if weapon in (201, 207) else 35 if weapon in (183, 188, 197, 199, 208) else 4)
        add(FIRST_REPLAY + template, weapon, approach + [[start, stop, ["ABC"[button]]]],
            "fei" if weapon in FEI else "restored", frames=1600 if weapon in (202, 204) else 480)
    for n, weapon in ((0, 138), (STARTER - 1, 173)):
        add(FIRST_REPLAY + n, weapon, [[6, 24, ["right"]], [30, 34, ["A", "B"]]], "fc", frames=1800)
    starter = FIRST_REPLAY + STARTER
    add(starter, INITIALIZER, [[30, 34, ["B", "C"]]], "initializer")
    # Sou's original slow motion reaches WAZ frame 22 after 36 replay ticks.
    # Repeat after the cancel opens and before the unassisted chain expires.
    normal = [[6, 24, ["right"]], [30, 34, ["A"]], [90, 93, ["A"]]]
    add(starter, 0, normal + [[45, 48, ["B", "C"]]], "reset")
    add(starter, 0, normal, "control")
    for number, pair in enumerate(FIELDS, starter + 1):
        delay = 95 if number == starter + 1 else 150
        attack = [[6, 24, ["right"]], [delay, delay + 4, ["C"]]]
        for k, weapon in enumerate(pair):
            add(number, weapon, [attack[0], [30, 34, ["AB"[k]]], attack[1]], "follow", frames=600)
        add(number, 0, attack, "followControl", frames=600)
    # Tama04:241 activates only on an opponent in hitstun.
    add(FIRST_REPLAY + COLLEDER, 182, [[6, 24, ["right"]], [30, 34, ["A"]], [45, 49, ["B"]]],
        "colleder")
    return result


def sword_trials():
    # Startup consumes 31 input frames. 50 reaches charge frame 19, and
    # 65 is inside the middle tier. Keep both to catch an off-by-one.
    rows = []
    for move, stop, holds in (("right", 24, (50, 65, 125)), (None, 0, (4, 50, 125)),
                              ("left", 14, (4, 50, 125)), ("left", 28, (125,)), ("left", 39, (125,))):
        for hold in holds:
            start = 55 if stop > 24 else 30
            inputs = [[6, stop, [move]]] if move else []
            inputs.append([start, start + hold, ["A"]])
            rows.append(dict(template=FIRST_REPLAY, weapon=37, inputs=inputs, label="sword",
                             frames=420, round=len(rows) + 1))
    return rows


def charge_trials():
    # The same BHE modifier also occurs on a visual-only child of Daruma.
    # Keep it in the controls so a change meant for hitboxes cannot alter it.
    rows = []
    for button, weapon in zip("ABC", (33, 55, 64), strict=True):
        for move, stop, start, hold in (("right", 24, 30, 4), ("right", 24, 30, 85), ("left", 22, 40, 68)):
            rows.append(dict(template=FIRST_REPLAY + CHARGE, weapon=weapon, label="charge", frames=600,
                             inputs=[[6, stop, [move]], [start, start + hold, [button]]], round=len(rows) + 1))
    return rows


def full_trials():
    return [dict(row, round=i) for i, row in enumerate(trials() + sword_trials() + charge_trials(), 1)]


def read_templates(case):
    plan = read(case / "background-plan.json")
    extended = len(plan["templates"]) == len(requests(True))
    require(plan == make_templates_plan(case / "unused", requests(extended)), "Unexpected Sou equipment plan")
    originals = {}
    for item in plan["templates"]:
        slot = item["replay_slot"]
        path = case / SAVE / f"Replay{slot:03}.dat"
        facts = validate_template(path, item)
        require(facts["enemy_cpu"] == 0 and facts["equipment_ids"] == item["equipment_ids"],
                "Unexpected Sou template or moving CPU")
        originals[slot] = path.read_bytes()
    return originals


def replays(directory, specs):
    return [Path(directory) / f"Replay{spec['round']:03}.dat" for spec in specs]


def prepare_rounds(directory, case, specs):
    originals = read_templates(case)
    source = case / SAVE
    session.tree_manifest(source)
    shutil.copytree(source, directory, ignore=lambda root, names: [
        name for name in names if name.lower().startswith(("replay", "hellreplay"))])
    paths = replays(directory, specs)
    for spec, path in zip(specs, paths, strict=True):
        data = encode_round(originals[spec["template"]], spec["inputs"], frames=spec["frames"])
        with path.open("xb") as file:
            file.write(data)
    return make_batch_plan(paths, collect_all=True, compact_rounds=list(range(1, len(paths) + 1)))

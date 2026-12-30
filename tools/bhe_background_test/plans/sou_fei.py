"""Sou 113 uses the normal DX A/B/C slots for FEI. No injection of armor, charge or positions."""
from pathlib import Path
import shutil

import bhe_runtime_session as session
from bhe_background_test.controller import make_batch_plan, make_templates_plan, validate_template
from bhe_background_test.initializer import SAVE, encode_round, read, require

FEI = range(137, 153)
INITIALIZER = 136
# Exercise both returning regular weapons in the same six A/B/C templates as the FEI tail.
# The separate lock-on missile remains an ordinary weapon, never FEI SP_LOCK.
LOADOUT = (34, *range(137, 146), 70, *range(146, 153))
ACTOR = 113
FIRST_REPLAY = 64


def requests():
    # Keep one ordinary attack on its own template for the paired initializer test.
    sets = [list(LOADOUT[i:i + 3]) for i in range(0, len(LOADOUT), 3)] + [[0, 1, 2]]
    # These four buffs need a separate attack to observe their follow-up and heat release.
    sets.extend([[147, 148, 0], [151, 152, 0]])
    return [dict(actor=ACTOR, replay=FIRST_REPLAY + n,
                 equipment=[-1] * 9 + row + [{0: 116, 5: 135}.get(n, -1), INITIALIZER if n == 6 else -1])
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
        approach = [] if weapon in (141, 70) else [[6, 24, ["right"]]]
        start = 30
        if weapon == 70:
            # At the default 100-unit spacing the sight passes the target.
            # Walk back, release the direction, then use the same normal B slot.
            approach, start = [[6, 39, ["left"]]], 55
        stop = start + (35 if weapon in (142, 145, 149, 152) else 4)
        add(FIRST_REPLAY + template, weapon, approach + [[start, stop, ["ABC"[button]]]],
            "fei" if weapon in FEI else "restored")
    for n, weapon in ((0, 116), (5, 135)):
        add(FIRST_REPLAY + n, weapon, [[6, 24, ["right"]], [30, 34, ["A", "B"]]], "fc", frames=1800 if weapon == 135 else 900)
    starter = FIRST_REPLAY + 6
    add(starter, INITIALIZER, [[30, 34, ["B", "C"]]], "initializer")
    # Sou's original slow motion reaches WAZ frame 22 after 36 replay ticks.
    # Repeat after the cancel opens and before the unassisted chain expires.
    normal = [[6, 24, ["right"]], [30, 34, ["A"]], [90, 93, ["A"]]]
    add(starter, 0, normal + [[45, 48, ["B", "C"]]], "reset")
    add(starter, 0, normal, "control")
    for number, pair in enumerate(((147, 148), (151, 152)), FIRST_REPLAY + 7):
        delay = 95 if number == FIRST_REPLAY + 7 else 150
        attack = [[6, 24, ["right"]], [delay, delay + 4, ["C"]]]
        for k, weapon in enumerate(pair):
            add(number, weapon, [attack[0], [30, 34, ["AB"[k]]], attack[1]], "follow", frames=600)
        add(number, 0, attack, "followControl", frames=600)
    return result


def sword_trials():
    # The sword can cause a hit reaction with no HP loss on a tap. Keep the
    # original training seed and vary only approach distance and press duration.
    rows = []
    for move, stop, holds in (("right", 24, (50, 125)), (None, 0, (4, 50, 125)),
                              ("left", 14, (4, 50, 125)), ("left", 28, (125,)), ("left", 39, (125,))):
        for hold in holds:
            start = 55 if stop > 24 else 30
            inputs = [[6, stop, [move]]] if move else []
            inputs.append([start, start + hold, ["A"]])
            rows.append(dict(template=FIRST_REPLAY, weapon=34, inputs=inputs, label="sword",
                             frames=420, round=len(rows) + 1))
    return rows


def read_templates(case):
    plan = read(case / "background-plan.json")
    require(plan == make_templates_plan(case / "unused", requests()), "Unexpected Sou equipment plan")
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

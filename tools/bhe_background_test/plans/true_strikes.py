"""Input-only comparisons of the two new actions and the ordinary kick."""
from pathlib import Path
import shutil
import struct

from bhe_background_test.initializer import SAVE, read, require, encode_round
from bhe_background_test.plans.replays import make_batch_plan
from bhe_background_test.plans.training import make_templates_plan, validate_template
from bhe_replay_input_fixture import parse_replay
import bhe_runtime_session as session


# A is the new shoulder. B and C compare new and original kicks under the same seed.
GEAR = {0: (153, 154, 53), 113: (211, 212, 17)}
AIR_GEAR = {0: (153, 1, 47), 113: (211, 0, 178)}


def requests(kou_target=19):
    require(kou_target in (18, 19), "Use an armored stock target")
    forms = [dict(actor=actor, equipment=[-1] * 9 + list(GEAR[actor]) + [-1, -1],
                 replay=slot, training_opponent=dict(enemy_meka=enemy, enemy_cpu=cpu))
            for slot, (actor, enemy, cpu) in enumerate(((0, kou_target, 0), (113, 18, 0),
                                                       (0, 104, 3), (113, 104, 3)), 81)]
    # Let the game persist the actual shoulder / straight / lift loadout.
    # This private save will be reopened by the Hell group and air test.
    for slot, (actor, row) in enumerate(AIR_GEAR.items(), 85):
        forms.append(dict(actor=actor, equipment=[-1]*9 + list(row) + [-1, -1], replay=slot,
                          training_opponent=dict(enemy_meka=104, enemy_cpu=0)))
    return forms


# A ground-only uppercut can whiff. The stock Mine Sweeper has its own
# cancellable jump. Both players keep the same A and B follow-up keys.
MINE_GEAR = (153, 1, 107)


def air_requests():
    # Keep attacking opponents on stock AI profiles. Use more than one enemy
    # because a recording can start with a long enemy cinematic.
    cases = [(0, MINE_GEAR, 76), (113, AIR_GEAR[113], 76),
             (0, MINE_GEAR, 86), (113, AIR_GEAR[113], 86),
             (0, AIR_GEAR[0], 76)]
    return [dict(actor=actor, equipment=[-1]*9 + list(row) + [-1, -1], replay=slot,
                 training_opponent=dict(enemy_meka=enemy, enemy_cpu=3))
            for slot, (actor, row, enemy) in enumerate(cases, 87)]


def air_trials():
    # Same native opener per template. Vary only the timings and approach.
    # B is a normal straight punch. No position, seed or AI state writes.
    results = []
    for form in air_requests():
        actor = form["actor"]
        lift_weapon = form["equipment"][11]
        for lift in (1, 6, 12, 18, 24, 30, 40, 54, 75):
            for variant in (0, 1):
                inputs = []
                if variant == 1 and lift >= 12:
                    inputs.append([2, min(lift-2, 20), ["right"]])
                inputs.append([lift, lift+3, ["C"]])
                if lift_weapon == 47:
                    # An uppercut must connect. Its hitstop delays the cancel
                    # window, so keep trying A during the rising part.
                    timings = range(20 + 2*variant, 61, 5)
                else:
                    # The stock jump can be cancelled shortly after takeoff.
                    timings = [14 + variant, 18 + variant, 22 + variant]
                for delay in timings:
                    inputs.append([lift+delay, lift+delay+2, ["A"]])
                inputs.extend([n, n+2, ["B"]] for n in range(lift+68, lift+187, 5))
                results.append(dict(template=form["replay"], player=actor, kind="air", inputs=inputs,
                                    frames=390, round=len(results)+1, weapon=AIR_GEAR[actor][0]))
    return results


def trials():
    result = []
    for form in requests()[:4]:
        gear = GEAR[form["actor"]]

        def add(kind, button, start, walk=None, hold=4, frames=360):
            inputs = [] if not walk else [[6, 24, [walk]]]
            inputs.append([start, start + hold, [button]])
            result.append(dict(template=form["replay"], player=form["actor"], kind=kind,
                               weapon=gear["ABC".index(button)], inputs=inputs, frames=frames,
                               round=len(result) + 1))

        if form["training_opponent"]["enemy_cpu"] == 0:
            # Armor and height are native. Kou rises past Tranquilizer on the first
            # active frame, so choose the taller Neunzehn for his airborne kick.
            for walk in (None, "right"):
                add("ordinary", "A", 30, walk)
                for hold in (4, 38):
                    add("kick", "B", 30, walk, hold)
                    add("control", "C", 30, walk, hold)
        else:
            # Only the on-hit cases need an attacking CPU. The game decides its
            # first attack and whether the hit intersects the startup window.
            for start in (1, 7, 13, 19, 25, 32, 40, 48, 56, 64, 75, 90, 105, 120, 140, 165, 190, 215):
                add("counter", "A", start, frames=420)
    return result


def read_templates(case):
    plan = read(case / "background-plan.json")
    target = plan["templates"][0]["training_opponent"]["enemy_meka"]
    forms = air_requests() if target in (76, 86) else requests(target)
    require(plan == make_templates_plan(case / "unused", forms), "Unexpected strike menu plan")
    result = {}
    for item in plan["templates"]:
        slot = item["replay_slot"]
        path = case / SAVE / f"Replay{slot:03}.dat"
        validate_template(path, item)
        data = path.read_bytes()
        block = parse_replay(data).blocks[1].decoded
        # The snapshot is player equipment, not a 256-entry replay bank.
        for n in (9, 10, 11):
            weapon, level = struct.unpack_from("<ii", block, 1316 + n*96)
            require(weapon == item["equipment_ids"][n] and level == (2 if item["player_meka"] == 0 else 0),
                    f"Wrong replay weapon snapshot {slot}/{n}")
        result[slot] = data
    return result


def paths(directory, air=False):
    return [Path(directory) / f"Replay{row['round']:03}.dat" for row in (air_trials() if air else trials())]


def strike_plan(replays):
    return make_batch_plan(replays, collect_all=True, compact_rounds=list(range(1, len(replays)+1)),
                           strike_trials=True)


def prepare(directory, templates, seed, air=False):
    originals = read_templates(templates)
    session.tree_manifest(seed)
    shutil.copytree(seed, directory, ignore=lambda root, names: [
        name for name in names if name.lower().startswith(("replay", "hellreplay"))])
    replays = paths(directory, air)
    for row, path in zip(air_trials() if air else trials(), replays, strict=True):
        data = encode_round(originals[row["template"]], row["inputs"], frames=row["frames"])
        with path.open("xb") as file:
            file.write(data)
    return strike_plan(replays)

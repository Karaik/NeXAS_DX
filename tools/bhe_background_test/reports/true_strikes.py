"""Check actual armor, phase branches, impact corrections and post-hit coordinates."""
from collections import defaultdict
import hashlib
import math

from bhe_background_test.host.training import check_session
from bhe_background_test.initializer import SAVE, read, require, encode_round
from bhe_background_test.plans.true_strikes import GEAR, air_trials, paths, read_templates, strike_plan, trials
from bhe_background_test.reports.initializer import journal


# Phase -> (native hit marker, combo multiplier, world-space hit/pull radius).
# Both counters finish at the same point ahead of the player.
COUNTERS = {2: (-0x4e59, 2, 240), 5: (-0x4e5a, 3, 720)}


def in_front(contact):
    actor, victim = contact["player"], contact["after"]
    angle = math.radians(actor["direction"] / 1024.0)
    return (abs(victim["x"] - actor["x"] - math.cos(angle)*48) < 2 and
            abs(victim["y"] - actor["y"] - math.sin(angle)*48) < 2 and
            abs(victim["z"] - actor["z"]) < 2)


def measure(spec, job, row, events):
    recorder = row["observer"]
    require(job["round_id"] == row["roundId"] == spec["round"] and recorder["valid"]
            and recorder["inputFrames"] == job["frames"] and recorder["inputSha256"] == job["input_sha256"]
            and recorder["seedSha256"] == job["seed_sha256"] and recorder["replaySha256"] == job["replay_sha256"]
            and row["initialState"]["player"]["meka"] == job["player_meka"] == spec["player"]
            and row["initialState"]["target"]["meka"] == job["enemy_meka"]
            and row["lifecycleExited"] and row["exitState"]["flagsExited"] and row["exitState"]["trainingReady"],
            "Unverified strike input or lifecycle")
    actor = recorder["epoch"]["player"]
    active = [e for e in events if e["type"] == "strike_sample" and e["player"]["actor"] == actor]
    starts = [e for e in events if e["type"] == "gameplay_start" and e["actor"] == actor]
    contacts = [e for e in events if e["type"] == "strike_contact" and e["player"]["actor"] == actor
                and e["player"]["weapon"] == spec["weapon"]]
    attacks = [e for e in contacts if e["role"] == "attack"]
    incoming = [e for e in contacts if e["role"] == "receive"]
    during = [e["player"] for e in active if e["player"]["weapon"] == spec["weapon"]]
    hits = [{"frame": e["counter"], "phase": e["player"]["phase"],
             "armor": sum(e["before"]["armor"]), "left": sum(e["after"]["armor"]),
             "mark": e["mark"], "start": e["start"], "mid": e["mid"], "hitstun": e["after"]["control"],
             "damage": e["before"]["hp"]-e["after"]["hp"], "front": in_front(e),
             "range": e["player"]["scale"]} for e in attacks]
    received = [e["player"]["frame"] for e in incoming if e["player"]["phase"] == 0
                and sum(e["before"]["armor"]) > sum(e["after"]["armor"])]
    return dict(number=spec["round"], kind=spec["kind"], player=spec["player"], weapon=spec["weapon"],
                cpu=job["enemy_cpu"], moves=[e["weapon"] for e in starts],
                phases=sorted({p["phase"] for p in during}), armor=sorted({p["contribution"] for p in during}),
                scale=sorted({p["scale"] for p in during}), received=received, hits=hits,
                tail=active[-1]["player"]["contribution"] if active else None,
                recovered=row["naturallyClosed"], remaining=row["naturalEnd"]["player"]["active"])


def check_actor(actor, rows):
    checks = {}
    base = -20 if actor == 0 else -15
    stationary = [r for r in rows if r["cpu"] == 0]
    checks["ordinary"] = all(r["moves"] == [r["weapon"]] and r["recovered"] and r["tail"] == 0 for r in stationary)
    checks["normalBranch"] = all(3 in r["phases"] and not COUNTERS.keys() & set(r["phases"]) for r in stationary
                                 if r["kind"] == "ordinary")
    checks["shoulderArmor"] = all(r["armor"] == [1600] for r in stationary if r["kind"] == "ordinary")
    checks["extra200"] = all(r["armor"] == [200] for r in stationary if r["kind"] == "kick")
    checks["control"] = all(r["armor"] == [0] for r in stationary if r["kind"] == "control")
    for kind in ("ordinary", "kick"):
        hits = [h for r in stationary if r["kind"] == kind for h in r["hits"]]
        checks[kind + "Break"] = bool(hits and any(h["armor"] > 0 and h["damage"] > 0 for h in hits)
                                     and all(h["left"] == 0 and h["mark"] == -0x4e58 for h in hits))
        if kind == "ordinary":
            checks["baseCorrection"] = bool(hits and all(h["start"] == h["mid"] == base for h in hits))
    # Training recordings use Kou level 3 and Sou's single level, both with guard frames 11..28.
    counters = [r for r in rows if r["kind"] == "counter" and r["received"] and r["hits"]]
    for name, first, last, phase in (("windup", 0, 10, 2), ("counterWindow", 11, 28, 5)):
        tag, multiplier, _ = COUNTERS[phase]
        cases = [r for r in counters if first <= min(r["received"]) <= last]
        checks[name] = bool(cases) and all(phase in r["phases"] and all(
            h["phase"] == phase and h["mark"] == tag and h["mid"] == h["start"] == multiplier * base
            for h in r["hits"]) for r in cases)
    hits = [h for r in counters for h in r["hits"]]
    checks["groupContact"] = bool(hits) and all(
        h["front"] and h["hitstun"] > 0 and h["left"] == 0 and h["range"] == -1
        and h["phase"] in COUNTERS for h in hits)
    return checks


def report(templates, battle, air=False):
    source, state = map(check_session, (templates, battle))
    require(source["game_files"] == state["game_files"], "Mixed strike packages")
    originals = read_templates(templates)
    plan = read(battle / "background-plan.json")
    require(plan == state["background_plan"] == strike_plan(paths(battle / SAVE, air)), "Changed strike replay plan")
    by_round = defaultdict(list)
    for event in journal(battle):
        if event.get("roundId"):
            by_round[event["roundId"]].append(event)
    rows = []
    for spec, job, row in zip(air_trials() if air else trials(), plan["rounds"], state["background_rounds"], strict=True):
        expected = encode_round(originals[spec["template"]], spec["inputs"], frames=spec["frames"])
        require(hashlib.sha256(expected).hexdigest() == job["replay_sha256"], "Unexpected strike replay")
        events = by_round[spec["round"]]
        outcome = measure(spec, job, row, events)
        if air:
            from bhe_background_test.reports.strike_hell import check
            samples = [dict(e, victims=[e["enemy"]] if e["enemy"] else []) for e in events
                       if e["type"] == "strike_sample"]
            contacts = [e for e in events if e["type"] == "strike_contact"]
            outcome["air"] = check(spec["player"], "air", samples, contacts)
        rows.append(outcome)
    if air:
        checks = {a: dict(airCombo=any(r["air"]["passed"] for r in rows if r["player"] == a)) for a in GEAR}
    else:
        checks = {a: check_actor(a, [r for r in rows if r["player"] == a]) for a in GEAR}
    return dict(passed=all(all(v.values()) for v in checks.values()), checks=checks, rounds=rows,
                exe=state["game_files"]["BaldrSky.exe"]["sha256"], patch=state["game_files"]["05ModBfe.pac"]["sha256"])

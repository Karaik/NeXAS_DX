"""Read the actual private training recordings and require native starts, consumption and recovery."""
from collections import defaultdict
import hashlib

from bhe_background_test.controller import make_batch_plan
from bhe_background_test.host.training import check_session
from bhe_background_test.initializer import SAVE, encode_round, read, require
from bhe_background_test.plans.preview import FEI_FIELDS
from bhe_background_test.plans.sou_fei import (
    ACTOR, FEI, INITIALIZER, charge_trials, full_trials, read_templates, replays, sword_trials, trials,
)
from bhe_background_test.reports.initializer import activation, journal


def retained_field(spec, samples, row):
    """Distinguish a known idle deployable from a failed return or an unknown projectile."""
    pair = FEI_FIELDS.get((ACTOR, spec["weapon"]))
    if pair is None:
        return None  # The heat shell must detonate and disappear.
    if spec["weapon"] != 208 and spec["label"] != "fei":
        return None  # A follow-up consumes the two offensive fields.
    end, exit_state = row["naturalEnd"], row["exitState"]
    if end["tama"] != 1 or end["script"] or exit_state["tama"] or exit_state["script"]:
        return None
    tail = [s for s in samples if s["counter"] >= end["counter"] - 15]
    if len(tail) < 2 or not all(s["tama"] == 1 and len(s["objects"]) == 1
                               and tuple(s["objects"][0][:2]) == pair and s["player"]["active"] == -1
                               for s in tail):
        return None
    return list(pair)


def measure(spec, job, row, events):
    recorder = row["observer"]
    require(job["round_id"] == row["roundId"] == spec["round"] and recorder["valid"]
            and recorder["inputFrames"] == job["frames"] and recorder["inputSha256"] == job["input_sha256"]
            and recorder["seedSha256"] == job["seed_sha256"] and recorder["replaySha256"] == job["replay_sha256"]
            and row["initialState"]["player"]["meka"] == job["player_meka"] == ACTOR
            and job["enemy_cpu"] == 0, "Training identity or replay input changed")
    actor = recorder["epoch"]["player"]
    owned = [e for e in events if e.get("actor") == actor and e.get("meka") == ACTOR]
    starts = [e for e in owned if e["type"] == "gameplay_start" and e["previewMode"] == 0]
    moves = [e["weapon"] for e in starts]
    spent = [e["active"] for e in owned if e["type"] == "combat_use" and e["role"] == "player"]
    finished = [e["active"] for e in owned if e["type"] == "gameplay_release_or_cancel"]
    samples = [e for e in events if e["type"] == "sou_fei_sample"]
    hits = [e["damage"] for e in events if e["type"] == "combat_damage" and e["role"] == "enemy"]
    end = row["naturalEnd"]
    retained = retained_field(spec, samples, row)
    ready = bool(row["lifecycleExited"] and row["exitState"]["flagsExited"] and row["exitState"]["trainingReady"]
                 and end["player"]["active"] == -1 and end["player"]["control"] == 0
                 and (row["naturallyClosed"] or retained))
    special = next((e for e in starts if e["weapon"] == INITIALIZER), None)
    init = activation(special, events) if special else None
    ids = sorted({(g, n) for s in samples for g, n, _ in s["objects"]})
    x = [s["player"]["xRaw"] for s in samples]
    timing = {}
    if spec["weapon"] in (33, 37, 55, 64, 83, 194):
        begin, stop, _ = spec["inputs"][-1]
        point = next((s for s in samples if s["counter"] == begin and s.get("target")), None)
        if point:
            p, t = point["player"], point["target"]
            timing["initialDelta"] = [t[k] - p[k] for k in ("xRaw", "yRaw", "zRaw")]
        timing["hold"] = stop - begin
        timing["reactions"] = [e["lastReplayFrame"] for e in events if e["type"] == "combat_reaction_applied"
                               and e.get("role") == "enemy"]
        timing["modifiers"] = sorted({value for s in samples for _, value in s.get("charge", [])})
    return dict(number=spec["round"], kind=spec["label"], weapon=spec["weapon"], moves=moves, **timing,
                firstFrames=[e["lastReplayFrame"] for e in starts], used=spent, released=finished,
                equipped=all(k in job["equipment_ids"] for k in moves), ready=ready,
                seed=recorder["seedSha256"], damage=sum(hits), hits=len(hits), samples=len(samples),
                height=max((s["player"]["zRaw"] for s in samples), default=0),
                horizontalSpan=max(x)-min(x) if x else 0, objects=[list(p) for p in ids],
                nativeClear=row["naturallyClosed"], remaining=end["tama"], retained=retained, initializer=init)


def assess(rows, sword=()):
    by_kind = {r["kind"]: r for r in rows}
    require([r["weapon"] for r in rows if r["kind"] == "follow"] == [196, 198, 206, 208],
            "Missing field or shield follow-up")
    require([r["weapon"] for r in rows if r["kind"] == "fei"] == list(FEI)
            and [r["weapon"] for r in rows if r["kind"] == "fc"] == [138, 173]
            and [r["weapon"] for r in rows if r["kind"] == "restored"] == [37, 83], "Incomplete Sou actions")
    missed = []
    for spec, r in zip(trials(), rows, strict=True):
        times = [start for start, _, keys in spec["inputs"] if keys[0] in "ABC"]
        if spec["label"] == "control":
            # The second A must be present in the input block but rejected as already used.
            times = times[:1]
        wanted = [0, INITIALIZER, 0] if r["kind"] == "reset" else [r["weapon"]]
        if r["kind"] == "colleder":
            wanted = [0, 182]
        if r["kind"] == "follow":
            wanted.append(0)
        if (r["number"] != spec["round"] or r["kind"] != spec["label"] or r["weapon"] != spec["weapon"]
                or r["moves"] != wanted or r["used"] != wanted or r["released"] != wanted
                or r["firstFrames"] != sorted(times) or not r["equipped"] or not r["ready"] or not r["samples"]):
            missed.append(r["number"])
    follow = [r for r in rows if r["kind"] in ("follow", "followControl")]
    for a, b, control in zip(follow[::3], follow[1::3], follow[2::3], strict=True):
        require(a["seed"] == b["seed"] == control["seed"], "Mismatched follow-up seed")
    reset, control = by_kind["reset"], by_kind["control"]
    require(reset["seed"] == control["seed"], "Initializer control needs the same game-written seed")
    burst = by_kind["initializer"]["initializer"] or {}
    reset_ok = reset["moves"] == [0, INITIALIZER, 0] and control["moves"] == [0]
    if sword:
        for spec, strike in zip(sword_trials(), sword, strict=True):
            require(strike["seed"] == rows[0]["seed"] and strike["kind"] == "sword" and strike["weapon"] == 37
                    and strike["moves"] == strike["used"] == strike["released"] == [37]
                    and strike["firstFrames"] == [spec["inputs"][-1][0]] and strike["equipped"]
                    and strike["ready"] and strike["nativeClear"] and "initialDelta" in strike,
                    "Unverified sword timing or recovery")
    # The first rollout showed successful STARTs but no shoulder strike or gyro
    # at zero charge. Require the actual attack, lock shot and C4 detonation.
    attacks = {r["weapon"]: r for r in rows if r["kind"] in ("fei", "restored")}
    checks = dict(sword=any(entry["damage"] > 0 for entry in [attacks[37], *sword]),
                  shoulder=attacks[177]["damage"] > 0,
                  edge=attacks[189]["damage"] > 0,
                  drill=attacks[192]["damage"] > 0,
                  missile=[2, 237] in attacks[197]["objects"],
                  pulse=[6, 428] in attacks[201]["objects"] and attacks[201]["damage"] > 0,
                  colleder=by_kind["colleder"]["damage"] > control["damage"],
                  gyro=[5, 404] in attacks[188]["objects"] and attacks[188]["damage"] > 0,
                  lock=[120, 739] in attacks[83]["objects"] and attacks[83]["damage"] > 0,
                  fixedLock=[120, 739] in attacks[194]["objects"] and attacks[194]["damage"] > 0,
                  c4=[5, 304] in attacks[203]["objects"] and attacks[203]["damage"] > 0,
                  energy=follow[0]["damage"] > follow[2]["damage"],
                  blast=follow[1]["damage"] > follow[2]["damage"])
    return dict(passed=bool(not missed and reset_ok and all(checks.values()) and burst.get("effect") and burst.get("voice")),
                unconfirmed=missed, checks=checks, reset=reset_ok, burst=bool(burst.get("effect")),
                voiced=bool(burst.get("voice")), rounds=rows)


def read_rounds(templates, battle, specs):
    source, state = map(check_session, (templates, battle))
    require(source["game_files"] == state["game_files"], "Mixed Sou packages")
    originals = read_templates(templates)
    plan = read(battle / "background-plan.json")
    paths = replays(battle / SAVE, specs)
    require(plan == state["background_plan"] == make_batch_plan(
        paths, collect_all=True, compact_rounds=list(range(1, len(paths)+1))), "Sou plan changed")
    by_round = defaultdict(list)
    for event in journal(battle):
        if event.get("roundId"):
            by_round[event["roundId"]].append(event)
    results = []
    for spec, job, row in zip(specs, plan["rounds"], state["background_rounds"], strict=True):
        expected = encode_round(originals[spec["template"]], spec["inputs"], frames=spec["frames"])
        require(hashlib.sha256(expected).hexdigest() == job["replay_sha256"], "Unexpected Sou input")
        events = by_round[spec["round"]]
        receipts = [{k: v for k, v in e.items() if k not in ("type", "line")}
                    for e in events if e["type"] == "background_round_complete"]
        require(receipts == [row], "Missing native training result")
        results.append(measure(spec, job, row, events))
    return source, state, results


def compare_charges(ordinary, sword, related):
    for spec, entry in zip(charge_trials(), related, strict=True):
        require(entry["moves"] == entry["used"] == entry["released"] == [spec["weapon"]]
                and entry["ready"] and entry["equipped"] and entry["nativeClear"]
                and entry["firstFrames"] == [spec["inputs"][-1][0]], "Unverified charge control")
    samples = [ordinary[0], *sword]
    require(all(r["weapon"] == 37 for r in samples), "Wrong sword")
    near = {r["hold"]: r["damage"] for r in samples if r.get("initialDelta") == [48, 0, 0]}
    return dict(swordStages=0 < near.get(4, 0) == near.get(50, 0) < near.get(65, 0) < near.get(125, 0),
                chargeDamage=all(any(r["damage"] > 0 for r in related if r["weapon"] == weapon)
                                 for weapon in (33, 55, 64)))


def report(templates, battle, sword=None, extended=False):
    require(not (extended and sword), "The extended run already includes sword spacing")
    source, state, results = read_rounds(templates, battle, full_trials() if extended else trials())
    extras, related = [], []
    if extended:
        cutoff = len(trials())
        extras = results[cutoff:cutoff + len(sword_trials())]
        related = results[cutoff + len(extras):]
        results = results[:cutoff]
    elif sword:
        _, _, extras = read_rounds(templates, sword, sword_trials())
    verdict = assess(results, extras)
    if extended:
        verdict["checks"].update(compare_charges(results, extras, related))
        verdict["passed"] &= all(verdict["checks"].values())
    return dict(**verdict, templates=templates.name, battle=battle.name, chargeRounds=related,
                swordCase=sword.name if sword else None, swordRounds=extras,
                manifest=state["manifest_sha256"], templateManifest=source["manifest_sha256"],
                exe=state["game_files"]["BaldrSky.exe"]["sha256"], patch=state["game_files"]["05ModBfe.pac"]["sha256"])

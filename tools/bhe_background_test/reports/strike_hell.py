"""Verify multiple real targets or one uninterrupted airborne chain in a bounded Hell trial."""
from bhe_background_test.plans.true_strikes import AIR_GEAR
from bhe_background_test.reports.true_strikes import COUNTERS, in_front


def check(actor, mode, samples, contacts):
    shoulder, straight, _ = AIR_GEAR[actor]
    impacts = [e for e in contacts if e["role"] == "attack" and e["player"]["meka"] == actor]
    powered = [e for e in impacts if e["player"]["weapon"] == shoulder and e["player"]["phase"] in COUNTERS
               and e["mark"] == COUNTERS[e["player"]["phase"]][0]]
    base = -20 if actor == 0 else -15
    # Later victims can enter the same shoulder after a long hitstop.
    # Split by actual move transitions, not elapsed wall time.
    groups = []
    for hit in powered:
        previous = groups[-1][-1] if groups else None
        if not previous or any((e["player"]["weapon"], e["player"]["phase"]) != (shoulder, hit["player"]["phase"])
                               for e in samples if previous["counter"] < e["counter"] < hit["counter"]):
            groups.append([])
        groups[-1].append(hit)

    def geometry(hit):
        source, victim = hit["player"], hit["before"]
        distance = sum((source[k]-victim[k])**2 for k in ("x", "y", "z"))
        _, multiplier, radius = COUNTERS[source["phase"]]
        return (distance <= radius**2 and in_front(hit) and not sum(hit["after"]["armor"])
                and hit["after"]["control"] > 0
                and hit["mid"] == hit["start"] == base * multiplier and victim["hp"] > hit["after"]["hp"])

    def pause(hit):
        start = hit["counter"]
        victim = hit["after"]["actor"]
        height = hit["player"]["z"]
        if height <= 0:
            return 0
        count = 0
        # Both actors can already be motionless during normal hitstop.
        # Count only distinct advancing action frames after contact.
        advancing = set()
        for e in samples:
            if e["counter"] <= start:
                continue
            p = e["player"]
            pair = next((v for v in e["victims"] if v["actor"] == victim), None)
            if (not pair or p["weapon"] != shoulder or p["phase"] != hit["player"]["phase"]
                    or abs(p["z"]-height) > 1
                    or pair["control"] <= 0 or abs(pair["z"]-p["z"]) > 1 or e["counter"] != start+count+1):
                break
            count += 1
            if p["frame"] > hit["player"]["frame"]:
                advancing.add(p["frame"])
        return len(advancing)

    def continued(hit, *, in_air=True):
        # A long hitstop can add many wall-clock ticks. Require a direct shoulder
        # to straight transition in consecutive native states, with no idle gap.
        for e in impacts:
            if (e["player"]["weapon"] != straight or e["before"]["actor"] != hit["after"]["actor"]
                    or e["before"]["hp"] <= e["after"]["hp"] or e["before"]["control"] <= 0
                    or (in_air and min(e["before"]["z"], e["player"]["z"]) <= 0)
                    or e["counter"] <= hit["counter"]):
                continue
            sequence = [s for s in samples if hit["counter"] < s["counter"] < e["counter"]]
            if len(sequence) != e["counter"] - hit["counter"] - 1:
                continue
            weapons = [s["player"]["weapon"] for s in sequence]
            if straight not in weapons or in_air and any(s["player"]["z"] <= 0 for s in sequence):
                continue
            # A second hit on an escaped or recovered target is not a combo.
            if not all(any(v["actor"] == hit["after"]["actor"] and v["control"] > 0
                           and (not in_air or v["z"] > 0) for v in sample["victims"]) for sample in sequence):
                continue
            split = weapons.index(straight)
            if weapons == [shoulder]*split + [straight]*(len(weapons)-split):
                return True
        return False

    qualified = [h for h in powered if geometry(h)]
    counts = {}
    for hit in qualified:
        counts.setdefault(hit["counter"], set()).add(hit["after"]["actor"])
    simultaneous = max(map(len, counts.values()), default=0)
    longest = max(map(pause, qualified), default=0)
    chains = [h["counter"] for h in qualified if pause(h) >= 5 and continued(h)]
    airborne = any(h["player"]["z"] > 0 for h in qualified)
    above = max((h["before"]["z"] - h["player"]["z"] for h in qualified), default=0)
    grouped = []
    for group in groups:
        alive = {e["after"]["actor"] for e in group if e["after"]["hp"] > 0}
        chained = {e["after"]["actor"] for e in group if geometry(e) and continued(e, in_air=False)}
        grouped.append([group[0]["counter"], len(alive), len(alive & chained)])
    passed = any(n >= 2 and n == linked for _, n, linked in grouped) if mode == "ground" else bool(chains)
    return dict(passed=passed, hits=len(powered), verified=len(qualified), maxGroup=simultaneous, groups=grouped,
                airborne=airborne, longestPause=longest, followups=chains, highestTargetDelta=above)

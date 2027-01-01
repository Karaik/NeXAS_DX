"""Compare the assembled actors with the fixed v3 combat inputs independently of Java slot maps."""
from collections import defaultdict, deque
from hashlib import sha256

from mech_mods import CACHE, inventory
from prepare import require


# Identity and registration fields stay local. Keep every other field in the comparison.
IDENTITY = {"mekName", "mekNameEnglish", "pilotNameKanji", "pilotNameRoma", "wazFileSequence", "spmFileSequence"}
BINDINGS = {"offset", "weaponSequence", "wazSequence"}
RENN_ONLY = {"糸", "永遠の世界"}


def reference_actors(bridge):
    """Use a separate directory so the decoder can't overwrite mounted game data with its inputs."""
    hashes = inventory(CACHE)
    folder = bridge.home / "reference"
    folder.mkdir()
    jobs = []
    for actor in ("Tooru", "Genha", "Leviathan"):
        source = CACHE / (actor + ".mek")
        raw = folder / source.name
        data = source.read_bytes()
        require(sha256(data).hexdigest() == hashes[source.name.lower()], f"Changed input {source.name}")
        raw.write_bytes(data)
        jobs.append(("b2j", "bsdx", raw, folder / (raw.name + ".json")))
    bridge.convert(*jobs)
    return {raw.stem: bridge.load(dest) for _, _, raw, dest in jobs}


def without(fields, ignored):
    return {key: value for key, value in fields.items() if key not in ignored}


def equipment(name, source, mounted):
    # The hidden missile levels share a title. Pair equal names in their physical order.
    slots = defaultdict(deque)
    for index in range(len(mounted)):
        slots[mounted[str(index)]["weaponName"]].append(index)
    expected_omissions = RENN_ONLY if name == "Leviathan" else set()
    mapping, omitted, descriptions = {}, [], []
    for number in range(len(source)):
        original = source[str(number)]
        title = original["weaponName"]
        if title in expected_omissions:
            omitted.append(title)
            continue
        require(slots[title], f"{name} missing v3 equipment {number} {title}")
        slot = slots[title].popleft()
        weapon = mounted[str(slot)]
        require(weapon["wazSequence"] == slot + 12 and original["wazSequence"] == number + 12,
                f"{name} unexpected action index {slot}")
        if name == "Tooru" and weapon["weaponDescription"] != original["weaponDescription"]:
            # The fixed-level player guide already replaces references to levelling up.
            from pilots.neko.roles import description
            original = dict(original, weaponDescription=description(title, original["weaponDescription"]))
            descriptions.append(slot)
        require(without(weapon, BINDINGS) == without(original, BINDINGS), f"{name} different equipment {slot} {title}")
        mapping[number] = slot
    require(len(mapping) == len(mounted) and sorted(omitted) == sorted(expected_omissions),
            f"{name} unexpected omitted or added weapons")
    return mapping, descriptions


def compare_actor(name, reference, mounted):
    stats = without(reference["mekBasicInfo"], IDENTITY)
    require(stats == without(mounted["mekBasicInfo"], IDENTITY), f"{name} different base stats")
    source = reference["mekWeaponInfoMap"]
    slots, descriptions = equipment(name, source, mounted["mekWeaponInfoMap"])
    profiles = reference["mekAiInfoList"]
    require([p["aiTypeEnglish"] for p in profiles] == ["DEFAULT", "TAKKLE_ONLY"], "Unexpected v3 CPU tables")
    require(len(mounted["mekAiInfoList"]) >= len(profiles), f"{name} missing CPU profiles")
    result = {}
    # The two original tables are followed by locally authored Hell profiles. Compare all
    # condition trees, probabilities and event ordering in the first two, including non-attacks.
    for index, profile in enumerate(profiles):
        expected, removed = [], []
        for event in profile["cpuEventList"]:
            if "mekWeaponInfoMapNo" in event:
                number = event["mekWeaponInfoMapNo"]
                require(str(number) in source, f"{name} unknown CPU weapon {number}")
                if number not in slots:
                    removed.append(source[str(number)]["weaponName"])
                    continue
                event = dict(event, mekWeaponInfoMapNo=slots[number])
            expected.append(event)
        key = profile["aiTypeEnglish"]
        require(mounted["mekAiInfoList"][index] == dict(profile, cpuEventList=expected),
                f"{name} different {key} events or conditions")
        result[key] = dict(events=len(expected), removedAttacks=removed)
    return dict(baseFields=len(stats), equipment=len(slots), localDescriptions=descriptions, profiles=result)

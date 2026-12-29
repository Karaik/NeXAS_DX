"""Seal a compiler-produced Hell 05 for named.py without copying its contents.

  python -B tools/bfe_delivery/hell.py prepare --assets <flat-dir> --pac <05ModBfe.pac> --project <project.json>

The first install takes the complete project, both menu files and 20 HELL_EX overrides.
The four PS2 guests use DEFAULT from the base 05.
Later refreshes can supply just the scripts and both menus. Any supplied MEK must match the installed AI.
Optional MapGroup.grp may only fill missing BHE sound lanes with empty arrays.
Pass --bhe-resources <flat BHE media directory> for the shared map graphics update.
Keep these inputs until named.py install. The installation receipt includes the
stage identities needed for later verification, independently of this directory.
"""
import argparse
from contextlib import ExitStack
from hashlib import sha256
from pathlib import Path

import named
from campaign.arenas import arena_media, se_group_count
from campaign.binary import uint
from campaign.maps import MAP_GROUP, padded_maps
from campaign.menu import BASE_STAGES, menu_offset, stage_files
from campaign.profiles import MEKS, NIGHTMARE_MEKS, profiles, original_mek
import publish as base
from pac import Archive, require
from prepare_named import checked


SCHEMA = "nexas.bsdx-hell-delivery/v1"
SLOTS = range(1, 21)
SCRIPTS = {i: f"HellEX{i:03}" for i in SLOTS}
STAGES = {"hell.bin", "hellconfig.dat"} | {name.casefold() + ".bin" for name in SCRIPTS.values()}
ASSETS = MEKS | STAGES


def read_assets(folder, *, refresh=False):
    result = {}
    for entry in folder.iterdir():
        key = entry.name.casefold()
        require(checked(entry).is_file() and (key in NIGHTMARE_MEKS or key == MAP_GROUP or key.startswith("hell")) and key not in result,
                f"Unexpected Hell asset {entry}")
        result[key] = entry.read_bytes()
    keys = result.keys() - {MAP_GROUP}
    stages = stage_files(keys)
    if not (refresh and keys == stages):
        require(keys == profiles(keys) | stages, "Missing or unexpected Hell assets")
    return result


def describe(assets, pac, project, previous, *, bhe_resources=None):
    assets, pac, project = map(checked, (assets, pac, project))
    require(pac.name == named.PATCH and pac.is_relative_to(base.TARGET) and assets.is_relative_to(base.TARGET)
            and not any(p.is_relative_to(base.RELEASE) for p in (assets, pac, project)),
            "Expected a separate compiled Hell package in target")
    game = base.RELEASE / "game"
    old_members = previous["eightUpdate"]["members"]
    refresh = "hellUpdate" in previous
    if refresh:
        require((MEKS | stage_files(old_members)) <= old_members.keys(), "Incomplete installed Hell 05")
        # Retain the pre-AI identities for compare_layers, including after several updates.
        originals = previous["hellUpdate"]["originalMeks"]
    else:
        require(MEKS <= old_members.keys() and STAGES.isdisjoint(old_members), "Unexpected pre-Hell 05 members")
        originals = {}
    contents = read_assets(assets, refresh=refresh)
    stages_only = NIGHTMARE_MEKS.isdisjoint(contents)
    active_meks = set(originals) if refresh else profiles(contents)
    require(active_meks in (MEKS, NIGHTMARE_MEKS), "Unknown campaign CPU roster")
    if not stages_only:
        require(profiles(contents) == active_meks, "Campaign upgrade requires a new roster build")
    stages = stage_files(contents)
    retired = stage_files(old_members) - stages if refresh else set()
    require(MAP_GROUP not in contents or MAP_GROUP in old_members, "Missing original MapGroup.grp")
    offset = menu_offset(contents, base.load(project))
    named.check_system(pac)
    named.check_tooru(pac)
    with ExitStack() as stack:
        old = Archive(checked(game / named.PATCH), stack)
        new = Archive(pac, stack)
        media = previous.get("hellUpdate", {}).get("arenaMedia")
        additions = {}
        if bhe_resources is not None or media is not None:
            require(MAP_GROUP in old_members, "Missing MapGroup.grp for BHE media")
            source = Path(bhe_resources).absolute() if bhe_resources is not None else None
            media, additions = arena_media(new, source)
            if source is None:
                require(additions.items() <= old_members.items(), "BHE media changed without original inputs")
        require(old.members.keys() == old_members.keys()
                and new.members.keys() == (old_members.keys() - retired) | stages | additions.keys(),
                "Unexpected cumulative Hell 05 member set")
        for key in sorted(old.members):
            prior = old.read(key)
            if key in retired:
                require(sha256(prior).hexdigest() == old_members[key], f"Stale retired script {key}")
                continue
            require(old.members[key][0] == new.members[key][0] and sha256(prior).hexdigest() == old_members[key],
                    f"Renamed or stale previous 05 member {key}")
            if key in active_meks:
                if refresh:
                    # A second HELL_EX table or even a change inside the first one is forbidden.
                    require(contents.setdefault(key, prior) == prior, f"Changed installed Hell AI: {key}")
                else:
                    require(original_mek(key, contents[key], len(prior)) == prior, f"Non-AI MEK change in {key}")
                    originals[key] = base.info(prior)
            elif key == MAP_GROUP and key in contents:
                from campaign.gates import bind_roadark
                padded = padded_maps(prior, se_group_count(old))
                if contents[key] != padded:
                    # Only the extended table has a Hell Gate II row. Legacy
                    # rosters must match their exact padded table.
                    require(uint(padded, 0) > 507 and contents[key] == bind_roadark(padded),
                            "MapGroup.grp may only pad sound lanes and bind the Hell Gate objects")
            elif key not in stages:
                require(new.read(key) == prior, f"Unrelated 05 member changed: {key}")
        for key, data in contents.items():
            require(new.read(key) == data, f"05 and loose Hell asset differ: {key}")
    changed = {key: sha256(contents[key]).hexdigest() for key in sorted(contents)}
    if refresh and MAP_GROUP in previous["hellUpdate"]["members"]:
        changed.setdefault(MAP_GROUP, old_members[MAP_GROUP])
    update = dict(menuOffset=offset, projectSha256=base.record(project)["sha256"], members=changed,
                  originalMeks=originals)
    receipt = dict(schema=SCHEMA, packageKind="hell", previous=base.record(base.RELEASE / base.BUILD),
                   assetRoot=base.rel(assets), project=base.rel(project), pac=base.rel(pac),
                   pacSha256=base.record(pac)["sha256"], hellUpdate=update)
    if stages_only:
        receipt["stagesOnly"] = True
    if "nightmare" in previous.get("hellUpdate", {}):
        update["nightmare"] = previous["hellUpdate"]["nightmare"]
    if media is not None:
        update["arenaMedia"] = media
    if bhe_resources is not None:
        receipt["bheResources"] = str(Path(bhe_resources).absolute())
    src = dict(pac=pac, exe=checked(game / base.EXE), config=checked(game / named.CONFIG), hellUpdate=update)
    return receipt, src, dict(sorted((old_members | changed | additions).items()))


def build_path(receipt):
    run = "run_hell_" + sha256(base.jsonbytes(receipt)).hexdigest()[:24]
    return checked(named.HELL / run / base.BUILD)


def prepare(assets, pac, project, *, bhe_resources=None):
    receipt, _, _ = describe(assets, pac, project, named.check_installed(), bhe_resources=bhe_resources)
    path = build_path(receipt)
    path.parent.mkdir(parents=True, exist_ok=True)
    base.write_once(path, base.jsonbytes(receipt))
    return path


def inspect(build, previous):
    data = base.load(checked(build))
    require(build == build_path(data), "Stale or changed Hell build receipt")
    current, src, members = describe(*(base.ROOT / data[k] for k in ("assetRoot", "pac", "project")), previous,
                                     bhe_resources=data.get("bheResources"))
    require(current == data, "Hell inputs or installation changed after preparation")
    return previous, src, members


def installed_originals(update, read):
    """Reconstruct and check each pre-campaign MEK in memory. Reject partial upgrades."""
    project_files = stage_files(update["members"])
    active_meks = profiles(update["originalMeks"])
    require(update["members"].keys() - {MAP_GROUP} == (active_meks | project_files)
            and update["originalMeks"].keys() == active_meks
            and update["menuOffset"] in (0, BASE_STAGES), "Unexpected Hell receipt")
    originals, stages = {}, {}
    for key, digest in update["members"].items():
        data = read(key)
        require(sha256(data).hexdigest() == digest, f"Installed Hell member changed: {key}")
        if key in active_meks:
            expected = update["originalMeks"][key]
            prior = original_mek(key, data, expected["size"])
            require(base.info(prior) == expected, f"Original MEK differs: {key}")
            originals[key] = prior
        elif key in project_files:
            stages[key] = data
    require(menu_offset(stages) == update["menuOffset"], "Installed Hell slot range differs from receipt")
    return originals


def check_installed(receipt):
    update = receipt["hellUpdate"]
    members = receipt["eightUpdate"]["members"]
    require(update["members"].items() <= members.items(), "Hell and 05 receipts disagree")
    with ExitStack() as stack:
        archive = Archive(checked(base.RELEASE / named.LIVE), stack)
        require(archive.members.keys() == members.keys(), "Installed Hell 05 member set differs")
        installed_originals(update, archive.read)
        if "nightmare" in update:
            from nightmare_assets import verify_campaign
            require(verify_campaign(archive, base.RELEASE / 'game' / base.EXE) == update['nightmare'],
                    'Campaign media differ from the installed receipt')
        if "arenaMedia" in update:
            media, hashes = arena_media(archive)
            require(media == update["arenaMedia"] and hashes.items() <= members.items(),
                    "Installed BHE arena media does not match the delivery receipt")
        if MAP_GROUP in update["members"]:
            maps = archive.read(MAP_GROUP)
            require(padded_maps(maps, se_group_count(archive)) == maps, "Incomplete installed BHE sound lanes")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("prepare",))
    for arg in ("assets", "pac", "project"):
        parser.add_argument("--" + arg, type=Path, required=True)
    parser.add_argument("--bhe-resources", type=Path, help="Verify missing map PNGs against the original BHE files")
    args = parser.parse_args()
    print(prepare(args.assets, args.pac, args.project, bhe_resources=args.bhe_resources))


if __name__ == "__main__":
    main()

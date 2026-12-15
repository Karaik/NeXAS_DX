"""Seal a compiler-produced Hell 05 for named.py without copying its contents.

  python -B tools/bfe_delivery/hell.py prepare --assets <flat-dir> --pac <05ModBfe.pac> --project <project.json>

Keep these inputs until named.py install. The installation receipt includes the
stage identities needed for later verification, independently of this directory.
"""
import argparse
from contextlib import ExitStack
from hashlib import sha256
from pathlib import Path
import struct

import named
import publish as base
from pac import Archive, require
from prepare_named import checked


SCHEMA = "nexas.bsdx-hell-delivery/v1"
PILOTS = ("tooru akao tsukuyomi yuri freja nagi misaki naoto katou wilhelm motoki sou "
          "genha yagisawa bachelor quwon ayane tukina leviathan leviathan2").split()
MEKS = {name + ".mek" for name in PILOTS}
SLOTS = range(1, 21)
SCRIPTS = {i: f"HellEX{i:03}" for i in SLOTS}
STAGES = {"hell.bin", "hellconfig.dat"} | {name.casefold() + ".bin" for name in SCRIPTS.values()}
ASSETS = MEKS | STAGES
BASE_STAGES = 100
AI_NAME = "地獄\0HELL_EX\0".encode("cp932")
EVENT = struct.Struct("<h26ih2i2h")


def uint(data, pos):
    require(0 <= pos <= len(data) - 4, "Truncated integer")
    return struct.unpack_from("<I", data, pos)[0]


def check_ai(table, actions, key):
    """Check one complete CCpuEvent table, including the variable-length attachment."""
    require(table.startswith(AI_NAME), f"Missing HELL_EX in {key}")
    count = uint(table, len(AI_NAME))
    pos = len(AI_NAME) + 4
    active = set()
    for _ in range(count):
        require(pos + 2 <= len(table), f"Truncated HELL_EX in {key}")
        kind = struct.unpack_from("<H", table, pos)[0]
        pos += 2 + 4
        for _ in range(4):
            pos += 4 + 4 * uint(table, pos)
        pos += 4
        require(kind in (1, 2) and pos + EVENT.size <= len(table), f"Invalid CPU event in {key}")
        fields = EVENT.unpack_from(table, pos)
        require(fields[0] == kind and 0 <= fields[3] <= 10_000, f"Invalid CPU activation in {key}")
        pos += EVENT.size
        if fields[3] > 0:
            active.add(kind)
        if kind == 2:
            require(uint(table, pos) < actions, f"Unknown CPU action in {key}")
            pos += 4
        else:
            pos += 12 * 4
    require(active == {1, 2} and pos == len(table), f"Incomplete or trailing HELL_EX in {key}")


def original_mek(key, data, size):
    """Undo only HellPilotAi.patch. The caller must compare the result with the prior MEK."""
    require(24 <= size < len(data), f"Missing appended AI in {key}")
    head = struct.unpack_from("<6I", data)
    weapons, ai, voice, material = head[2:]
    end = voice - (len(data) - size)
    require(head[0] == 24 and tuple(sorted(head)) == head and weapons + 4 <= ai
            and ai + 4 <= end < voice <= material <= len(data), f"Bad MEK offsets in {key}")
    count = uint(data, ai)
    require(count > 1, f"Missing original AI in {key}")
    check_ai(data[end:voice], uint(data, weapons), key)
    original = bytearray(data[:end])
    struct.pack_into("<II", original, 16, end, material - (voice - end))
    struct.pack_into("<I", original, ai, count - 1)
    original.extend(data[voice:])
    return bytes(original)


def menu_offset(assets, project=None):
    """The same HellEX001..020 filenames can occupy rows 1..20 or 101..120."""
    menu = assets["hellconfig.dat"]
    header = struct.pack("<24I", 23, 1, *([2] * 21), 1)
    require(menu.startswith(header), "Wrong HellConfig.dat schema")
    rows = []
    pos = len(header)
    while pos < len(menu):
        end = menu.index(0, pos)
        title = menu[pos:end]
        level, area = uint(menu, end + 1), uint(menu, end + 5)
        pos = end + 1 + 21 * 4
        end = menu.index(0, pos)
        rows.append((title, level, area, menu[pos:end]))
        pos = end + 1
    require(len(rows) in (BASE_STAGES, BASE_STAGES + len(SLOTS)), "Unexpected HellConfig.dat stage count")
    offset = BASE_STAGES if len(rows) > BASE_STAGES else 0
    dispatch = assets["hell.bin"]
    pos = 8 + uint(dispatch, 4) * 8
    count = uint(dispatch, pos)
    require(count == len(rows) + 3, "Hell.bin and HellConfig.dat counts differ")
    names = dispatch[pos + 4:].split(b"\0", count)
    require(len(names) == count + 1, "Truncated Hell.bin strings")
    if project is not None:
        stages = project["stages"]
        require(len(stages) == len(SLOTS) and {s["slot"] for s in stages} == set(SLOTS),
                "Expected twenty project stages numbered 1..20")
        for stage in stages:
            row = offset + stage["slot"] - 1
            require(rows[row] == (stage["title"].encode("cp932"), stage["level"], stage["mapId"],
                                  stage["description"].encode("cp932")), f"Project differs at row {row + 1}")
    for slot, name in SCRIPTS.items():
        row = offset + slot - 1
        require(names[row + 3] == name.encode("ascii"), f"Missing dispatch for {name}")
        script = assets[name.casefold() + ".bin"]
        require(0 < uint(script, 4) <= (len(script) - 8) // 8, f"Truncated stage {name}")
    return offset


def read_assets(folder):
    result = {}
    for entry in folder.iterdir():
        key = entry.name.casefold()
        require(checked(entry).is_file() and key in ASSETS and key not in result, f"Unexpected Hell asset {entry}")
        result[key] = entry.read_bytes()
    require(result.keys() == ASSETS, f"Missing Hell assets: {sorted(ASSETS - result.keys())}")
    return result


def describe(assets, pac, project, previous):
    assets, pac, project = map(checked, (assets, pac, project))
    require(pac.name == named.PATCH and pac.is_relative_to(base.TARGET) and assets.is_relative_to(base.TARGET)
            and not any(p.is_relative_to(base.RELEASE) for p in (assets, pac, project)),
            "Expected a separate compiled Hell package in target")
    require("hellUpdate" not in previous, "Expected the pre-Hell installation")
    game = base.RELEASE / "game"
    old_members = previous["eightUpdate"]["members"]
    require(MEKS <= old_members.keys() and STAGES.isdisjoint(old_members), "Unexpected pre-Hell 05 members")
    contents = read_assets(assets)
    offset = menu_offset(contents, base.load(project))
    changed = {key: sha256(contents[key]).hexdigest() for key in sorted(ASSETS)}
    originals = {}
    named.check_system(pac)
    named.check_tooru(pac)
    with ExitStack() as stack:
        old = Archive(checked(game / named.PATCH), stack)
        new = Archive(pac, stack)
        require(old.members.keys() == old_members.keys() and new.members.keys() == old_members.keys() | STAGES,
                "Unexpected cumulative Hell 05 member set")
        for key in sorted(old.members):
            prior = old.read(key)
            require(old.members[key][0] == new.members[key][0] and sha256(prior).hexdigest() == old_members[key],
                    f"Renamed or stale previous 05 member {key}")
            if key in MEKS:
                require(original_mek(key, contents[key], len(prior)) == prior, f"Non-AI MEK change in {key}")
                originals[key] = base.info(prior)
            else:
                require(new.read(key) == prior, f"Unrelated 05 member changed: {key}")
        for key, data in contents.items():
            require(new.read(key) == data, f"05 and loose Hell asset differ: {key}")
    update = dict(menuOffset=offset, projectSha256=base.record(project)["sha256"], members=changed,
                  originalMeks=originals)
    receipt = dict(schema=SCHEMA, packageKind="hell", previous=base.record(base.RELEASE / base.BUILD),
                   assetRoot=base.rel(assets), project=base.rel(project), pac=base.rel(pac),
                   pacSha256=base.record(pac)["sha256"], hellUpdate=update)
    src = dict(pac=pac, exe=checked(game / base.EXE), config=checked(game / named.CONFIG), hellUpdate=update)
    return receipt, src, dict(sorted((old_members | changed).items()))


def build_path(receipt):
    run = "run_hell_" + sha256(base.jsonbytes(receipt)).hexdigest()[:24]
    return checked(named.HELL / run / base.BUILD)


def prepare(assets, pac, project):
    receipt, _, _ = describe(assets, pac, project, named.check_installed())
    path = build_path(receipt)
    path.parent.mkdir(parents=True, exist_ok=True)
    base.write_once(path, base.jsonbytes(receipt))
    return path


def inspect(build, previous):
    data = base.load(checked(build))
    require(build == build_path(data), "Stale or changed Hell build receipt")
    current, src, members = describe(*(base.ROOT / data[k] for k in ("assetRoot", "pac", "project")), previous)
    require(current == data, "Hell inputs or installation changed after preparation")
    return previous, src, members


def installed_originals(update, read):
    """Check the installed stage files and restore the 20 baseline MEKs in memory only."""
    require(update["members"].keys() == ASSETS and update["originalMeks"].keys() == MEKS
            and update["menuOffset"] in (0, BASE_STAGES), "Unexpected Hell receipt")
    originals, stages = {}, {}
    for key, digest in update["members"].items():
        data = read(key)
        require(sha256(data).hexdigest() == digest, f"Installed Hell member changed: {key}")
        if key in MEKS:
            expected = update["originalMeks"][key]
            prior = original_mek(key, data, expected["size"])
            require(base.info(prior) == expected, f"Original MEK differs: {key}")
            originals[key] = prior
        else:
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


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("prepare",))
    for arg in ("assets", "pac", "project"):
        parser.add_argument("--" + arg, type=Path, required=True)
    args = parser.parse_args()
    print(prepare(args.assets, args.pac, args.project))


if __name__ == "__main__":
    main()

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
from pathlib import Path, PureWindowsPath
import struct

import named
import publish as base
from pac import Archive, require
from prepare_named import checked


SCHEMA = "nexas.bsdx-hell-delivery/v1"
PILOTS = ("tooru akao tsukuyomi yuri freja nagi misaki naoto katou wilhelm motoki sou "
          "genha yagisawa bachelor quwon ayane tukina leviathan leviathan2").split()
MEKS = {name + ".mek" for name in PILOTS}
# A legacy installation has the 20 imported HELL_EX tables. NIGHTMARE also
# appends a last table for 28 stock opponents and the four guest pilots.
NIGHTMARE_MEKS = MEKS | {name + ".mek" for name in (
    "masa rain_past rain nanoha chinatsu1 chinatsu2 aki makoto sora sora2 gilberto naoki "
    "sidsel mohawk eizi isao gregory noi chris sizuka yukie zako127a zako203a zako015b "
    "kou muramasa tranquilizer neunzehn shindou kiyoka hiyori fau").split()}


def profiles(keys):
    present = set(keys) & NIGHTMARE_MEKS
    require(present in (MEKS, NIGHTMARE_MEKS), "Partial or mixed campaign AI set")
    return present


SLOTS = range(1, 21)
SCRIPTS = {i: f"HellEX{i:03}" for i in SLOTS}
STAGES = {"hell.bin", "hellconfig.dat"} | {name.casefold() + ".bin" for name in SCRIPTS.values()}
ASSETS = MEKS | STAGES
MAP_GROUP = "mapgroup.grp"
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


def stage_files(keys):
    """Infer a contiguous project from its actual member names.

    Old receipts have 20 levels. Current campaigns and editor exports can
    contain more. Never accept a missing script or an unrelated Hell entry.
    """
    actual = {name for name in keys if name.startswith("hellex") and name.endswith(".bin")}
    require(1 <= len(actual) <= 156, "Unexpected number of HellEX scripts")
    expected = {f"hellex{i:03}.bin" for i in range(1, len(actual) + 1)}
    require(actual == expected, "Nonconsecutive HellEX stage names")
    return expected | {"hell.bin", "hellconfig.dat"}


def menu_offset(assets, project=None):
    """Resolve the actual project count separately from the original 100."""
    count_extra = len(stage_files(assets)) - 2
    slots = range(1, count_extra + 1)
    menu = assets["hellconfig.dat"]
    header = struct.pack("<24I", 23, 1, *([2] * 21), 1)
    require(menu.startswith(header), "Wrong HellConfig.dat schema")
    rows = []
    pos = len(header)
    while pos < len(menu):
        end = menu.index(0, pos)
        title = menu[pos:end]
        level, area = uint(menu, end + 1), uint(menu, end + 5)
        # 53D0C0 preloads only the Meka.dat list. The four story variants
        # are valid in battle but 53FBC0 cannot display their names, even
        # on a concealed (negative) slot. Check the packed menu independently.
        types = struct.unpack_from("<8i", menu, end + 9)
        require(all(unit == -999 or 0 <= abs(unit) < 127 and abs(unit) not in (10, 20, 23, 49)
                    for unit in types), f"Unavailable preview unit in Hell row {len(rows) + 1}")
        pos = end + 1 + 21 * 4
        end = menu.index(0, pos)
        rows.append((title, level, area, menu[pos:end]))
        pos = end + 1
    require(len(rows) == BASE_STAGES + count_extra or len(rows) == BASE_STAGES and count_extra <= BASE_STAGES,
            "Unexpected HellConfig.dat stage count")
    offset = BASE_STAGES if len(rows) > BASE_STAGES else 0
    dispatch = assets["hell.bin"]
    pos = 8 + uint(dispatch, 4) * 8
    count = uint(dispatch, pos)
    require(count == len(rows) + 3, "Hell.bin and HellConfig.dat counts differ")
    names = dispatch[pos + 4:].split(b"\0", count)
    require(len(names) == count + 1, "Truncated Hell.bin strings")
    if project is not None:
        stages = project["stages"]
        require(len(stages) == count_extra and {s["slot"] for s in stages} == set(slots),
                f"Expected project stages numbered 1..{count_extra}")
        for stage in stages:
            row = offset + stage["slot"] - 1
            require(rows[row] == (stage["title"].encode("cp932"), stage["level"], stage["mapId"],
                                  stage["description"].encode("cp932")), f"Project differs at row {row + 1}")
    for slot in slots:
        name = f"HellEX{slot:03}"
        row = offset + slot - 1
        require(names[row + 3] == name.encode("ascii"), f"Missing dispatch for {name}")
        script = assets[name.casefold() + ".bin"]
        require(0 < uint(script, 4) <= (len(script) - 8) // 8, f"Truncated stage {name}")
    return offset


def se_group_count(patch):
    """Use the highest mounted SeGroup, including disabled rows in its declared count."""
    with ExitStack() as stack:
        source = patch
        for name in reversed(tuple(named.RENAMES.values())):
            if "segroup.grp" in source.members:
                break
            source = Archive(checked(base.RELEASE / "game" / name), stack)
        require("segroup.grp" in source.members, "Missing mounted SeGroup.grp")
        data = source.read("segroup.grp")
        count = uint(data, 0)
        require(0 < count <= (len(data) - 4) // 4, "Invalid SeGroup.grp count")
        return count


def map_rows(data, *, body=False):
    """Yield the enabled entries and array2 byte span without re-encoding CP932 strings."""
    pos = 4
    for index in range(uint(data, 0)):
        enabled = uint(data, pos)
        pos += 4
        if not enabled:
            continue
        for _ in range(2):
            pos = data.index(0, pos) + 1
        end = data.index(0, pos)
        resource = data[pos:end].decode("cp932").casefold()
        pos = end + 1
        body_start = pos + 4  # item count, items, then the three material vectors
        pos += 8 + uint(data, pos + 4) * 16
        occupied = False
        for bank in range(3):
            offset = pos
            count = uint(data, pos)
            pos += 4
            for _ in range(count):
                length = uint(data, pos)
                occupied |= length != 0
                pos += 4 + length * 4
            if bank == 1:
                se_span = offset, count, pos
        row = index, resource, occupied, se_span
        yield (*row, (body_start, pos)) if body else row
    require(pos == len(data), "Truncated or trailing MapGroup.grp data")


def padded_maps(data, lanes):
    """Rebuild only each BHE array2 count and append zero-length arrays in place."""
    result = bytearray()
    start = 0
    for _, resource, _, (offset, count, pos) in map_rows(data):
        if resource.startswith("bhe_") and count < lanes:
            result.extend(data[start:offset])
            result.extend(struct.pack("<I", lanes))
            result.extend(data[offset + 4:pos])
            result.extend(bytes((lanes - count) * 4))
            start = pos
    result.extend(data[start:])
    return bytes(result)


def map_resources(data, first, *, lotus=False):
    """Locate only the eight resource slots, then the foreground and sprite map."""
    require(data.startswith(b"MAPDATA "), "Invalid BHE map")
    pos = data.index(0) + 1
    pos += 8 + 10 * uint(data, pos) * uint(data, pos + 4)
    for stride in (16, 8, 8, 16, 16, 16):
        pos += 4 + stride * uint(data, pos)
    slots = []
    patched = bytearray()
    start = 0
    # The DX archive resolves filenames in a flat namespace. Strip the old
    # scroll-directory prefix only from the background fields used by these maps.
    prefix = "../../00：オブジェクト素材/20：スクロール背景/"
    for index in range(8):
        end = data.index(0, pos)
        title = data[pos:end].decode("cp932").replace("\\", "/")
        if index in (0, 1, 4) and title.startswith(prefix):
            name = title[len(prefix):]
            key = name.casefold()
            if key.startswith("bhe_") and key.endswith(".png") and key in first.members:
                slots.append(index)
                patched.extend(data[start:pos])
                patched.extend(name.encode("cp932"))
                start = end
        pos = end + 1 + 5 * 4
    for _ in range(9):
        pos += 4 + 12 * uint(data, pos)
    tail = data[pos:].split(b"\0")
    require(len(tail) == 3 and not tail[-1], "Invalid BHE map tail")
    sprite = tail[1].decode("cp932")
    if lotus:
        # Only HellGate03 has been checked against this exact installed SPM and its page 367.
        expected = "../../00：オブジェクト素材/03：設置物/bhe_設置物.spm"
        require(sprite.replace("\\", "/") == expected and "bhe_設置物.spm" in first.members,
                "Unexpected HellGate03 sprite path")
        sprite = "bhe_設置物.spm"
        patched.extend(data[start:pos + len(tail[0]) + 1])
        patched.extend(sprite.encode("cp932") + b"\0")
    elif slots:
        patched.extend(data[start:])
    return tail[0].decode("cp932").casefold(), sprite.casefold(), slots, patched


def sprite_images(data):
    """Skip the page records, hit rectangles and chips to read the SPM image table."""
    version = data.partition(b"\0")[0]
    require(version in (b"SPM VER-2.00", b"SPM VER-2.02"), "Unexpected map SPM format")
    extra = int(version == b"SPM VER-2.02")
    pos = len(version) + 1
    pages = uint(data, pos)
    pos += 4
    for _ in range(pages):
        chips = uint(data, pos)
        hits = uint(data, pos + 40).bit_count()
        pos += 44 + extra + hits * 28 + chips * (56 + extra)
    count = uint(data, pos)
    pos += 4
    images = set()
    for _ in range(count):
        end = data.index(0, pos)
        key = data[pos:end].decode("cp932").casefold()
        require(key.endswith(".png") and PureWindowsPath(key).name == key and ":" not in key,
                f"Expected a flat BHE image name: {key}")
        images.add(key)
        pos = end + 1
    return images


def radar_hashes(patch, resource):
    """5FAF50 looks up R_<MapGroup resource>.spm independently of map layers and T_ previews."""
    key = f"r_{resource}.spm"
    require(key in patch.members, f"Missing combat radar {key}")
    sprite = patch.read(key)
    require(sprite.startswith(b"SPM VER-2.00\0") and uint(sprite, 13) == 1 and uint(sprite, 17) == 2,
            f"Unexpected combat radar page: {key}")
    width, height = struct.unpack_from("<II", sprite, 21)
    pair = {f"r_{resource}.png": (width, height), f"s_{resource}.png": (width - 4, height - 4)}
    require(sprite_images(sprite) == pair.keys() and pair.keys() <= patch.members.keys(),
            f"Incomplete frame or terrain for {key}")
    result = {key: sha256(sprite).hexdigest()}
    for image, size in pair.items():
        _, _, plain, stored = patch.members[image]
        png = patch.read(image)
        require(plain == stored and len(png) >= 24 and png.startswith(b"\x89PNG\r\n\x1a\n")
                and struct.unpack_from(">II", png, 16) == size, f"Invalid combat radar image: {image}")
        result[image] = sha256(png).hexdigest()
    return result


def arena_media(patch, resources=None, *, require_radars=False):
    """Derive permitted 05 additions from the immutable map and SPM files in 01."""
    # Old receipts have no radar layer. Every new roster must include all
    # selectable arenas. Validate only these maps, never unrelated SPMs.
    radars = require_radars or any(k.startswith("r_bhe_") and k.endswith(".spm") for k in patch.members)
    from nightmare_maps import GATES, verify_gate_pack
    maps, sprites, slots, hashes = [], {}, {}, {}
    images = set()
    gates = verify_gate_pack(patch)
    with ExitStack() as stack:
        first, *later = [Archive(checked(base.RELEASE / "game" / name), stack) for name in named.RENAMES.values()]
        mounted = set().union(*(pack.members.keys() for pack in (first, *later)))
        for index, resource, occupied, _ in map_rows(patch.read(MAP_GROUP)):
            # The named BHE import uses 372..507 for arenas. 508 is the black backdrop.
            gate = gates and index in GATES
            if index not in range(372, 508) or (occupied and not gate) or not resource.startswith("bhe_"):
                continue
            key = resource + ".map"
            require(key in first.members, f"Missing original arena: {key}")
            fg, sprite, fixed, expected = map_resources(first.read(key), first, lotus=gate and index == 507)
            if (fg and fg not in first.members) or (sprite and sprite not in first.members):
                require(not gate, f"Missing required Hell Gate arena media: {key}")
                continue
            maps.append(index)
            if radars:
                hashes.update(radar_hashes(patch, resource))
            if sprite and sprite not in sprites:
                # A shared image needs just one owner in the receipt. Keep the first map in table order.
                sprites[sprite] = sorted(sprite_images(first.read(sprite)) - mounted - images)
                images.update(sprites[sprite])
            if fixed:
                require(key in patch.members and patch.members[key][0] == first.members[key][0]
                        and patch.read(key) == expected, f"Unexpected scrolling background change: {key}")
                slots[key] = fixed
                hashes[key] = sha256(expected).hexdigest()
    require(images <= patch.members.keys(), f"Missing BHE images: {sorted(images - patch.members.keys())[:8]}")
    if resources is not None:
        require(resources.is_dir() and resources == resources.resolve(), f"Invalid BHE resources: {resources}")
        sources = {}
        for file in resources.iterdir():
            key = file.name.casefold()
            if key in images:
                require(key not in sources and file.is_file() and base.bounded(file, resources) == file,
                        f"Ambiguous or redirected BHE image: {key}")
                sources[key] = file
        require(images == sources.keys(), f"Missing source BHE images: {sorted(images - sources.keys())[:8]}")
    for key in sorted(images):
        _, _, plain, stored = patch.members[key]
        require(plain == stored, f"Map PNG must be stored uncompressed in the PAC: {key}")
        data = patch.read(key)
        if resources is not None:
            require(data == sources[key].read_bytes(), f"Changed BHE source image: {key}")
        hashes[key] = sha256(data).hexdigest()
    result = dict(maps=maps, scrollSlots=slots, sprites=sprites)
    if radars:
        result["radarCount"] = len(maps)
    return result, hashes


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
                from nightmare_maps import bind_roadark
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

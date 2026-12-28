"""Deliver the expanded roster and its matching OVERDRIVE campaign in one reversible update."""
from contextlib import ExitStack
from hashlib import sha256
from pathlib import Path
from tempfile import TemporaryDirectory
import struct

from pac import Archive, require
import publish as base

# Keep these as independent expectations from the game, rather than deriving them from
# the pack that is being verified. The 29 tail rows are opponent-only thumbnail lookups.
ORIGINAL = 103
VISIBLE = 70
ACTORS = ("akao tsukuyomi yuri freja nagi misaki naoto katou wilhelm motoki sou "
          "tooru genha yagisawa bachelor quwon ayane tukina leviathan leviathan2 "
          "shindou kiyoka hiyori fau").lower().split()
COUNT = ORIGINAL + len(ACTORS)


def verify_roster(read):
    stock = base.ROOT / "src/main/resources/game/bsdx"
    # Plug-in 306 is independent of Over Killer, the ES-only slots and
    # the number of replay fields. Never remap another player's preference.
    original = (stock / "dat/PlugIn.dat").read_bytes()
    plugins = read("plugin.dat")
    order = read("pluginlist.dat")
    old_order = (stock / "dat/PlugInList.dat").read_bytes()
    after = 8 + 37 * 4
    expected = struct.pack("<6i", 1, 1, 1, 1, 1, 0) + "自機の早期退場\0".encode("cp932")
    require(plugins.startswith(original + expected) and plugins.endswith(b"\0"),
            "Unexpected quick-exit option or shifted original plug-in IDs")
    # Keep the older 127-ID installation readable during an upgrade. For a new
    # purchase menu, verify all four IDs, prices, captions and native icons.
    pos = plugins.index(0, len(original) + len(expected)) + 1
    paid = pos < len(plugins)
    if paid:
        for index, title in enumerate(("追加耐久ゲージ１", "追加耐久ゲージ２", "追加ブースター１", "追加ブースター２")):
            price = (500, 1000)[index % 2]
            header = struct.pack("<6i", 1, 1, 0, 0, 0, price) + (title + "\0").encode("cp932")
            require(plugins.startswith(header, pos), f"Invalid price or title for upgrade {index}")
            pos += len(header)
            end = plugins.index(0, pos)
            require((str(price) + "コイン").encode("cp932") in plugins[pos:end], "Upgrade price mismatch")
            pos = end + 1
            icon = read(("【" + title + "】.png").casefold())
            require(icon.startswith(b"\x89PNG\r\n\x1a\n") and struct.unpack_from(">II", icon, 16) == (80, 60),
                    "Unexpected upgrade icon size")
    inserted = struct.pack("<5I", *range(306, 311)) if paid else struct.pack("<I", 306)
    require(pos == len(plugins) and order == old_order[:after] + inserted + old_order[after:],
            "Unexpected extra plug-in or menu order")
    icon = read("【自機の早期退場】.png")
    require(icon[:8] == b"\x89PNG\r\n\x1a\n" and struct.unpack_from(">II", icon, 16) == (80, 60),
            "Expected the standard quick-exit icon, not the missing thumbnail")
    groups = read("mekagroup.grp")
    old = (stock / "grp/MekaGroup.grp").read_bytes()
    require(struct.unpack_from("<I", groups)[0] == COUNT and groups[4:len(old)] == old[4:],
            "Original DX actor registration changed")
    end = len(old)
    for name in ACTORS:
        require(struct.unpack_from("<i", groups, end)[0] == 1, "Invalid actor flag")
        end += 4
        for _ in range(2):
            pos = groups.index(0, end)
            require(groups[end:pos].lower() == name.encode("ascii"), f"Wrong ID for {name}")
            end = pos + 1
    require(end == len(groups), "Unexpected extra actor registrations")
    for filename, stride in [("Meka.dat", 8), ("WeaponEquip.dat", 56), ("BQMekaMemory.dat", 4),
                             ("MekaPilot.dat", 4)]:
        original = (stock / "dat" / filename).read_bytes()
        new = read(filename.lower())
        require(new.startswith(original) and len(new) == len(original) + len(ACTORS) * stride,
                f"Unexpected changes to {filename}")
    pilots = read("mekapilot.dat")
    menu = read("selectmekamenu.dat")
    original = (stock / "dat/SelectMekaMenu.dat").read_bytes()
    pos = 16 + VISIBLE * 12
    require(menu[:pos] == original[:pos] and menu[pos + len(ACTORS) * 12:] == original[pos:],
            "Original selection slots or enemy lookups changed")
    for index in range(len(ACTORS)):
        expected = ORIGINAL + index
        require(struct.unpack_from("<I", menu, pos + index * 12)[0] == expected
                and struct.unpack_from("<I", pilots, 8 + (VISIBLE + index) * 4)[0] == expected,
                f"Incorrect player or pilot slot {VISIBLE + index + 1}")


def inspect(build, src, previous):
    """Start from the new full 03 + 05, never inherit enemy redirections from the old 05."""
    from bhe_init import overlay
    import hell
    import named
    from verify_assembly import compare_layers, full_archive, mounted

    game = base.RELEASE / "game"
    config = base.bounded(game / named.CONFIG, game)
    lower = [game / name for name in named.RENAMES.values()]
    full = full_archive(base.load(build))
    fresh = src["pac"]
    additions = src["assetRoot"].parent / "overdrive"
    contents = hell.read_assets(additions)
    ai = hell.profiles(contents)
    project = base.ROOT / "src/main/resources/stage" / (
        "nightmare.json" if ai == hell.NIGHTMARE_MEKS else "overdrive.json")
    offset = hell.menu_offset(contents, base.load(project))
    require(offset == hell.BASE_STAGES, "Expected OVERDRIVE after the original stages")
    target = base.bounded(named.WORK / build.parent.name / "combined" / named.PATCH, named.WORK)
    target.parent.mkdir(parents=True, exist_ok=True)
    with ExitStack() as stack:
        prior = mounted(lower, stack)
        merged = mounted([full, fresh], stack)
        require(not prior.keys() - merged.keys(), "Installed base contains extra members")
        verify_roster(lambda k: merged[k].read(k))
        # The rollback seal compares bytes across processes. A set or filesystem order is unstable.
        originals = {k: base.info(merged[k].read(k)) for k in sorted(ai)}
        changed = {k: sha256(value).hexdigest() for k, value in sorted(contents.items())}
        update = dict(menuOffset=offset, projectSha256=base.record(project)["sha256"], members=changed,
                      originalMeks=originals)
        if not target.exists():
            top = Archive(fresh, stack)
            # Carry over only the differences required by an older installed 01/02/03.
            changes = {}
            for key, archive in merged.items():
                if key not in top.members and (key not in prior or prior[key].read(key) != archive.read(key)):
                    changes[key] = (archive.members[key][0], archive.read(key))
            for path in additions.iterdir():
                key = path.name.casefold()
                changes[key] = (path.name, contents[key])
            with TemporaryDirectory(dir=target.parent) as temp:
                staging = Path(temp) / named.PATCH
                overlay(fresh, staging, changes)
                compare_layers([*lower, staging], [full, fresh], hell_update=update)
                staging.rename(target)
        else:
            compare_layers([*lower, target], [full, fresh], hell_update=update)
        final = Archive(target, stack)
        if ai == hell.NIGHTMARE_MEKS:
            from nightmare_assets import verify_campaign
            update["nightmare"] = verify_campaign(final, src["exe"])
        members = {key: sha256(final.read(key)).hexdigest() for key in sorted(final.members)}
        require(changed.items() <= members.items(), "Compiled stages or AI changed")
        update["arenaMedia"], _ = hell.arena_media(final, require_radars=True)
    named.check_system(target)
    named.check_tooru(target)
    return previous, dict(src, pac=target, config=config, hellUpdate=update), members

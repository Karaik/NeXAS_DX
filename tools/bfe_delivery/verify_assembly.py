"""Compare the full chain to the installed named release, without extracting PACs."""
from contextlib import ExitStack
from pathlib import Path

import mod_zip
import named
import publish as base
from pac import Archive, require


def mounted(paths, stack):
    result = {}
    for path in paths:
        archive = Archive(base.bounded(path), stack)
        for key in archive.members:
            result[key] = archive
    return result


def compare_layers(reference, candidate, *, hell_update=None):
    """Match the game's load order. Check missing and excess names before reading payloads."""
    with ExitStack() as stack:
        old, new = mounted(reference, stack), mounted(candidate, stack)
        additions, originals = set(), {}
        if hell_update is not None:
            import hell
            additions = hell.stage_files(hell_update["members"])
            require(additions.isdisjoint(new) and (additions | hell.MEKS) <= old.keys(), "Unexpected Hell layer layout")
            originals = hell.installed_originals(hell_update, lambda key: old[key].read(key))
        difference = old.keys() ^ (new.keys() | additions)
        require(not difference, f"Different member set: {sorted(difference)[:16]}")
        changed = [key for key in new
                   if (originals[key] if key in originals else old[key].read(key)) != new[key].read(key)]
        require(not changed, f"{len(changed)} changed members: {sorted(changed)[:16]}")
        return len(old)


def cumulative(installed, full, fresh, result):
    """Preserve local overrides already incorporated into the rebuilt full 03.

    A newer 05 may omit these files because a full 03 contains the fixes. A
    release using an older 01/02/03 foundation still needs them in its 05.
    """
    from bhe_init import overlay
    from prepare_named import checked
    from tempfile import TemporaryDirectory

    result = checked(result)
    with ExitStack() as stack:
        old = Archive(checked(installed), stack)
        source = Archive(checked(fresh), stack)
        base_pack = Archive(checked(full), stack)
        extra = old.members.keys() - source.members.keys()
        for key in extra:
            require(key in base_pack.members and old.read(key) == base_pack.read(key),
                    f"Unresolved installed override: {key}")
        if not result.exists():
            changes = {key: (name, source.read(key)) for key, (name, *_) in source.members.items()
                       if key not in old.members or old.read(key) != source.read(key)}
            result.parent.mkdir(parents=True, exist_ok=True)
            with TemporaryDirectory(dir=result.parent) as temp:
                staged = Path(temp) / result.name
                overlay(installed, staged, changes)
                compare_layers([installed, fresh], [staged])
                staged.rename(result)
        compare_layers([installed, fresh], [result])
    return result


def upstream(data, field, kind):
    parent = base.TARGET / f"bfe-{kind}-builds"
    run = base.bounded(data[field], parent)
    path = base.bounded(run / base.BUILD, run)
    owner = base.load(base.bounded(run / ".bhe-playable-owned.json", run))
    prior = base.load(path)
    require(run.parent == parent and owner["state"] == "COMPLETE" and owner["runName"] == run.name
            and owner["receiptSha256"] == base.record(path)["sha256"] and Path(prior["buildRoot"]) == run
            and prior["packageKind"] == ("full" if kind == "playable" else kind)
            and Path(data["sourceExe"]) == Path(prior["exe"])
            and data["sourceExeSha256"] == prior["exeSha256"], f"Wrong upstream stage {run}")
    return prior


def full_archive(latest):
    eight = upstream(latest, "eightBuild", "eight") if latest.get("packageKind") == "neko" else latest
    second = upstream(eight, "secondBuild", "second")
    trio = upstream(second, "trioBuild", "trio")
    full = upstream(trio, "tooruBuild", "playable")
    file = base.bounded(full["pac"], Path(full["buildRoot"]))
    require(base.record(file)["sha256"] == full["pacSha256"] and "alternateVoicePac" not in full,
            f"Changed or obsolete upstream archive {file}")
    return file


def verify():
    receipt = named.check_installed()
    latest = base.load(named.BUILDS / "latest.json")
    path = base.bounded(Path(latest["buildRoot"]) / base.BUILD, named.BUILDS)
    final = named.build_sources(path)
    require(base.load(path) == latest, "Final receipt differs from latest")
    full = full_archive(latest)
    require(latest["exeSha256"] == receipt["gameFiles"][base.EXE]["sha256"], "Different BaldrSky.exe")

    layout = mod_zip.layout(receipt)
    installed = [layout["game/" + name][0] for name in (*named.RENAMES.values(), named.PATCH)]
    with ExitStack() as stack:
        named.check_tooru(final["pac"], mounted=mounted([full, final["pac"]], stack))
    count = compare_layers(installed, [full, final["pac"]], hell_update=receipt.get("hellUpdate"))
    if mod_zip.OUTPUT.exists():
        mod_zip.verify(mod_zip.OUTPUT, layout)
        print("Verified the installed six-file export")
    if "hellUpdate" in receipt:
        print(f"Verified EXE, underlying build and Hell overlay ({count} effective members). "
              "TOORU active, TOORU2 reserved.")
    else:
        print(f"Identical EXE and {count} effective members. TOORU active, TOORU2 reserved.")


if __name__ == "__main__":
    verify()

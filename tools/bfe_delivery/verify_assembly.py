"""Compare both banks from the full chain to the installed named release, without extracting PACs."""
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


def compare_layers(reference, candidate):
    """Match the game's load order. Check missing and excess names before reading payloads."""
    with ExitStack() as stack:
        old, new = mounted(reference, stack), mounted(candidate, stack)
        require(old.keys() == new.keys(), f"Different member set: {sorted(old.keys() ^ new.keys())[:16]}")
        changed = [key for key in old if old[key].read(key) != new[key].read(key)]
        require(not changed, f"{len(changed)} changed members: {sorted(changed)[:16]}")
        return len(old)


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


def verify():
    receipt = named.check_installed()
    latest = base.load(named.BUILDS / "latest.json")
    path = base.bounded(Path(latest["buildRoot"]) / base.BUILD, named.BUILDS)
    final = named.build_sources(path)
    require(base.load(path) == latest, "Final receipt differs from latest")
    second = upstream(latest, "secondBuild", "second")
    trio = upstream(second, "trioBuild", "trio")
    full = upstream(trio, "tooruBuild", "playable")
    for part, digest in (("pac", "pacSha256"), ("alternateVoicePac", "alternateVoiceSha256")):
        file = base.bounded(full[part], Path(full["buildRoot"]))
        require(base.record(file)["sha256"] == full[digest], f"Changed upstream archive {file}")
    require(latest["exeSha256"] == receipt["gameFiles"][base.EXE]["sha256"], "Different BaldrSky.exe")

    # The installation may be switched to TOORU2. Do not move files to verify either bank.
    layout = mod_zip.layout(receipt, False, named.alternate_active())
    shared = [layout["game/" + name][0] for name in named.RENAMES.values() if name != named.VOICE]
    default = compare_layers(shared + [layout["game/" + named.PATCH][0]], [full["pac"], final["pac"]])
    alternate = compare_layers(shared + [layout[named.VOICE][0], layout[named.PATCH][0]],
                               [full["pac"], full["alternateVoicePac"], final["alternateVoicePac"]])
    if mod_zip.OUTPUT.exists():
        mod_zip.verify(mod_zip.OUTPUT, mod_zip.layout(receipt, True, named.alternate_active()))
        print("Verified the installed six-file export")
    print(f"Identical EXE and effective members: TOORU {default}, TOORU2 {alternate}")


if __name__ == "__main__":
    verify()

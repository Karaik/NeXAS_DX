"""Migrate a first-trio release or refresh an installed named eight-player release.

  python -B tools/bfe_delivery/named.py inspect --build target/bfe-eight-builds/<run>/build.json
  python -B tools/bfe_delivery/named.py generate --build <build.json> --guide <guide.md> --evidence <evidence.json> --case <primary> --case <alternate>
  python -B tools/bfe_delivery/named.py verify --candidate target/bfe-second-tmp/named-delivery/<run>/candidate.json
  python -B tools/bfe_delivery/named.py install --candidate <candidate.json>
  python -B tools/bfe_delivery/named.py verify --installed
  python -B tools/bfe_delivery/named.py rollback --candidate <candidate.json>

Keep the candidate and its rollback directory. Close the game before changing files.
The existing Update and Update2 are untouched. Update3 through Update6 are renamed
in place. Both old Update7s move to rollback, retaining their original relative paths.
On later runs, only changed 05 packs and their supporting metadata are replaced.
Use a new managed build for each refresh. Roll back in reverse installation order.
After rollback, the same inputs can reuse that sealed candidate without rewriting it.
"""
from contextlib import ExitStack
from hashlib import sha256
import os
from pathlib import Path

import publish as base
import second
import trio
from pac import Archive, require
from publish import (BUILD, EXE, MANUAL, ROOT, SWITCH, TARGET, bounded, info, jsonbytes,
                     load, record, rel, textbytes, write_once)


BUILDS = TARGET / "bfe-eight-builds"
INIT = TARGET / "bhe-init-build"
NAMED = TARGET / "bfe-second-tmp/named"
WORK = TARGET / "bfe-second-tmp/named-delivery"
SCHEMA = "nexas.bfe-eight-named-delivery/v1"
CONFIG = "Config.pac"
VOICE = "04ModBfe.pac"
PATCH = "05ModBfe.pac"
RENAMES = {"Update3.pac": "01ModBhe.pac", "Update4.pac": "02ModBhe.pac",
           base.DELTA: "03ModBfe.pac", base.VOICE: VOICE}
ORIGINAL = ("Update.pac", "Update2.pac")
UPDATE2_SHA256 = "9ce06842d8bb279b2b2af745c46102bd6649404aed4bc8cb7345cef8b9383c98"
UPDATE2_SYSTEM_SHA256 = "7d55a6b96ade5630e23baca0cbf9723002e8c4a371ca93a8a504ac3fcc804ee1"
NAMED_SYSTEM_SHA256 = "8d37293c26e7df29e0c1b0c0cd059ca9cfb6f2a6ec469f3c5f693758fcaa6da4"
REPLACE = ("game/" + EXE, "game/" + CONFIG, MANUAL, SWITCH, BUILD)
OLD_PAIR = ("game/" + trio.PATCH, trio.PATCH)
NEW_PAIR = ("game/" + PATCH, PATCH)
METADATA = (MANUAL, SWITCH, BUILD)
# Genha v2 replaces exactly these R6 battle assets. The portraits, HUD, shared
# sounds and other characters remain part of the cumulative 05 contract.
GENHA_LINES = ("0101 0102 0103 0104 0201 0202 0301 0401 0402 0501 0502 0503 "
               "0601 0602 0701 0702 0703 0801 0802 0901").split()
GENHA_SHEETS = {"genha_021_0002.png", "genha_021_0003.png"}
GENHA_RETIRED = GENHA_SHEETS | {f"genha{code}_v1.ogg" for code in GENHA_LINES}


def system_names(files):
    # DX stores the package basenames as consecutive NUL-terminated strings.
    return b"".join(Path(name).stem.encode("ascii") + b"\0" for name in files)


OLD_NAMES = system_names((*ORIGINAL, *RENAMES, trio.PATCH))
NEW_NAMES = system_names((*ORIGINAL, *RENAMES.values(), PATCH))


def has_table(data, names):
    offset = data.find(names)
    return data.count(names) == 1 and (offset == 0 or data[offset - 1] == 0)


def renamed_system(data):
    require(has_table(data, OLD_NAMES) and NEW_NAMES not in data, "Unrecognized original system.dat package table")
    # Each new basename is one byte longer. Keep both official names and all
    # surrounding bytes from the particular version of system.dat being read.
    return data.replace(OLD_NAMES, NEW_NAMES)


def check_system_pair(primary, alternate):
    """DX reads Config first and then reloads system.dat through the patch chain.

    Both 05 packs must override the official 1.08 table. Otherwise the second
    pass searches for Update7..3 and loses the MOD packs it opened on startup.
    """
    official = bounded(base.RELEASE / "game" / "Update2.pac", base.RELEASE)
    require(record(official)["sha256"] == UPDATE2_SHA256, "Changed official Update2.pac")
    with ExitStack() as stack:
        archive = Archive(official, stack)
        require(archive.members.keys() == {"system.dat"}, "Unexpected Update2.pac members")
        original = archive.read("system.dat")
        require(sha256(original).hexdigest() == UPDATE2_SYSTEM_SHA256, "Changed Update2.pac system.dat")
        expected = renamed_system(original)
        require(sha256(expected).hexdigest() == NAMED_SYSTEM_SHA256, "Unexpected 1.08 system.dat replacement")
        for path in (primary, alternate):
            pack = Archive(bounded(path), stack)
            require("system.dat" in pack.members and pack.read("system.dat") == expected,
                    f"Missing or incorrect 1.08 system.dat in {path}")


def check_config(old_path, new_path):
    """Compare every decoded mode-4 member. Only five system.dat strings can differ."""
    with ExitStack() as stack:
        old = Archive(bounded(old_path), stack)
        new = Archive(bounded(new_path), stack)
        require("system.dat" in old.members and old.members.keys() == new.members.keys(),
                "Unexpected Config.pac member set")
        for key in old.members:
            require(old.members[key][0] == new.members[key][0], f"Config.pac filename changed: {key}")
            expected = old.read(key)
            if key == "system.dat":
                expected = renamed_system(expected)
            require(new.read(key) == expected, f"Unexpected Config.pac change: {key}")


def build_sources(build):
    build = bounded(build, BUILDS)
    run = build.parent
    require(build.name == BUILD and run.parent == BUILDS, "Expected managed eight-player run/build.json")
    owner = load(bounded(run / ".bhe-playable-owned.json", run))
    data = load(build)
    require(owner["schema"] == "nexas.bhe-playable-managed/v1" and owner["state"] == "COMPLETE"
            and Path(owner["projectRoot"]) == ROOT and Path(owner["buildsRoot"]) == BUILDS
            and owner["runName"] == run.name and Path(data["buildRoot"]) == run
            and owner["receiptSha256"] == record(build)["sha256"], "Unverified or incomplete eight-player build")
    require(data["packageKind"] == "eight" and data["sourceExeSha256"] == second.SECOND_EXE,
            "Unexpected eight-player build or input executable")
    src = {k: bounded(data[k], run) for k in ("exe", "pac", "alternateVoicePac", "assetRoot")}
    require(src["exe"].name == EXE and src["pac"].name == PATCH
            and src["alternateVoicePac"] == src["pac"].parent / "alternate" / PATCH,
            "Expected paired 05ModBfe archives and BaldrSky.exe")
    for key, digest in (("exe", "exeSha256"), ("pac", "pacSha256"), ("alternateVoicePac", "alternateVoiceSha256")):
        require(record(src[key])["sha256"] == data[digest], f"Build hash differs for {key}")
    return src


def installed_base():
    if "eightUpdate" in load(base.RELEASE / BUILD):
        return check_installed()
    previous = trio.check_installed()
    files = previous["gameFiles"]
    require(files[EXE]["sha256"] == second.TRIO_EXE and set(ORIGINAL) <= files.keys()
            and not (set(RENAMES.values()) | {PATCH}) & files.keys(), "Expected an installed first trio release")
    second.verify_pair(previous, previous["trioUpdate"])
    return previous


def check_genha_replacement(src, members):
    """Both voice tables must resolve the new clips and no sheet may point at a removed PNG."""
    clips = {f"genha{code}" for code in GENHA_LINES} | {"genhasilent"}
    require({"genha.spm", "genha_021_0001.png"} | {name + ".ogg" for name in clips} <= members.keys(),
            "Incomplete Genha replacement media")
    with ExitStack() as stack:
        for path in (src["pac"], src["alternateVoicePac"]):
            archive = Archive(bounded(path), stack)
            voices = archive.read("batvoice.grp").lower()
            require(all(name.encode("ascii") + b"\0" in voices for name in clips)
                    and not any(f"genha{code}_v1".encode("ascii") in voices for code in GENHA_LINES),
                    f"Stale or missing Genha voice in {path}")
        # inspect_archives already compared all non-voice members byte for byte.
        for key in members:
            if key.endswith(".spm"):
                spm = archive.read(key).lower()
                require(not any(name.encode("ascii") in spm for name in GENHA_SHEETS),
                        f"Retired Genha sheet referenced by {key}")


def inspect(build):
    build = bounded(build)
    if build.parent.parent == INIT / "runs":
        import bhe_init
        return bhe_init.inspect(build, check_installed())
    previous = installed_base()
    files = previous["gameFiles"]
    src = build_sources(build)
    if "eightUpdate" in previous:
        old = previous["eightUpdate"]
        require(record(src["exe"]) == files[EXE], "A 05-only refresh cannot change the EXE")
        src["config"] = bounded(base.RELEASE / "game" / CONFIG, base.RELEASE)
    else:
        old = previous["trioUpdate"]
        src["config"] = bounded(NAMED / CONFIG, NAMED)
        check_config(base.RELEASE / "game" / CONFIG, src["config"])
        # Migration renames the installed archives instead of copying staged files.
        for original, name in RENAMES.items():
            expected = previous["tooruVoice"]["alternate"] if name == VOICE else files[original]
            require(record(bounded(NAMED / name, NAMED)) == expected, f"Rename would change bytes: {name}")
    check_system_pair(src["pac"], src["alternateVoicePac"])
    members, alternate_voice = trio.inspect_archives(src, {"batvoice.grp"})
    required = second.REQUIRED | {"leviathan.mek", "leviathan2.mek"} | old["members"].keys()
    if "eightUpdate" in previous and required - members.keys() == GENHA_RETIRED:
        check_genha_replacement(src, members)
        required -= GENHA_RETIRED
    require(required <= members.keys(), "Incomplete cumulative 05ModBfe package")
    return previous, src, members, alternate_voice


def check_cases(names, files, alternate4, alternate5):
    facts, primary = {}, []
    for name in names:
        require(name and Path(name).name == name and name not in (".", "..") and name not in facts,
                "Invalid or duplicate case name")
        directory = bounded(base.RUNTIME / name, base.RUNTIME)
        manifest_path = bounded(directory / "manifest.json", directory)
        state_path = bounded(directory / "state.json", directory)
        manifest, state = load(manifest_path), load(state_path)
        digest = record(manifest_path)["sha256"]
        require(Path(manifest["case"]) == directory == Path(state["case"]) and state["status"] == "exited"
                and state["exit_code"] == 0 and state["background_complete"] and not state.get("failure")
                and not state["guard_violations"] and state["external_write_count"] == 0
                and state["manifest_sha256"] == digest, f"Incomplete or unsafe runtime case {name}")
        alternate = VOICE in manifest["game_files"]
        expected = files.copy()
        if alternate:
            expected[VOICE], expected[PATCH] = alternate4, alternate5
        else:
            primary.append(name)
        for actual in (manifest["game_files"], state["game_files"], state["game_files_after"]):
            changed = sorted((actual.keys() ^ expected.keys()) |
                             {k for k in actual.keys() & expected.keys() if actual[k] != expected[k]})
            require(not changed, f"Runtime bytes differ in {name}: {changed}")
        facts[name] = dict(manifest=rel(manifest_path), manifestSha256=digest, stateSha256=record(state_path)["sha256"],
                           alternate=alternate, exitCode=0)
    require(primary and any(c["alternate"] for c in facts.values()), "Both ordinary and alternate cases are required")
    return primary[0], facts


def switch_script(files, alternate4, alternate5):
    """Retain the tested four renames, file checks, --quiet mode and reverse-on-error logic."""
    script = trio.switch_script(files[RENAMES[base.DELTA]], alternate4, files[PATCH], alternate5).decode("ascii")
    for old, new in ((base.DELTA, RENAMES[base.DELTA]), (base.VOICE, VOICE), (trio.PATCH, PATCH)):
        require(old in script, f"Unexpected switch template: {old}")
        script = script.replace(old, new)
    anchor = "Assert-File ([IO.Path]::Combine($game,'03ModBfe.pac'))"
    require(script.count(anchor) == 1, "Missing switch hash check")
    config = f"Assert-File ([IO.Path]::Combine($game,'{CONFIG}')) '{files[CONFIG]['sha256']}'; "
    return textbytes(script.replace(anchor, config + anchor).replace(".trio-swap.tmp", ".named-swap.tmp"))


def prepare(build, guide, evidence, cases):
    build, guide, evidence = bounded(build), bounded(guide), bounded(evidence)
    require(guide.suffix.lower() == ".md" and evidence.suffix.lower() == ".json"
            and not guide.is_relative_to(base.RELEASE) and not evidence.is_relative_to(base.RELEASE)
            and isinstance(load(evidence), (dict, list)) and load(evidence), "Expected guide and nonempty JSON evidence")
    previous, src, members, alt_voice = inspect(build)
    files = {RENAMES.get(k, k): v for k, v in previous["gameFiles"].items() if k != trio.PATCH}
    files[EXE], files[CONFIG], files[PATCH] = record(src["exe"]), record(src["config"]), record(src["pac"])
    alt4 = previous["tooruVoice"]["alternate"]
    alt5 = record(src["alternateVoicePac"])
    primary, facts = check_cases(cases, files, alt4, alt5)
    manual = base.render_guide(guide, evidence)
    target = Path(os.path.relpath(evidence, base.RELEASE)).as_posix()
    link = textbytes(f"[相馬透验收记录](<{target}>)\n")
    if manual.endswith(link):
        title = "八机验收记录"
        if build.parent.parent == INIT / "runs":
            title = "局部更新验收记录" if build.parent.name.startswith("run_local_") else "初始器验收记录"
        manual = manual[:-len(link)] + textbytes(f"[{title}](<{target}>)\n")
    switch = switch_script(files, alt4, alt5)
    release = dict(previous)
    refresh = "eightUpdate" in previous
    release.pop("trioUpdate", None)
    release.update(sourceBuild=build.parent.name, testedCase=primary, gameplayTestedCase=primary,
                   gameplayTestedCases=list(facts), gameFiles=dict(sorted(files.items())), fileCount=len(files),
                   bytes=sum(item["size"] for item in files.values()), manualSha256=info(manual)["sha256"])
    release["incrementalUpdate"] = dict(previous["incrementalUpdate"], file=RENAMES[base.DELTA])
    release["tooruVoice"] = dict(previous["tooruVoice"], alternateFile=VOICE, switch=info(switch))
    release["eightUpdate"] = dict(file=PATCH, alternate=alt5, members=members, alternateVoiceSha256=alt_voice,
                                  receipt=rel(build), receiptSha256=record(build)["sha256"],
                                  previousInstallationBuild=previous["sourceBuild"])
    release["eightAcceptance"] = dict(evidence=rel(evidence), sha256=record(evidence)["sha256"], cases=facts)
    before = METADATA + NEW_PAIR if refresh else REPLACE + OLD_PAIR
    inputs = dict(build=rel(build), guide=rel(guide), guideSha256=record(guide)["sha256"], evidence=rel(evidence),
                  cases=cases, alternate=alternate_active() if refresh else trio.alternate_active(),
                  before={k: record(base.RELEASE / k) for k in before})
    if refresh:
        inputs["refresh"] = True  # Preserve existing migration receipts byte for byte.
    if build.parent.parent == INIT / "runs":
        import mod_zip
        if os.path.lexists(mod_zip.OUTPUT):
            inputs["previousZip"] = mod_zip.pin_default(previous)
    return dict(schema=SCHEMA, inputs=inputs, release=release), src, manual, switch


def generate(build, guide, evidence, cases):
    data, _, _, _ = prepare(build, guide, evidence, cases)
    # Rollback moves the prior archives home and keeps the sealed candidate.
    directory = bounded(WORK / data["release"]["sourceBuild"], WORK)
    backup = bounded(directory / "rollback", directory)
    path = bounded(directory / "candidate.json", directory)
    if backup.exists():
        seal = bounded(backup / "candidate.sha256", backup)
        require(path.is_file() and seal.is_file() and not any(os.path.lexists(backup / name) for name in OLD_PAIR + NEW_PAIR)
                and seal.read_bytes() == record(path)["sha256"].encode("ascii")
                and path.read_bytes() == jsonbytes(data), "Cannot replace or reuse a changed delivery candidate")
        return path
    if path.is_file() and path.read_bytes() == jsonbytes(data):
        return path
    return trio.save_candidate(data, WORK)


def read_candidate(path):
    return trio.read_candidate(path, work=WORK, schema=SCHEMA)


def verify_candidate(path):
    candidate = read_candidate(path)
    args = candidate["inputs"]
    result = prepare(*(ROOT / args[k] for k in ("build", "guide", "evidence")), args["cases"])
    require(result[0] == candidate, "Build, evidence or installed files changed after preparation")
    return result


def alternate_active():
    return (base.RELEASE / "game" / VOICE).exists()


def inventory_for(receipt, alternate):
    files = receipt["gameFiles"].copy()
    if alternate:
        files[VOICE] = receipt["tooruVoice"]["alternate"]
        files[PATCH] = receipt["eightUpdate"]["alternate"]
    return files


def check_installed(expected=None):
    """The receipt records the primary layout even while the alternate is active."""
    root = base.RELEASE
    data = load(root / BUILD)
    if expected is not None:
        require(data == expected, "Unexpected installation receipt")
    require(data["entry"] == "game/" + EXE and data["playerManual"] == MANUAL and "eightUpdate" in data
            and {c["alternate"] for c in data["eightAcceptance"]["cases"].values()} == {True, False},
            "Expected tested eight-player installation")
    files, voice, update = data["gameFiles"], data["tooruVoice"], data["eightUpdate"]
    require({*ORIGINAL, CONFIG, EXE, PATCH, *RENAMES.values()} - {VOICE} <= files.keys()
            and not {*RENAMES, trio.PATCH, VOICE} & files.keys() and voice["alternateFile"] == VOICE
            and voice["switchFile"] == SWITCH and update["file"] == PATCH
            and len(files) == data["fileCount"] and sum(f["size"] for f in files.values()) == data["bytes"],
            "Unexpected named package layout")
    alternate = alternate_active()
    outer = {"game", BUILD, MANUAL, SWITCH, PATCH}
    if not alternate:
        outer.add(VOICE)
        require(record(root / VOICE) == voice["alternate"], "Changed parked 04ModBfe")
    require({p.name for p in root.iterdir()} == outer, "Unexpected installation files")
    require(record(root / PATCH) == (files[PATCH] if alternate else update["alternate"]),
            "Changed parked 05ModBfe")
    require(base.inventory(root / "game") == inventory_for(data, alternate), "Installed game inventory differs")
    # Standalone verification has no build tree or rollback archive to compare
    # against. Check both loading passes independently of the local inventory.
    with ExitStack() as stack:
        config = Archive(bounded(root / "game" / CONFIG, root), stack)
        require("system.dat" in config.members, "Missing Config.pac system.dat")
        first = config.read("system.dat")
        require(has_table(first, NEW_NAMES) and OLD_NAMES not in first, "Incorrect Config.pac package table")
    require(update["members"].get("system.dat") == NAMED_SYSTEM_SHA256, "Incorrect 05 system.dat receipt")
    check_system_pair(root / "game" / PATCH, root / PATCH)
    require(record(root / MANUAL)["sha256"] == data["manualSha256"]
            and record(root / SWITCH) == voice["switch"], "Guide or voice switch changed")
    return data


def verified_bytes(path, expected):
    value = bounded(path).read_bytes()
    require(info(value) == expected, f"Changed input or backup {path}")
    return value


def move_file(source, target, expected):
    """A same-volume rename must never clobber a late destination or move a changed file."""
    require(record(bounded(source)) == expected, f"Changed rename source {source}")
    require(not os.path.lexists(bounded(target)), f"Occupied rename target {target}")
    if os.name == "nt":
        source.rename(target)  # Win32 rejects an existing destination.
    else:
        os.link(source, target)
        try:
            source.unlink()
        except BaseException:
            target.unlink()
            raise


def move(undo, source, target, expected):
    move_file(source, target, expected)
    undo.callback(move_file, target, source, expected)


def replace(undo, target, before, after):
    if before != after:
        base.replace_one(target, before, after)
        undo.callback(base.replace_one, target, after, before)


def rename_packs(undo, receipt, original_alternate, current_alternate, *, restore=False):
    """01..04 never need backup copies. 04 can occupy either folder after a switch."""
    root = base.RELEASE
    for old, new in RENAMES.items():
        old_folder = root if new == VOICE and not original_alternate else root / "game"
        new_folder = root if new == VOICE and not current_alternate else root / "game"
        a, b = old_folder / old, new_folder / new
        expected = receipt["tooruVoice"]["alternate"] if new == VOICE else receipt["gameFiles"][new]
        move(undo, b if restore else a, a if restore else b, expected)


def pair_records(receipt, alternate):
    pair = (receipt["gameFiles"][PATCH], receipt["eightUpdate"]["alternate"])
    return dict(zip(NEW_PAIR, pair[::-1] if alternate else pair, strict=True))


def changes(args, receipt):
    """Derive the same small-file, outgoing and incoming archive lists in both directions."""
    if not args.get("refresh"):
        return REPLACE, OLD_PAIR, NEW_PAIR
    before = args["before"]
    after = pair_records(receipt, args["alternate"])
    archives = tuple(name for name in NEW_PAIR if before[name] != after[name])
    hashes = {MANUAL: receipt["manualSha256"], SWITCH: receipt["tooruVoice"]["switch"]["sha256"]}
    metadata = tuple(name for name, digest in hashes.items() if before[name]["sha256"] != digest) + (BUILD,)
    return metadata, archives, archives


def restore_voice(undo, receipt, current, backup):
    """Undo a later voice selection by renaming, including any unchanged 05 bank."""
    root = base.RELEASE
    active, parked = root / "game" / VOICE, root / VOICE
    move(undo, active if current else parked, parked if current else active, receipt["tooruVoice"]["alternate"])
    live, spare = NEW_PAIR
    expected = pair_records(receipt, current)
    temp = bounded(backup / ".voice.tmp", backup)
    move(undo, root / live, temp, expected[live])
    move(undo, root / spare, root / live, expected[spare])
    move(undo, temp, root / spare, expected[live])


def install(path):
    base.game_closed()
    path = bounded(path, WORK)
    data, src, manual, switch = verify_candidate(path)
    args, receipt = data["inputs"], data["release"]
    root, files = base.RELEASE, receipt["gameFiles"]
    alternate = args["alternate"]
    replace_files, outgoing, incoming = changes(args, receipt)
    changed = {MANUAL: manual, SWITCH: switch, BUILD: jsonbytes(receipt)}
    if not args.get("refresh"):
        changed["game/" + EXE] = verified_bytes(src["exe"], files[EXE])
        changed["game/" + CONFIG] = verified_bytes(src["config"], files[CONFIG])
        check_config(root / "game" / CONFIG, src["config"])
    sources = (src["pac"], src["alternateVoicePac"])
    paths = dict(zip(NEW_PAIR, sources[::-1] if alternate else sources, strict=True))
    expected = pair_records(receipt, alternate)
    pair = {name: verified_bytes(paths[name], expected[name]) for name in incoming}
    before = {name: verified_bytes(root / name, args["before"][name]) for name in replace_files}
    seal = sha256(jsonbytes(data)).hexdigest()
    require(seal == record(path)["sha256"], "Candidate changed before installation")
    backup = bounded(path.parent / "rollback", path.parent)
    bounded(backup / "game", backup).mkdir(parents=True, exist_ok=True)
    for name in outgoing:
        require(not os.path.lexists(bounded(backup / name, backup)), f"Occupied archive backup {name}")
    for name in replace_files:
        write_once(bounded(backup / name, backup), before[name])
    write_once(bounded(backup / "candidate.sha256", backup), seal.encode("ascii"))
    base.game_closed()
    # Register each inverse only after a successful operation. Any write, move,
    # or final verification error unwinds all completed operations in reverse.
    with ExitStack() as undo:
        if not args.get("refresh"):
            rename_packs(undo, receipt, alternate, alternate)
        for name in outgoing:
            move(undo, root / name, backup / name, args["before"][name])
        for name, blob in pair.items():
            replace(undo, root / name, None, blob)
        for name in replace_files:
            replace(undo, root / name, before[name], changed[name])
        check_installed(receipt)
        require(alternate_active() == alternate, "Voice selection changed during installation")
        undo.pop_all()


def rollback(path):
    base.game_closed()
    path = bounded(path, WORK)
    data = read_candidate(path)
    args, receipt = data["inputs"], data["release"]
    root, files = base.RELEASE, receipt["gameFiles"]
    backup = bounded(path.parent / "rollback", path.parent)
    require(bounded(backup / "candidate.sha256", backup).read_text(encoding="ascii")
            == record(path)["sha256"] == sha256(jsonbytes(data)).hexdigest(), "Candidate changed since installation")
    check_installed(receipt)
    current = alternate_active()
    refresh = args.get("refresh")
    replace_files, outgoing, incoming = changes(args, receipt)
    original = {name: verified_bytes(backup / name, args["before"][name]) for name in replace_files}
    for name in outgoing:
        require(record(bounded(backup / name, backup)) == args["before"][name], f"Invalid archive backup {name}")
    previous = load(backup / BUILD)
    if not refresh:
        check_config(backup / "game" / CONFIG, root / "game" / CONFIG)
    installed = {name: bounded(root / name, root).read_bytes() for name in REPLACE}
    require(info(installed["game/" + CONFIG]) == files[CONFIG] and info(installed["game/" + EXE]) == files[EXE]
            and info(installed[SWITCH]) == receipt["tooruVoice"]["switch"]
            and info(installed[MANUAL])["sha256"] == receipt["manualSha256"]
            and installed[BUILD] == jsonbytes(receipt), "Installation changed during rollback")
    expected = pair_records(receipt, args["alternate"] if refresh else current)
    base.game_closed()
    with ExitStack() as undo:
        if not refresh:
            rename_packs(undo, receipt, args["alternate"], current, restore=True)
        elif current != args["alternate"]:
            restore_voice(undo, receipt, current, backup)
        for name in incoming:
            replace(undo, root / name, verified_bytes(root / name, expected[name]), None)
        for name in outgoing:
            move(undo, backup / name, root / name, args["before"][name])
        for name in replace_files:
            replace(undo, root / name, installed[name], original[name])
        verify, active = (check_installed, alternate_active) if refresh else (trio.check_installed, trio.alternate_active)
        verify(previous)
        require(active() == args["alternate"], "Failed to restore prior voice selection")
        undo.pop_all()


def main():
    args = trio.arguments(__doc__)
    if args.action == "inspect":
        previous, _, members, _ = inspect(args.build)
        print(f"Verified {previous['sourceBuild']}, Config.pac, 01..04 and both 05ModBfe packs ({len(members)} members)")
    elif args.action == "generate":
        print(generate(args.build, args.guide, args.evidence, args.cases))
    elif args.action == "verify" and args.installed:
        receipt = check_installed()
        print("Verified", receipt["sourceBuild"], "TOORU2" if alternate_active() else "TOORU")
    elif args.action == "verify":
        verify_candidate(args.candidate)
        print("Verified candidate", args.candidate)
    elif args.action == "install":
        install(args.candidate)
        print("Installed and verified", base.RELEASE)
    elif args.action == "rollback":
        rollback(args.candidate)
        print("Restored and verified", base.RELEASE)


if __name__ == "__main__":
    main()

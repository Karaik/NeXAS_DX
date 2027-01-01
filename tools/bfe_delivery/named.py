"""Migrate a first-trio release or refresh an installed named roster release.

  python -B tools/bfe_delivery/named.py inspect --build target/bfe-neko-builds/<run>/build.json
  python -B tools/bfe_delivery/named.py generate --build <build.json> --guide <guide.md> --evidence <evidence.json> --case <case-name>
  python -B tools/bfe_delivery/named.py verify --candidate target/bfe-second-tmp/named-delivery/<run>/candidate.json
  python -B tools/bfe_delivery/named.py install --candidate <candidate.json>
  python -B tools/bfe_delivery/named.py verify --installed
  python -B tools/bfe_delivery/named.py rollback --candidate <candidate.json>

Keep the candidate and its rollback directory. Close the game before changing files.
Update and Update2 stay untouched. Migrate Update3 through Update5 by rename.
Old switch files are only read to verify the previous installation and moved
to rollback. New releases use one 05 and have no parked files.
"""
from contextlib import ExitStack
from hashlib import sha256
import os
from pathlib import Path

import publish as base
import second
import trio
from pac import Archive, compare_loose, require
from voice_groups import check_tooru
from publish import (BUILD, EXE, MANUAL, ROOT, SWITCH, TARGET, bounded, info, jsonbytes,
                     load, record, rel, textbytes, write_once)


BUILDS = TARGET / "bfe-neko-builds"
INIT = TARGET / "bhe-init-build"
HELL = TARGET / "hell-builds"
NAMED = TARGET / "bfe-second-tmp/named"
WORK = TARGET / "bfe-second-tmp/named-delivery"
SCHEMA = "nexas.bfe-eight-named-delivery/v2"
CONFIG = "Config.pac"
VOICE = "04ModBfe.pac"
PATCH = "05ModBfe.pac"
RENAMES = {"Update3.pac": "01ModBhe.pac", "Update4.pac": "02ModBhe.pac",
           base.DELTA: "03ModBfe.pac"}
ORIGINAL = ("Update.pac", "Update2.pac")
UPDATE2_SHA256 = "9ce06842d8bb279b2b2af745c46102bd6649404aed4bc8cb7345cef8b9383c98"
UPDATE2_SYSTEM_SHA256 = "7d55a6b96ade5630e23baca0cbf9723002e8c4a371ca93a8a504ac3fcc804ee1"
NAMED_SYSTEM_SHA256 = "8d37293c26e7df29e0c1b0c0cd059ca9cfb6f2a6ec469f3c5f693758fcaa6da4"
REPLACE = ("game/" + EXE, "game/" + CONFIG, MANUAL, BUILD)
OLD_PATCH = ("game/" + trio.PATCH,)
LIVE = "game/" + PATCH
# Genha v2 replaces exactly these R6 battle assets. The portraits, HUD, shared
# sounds and other characters remain part of the cumulative 05 contract.
GENHA_LINES = ("0101 0102 0103 0104 0201 0202 0301 0401 0402 0501 0502 0503 "
               "0601 0602 0701 0702 0703 0801 0802 0901").split()
GENHA_SHEETS = {"genha_021_0002.png", "genha_021_0003.png"}
GENHA_RETIRED = GENHA_SHEETS | {f"genha{code}_v1.ogg" for code in GENHA_LINES}


def system_names(files):
    # DX stores the package basenames as consecutive NUL-terminated strings.
    return b"".join(Path(name).stem.encode("ascii") + b"\0" for name in files)


OLD_NAMES = system_names((*ORIGINAL, *RENAMES, base.VOICE, trio.PATCH))
NEW_NAMES = system_names((*ORIGINAL, *RENAMES.values(), VOICE, PATCH))


def has_table(data, names):
    offset = data.find(names)
    return data.count(names) == 1 and (offset == 0 or data[offset - 1] == 0)


def renamed_system(data):
    require(has_table(data, OLD_NAMES) and NEW_NAMES not in data, "Unrecognized original system.dat package table")
    # Each new basename is one byte longer. Keep both official names and all
    # surrounding bytes from the particular version of system.dat being read.
    return data.replace(OLD_NAMES, NEW_NAMES)


def check_system(*paths):
    """DX reads Config first and then reloads system.dat through the patch chain.

    The cumulative 05 must override the official 1.08 table. Otherwise the second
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
        for path in paths:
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
    require(build.name == BUILD and run.parent == BUILDS, "Expected managed PS2 bonus run/build.json")
    owner = load(bounded(run / ".bhe-playable-owned.json", run))
    data = load(build)
    require(owner["schema"] == "nexas.bhe-playable-managed/v1" and owner["state"] == "COMPLETE"
            and Path(owner["projectRoot"]) == ROOT and Path(owner["buildsRoot"]) == BUILDS
            and owner["runName"] == run.name and Path(data["buildRoot"]) == run
            and owner["receiptSha256"] == record(build)["sha256"], "Unverified or incomplete PS2 bonus build")
    # Keep the original Eight handoff verifiable for existing installed releases.
    if data["packageKind"] == "neko":
        require("eightBuild" in data, "Unexpected PS2 bonus handoff")
        from verify_assembly import upstream
        prior = upstream(data, "eightBuild", "eight")
        require(record(bounded(prior["exe"], Path(prior["buildRoot"])))["sha256"] == prior["exeSha256"],
                "Unexpected input executable")
    else:
        require(data["packageKind"] == "eight" and data["sourceExeSha256"] == second.SECOND_EXE,
                "Unexpected eight-player build or input executable")
    src = {k: bounded(data[k], run) for k in ("exe", "pac", "assetRoot")}
    require(src["exe"].name == EXE and src["pac"].name == PATCH and "alternateVoicePac" not in data,
            "Expected one 05ModBfe archive and BaldrSky.exe")
    for key, digest in (("exe", "exeSha256"), ("pac", "pacSha256")):
        require(record(src[key])["sha256"] == data[digest], f"Build hash differs for {key}")
    return src


def installed_base():
    if "eightUpdate" in load(base.RELEASE / BUILD):
        return check_installed(allow_legacy=True)
    previous = trio.check_installed()
    files = previous["gameFiles"]
    require(files[EXE]["sha256"] == second.TRIO_EXE and set(ORIGINAL) <= files.keys()
            and not (set(RENAMES.values()) | {PATCH}) & files.keys(), "Expected an installed first trio release")
    second.verify_update(previous, previous["trioUpdate"])
    return previous


def check_genha_replacement(src, members):
    """The voice table must resolve the new clips and no sheet may point at a removed PNG."""
    clips = {f"genha{code}" for code in GENHA_LINES} | {"genhasilent"}
    require({"genha.spm", "genha_021_0001.png"} | {name + ".ogg" for name in clips} <= members.keys(),
            "Incomplete Genha replacement media")
    with ExitStack() as stack:
        archive = Archive(bounded(src["pac"]), stack)
        voices = archive.read("batvoice.grp").lower()
        require(all(name.encode("ascii") + b"\0" in voices for name in clips)
                and not any(f"genha{code}_v1".encode("ascii") in voices for code in GENHA_LINES),
                "Stale or missing Genha voice")
        for key in members:
            if key.endswith(".spm"):
                spm = archive.read(key).lower()
                require(not any(name.encode("ascii") in spm for name in GENHA_SHEETS),
                        f"Retired Genha sheet referenced by {key}")


def inspect(build):
    build = bounded(build)
    if build.parent.parent == HELL:
        import hell
        return hell.inspect(build, check_installed())
    if build.parent.parent == INIT / "runs":
        import bhe_init
        return bhe_init.inspect(build, check_installed())
    previous = installed_base()
    files = previous["gameFiles"]
    src = build_sources(build)
    if "eightUpdate" in previous and (src["assetRoot"].parent / "overdrive").is_dir():
        import roster
        return roster.inspect(build, src, previous)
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
            expected = files[original]
            require(record(bounded(NAMED / name, NAMED)) == expected, f"Rename would change bytes: {name}")
    check_system(src["pac"])
    members = compare_loose(src["pac"], src["assetRoot"])
    check_tooru(src["pac"])
    required = second.REQUIRED | {"leviathan.mek", "leviathan2.mek"} | old["members"].keys()
    if "eightUpdate" in previous and required - members.keys() == GENHA_RETIRED:
        check_genha_replacement(src, members)
        required -= GENHA_RETIRED
    missing = required - members.keys()
    if missing and "eightUpdate" in previous and missing <= old["members"].keys() and "secondBuild" in load(build):
        # The installed 01/02/03 may predate actions now inherited from a full 03.
        # Only carry forward old bytes also present in the same Java build chain.
        from verify_assembly import cumulative, full_archive
        source = primary_path(previous)
        target = bounded(WORK / build.parent.name / "cumulative" / PATCH, WORK)
        src["pac"] = cumulative(source, full_archive(load(build)), src["pac"], target)
        members.update({key: old["members"][key] for key in missing})
    require(required <= members.keys(), "Incomplete cumulative 05ModBfe package")
    return previous, src, dict(sorted(members.items()))


def local_weapon_review(build, evidence, previous, files, members):
    """Only allow a local action retune on an existing matched roster. No inherited playtest."""
    old = previous["eightUpdate"]["members"]
    require(build.parent.parent == BUILDS and load(build)["packageKind"] == "neko"
            and members.keys() == old.keys(), "Local weapon review requires the same Neko roster")
    changed = {key: value for key, value in members.items() if old[key] != value}
    require(changed and changed.keys() <= {"kou.waz", "sou.waz"},
            "Local weapon review accepts only Kou and Sou action changes")
    expected = dict(runtime="not-run", sourceBuild=build.parent.name, previousBuild=previous["sourceBuild"],
                    files={name: files[name]["sha256"] for name in (EXE, PATCH)}, actions=changed)
    require(load(evidence) == expected and record(evidence) == info(jsonbytes(expected)),
            "Review must identify the exact program, package and action tables")
    return dict(runtime="not-run", scope="local-weapons", evidence=rel(evidence),
                sha256=record(evidence)["sha256"], cases={}, review=expected)


def prepare(build, guide, evidence, cases, *, no_runtime=False):
    build, guide, evidence = bounded(build), bounded(guide), bounded(evidence)
    require(guide.suffix.lower() == ".md" and evidence.suffix.lower() == ".json"
            and not guide.is_relative_to(base.RELEASE) and not evidence.is_relative_to(base.RELEASE)
            and isinstance(load(evidence), (dict, list)) and load(evidence), "Expected guide and nonempty JSON evidence")
    previous, src, members = inspect(build)
    files = {RENAMES.get(k, k): v for k, v in previous["gameFiles"].items() if k != trio.PATCH}
    files[EXE], files[CONFIG], files[PATCH] = record(src["exe"]), record(src["config"]), record(src["pac"])
    if no_runtime:
        require(not cases and "hellUpdate" in src and "hellUpdate" in previous, "Expected a local refresh")
        if build.parent.parent == HELL:
            require(record(evidence)["sha256"] == src["hellUpdate"]["projectSha256"],
                    "Provide the exact source project as --evidence when skipping runtime")
            acceptance = dict(runtime="not-run", project=rel(evidence), sha256=record(evidence)["sha256"], cases={})
        else:
            require(src["hellUpdate"] == previous["hellUpdate"], "Local weapon review cannot replace stages or AI")
            acceptance = local_weapon_review(build, evidence, previous, files, members)
        primary, facts = None, {}
    else:
        primary, facts = base.cases_for(cases, files)
        acceptance = dict(evidence=rel(evidence), sha256=record(evidence)["sha256"], cases=facts)
    manual = base.render_guide(guide, evidence)
    target = Path(os.path.relpath(evidence, base.RELEASE)).as_posix()
    link = textbytes(f"[相馬透验收记录](<{target}>)\n")
    if manual.endswith(link):
        title = "新增机体验收记录" if load(build).get("packageKind") == "neko" else "八机验收记录"
        if build.parent.parent == HELL:
            title = "关卡工程（本版未实测）" if no_runtime else "地狱关卡验收记录"
        elif no_runtime:
            title = "武装文件核对（本版未实测）"
        elif build.parent.parent == INIT / "runs":
            title = "局部更新验收记录" if build.parent.name.startswith("run_local_") else "初始器验收记录"
        manual = manual[:-len(link)] + textbytes(f"[{title}](<{target}>)\n")
    release = dict(previous)
    refresh = "eightUpdate" in previous
    release.pop("trioUpdate", None)
    release.update(sourceBuild=build.parent.name, testedCase=primary, gameplayTestedCase=primary,
                   gameplayTestedCases=list(facts), gameFiles=dict(sorted(files.items())), fileCount=len(files),
                   bytes=sum(item["size"] for item in files.values()), manualSha256=info(manual)["sha256"])
    release["incrementalUpdate"] = dict(previous["incrementalUpdate"], file=RENAMES[base.DELTA])
    release["tooruVoice"] = check_tooru(src["pac"])
    release["eightUpdate"] = dict(file=PATCH, members=members,
                                  receipt=rel(build), receiptSha256=record(build)["sha256"],
                                  previousInstallationBuild=previous["sourceBuild"])
    release["eightAcceptance"] = acceptance
    if "hellUpdate" in src:
        release["hellUpdate"] = src["hellUpdate"]
    legacy = refresh and "alternate" in previous["eightUpdate"]
    before = (MANUAL, BUILD, LIVE) if refresh else REPLACE + OLD_PATCH
    if refresh and files[EXE] != previous["gameFiles"][EXE]:
        require("hellUpdate" in src and build.parent.parent == BUILDS, "Expected a matched roster and program")
        before += ("game/" + EXE,)
    if legacy:
        before += (SWITCH, PATCH, "game/" + VOICE if (base.RELEASE / "game" / VOICE).exists() else VOICE)
    inputs = dict(build=rel(build), guide=rel(guide), guideSha256=record(guide)["sha256"], evidence=rel(evidence),
                  cases=cases, refresh=refresh, before={k: record(base.RELEASE / k) for k in before})
    if no_runtime:
        inputs["noRuntime"] = True
    if refresh:
        import mod_zip
        if os.path.lexists(mod_zip.OUTPUT):
            inputs["previousZip"] = mod_zip.pin_default(previous)
    return dict(schema=SCHEMA, inputs=inputs, release=release), src, manual


def generate(build, guide, evidence, cases, *, no_runtime=False):
    data, _, _ = prepare(build, guide, evidence, cases, no_runtime=no_runtime)
    # Rollback moves the prior archives home and keeps the sealed candidate.
    directory = bounded(WORK / data["release"]["sourceBuild"], WORK)
    backup = bounded(directory / "rollback", directory)
    path = bounded(directory / "candidate.json", directory)
    if backup.exists():
        seal = bounded(backup / "candidate.sha256", backup)
        require(path.is_file() and seal.is_file() and not any(os.path.lexists(backup / name) for name in (*OLD_PATCH, LIVE, VOICE, "game/" + VOICE, PATCH, SWITCH))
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
    result = prepare(*(ROOT / args[k] for k in ("build", "guide", "evidence")), args["cases"],
                     no_runtime=args.get("noRuntime", False))
    require(result[0] == candidate, "Build, evidence or installed files changed after preparation")
    return result


def primary_path(receipt):
    """Only migration may need to read a parked default 05."""
    root = base.RELEASE
    if "alternate" in receipt["eightUpdate"] and (root / "game" / VOICE).exists():
        return root / PATCH
    return root / LIVE


def check_legacy(data, files):
    """Recognize the two previous layouts solely for migration and rollback."""
    root = base.RELEASE
    voice, update = data["tooruVoice"], data["eightUpdate"]
    require(voice["alternateFile"] == VOICE and voice["switchFile"] == SWITCH
            and record(root / SWITCH) == voice["switch"]
            and {c["alternate"] for c in data["eightAcceptance"]["cases"].values()} == {True, False},
            "Unexpected legacy voice installation")
    active = (root / "game" / VOICE).exists()
    outer = {"game", BUILD, MANUAL, SWITCH, PATCH}
    if active:
        files[VOICE] = voice["alternate"]
        files[PATCH] = update["alternate"]
    else:
        outer.add(VOICE)
        require(record(root / VOICE) == voice["alternate"], "Changed parked 04ModBfe")
    require(record(root / PATCH) == (data["gameFiles"][PATCH] if active else update["alternate"]),
            "Changed parked 05ModBfe")
    require({p.name for p in root.iterdir()} == outer, "Unexpected legacy installation files")
    check_system(root / LIVE, root / PATCH)


def local_receipt(data):
    acceptance = data["eightAcceptance"]
    if (acceptance.get("runtime") != "not-run" or "hellUpdate" not in data or acceptance["cases"]
            or data["testedCase"] is not None or data["gameplayTestedCase"] is not None or data["gameplayTestedCases"]):
        return False
    if data["sourceBuild"].startswith("run_hell_"):
        return acceptance["sha256"] == data["hellUpdate"]["projectSha256"]
    if acceptance.get("scope") != "local-weapons":
        return False
    review = acceptance["review"]
    update = data["eightUpdate"]
    actions = review["actions"]
    return (review["runtime"] == "not-run" and review["sourceBuild"] == data["sourceBuild"]
            and review["previousBuild"] == update["previousInstallationBuild"]
            and review["files"] == {name: data["gameFiles"][name]["sha256"] for name in (EXE, PATCH)}
            and bool(actions) and actions.keys() <= {"kou.waz", "sou.waz"}
            and actions.items() <= update["members"].items()
            and info(jsonbytes(review))["sha256"] == acceptance["sha256"])


def check_installed(expected=None, *, allow_legacy=False):
    root = base.RELEASE
    data = load(root / BUILD)
    if expected is not None:
        require(data == expected, "Unexpected installation receipt")
    acceptance = data["eightAcceptance"]
    local = local_receipt(data)
    require(data["entry"] == "game/" + EXE and data["playerManual"] == MANUAL
            and "eightUpdate" in data and (local or acceptance["cases"]), "Expected an eight-player installation receipt")
    files, update = data["gameFiles"].copy(), data["eightUpdate"]
    require({*ORIGINAL, CONFIG, EXE, PATCH, *RENAMES.values()} <= files.keys()
            and not {*RENAMES, base.VOICE, trio.PATCH, VOICE} & files.keys() and update["file"] == PATCH
            and len(files) == data["fileCount"] and sum(f["size"] for f in files.values()) == data["bytes"],
            "Unexpected named package layout")
    require(record(root / MANUAL)["sha256"] == data["manualSha256"], "Guide changed")
    with ExitStack() as stack:
        config = Archive(bounded(root / "game" / CONFIG, root), stack)
        require("system.dat" in config.members, "Missing Config.pac system.dat")
        first = config.read("system.dat")
        require(has_table(first, NEW_NAMES) and OLD_NAMES not in first, "Incorrect Config.pac package table")
    require(update["members"].get("system.dat") == NAMED_SYSTEM_SHA256, "Incorrect 05 system.dat receipt")
    if "alternate" in update:
        require(allow_legacy, "Migrate the previous voice-switch release first")
        check_legacy(data, files)
    else:
        require({p.name for p in root.iterdir()} == {"game", MANUAL, BUILD}, "Unexpected installation files")
        check_system(root / LIVE)
        require(check_tooru(root / LIVE) == data["tooruVoice"], "Incorrect TOORU voice receipt")
    require(base.inventory(root / "game") == files, "Installed game inventory differs")
    if "hellUpdate" in data or data["sourceBuild"].startswith("run_hell_"):
        import hell
        require("hellUpdate" in data, "Missing Hell installation receipt")
        hell.check_installed(data)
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


def rename_packs(undo, receipt, *, restore=False):
    for old, new in RENAMES.items():
        game = base.RELEASE / "game"
        a, b = game / old, game / new
        move(undo, b if restore else a, a if restore else b, receipt["gameFiles"][new])


def changes(args, receipt):
    """Derive the same small-file and outgoing archive lists for install and rollback."""
    if not args["refresh"]:
        return REPLACE, OLD_PATCH, True
    before = args["before"]
    metadata = (BUILD,) if before[MANUAL]["sha256"] == receipt["manualSha256"] else (MANUAL, BUILD)
    if "game/" + EXE in before:
        metadata += ("game/" + EXE,)
    retired = tuple(name for name in (SWITCH, VOICE, "game/" + VOICE, PATCH) if name in before)
    replace_live = before[LIVE] != receipt["gameFiles"][PATCH]
    outgoing = retired + ((LIVE,) if replace_live else ())
    return metadata, outgoing, replace_live


def install(path):
    base.game_closed()
    path = bounded(path, WORK)
    data, src, manual = verify_candidate(path)
    args, receipt = data["inputs"], data["release"]
    root, files = base.RELEASE, receipt["gameFiles"]
    replace_files, outgoing, replace_live = changes(args, receipt)
    changed = {MANUAL: manual, BUILD: jsonbytes(receipt)}
    if "game/" + EXE in replace_files:
        changed["game/" + EXE] = verified_bytes(src["exe"], files[EXE])
    if not args["refresh"]:
        changed["game/" + CONFIG] = verified_bytes(src["config"], files[CONFIG])
        check_config(root / "game" / CONFIG, src["config"])
    patch = verified_bytes(src["pac"], files[PATCH]) if replace_live else None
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
    # Register the inverse of each completed operation, including retired files.
    with ExitStack() as undo:
        if not args["refresh"]:
            rename_packs(undo, receipt)
        for name in outgoing:
            move(undo, root / name, backup / name, args["before"][name])
        if replace_live:
            replace(undo, root / LIVE, None, patch)
        for name in replace_files:
            replace(undo, root / name, before[name], changed[name])
        check_installed(receipt)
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
    replace_files, outgoing, replace_live = changes(args, receipt)
    original = {name: verified_bytes(backup / name, args["before"][name]) for name in replace_files}
    for name in outgoing:
        require(record(bounded(backup / name, backup)) == args["before"][name], f"Invalid archive backup {name}")
    previous = load(backup / BUILD)
    if not args["refresh"]:
        check_config(backup / "game" / CONFIG, root / "game" / CONFIG)
    installed = {name: bounded(root / name, root).read_bytes() for name in REPLACE}
    require(info(installed["game/" + CONFIG]) == files[CONFIG] and info(installed["game/" + EXE]) == files[EXE]
            and info(installed[MANUAL])["sha256"] == receipt["manualSha256"]
            and installed[BUILD] == jsonbytes(receipt), "Installation changed during rollback")
    base.game_closed()
    with ExitStack() as undo:
        if not args["refresh"]:
            rename_packs(undo, receipt, restore=True)
        if replace_live:
            replace(undo, root / LIVE, verified_bytes(root / LIVE, files[PATCH]), None)
        for name in outgoing:
            move(undo, backup / name, root / name, args["before"][name])
        for name in replace_files:
            replace(undo, root / name, installed[name], original[name])
        if args["refresh"]:
            check_installed(previous, allow_legacy=True)
        else:
            trio.check_installed(previous)
        undo.pop_all()


def main():
    args = trio.arguments(__doc__, allow_local_hell=True)
    if args.action == "inspect":
        previous, src, members = inspect(args.build)
        print(f"Verified {previous['sourceBuild']}, Config.pac, 01..03 and {src['pac']} ({len(members)} members)")
    elif args.action == "generate":
        print(generate(args.build, args.guide, args.evidence, args.cases, no_runtime=args.no_runtime))
    elif args.action == "verify" and args.installed:
        receipt = check_installed()
        print("Verified", receipt["sourceBuild"], "TOORU (TOORU2 reserved)", receipt["eightAcceptance"].get("runtime", ""))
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

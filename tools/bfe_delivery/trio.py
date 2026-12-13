"""Verify and install the incremental three-player release on an existing Tooru installation.

Run from the repository root with Python 3.11 or later. Close the game before install or rollback.

  python -B tools/bfe_delivery/trio.py inspect --build target/bfe-trio-builds/<run>/build.json
  python -B tools/bfe_delivery/trio.py generate --build <build.json> --guide <guide.md> --evidence <evidence.json> --case <case-name>
  python -B tools/bfe_delivery/trio.py verify --candidate target/bfe-trio-tmp/delivery/<run>/candidate.json
  python -B tools/bfe_delivery/trio.py install --candidate <candidate.json>
  python -B tools/bfe_delivery/trio.py verify --installed
  python -B tools/bfe_delivery/trio.py rollback --candidate <candidate.json>

Repeat --case for additional cases from target/bhe-playable-runtime. Include at least one
ordinary-voice case on the same game files. Inspect, generate and verify leave the game untouched.
Keep candidate.json and its rollback directory. The old Tooru backup stays separate.
切换透语音.cmd swaps the two Update7.pac files and moves Update6.pac together.
File operations are reversed on error. Keep the game closed until verification finishes.
"""
import argparse
from contextlib import ExitStack
from hashlib import sha256
import os
from pathlib import Path

import publish as base
from pac import Archive, compare_loose, require
from publish import (BUILD, DELTA, EXE, MANUAL, ROOT, SWITCH, TARGET, VOICE, bounded, info, jsonbytes,
                     load, read_current, record, rel, replace_verified, textbytes, write_once)


BUILDS = TARGET / "bfe-trio-builds"
WORK = TARGET / "bfe-trio-tmp/delivery"
PATCH = "Update7.pac"
SCHEMA = "nexas.bfe-trio-delivery/v1"
BACKUP = ("game/" + EXE, MANUAL, SWITCH, BUILD)


def build_sources(build, *, builds=None):
    builds = BUILDS if builds is None else builds
    build = bounded(build, builds)
    run = build.parent
    require(build.name == BUILD and run.parent == builds, "Expected managed run/build.json")
    owner = load(bounded(run / ".bhe-playable-owned.json", run))
    data = load(build)
    require(owner["schema"] == "nexas.bhe-playable-managed/v1" and owner["state"] == "COMPLETE"
            and Path(owner["projectRoot"]) == ROOT and Path(owner["buildsRoot"]) == builds
            and owner["runName"] == run.name and Path(data["buildRoot"]) == run
            and owner["receiptSha256"] == record(build)["sha256"], "Unverified or incomplete build")
    src = {k: bounded(data[k], run) for k in ("exe", "pac", "alternateVoicePac", "assetRoot")}
    require(src["exe"].name == EXE and src["pac"].name == PATCH
            and src["alternateVoicePac"] == src["pac"].parent / "alternate" / PATCH,
            "Expected paired Update7 archives and BaldrSky.exe")
    for key, digest in (("exe", "exeSha256"), ("pac", "pacSha256"), ("alternateVoicePac", "alternateVoiceSha256")):
        require(record(src[key])["sha256"] == data[digest], f"Build hash differs for {key}")
    return src


def inspect(build):
    previous = base.check_release()
    files = previous["gameFiles"]
    require("tooruVoice" in previous and DELTA in files and VOICE not in files and PATCH not in files
            and "trioUpdate" not in previous, "Expected original Tooru installation")
    require(previous["tooruVoice"]["alternateFile"] == VOICE and previous["tooruVoice"]["switchFile"] == SWITCH
            and previous["incrementalUpdate"]["sha256"] == files[DELTA]["sha256"], "Unrecognized Tooru release")
    src = build_sources(build)
    members, alternate_voice = inspect_archives(src, {"batvoice.grp", "genha.mek", "yagisawa.mek", "bachelor.mek"})
    return previous, src, members, alternate_voice


def inspect_archives(src, required):
    members = compare_loose(src["pac"], src["assetRoot"])
    require(required <= members.keys(), "Incomplete Update7 package")
    with ExitStack() as stack:
        alternate = Archive(src["alternateVoicePac"], stack)
        require(members.keys() == alternate.members.keys(), "Alternate archive member set differs")
        alternate_voice = sha256(alternate.read("batvoice.grp")).hexdigest()
        require(alternate_voice != members["batvoice.grp"], "Alternate BatVoice.grp is unchanged")
        for key in members:
            if key != "batvoice.grp":
                require(sha256(alternate.read(key)).hexdigest() == members[key], f"Alternate member differs {key}")
    return members, alternate_voice


def check_cases(names, files, alternate6, alternate7):
    facts = {}
    primary = []
    for name in names:
        require(name and Path(name).name == name and name not in (".", "..") and name not in facts,
                "Invalid or duplicate case name")
        directory = bounded(base.RUNTIME / name, base.RUNTIME)
        manifest_path, state_path = directory / "manifest.json", directory / "state.json"
        manifest, state = load(manifest_path), load(state_path)
        digest = record(manifest_path)["sha256"]
        require(Path(manifest["case"]) == directory == Path(state["case"]) and state["status"] == "exited"
                and state["exit_code"] == 0 and state["background_complete"] and not state.get("failure")
                and not state["guard_violations"] and state["external_write_count"] == 0
                and state["manifest_sha256"] == digest, f"Incomplete or unsafe case {name}")
        expected = files.copy()
        alternate = VOICE in manifest["game_files"]
        if alternate:
            expected[VOICE] = alternate6
            expected[PATCH] = alternate7
        else:
            primary.append(name)
        for game_files in (manifest["game_files"], state["game_files"], state["game_files_after"]):
            require(game_files == expected, f"Runtime bytes differ in {name}")
        facts[name] = dict(manifest=rel(manifest_path), manifestSha256=digest, stateSha256=record(state_path)["sha256"],
                           alternate=alternate, exitCode=0)
    require(primary, "At least one ordinary-voice runtime case is required")
    return primary[0], facts


def switch_script(overlay, alternate6, primary7, alternate7):
    """Keep both copies of Update7 on the same volume. Every rename has a reverse operation."""
    ps = r"""
    $ErrorActionPreference='Stop';
    function Assert-File($path,$hash) {
        if(![IO.File]::Exists($path) -or ([IO.File]::GetAttributes($path) -band [IO.FileAttributes]::ReparsePoint)){
            throw ('Missing or redirected file '+$path)
        };
        $s=[IO.File]::OpenRead($path); $h=[Security.Cryptography.SHA256]::Create();
        try {if([BitConverter]::ToString($h.ComputeHash($s)).Replace('-','') -ne $hash){throw ('Changed file '+$path)}}
        finally {$s.Dispose(); $h.Dispose()}
    };
    function Assert-Closed {
        if([Diagnostics.Process]::GetProcessesByName('BaldrSky').Length){throw 'Close the game first.'}
    };
    Assert-Closed;
    $root=$env:TRIO_HOME; $game=[IO.Path]::Combine($root,'game');
    foreach($d in @($root,$game)){
        if([IO.File]::GetAttributes($d) -band [IO.FileAttributes]::ReparsePoint){throw 'Redirected folder.'}
    };
    Assert-File ([IO.Path]::Combine($game,'Update5.pac')) '@BASE@';
    $from=[IO.Path]::Combine($root,'Update6.pac'); $to=[IO.Path]::Combine($game,'Update6.pac');
    $live=[IO.Path]::Combine($game,'Update7.pac'); $spare=[IO.Path]::Combine($root,'Update7.pac');
    $tmp=[IO.Path]::Combine($root,'.trio-swap.tmp');
    if([IO.File]::Exists($from) -eq [IO.File]::Exists($to)){throw 'Missing or duplicate Update6.pac.'};
    $old='@MAIN@'; $new='@ALT@'; $mode='TOORU2';
    if([IO.File]::Exists($to)){$from,$to=$to,$from; $old,$new=$new,$old; $mode='TOORU'};
    if([IO.Directory]::Exists($to) -or [IO.File]::Exists($tmp) -or [IO.Directory]::Exists($tmp)){
        throw 'Unexpected switch destination.'
    };
    Assert-File $from '@SIX@'; Assert-File $live $old; Assert-File $spare $new;
    $a=@($live,$spare,$tmp,$from); $b=@($tmp,$live,$spare,$to); $i=0;
    Assert-Closed;
    try {
        while($i -lt 4){[IO.File]::Move($a[$i],$b[$i]); $i++};
        Assert-File $to '@SIX@'; Assert-File $live $new; Assert-File $spare $old
    } catch {
        while($i -gt 0){$i--; [IO.File]::Move($b[$i],$a[$i])};
        throw
    };
    [Console]::WriteLine('Active voice bank = '+$mode)
    """
    for key, value in (("@BASE@", overlay), ("@SIX@", alternate6), ("@MAIN@", primary7), ("@ALT@", alternate7)):
        ps = ps.replace(key, value["sha256"])
    return textbytes('@echo off\nsetlocal DisableDelayedExpansion\nset "TRIO_HOME=%~dp0"\n'
                     'powershell.exe -NoProfile -NonInteractive -Command "' + " ".join(ps.split()) + '"\n'
                     'set "status=%errorlevel%"\nif /i not "%~1"=="--quiet" pause\nexit /b %status%\n')


def alternate_active():
    return (base.RELEASE / "game" / VOICE).exists()


def check_installed(expected=None, *, update_key="trioUpdate"):
    """Validate either complete pair. The receipt always describes the default inventory."""
    root = base.RELEASE
    receipt = load(root / BUILD)
    require(update_key in receipt and receipt["entry"] == "game/" + EXE and receipt["playerManual"] == MANUAL,
            f"No installed {update_key} release")
    if expected is not None:
        require(receipt == expected, "Unexpected installed receipt")
    voice, update = receipt["tooruVoice"], receipt[update_key]
    require(record(root / MANUAL)["sha256"] == receipt["manualSha256"]
            and record(root / SWITCH) == voice["switch"], "Guide or voice switch changed")
    outer = {"game", MANUAL, BUILD, SWITCH, PATCH}
    files = base.inventory(root / "game")
    if VOICE in files:
        require(files.pop(VOICE) == voice["alternate"] and files[PATCH] == update["alternate"],
                "Incorrect active alternate voice pair")
        files[PATCH] = record(root / PATCH)
    else:
        outer.add(VOICE)
        require(record(root / VOICE) == voice["alternate"] and record(root / PATCH) == update["alternate"],
                "Incorrect parked alternate voice pair")
    require({p.name for p in root.iterdir()} == outer, "Unexpected installation files")
    require(files == receipt["gameFiles"] and len(files) == receipt["fileCount"]
            and sum(v["size"] for v in files.values()) == receipt["bytes"], "Installed game inventory differs")
    return receipt


def prepare(build, guide, evidence, cases):
    return prepare_pair(build, guide, evidence, cases, builds=BUILDS, inspect_pair=inspect, backups=BACKUP,
                        schema=SCHEMA, stage="trio", label="三机验收记录")


def prepare_pair(build, guide, evidence, cases, *, builds, inspect_pair, backups, schema, stage, label):
    build, guide, evidence = bounded(build, builds), bounded(guide), bounded(evidence)
    require(guide.suffix.lower() == ".md" and evidence.suffix.lower() == ".json"
            and not guide.is_relative_to(base.RELEASE) and not evidence.is_relative_to(base.RELEASE)
            and isinstance(load(evidence), (dict, list)) and load(evidence), "Expected guide and nonempty JSON evidence")
    previous, src, members, alt_voice = inspect_pair(build)
    files = previous["gameFiles"].copy()
    files[EXE], files[PATCH] = record(src["exe"]), record(src["pac"])
    alt6 = previous["tooruVoice"]["alternate"]
    alt7 = record(src["alternateVoicePac"])
    primary, facts = check_cases(cases, files, alt6, alt7)
    manual = base.render_guide(guide, evidence)
    # Only relabel the automatically appended link, leaving the previous Tooru evidence intact.
    target = Path(os.path.relpath(evidence, base.RELEASE)).as_posix()
    link = textbytes(f"[相馬透验收记录](<{target}>)\n")
    if manual.endswith(link):
        manual = manual[:-len(link)] + textbytes(f"[{label}](<{target}>)\n")
    switch = switch_script(files[DELTA], alt6, files[PATCH], alt7)
    release = dict(previous)
    release.update(sourceBuild=build.parent.name, testedCase=primary, gameplayTestedCase=primary,
                   gameplayTestedCases=list(facts), gameFiles=files, fileCount=len(files),
                   bytes=sum(item["size"] for item in files.values()), manualSha256=info(manual)["sha256"])
    if "fullPipelineEquivalent" in release:
        release["tooruBaseEquivalent"] = release.pop("fullPipelineEquivalent")
    release["tooruVoice"] = dict(previous["tooruVoice"], switch=info(switch))
    release[stage + "Update"] = dict(file=PATCH, members=members, alternate=alt7, alternateVoiceSha256=alt_voice,
                                     receipt=rel(build), receiptSha256=record(build)["sha256"],
                                     previousInstallationBuild=previous["sourceBuild"])
    release[stage + "Acceptance"] = dict(evidence=rel(evidence), sha256=record(evidence)["sha256"], cases=facts)
    inputs = dict(build=rel(build), guide=rel(guide), guideSha256=record(guide)["sha256"], evidence=rel(evidence),
                  cases=cases, alternate=alternate_active(), before={k: record(base.RELEASE / k) for k in backups})
    return dict(schema=schema, inputs=inputs, release=release), src, manual, switch


def generate(build, guide, evidence, cases):
    data, _, _, _ = prepare(build, guide, evidence, cases)
    return save_candidate(data, WORK)


def save_candidate(data, work):
    directory = bounded(work / data["release"]["sourceBuild"], work)
    directory.mkdir(parents=True, exist_ok=True)
    require(not (directory / "rollback").exists(), "Do not replace an installed candidate")
    path = bounded(directory / "candidate.json", work)
    base.atomic_put(path, jsonbytes(data))
    return path


def read_candidate(path, *, work=None, schema=SCHEMA):
    work = WORK if work is None else work
    path = bounded(path, work)
    require(path.name == "candidate.json" and path.parent.parent == work, "Unexpected candidate location")
    data = load(path)
    require(data["schema"] == schema and data["release"]["sourceBuild"] == path.parent.name,
            "Unrecognized delivery candidate")
    return data


def verify_candidate(path):
    candidate = read_candidate(path)
    args = candidate["inputs"]
    result = prepare(*(ROOT / args[k] for k in ("build", "guide", "evidence")), args["cases"])
    require(result[0] == candidate, "Build, evidence or installed files changed after preparation")
    return result


def install(path):
    base.game_closed()
    path = bounded(path, WORK)
    data, src, manual, switch = verify_candidate(path)
    install_verified(path, data, src, manual, switch, {k: Path(k).name for k in BACKUP}, check_installed)


def install_verified(path, data, src, manual, switch, backups, verify):
    inputs, receipt = data["inputs"], data["release"]
    active, spare = ("alternateVoicePac", "pac") if inputs["alternate"] else ("pac", "alternateVoicePac")
    updates = {"game/" + EXE: src["exe"].read_bytes(), "game/" + PATCH: src[active].read_bytes(),
               PATCH: src[spare].read_bytes(), SWITCH: switch, MANUAL: manual, BUILD: jsonbytes(receipt)}
    pair = receipt.get("secondUpdate", receipt.get("trioUpdate"))
    expected = {"exe": receipt["gameFiles"][EXE], "pac": receipt["gameFiles"][PATCH],
                "alternateVoicePac": pair["alternate"]}
    for key, name in (("exe", "game/" + EXE), (active, "game/" + PATCH), (spare, PATCH)):
        require(info(updates[name]) == expected[key], f"Source changed while reading {key}")
    backup = bounded(path.parent / "rollback", path.parent)
    backup.mkdir(exist_ok=True)
    changes = []
    for name, after in updates.items():
        target = bounded(base.RELEASE / name, base.RELEASE)
        before = read_current(target)
        if name in backups:
            require(before is not None and info(before) == inputs["before"][name], f"Changed installation {name}")
            saved = bounded(backup / backups[name], backup)
            saved.parent.mkdir(exist_ok=True)
            write_once(saved, before)
        else:
            require(before is None, f"Existing file {name}")
        changes.append((target, before, after))
    seal = record(path)["sha256"]
    require(seal == sha256(jsonbytes(data)).hexdigest(), "Candidate changed before installation")
    write_once(bounded(backup / "candidate.sha256", backup), seal.encode("ascii"))
    base.game_closed()
    replace_verified(changes, lambda: verify(receipt))


def rollback(path):
    base.game_closed()
    path = bounded(path, WORK)
    data = read_candidate(path)
    restore_verified(path, data, {k: Path(k).name for k in BACKUP}, "trioUpdate", check_installed, base.check_release)


def restore_verified(path, data, backups, update, verify, verify_previous):
    backup = bounded(path.parent / "rollback", path.parent)
    require(bounded(backup / "candidate.sha256", backup).read_text() == record(path)["sha256"],
            "Candidate changed since installation")
    inputs, receipt = data["inputs"], data["release"]
    verify(receipt)
    root = base.RELEASE
    active = alternate_active()
    primary, alternate = receipt["gameFiles"][PATCH], receipt[update]["alternate"]
    expected = {"game/" + EXE: receipt["gameFiles"][EXE], "game/" + PATCH: alternate if active else primary,
                PATCH: primary if active else alternate, SWITCH: receipt["tooruVoice"]["switch"],
                MANUAL: {"sha256": receipt["manualSha256"]}, BUILD: info(jsonbytes(receipt))}
    changes = []
    if active != inputs["alternate"]:
        a, b = root / VOICE, root / "game" / VOICE
        source, target = (b, a) if active else (a, b)
        voice = bounded(source, root).read_bytes()
        require(info(voice) == receipt["tooruVoice"]["alternate"] and read_current(target) is None,
                "Changed Update6 during rollback")
        changes.extend([(target, None, voice), (source, voice, None)])
    for name, wanted in expected.items():
        target = bounded(root / name, root)
        before = target.read_bytes()
        require(info(before)["sha256"] == wanted["sha256"], f"Changed file {name}")
        original = None
        if name in backups:
            original = bounded(backup / backups[name], backup).read_bytes()
            require(info(original) == inputs["before"][name], f"Invalid backup {name}")
        changes.append((target, before, original))
    previous = load(backup / BUILD)
    base.game_closed()

    def restored():
        verify_previous(previous)
        require(alternate_active() == inputs["alternate"], "Previous voice selection was not restored")

    replace_verified(changes, restored)


def arguments(description):
    parser = argparse.ArgumentParser(description=description, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="action", required=True)
    for command in ("inspect", "generate"):
        child = commands.add_parser(command)
        child.add_argument("--build", required=True, type=Path)
    child.add_argument("--guide", required=True, type=Path)
    child.add_argument("--evidence", required=True, type=Path)
    child.add_argument("--case", required=True, action="append", dest="cases")
    verify = commands.add_parser("verify").add_mutually_exclusive_group(required=True)
    verify.add_argument("--candidate", type=Path)
    verify.add_argument("--installed", action="store_true")
    for command in ("install", "rollback"):
        commands.add_parser(command).add_argument("--candidate", type=Path, required=True)
    return parser.parse_args()


def main():
    args = arguments(__doc__)
    if args.action == "inspect":
        previous, _, members, _ = inspect(args.build)
        print(f"Verified Tooru base {previous['sourceBuild']} and both Update7 packages with {len(members)} members")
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

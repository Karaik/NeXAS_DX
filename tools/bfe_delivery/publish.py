"""Verify a complete BFE build against a tested local overlay, then explicitly publish or roll it back."""
import argparse
from hashlib import file_digest, sha256
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
from urllib.parse import unquote, urlsplit

from pac import compare, compare_loose, require

ROOT = Path(__file__).resolve().parents[2]
TARGET = ROOT / "target"
WORK = TARGET / "bfe-tmp/delivery"
BUILDS = TARGET / "bfe-playable-builds"
RUNTIME = TARGET / "bhe-playable-runtime"
RELEASE = TARGET / "bhe-user-playable"
MANUAL = "使用说明.md"
SWITCH = "切换透语音.cmd"
VOICE = "Update6.pac"
DELTA = "Update5.pac"
EXE = "BaldrSky.exe"
BUILD = "build.json"


def bounded(path, root=ROOT):
    path = Path(path).absolute()
    require(path == path.resolve() and path.is_relative_to(root) and not path.is_symlink(),
            f"Redirected or unexpected path {path}")
    return path


def rel(path):
    return bounded(path).relative_to(ROOT).as_posix()


def load(path):
    return json.loads(bounded(path).read_bytes())


def textbytes(text):
    return text.replace("\r\n", "\n").replace("\n", "\r\n").encode("utf-8")


def jsonbytes(obj):
    return textbytes(json.dumps(obj, ensure_ascii=False, indent=2) + "\n")


def info(data):
    return dict(size=len(data), sha256=sha256(data).hexdigest())


def record(path):
    with bounded(path).open("rb") as stream:
        return dict(size=os.fstat(stream.fileno()).st_size, sha256=file_digest(stream, "sha256").hexdigest())


def inventory(game):
    result = {}
    for entry in bounded(game).iterdir():
        require(entry.is_file(), f"Unexpected game directory {entry}")
        result[entry.name] = record(entry)
    return dict(sorted(result.items()))


def check_release(expected=None):
    """The default inventory leaves Update6 beside game. The switch may park it in game."""
    receipt = load(RELEASE / BUILD)
    if expected is not None:
        require(receipt == expected, "Installed build differs from the expected receipt")
    require(receipt["entry"] == "game/BaldrSky.exe" and receipt["playerManual"] == MANUAL,
            "Unrecognized playable entry or manual")
    require(record(RELEASE / MANUAL)["sha256"] == receipt["manualSha256"], "Installed player guide changed")
    outer = {"game", MANUAL, BUILD}
    files = inventory(RELEASE / "game")
    if "tooruVoice" in receipt:
        voice = receipt["tooruVoice"]
        require(record(RELEASE / SWITCH) == voice["switch"], "Voice switch changed")
        outer.add(SWITCH)
        if VOICE in files:
            require(files.pop(VOICE) == voice["alternate"], "Active voice pack changed")
        else:
            outer.add(VOICE)
            require(record(RELEASE / VOICE) == voice["alternate"], "Parked voice pack changed")
    require({p.name for p in RELEASE.iterdir()} == outer, "Unexpected files in the release root")
    require(files == receipt["gameFiles"] and len(files) == receipt["fileCount"]
            and sum(v["size"] for v in files.values()) == receipt["bytes"], "Installed game inventory differs")
    for name in (EXE, "Update3.pac", "Update4.pac"):
        require(name in files, f"Missing installed component {name}")
    return receipt


def trial_folder(trial):
    overlay_root = TARGET / "bfe-overlay-builds"
    if Path(trial).absolute().is_relative_to(overlay_root):
        return bounded(trial, overlay_root)
    return bounded(trial, TARGET / "bfe-tmp")


def build_sources(build, trial):
    build = bounded(build, BUILDS)
    trial = trial_folder(trial)
    run = build.parent
    require(build.name == BUILD and run.parent == BUILDS, "Expected managed BFE run/build.json")
    owner = load(run / ".bhe-playable-owned.json")
    full = load(build)
    require(owner["schema"] == "nexas.bhe-playable-managed/v1" and owner["state"] == "COMPLETE"
            and Path(owner["projectRoot"]) == ROOT and Path(owner["buildsRoot"]) == BUILDS
            and owner["runName"] == run.name and Path(full["buildRoot"]) == run
            and owner["receiptSha256"] == record(build)["sha256"], "Unverified or incomplete full build")
    result = {key: bounded(full[key], run) for key in ("exe", "pac", "alternateVoicePac", "assetRoot")}
    for key, digest in (("exe", "exeSha256"), ("pac", "pacSha256"), ("alternateVoicePac", "alternateVoiceSha256")):
        require(record(result[key])["sha256"] == full[digest], f"Build hash differs for {key}")
    require(record(trial / EXE) == record(result["exe"]), "Trial EXE differs from full build")
    result["overlay"] = bounded(trial / DELTA, trial)
    return result


def compare_sources(build, trial):
    src = build_sources(build, trial)
    total, hashes, changes = compare(RELEASE / "game", src["pac"], src["assetRoot"], src["overlay"],
                                     trial / "assets")
    alternate = src["alternateVoicePac"]
    alt_hashes = compare_loose(alternate, alternate.parent / "voice")
    require("batvoice.grp" in alt_hashes, "Missing alternate BatVoice.grp")
    trial_alt = trial / "alternate" / VOICE
    if trial_alt.exists():
        require(record(trial_alt) == record(alternate), "Trial alternate voice pack differs")
    return src, total, hashes, changes, alt_hashes


def cases_for(names, files, alternate):
    facts = {}
    primary = []
    for name in names:
        require(name and Path(name).name == name and name not in (".", ".."), "Invalid case name")
        case = bounded(RUNTIME / name, RUNTIME)
        manifest = load(case / "manifest.json")
        state = load(case / "state.json")
        manifest_hash = record(case / "manifest.json")["sha256"]
        require(Path(manifest["case"]) == case == Path(state["case"]) and state["status"] == "exited"
                and state["exit_code"] == 0 and state["background_complete"] and not state.get("failure")
                and not state["guard_violations"] and state["external_write_count"] == 0
                and state["manifest_sha256"] == manifest_hash, f"Incomplete or unsafe runtime case {name}")
        actual = manifest["game_files"]
        alt = VOICE in actual
        checked = files.copy()
        if alt:
            checked[VOICE] = alternate
        else:
            primary.append(name)
        for collection in (actual, state["game_files"], state.get("game_files_after", actual)):
            for key, expected in checked.items():
                require(collection.get(key) == expected, f"Runtime bytes differ in {name}/{key}")
            require(set(collection) == set(checked), f"Unexpected runtime file in {name}")
        facts[name] = dict(manifest=rel(case / "manifest.json"), manifestSha256=manifest_hash,
                           stateSha256=record(case / "state.json")["sha256"], alternate=alt, exitCode=0)
    require(primary, "At least one ordinary voice acceptance case is required")
    return primary[0], facts


def render_guide(guide, evidence):
    def rebase(match):
        value = match.group(1).strip("<>")
        parsed = urlsplit(value)
        if parsed.scheme or parsed.netloc or not parsed.path or parsed.path.startswith("/"):
            return match.group(1)
        local = bounded((guide.parent / unquote(parsed.path)).resolve())
        target = Path(os.path.relpath(local, RELEASE)).as_posix()
        if parsed.query:
            target += "?" + parsed.query
        if parsed.fragment:
            target += "#" + parsed.fragment
        return "<" + target + ">" if " " in target else target

    text = guide.read_text(encoding="utf-8-sig")
    require(text.strip(), "Empty player guide")
    text = re.sub(r"(?<=\]\()(<[^>\n]+>|[^\s)]+)", rebase, text)
    evidence_path = Path(os.path.relpath(evidence, RELEASE)).as_posix()
    if evidence_path not in text:
        text = text.rstrip() + "\n\n[相馬透验收记录](<" + evidence_path + ">)\n"
    return textbytes(text)


def switch_script(voice, overlay):
    # Use one same-volume rename and never overwrite an existing Update6.
    script = r"""@echo off
setlocal
set "TOORU_FOLDER=%~dp0"
powershell.exe -NoProfile -NonInteractive -Command "$ErrorActionPreference='Stop'; function Test-Patch($path, $expected) { $stream=[IO.File]::OpenRead($path); $hash=[Security.Cryptography.SHA256]::Create(); try {return [BitConverter]::ToString($hash.ComputeHash($stream)).Replace('-','') -eq $expected} finally {$stream.Dispose(); $hash.Dispose()} }; $root=$env:TOORU_FOLDER; $game=[IO.Path]::Combine($root,'game'); if([Diagnostics.Process]::GetProcessesByName('BaldrSky').Length){throw 'Close BaldrSky before switching.'}; foreach($dir in @($root,$game)){ if([IO.File]::GetAttributes($dir) -band [IO.FileAttributes]::ReparsePoint){throw 'Redirected folder.'} }; if(!(Test-Patch ([IO.Path]::Combine($game,'Update5.pac')) '@OVERLAY@')){throw 'Unexpected Update5.pac.'}; $a=[IO.Path]::Combine($root,'Update6.pac'); $b=[IO.Path]::Combine($game,'Update6.pac'); if([IO.File]::Exists($a) -eq [IO.File]::Exists($b)){throw 'Missing or duplicate Update6.pac.'}; $mode='TOORU2'; if([IO.File]::Exists($b)){$a,$b=$b,$a; $mode='TOORU'}; if(([IO.File]::GetAttributes($a) -band [IO.FileAttributes]::ReparsePoint) -or !(Test-Patch $a '@VOICE@')){throw 'Unexpected voice patch.'}; [IO.File]::Move($a,$b); [Console]::WriteLine('Active voice bank = '+$mode)"
set "status=%errorlevel%"
pause
exit /b %status%
"""
    return textbytes(script.replace("@VOICE@", voice["sha256"]).replace("@OVERLAY@", overlay["sha256"]))


def prepare(build, trial, guide, evidence, cases):
    build = bounded(build, BUILDS)
    trial = trial_folder(trial)
    guide, evidence = bounded(guide), bounded(evidence)
    require(guide.suffix.lower() == ".md" and isinstance(load(evidence), (dict, list)) and load(evidence),
            "Expected a guide and nonempty JSON evidence")
    previous = check_release()
    require("tooruVoice" not in previous and DELTA not in previous["gameFiles"] and VOICE not in previous["gameFiles"],
            "Expected the original pre-Tooru installation")
    src, count, hashes, changes, alt_hashes = compare_sources(build, trial)
    overlay = record(src["overlay"])
    alternate = record(src["alternateVoicePac"])
    files = previous["gameFiles"].copy()
    files[EXE] = record(src["exe"])
    files[DELTA] = overlay
    tested, facts = cases_for(cases, files, alternate)
    manual = render_guide(guide, evidence)
    switch = switch_script(alternate, overlay)
    release = dict(previous)
    release.update(sourceBuild=build.parent.name, testedCase=tested, gameplayTestedCase=tested,
                   gameplayTestedCases=list(facts), gameFiles=files, fileCount=len(files),
                   bytes=sum(item["size"] for item in files.values()), manualSha256=info(manual)["sha256"])
    release["incrementalUpdate"] = dict(file=DELTA, sha256=overlay["sha256"], bytes=overlay["size"], members=hashes,
                                        previousInstallationBuild=previous["sourceBuild"],
                                        previousOverlaySha256=files["Update4.pac"]["sha256"],
                                        changedEffectiveMembersFromPreviousInstallation=changes)
    release["fullPipelineEquivalent"] = dict(entry="TestBfeByBheRunner#testRunBfeByBhe", receipt=rel(build),
                                             receiptSha256=record(build)["sha256"],
                                             fullPacSha256=record(src["pac"])["sha256"],
                                             fullPacBytes=src["pac"].stat().st_size, exeSha256=files[EXE]["sha256"],
                                             resourceFiles=count, effectiveResourceDifferences=0,
                                             fullLooseAssetDifferences=0, overlayMembers=sorted(hashes))
    release["tooruAcceptance"] = dict(evidence=rel(evidence), sha256=record(evidence)["sha256"], cases=facts)
    release["tooruVoice"] = dict(alternate=alternate, members=alt_hashes, switch=info(switch),
                                 switchFile=SWITCH, alternateFile=VOICE, defaultBank="TOORU.DAT")
    inputs = dict(build=rel(build), trial=rel(trial), guide=rel(guide), evidence=rel(evidence), cases=cases,
                  guideSha256=record(guide)["sha256"], previousReceipt=record(RELEASE / BUILD),
                  previousManual=record(RELEASE / MANUAL), previousExe=previous["gameFiles"][EXE])
    candidate = dict(schema="nexas.bfe-delivery/v1", inputs=inputs, release=release)
    return candidate, src, manual, switch


def atomic_put(path, data):
    temporary = None
    try:
        with tempfile.NamedTemporaryFile(dir=path.parent, prefix=".bfe-", delete=False) as stream:
            temporary = Path(stream.name)
            stream.write(data)
            stream.flush()
            os.fsync(stream.fileno())
        os.replace(temporary, path)
    finally:
        if temporary is not None:
            temporary.unlink(missing_ok=True)


def write_once(path, data):
    if path.exists():
        require(path.read_bytes() == data, f"Existing backup differs {path}")
    else:
        with path.open("xb") as stream:
            stream.write(data)
            stream.flush()
            os.fsync(stream.fileno())


def generate(build, trial, guide, evidence, cases):
    result, _, _, _ = prepare(build, trial, guide, evidence, cases)
    folder = bounded(WORK / result["release"]["sourceBuild"], WORK)
    folder.mkdir(parents=True, exist_ok=True)
    candidate = bounded(folder / "candidate.json", WORK)
    require(not (folder / "rollback").exists(), "Do not replace an installed candidate")
    atomic_put(candidate, jsonbytes(result))
    return candidate


def read_candidate(path):
    path = bounded(path, WORK)
    require(path.name == "candidate.json" and path.parent.parent == WORK, "Unexpected candidate location")
    result = load(path)
    require(result["schema"] == "nexas.bfe-delivery/v1" and result["release"]["sourceBuild"] == path.parent.name,
            "Unrecognized candidate")
    return result


def verify_candidate(candidate):
    expected = read_candidate(candidate)
    inputs = expected["inputs"]
    actual, sources, manual, switch = prepare(*(ROOT / inputs[k] for k in ("build", "trial", "guide", "evidence")),
                                             inputs["cases"])
    require(actual == expected, "Source or receipt changed since candidate generation")
    return actual, sources, manual, switch


def read_current(path):
    bounded(path)
    return path.read_bytes() if path.exists() else None


def replace_one(path, before, after):
    require(read_current(path) == before, f"Destination changed {path}")
    if after is None:
        path.unlink()
    elif before is None:
        # Atomic create without replacing an unknown file that appeared during preparation.
        with tempfile.NamedTemporaryFile(dir=path.parent, prefix=".bfe-", delete=False) as stream:
            staged = Path(stream.name)
            try:
                stream.write(after)
                stream.flush()
                os.fsync(stream.fileno())
            except BaseException:
                stream.close()
                staged.unlink(missing_ok=True)
                raise
        try:
            os.link(staged, path)
        finally:
            staged.unlink(missing_ok=True)
    else:
        atomic_put(path, after)


def replace_verified(files, verify):
    changed = []
    try:
        for path, before, after in files:
            if before != after:
                replace_one(path, before, after)
                changed.append((path, after, before))
        verify()
    except BaseException as error:
        failures = []
        for reverse in reversed(changed):
            try:
                replace_one(*reverse)
            except Exception as restore:
                failures.append(str(restore))
        if failures:
            raise RuntimeError(f"Some files need manual recovery {failures}") from error
        raise


def game_closed():
    result = subprocess.run(["tasklist.exe", "/FI", "IMAGENAME eq BaldrSky.exe", "/FO", "CSV", "/NH"],
                            capture_output=True, check=True, timeout=30)
    require(b"baldrsky.exe" not in result.stdout.lower(), "Close BaldrSky before changing the installation")


def install(candidate):
    game_closed()
    prepared, src, manual, switch = verify_candidate(candidate)
    inputs, receipt = prepared["inputs"], prepared["release"]
    backup = bounded(candidate.parent / "rollback", WORK)
    backup.mkdir(exist_ok=True)
    replacements = []
    for name, old, new in (
            ("game/" + EXE, inputs["previousExe"], src["exe"].read_bytes()),
            ("game/" + DELTA, None, src["overlay"].read_bytes()),
            (VOICE, None, src["alternateVoicePac"].read_bytes()),
            (SWITCH, None, switch),
            (MANUAL, inputs["previousManual"], manual),
            (BUILD, inputs["previousReceipt"], jsonbytes(receipt))):
        target = bounded(RELEASE / name, RELEASE)
        before = read_current(target)
        if old is None:
            require(before is None, f"Unexpected existing file {target}")
        else:
            require(before is not None and info(before) == old, f"Changed installation {target}")
            write_once(bounded(backup / target.name, WORK), before)
        replacements.append((target, before, new))
    write_once(bounded(backup / "candidate.sha256", WORK), record(candidate)["sha256"].encode("ascii"))
    game_closed()
    replace_verified(replacements, lambda: check_release(receipt))


def refresh_switch(candidate):
    """Replace only the verified switch and its receipt fields, retaining the original rollback."""
    game_closed()
    prepared = read_candidate(candidate)
    receipt = prepared["release"]
    check_release(receipt)
    seal = bounded(candidate.parent / "rollback/candidate.sha256", WORK)
    previous = candidate.read_bytes()
    require(seal.read_bytes() == sha256(previous).hexdigest().encode("ascii"), "Candidate changed")
    old_receipt = jsonbytes(receipt)
    old_switch = bounded(RELEASE / SWITCH, RELEASE).read_bytes()
    require(info(old_switch) == receipt["tooruVoice"]["switch"], "Switch changed")
    new_switch = switch_script(receipt["tooruVoice"]["alternate"], receipt["gameFiles"][DELTA])
    receipt["tooruVoice"]["switch"] = info(new_switch)
    updated = jsonbytes(prepared)
    game_closed()
    replace_verified([
        (RELEASE / SWITCH, old_switch, new_switch),
        (RELEASE / BUILD, old_receipt, jsonbytes(receipt)),
        (candidate, previous, updated),
        (seal, sha256(previous).hexdigest().encode("ascii"), sha256(updated).hexdigest().encode("ascii")),
    ], lambda: check_release(receipt))


def rollback(candidate):
    game_closed()
    prepared = read_candidate(candidate)
    receipt, inputs = prepared["release"], prepared["inputs"]
    backup = bounded(candidate.parent / "rollback", WORK)
    require(bounded(backup / "candidate.sha256", WORK).read_text() == record(candidate)["sha256"],
            "Candidate changed since installation")
    check_release(receipt)
    voice = VOICE if (RELEASE / VOICE).exists() else "game/" + VOICE
    restore = []
    for name, expected, old in (
            ("game/" + EXE, receipt["gameFiles"][EXE], inputs["previousExe"]),
            ("game/" + DELTA, receipt["gameFiles"][DELTA], None),
            (voice, receipt["tooruVoice"]["alternate"], None),
            (SWITCH, receipt["tooruVoice"]["switch"], None),
            (MANUAL, {"sha256": receipt["manualSha256"]}, inputs["previousManual"]),
            (BUILD, info(jsonbytes(receipt)), inputs["previousReceipt"])):
        path = bounded(RELEASE / name, RELEASE)
        current = path.read_bytes()
        require(info(current)["sha256"] == expected["sha256"], f"Changed file {path}")
        original = None
        if old:
            original = bounded(backup / path.name, WORK).read_bytes()
            require(info(original) == old, f"Invalid backup for {path.name}")
        restore.append((path, current, original))
    game_closed()
    replace_verified(restore, lambda: check_release(json.loads(restore[-1][2])))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="action", required=True)
    for action in ("compare", "generate"):
        child = sub.add_parser(action)
        child.add_argument("--build", required=True, type=Path)
        child.add_argument("--trial", required=True, type=Path)
    child.add_argument("--guide", required=True, type=Path)
    child.add_argument("--evidence", required=True, type=Path)
    child.add_argument("--case", required=True, action="append", dest="cases")
    verify = sub.add_parser("verify").add_mutually_exclusive_group(required=True)
    verify.add_argument("--candidate", type=Path)
    verify.add_argument("--installed", action="store_true")
    for action in ("install", "rollback", "refresh-switch"):
        sub.add_parser(action).add_argument("--candidate", required=True, type=Path)
    args = parser.parse_args()
    if args.action == "compare":
        check_release()
        _, total, hashes, changes, alt = compare_sources(args.build, args.trial)
        print(f"Verified {total} effective resources, {len(hashes)} delta members, "
              f"{len(changes)} changes, {len(alt)} alternate members")
    elif args.action == "generate":
        print(generate(args.build, args.trial, args.guide, args.evidence, args.cases))
    elif args.action == "verify":
        if args.installed:
            receipt = check_release()
            require("tooruAcceptance" in receipt, "No BFE delivery installed")
            print("Verified installed release", receipt["sourceBuild"])
        else:
            verify_candidate(args.candidate)
            print("Verified candidate", args.candidate)
    elif args.action == "install":
        install(args.candidate)
        print("Installed and verified", RELEASE)
    elif args.action == "refresh-switch":
        refresh_switch(args.candidate)
        print("Updated and verified", RELEASE / SWITCH)
    elif args.action == "rollback":
        rollback(args.candidate)
        print("Restored and verified", RELEASE)


if __name__ == "__main__":
    main()

"""Verify and install the incremental three-player release on an existing Tooru installation.

Run from the repository root with Python 3.11 or later. Close the game before install or rollback.

  python -B tools/bfe_delivery/trio.py inspect --build target/bfe-trio-builds/<run>/build.json
  python -B tools/bfe_delivery/trio.py generate --build <build.json> --guide <guide.md> --evidence <evidence.json> --case <case-name>
  python -B tools/bfe_delivery/trio.py verify --candidate target/bfe-trio-tmp/delivery/<run>/candidate.json
  python -B tools/bfe_delivery/trio.py install --candidate <candidate.json>
  python -B tools/bfe_delivery/trio.py verify --installed
  python -B tools/bfe_delivery/trio.py rollback --candidate <candidate.json>

Repeat --case to validate additional runs on the same files. Keep candidate.json and
its rollback directory until the single cumulative patch has been accepted.
"""
import argparse
from hashlib import sha256
import os
from pathlib import Path

import publish as base
from pac import compare_loose, require
from publish import (BUILD, DELTA, EXE, MANUAL, ROOT, TARGET, VOICE, bounded, info, jsonbytes,
                     load, read_current, record, rel, replace_verified, textbytes, write_once)


BUILDS = TARGET / "bfe-trio-builds"
WORK = TARGET / "bfe-trio-tmp/delivery"
PATCH = "Update7.pac"
SCHEMA = "nexas.bfe-trio-delivery/v2"
BACKUP = ("game/" + EXE, MANUAL, BUILD)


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
    src = {k: bounded(data[k], run) for k in ("exe", "pac", "assetRoot")}
    require(src["exe"].name == EXE and src["pac"].name in (PATCH, "05ModBfe.pac")
            and "alternateVoicePac" not in data, "Expected a single cumulative package and BaldrSky.exe")
    for key, digest in (("exe", "exeSha256"), ("pac", "pacSha256")):
        require(record(src[key])["sha256"] == data[digest], f"Build hash differs for {key}")
    return src


def inspect(build):
    previous = base.check_release()
    files = previous["gameFiles"]
    require("tooruVoice" in previous and DELTA in files and VOICE not in files and PATCH not in files
            and "trioUpdate" not in previous, "Expected original Tooru installation")
    require(previous["tooruVoice"].get("defaultBank") == "TOORU.DAT"
            and previous["incrementalUpdate"]["sha256"] == files[DELTA]["sha256"], "Unrecognized Tooru release")
    src = build_sources(build)
    members = inspect_archive(src, {"batvoice.grp", "genha.mek", "yagisawa.mek", "bachelor.mek"})
    return previous, src, members


def inspect_archive(src, required):
    members = compare_loose(src["pac"], src["assetRoot"])
    require(required <= members.keys(), "Incomplete Update7 package")
    return members


def check_installed(expected=None, *, update_key="trioUpdate"):
    receipt = base.check_release(expected)
    require(update_key in receipt and receipt[update_key]["file"] == PATCH
            and receipt["tooruVoice"].get("defaultBank") == "TOORU.DAT"
            and PATCH in receipt["gameFiles"], f"No installed {update_key} release")
    return receipt


def prepare(build, guide, evidence, cases):
    return prepare_stage(build, guide, evidence, cases, builds=BUILDS, inspect_stage=inspect, backups=BACKUP,
                        schema=SCHEMA, stage="trio", label="三机验收记录")


def prepare_stage(build, guide, evidence, cases, *, builds, inspect_stage, backups, schema, stage, label):
    build, guide, evidence = bounded(build, builds), bounded(guide), bounded(evidence)
    require(guide.suffix.lower() == ".md" and evidence.suffix.lower() == ".json"
            and not guide.is_relative_to(base.RELEASE) and not evidence.is_relative_to(base.RELEASE)
            and isinstance(load(evidence), (dict, list)) and load(evidence), "Expected guide and nonempty JSON evidence")
    previous, src, members = inspect_stage(build)
    files = previous["gameFiles"].copy()
    files[EXE], files[PATCH] = record(src["exe"]), record(src["pac"])
    primary, facts = base.cases_for(cases, files)
    manual = base.render_guide(guide, evidence)
    # Only relabel the automatically appended link, leaving the previous Tooru evidence intact.
    target = Path(os.path.relpath(evidence, base.RELEASE)).as_posix()
    link = textbytes(f"[相馬透验收记录](<{target}>)\n")
    if manual.endswith(link):
        manual = manual[:-len(link)] + textbytes(f"[{label}](<{target}>)\n")
    release = dict(previous)
    release.update(sourceBuild=build.parent.name, testedCase=primary, gameplayTestedCase=primary,
                   gameplayTestedCases=list(facts), gameFiles=files, fileCount=len(files),
                   bytes=sum(item["size"] for item in files.values()), manualSha256=info(manual)["sha256"])
    if "fullPipelineEquivalent" in release:
        release["tooruBaseEquivalent"] = release.pop("fullPipelineEquivalent")
    release[stage + "Update"] = dict(file=PATCH, members=members,
                                     receipt=rel(build), receiptSha256=record(build)["sha256"],
                                     previousInstallationBuild=previous["sourceBuild"])
    release[stage + "Acceptance"] = dict(evidence=rel(evidence), sha256=record(evidence)["sha256"], cases=facts)
    inputs = dict(build=rel(build), guide=rel(guide), guideSha256=record(guide)["sha256"], evidence=rel(evidence),
                  cases=cases, before={k: record(base.RELEASE / k) for k in backups})
    return dict(schema=schema, inputs=inputs, release=release), src, manual


def generate(build, guide, evidence, cases):
    data, _, _ = prepare(build, guide, evidence, cases)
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
    data, src, manual = verify_candidate(path)
    install_verified(path, data, src, manual, {k: Path(k).name for k in BACKUP}, check_installed)


def install_verified(path, data, src, manual, backups, verify):
    inputs, receipt = data["inputs"], data["release"]
    updates = {"game/" + EXE: src["exe"].read_bytes(), "game/" + PATCH: src["pac"].read_bytes(),
               MANUAL: manual, BUILD: jsonbytes(receipt)}
    for key in (EXE, PATCH):
        require(info(updates["game/" + key]) == receipt["gameFiles"][key], f"Source changed while reading {key}")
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
    restore_verified(path, data, {k: Path(k).name for k in BACKUP}, check_installed, base.check_release)


def restore_verified(path, data, backups, verify, verify_previous):
    backup = bounded(path.parent / "rollback", path.parent)
    require(bounded(backup / "candidate.sha256", backup).read_text() == record(path)["sha256"],
            "Candidate changed since installation")
    inputs, receipt = data["inputs"], data["release"]
    verify(receipt)
    root = base.RELEASE
    expected = {"game/" + EXE: receipt["gameFiles"][EXE], "game/" + PATCH: receipt["gameFiles"][PATCH],
                MANUAL: {"sha256": receipt["manualSha256"]}, BUILD: info(jsonbytes(receipt))}
    changes = []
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

    replace_verified(changes, lambda: verify_previous(previous))


def arguments(description, *, allow_local_hell=False):
    parser = argparse.ArgumentParser(description=description, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="action", required=True)
    for command in ("inspect", "generate"):
        child = commands.add_parser(command)
        child.add_argument("--build", required=True, type=Path)
    child.add_argument("--guide", required=True, type=Path)
    child.add_argument("--evidence", required=True, type=Path)
    if allow_local_hell:
        choice = child.add_mutually_exclusive_group(required=True)
        choice.add_argument("--case", action="append", dest="cases")
        choice.add_argument("--no-runtime", action="store_true", help="Local stage or Kou/Sou weapon refresh. Supply the exact project or weapon review as --evidence.")
    else:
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
        previous, _, members = inspect(args.build)
        print(f"Verified Tooru base {previous['sourceBuild']} and the Update7 package with {len(members)} members")
    elif args.action == "generate":
        print(generate(args.build, args.guide, args.evidence, args.cases))
    elif args.action == "verify" and args.installed:
        receipt = check_installed()
        print("Verified", receipt["sourceBuild"], "TOORU")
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

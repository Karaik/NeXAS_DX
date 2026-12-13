"""Upgrade the installed first trio to the cumulative Quwon, Ayane and Tukina release.

  python -B tools/bfe_delivery/second.py inspect --build target/bfe-second-builds/<run>/build.json
  python -B tools/bfe_delivery/second.py generate --build <build.json> --guide <guide.md> --evidence <evidence.json> --case <normal> --case <alternate>
  python -B tools/bfe_delivery/second.py verify --candidate target/bfe-second-tmp/delivery/<run>/candidate.json
  python -B tools/bfe_delivery/second.py install --candidate <candidate.json>
  python -B tools/bfe_delivery/second.py verify --installed
  python -B tools/bfe_delivery/second.py rollback --candidate <candidate.json>

Each bank needs an exited, isolated case with exactly the bytes to be installed.
Keep candidate.json and the adjacent rollback directory. Close the game before
installing, switching voices or rolling back. Update3 through Update6 stay intact.
"""
from contextlib import ExitStack
from hashlib import sha256

import publish as base
import trio
from pac import Archive, require
from publish import DELTA, EXE, ROOT, SWITCH, TARGET, VOICE, bounded, load
from trio import PATCH, alternate_active


BUILDS = TARGET / "bfe-second-builds"
WORK = TARGET / "bfe-second-tmp/delivery"
SCHEMA = "nexas.bfe-second-delivery/v1"
TRIO_EXE = "727a65a9c8694b36e2d5004b2bfc2ca8210f35cc296b34af44c3ccafb47e8ac5"
SECOND_EXE = "4f5832e6bd5b950c60538130cdf410c513b879fa5b77464a982bb1ffd27e1e3f"
# The live and parked archives have the same basename. Keep their original relative paths.
BACKUPS = {name: name for name in (*trio.BACKUP, "game/" + PATCH, PATCH)}
REQUIRED = {"batvoice.grp", "genha.mek", "yagisawa.mek", "bachelor.mek",
            "quwon.mek", "ayane.mek", "tukina.mek"}


def verify_pair(receipt, update):
    """Check both physical archives against the receipt in either switch position."""
    root = base.RELEASE
    active = alternate_active()
    for parked, path in ((False, root / "game" / PATCH), (True, root / PATCH)):
        expected = update["members"].copy()
        if active != parked:
            expected["batvoice.grp"] = update["alternateVoiceSha256"]
        with ExitStack() as stack:
            archive = Archive(bounded(path, root), stack)
            require(archive.members.keys() == expected.keys(), f"Installed member set differs in {path}")
            for key, digest in expected.items():
                require(sha256(archive.read(key)).hexdigest() == digest, f"Installed member differs {path}/{key}")
    require(update["file"] == PATCH and receipt["tooruVoice"]["alternateFile"] == VOICE
            and receipt["tooruVoice"]["switchFile"] == SWITCH
            and receipt["incrementalUpdate"]["sha256"] == receipt["gameFiles"][DELTA]["sha256"]
            and VOICE not in receipt["gameFiles"] and {"Update3.pac", "Update4.pac"} <= receipt["gameFiles"].keys(),
            "Unrecognized installed overlay chain")


def inspect(build):
    previous = trio.check_installed()
    old = previous["trioUpdate"]
    require("secondUpdate" not in previous and previous["gameFiles"][EXE]["sha256"] == TRIO_EXE,
            "Expected the first trio installation")
    verify_pair(previous, old)
    src = trio.build_sources(build, builds=BUILDS)
    data = load(build)
    require(data["packageKind"] == "second" and data["sourceExeSha256"] == TRIO_EXE
            and data["exeSha256"] == SECOND_EXE, "Unexpected second build or source executable")
    members, alt_voice = trio.inspect_archives(src, REQUIRED | old["members"].keys())
    return previous, src, members, alt_voice


def check_installed(expected=None):
    receipt = trio.check_installed(expected, update_key="secondUpdate")
    update = receipt["secondUpdate"]
    require(receipt["gameFiles"][EXE]["sha256"] == SECOND_EXE
            and REQUIRED <= update["members"].keys()
            and receipt["trioBaseUpdate"]["members"].keys() <= update["members"].keys()
            and {case["alternate"] for case in receipt["secondAcceptance"]["cases"].values()} == {False, True},
            "Incomplete second installation")
    verify_pair(receipt, update)
    return receipt


def prepare(build, guide, evidence, cases):
    data, src, manual, switch = trio.prepare_pair(
        build, guide, evidence, cases, builds=BUILDS, inspect_pair=inspect, backups=BACKUPS,
        schema=SCHEMA, stage="second", label="第二批三机验收记录")
    release = data["release"]
    facts = release["secondAcceptance"]["cases"]
    require(any(case["alternate"] for case in facts.values()), "An alternate-voice runtime case is required")
    release["trioBaseUpdate"] = release.pop("trioUpdate")
    return data, src, manual, switch


def generate(build, guide, evidence, cases):
    data, _, _, _ = prepare(build, guide, evidence, cases)
    return trio.save_candidate(data, WORK)


def read_candidate(path):
    return trio.read_candidate(path, work=WORK, schema=SCHEMA)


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
    trio.install_verified(path, data, src, manual, switch, BACKUPS, check_installed)


def rollback(path):
    base.game_closed()
    path = bounded(path, WORK)
    data = read_candidate(path)
    trio.restore_verified(path, data, BACKUPS, "secondUpdate", check_installed, trio.check_installed)


def main():
    args = trio.arguments(__doc__)
    if args.action == "inspect":
        previous, _, members, _ = inspect(args.build)
        print(f"Verified trio base {previous['sourceBuild']} and both cumulative Update7 packages with {len(members)} members")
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

"""Temporary named installation. The parent test owns all patches and cleanup."""
from contextlib import redirect_stdout
from io import StringIO
from unittest.mock import patch
import sys
import unittest

import mod_zip
import named
import publish as base
import second
import trio

from .archives import archive, RESERVE, voice_table
from .trio_install import TrioInstall


class NamedInstall:
    def __init__(self, owner: unittest.TestCase):
        owner.enterContext(patch.object(trio, "TARGET", base.TARGET / "bfe-second-tmp/named-delivery-tests"))
        first = self.first = TrioInstall(owner)
        self.root, self.release, self.game = first.root, first.release, first.game
        self.inventory = first.inventory
        owner.enterContext(patch.object(mod_zip, "OUTPUT", self.root / "BHE_BFE_Mod.zip"))
        # Use the actual first-stage installer, including its rollback.
        self.old_config = {"system.dat": b"prefix\0" + named.OLD_NAMES + b"suffix\0", "Other.dat": b"other"}
        self.new_config = {**self.old_config, "system.dat": b"prefix\0" + named.NEW_NAMES + b"suffix\0"}
        (self.game / named.CONFIG).write_bytes(archive(self.old_config))
        (self.game / "Update.pac").write_bytes(b"synthetic Update.pac")
        # Use the tracked 1.08 data, but a synthetic PAC directory. Only the
        # outer container hash differs from the original release.
        self.v108 = (base.ROOT / "src/main/resources/game/bsdx/dat/System.dat").read_bytes()
        self.system = self.v108.replace(named.OLD_NAMES, named.NEW_NAMES)
        self.official = self.game / "Update2.pac"
        self.official.write_bytes(archive({"system.dat": self.v108}))
        owner.enterContext(patch.object(named, "UPDATE2_SHA256", base.record(self.official)["sha256"]))
        files = base.inventory(self.game)
        first.previous.update(gameFiles=files, fileCount=len(files), bytes=sum(f["size"] for f in files.values()))
        (self.release / base.BUILD).write_bytes(base.jsonbytes(first.previous))
        first.seal_build()
        self.tooru = self.inventory()
        self.trio_candidate = first.generate()
        trio.install(self.trio_candidate)
        self.previous = trio.check_installed()
        owner.enterContext(patch.object(second, "TRIO_EXE", base.record(first.exe)["sha256"]))
        owner.enterContext(patch.multiple(named, WORK=self.root / "delivery-eight", BUILDS=self.root / "builds-eight",
                                         NAMED=self.root / "named"))
        named.NAMED.mkdir()
        self.config = named.NAMED / named.CONFIG
        self.config.write_bytes(archive(self.new_config))
        for old, new in named.RENAMES.items():
            path = self.game
            (named.NAMED / new).write_bytes((path / old).read_bytes())
        self.guide, self.proof = self.root / "eight.md", self.root / "eight.json"
        self.guide.write_bytes(base.textbytes("# 八机试玩\n"))
        self.proof.write_bytes(base.jsonbytes(dict(cases=["normal8", "repeat8"])))
        self.fixture("run_eight")

    def fixture(self, run, primary=b"eight primary", extra=None):
        self.run = named.BUILDS / run
        self.build = self.run / base.BUILD
        self.assets = self.run / "eight/assets"
        self.assets.mkdir(parents=True)
        self.main = self.assets.parent / named.PATCH
        self.exe = self.assets.parent / base.EXE
        self.exe.write_bytes(b"eight exe")
        self.members = {**self.first.members, "system.dat": self.system, "BatVoice.grp": voice_table(primary), "Quwon.mek": b"quwon",
                        "Ayane.mek": b"ayane", "Tukina.mek": b"tukina", "Leviathan.mek": b"reika",
                        "Leviathan2.mek": b"renn", "Leviathan2.waz": b"same action table" * 50}
        self.members.update({"Tooru" + v + ".ogg": b"sound" for v in RESERVE})
        self.members.update(extra or {})
        for name, blob in self.members.items():
            (self.assets / name).write_bytes(blob)
        self.main.write_bytes(archive(self.members))
        self.seal()
        self.cases()

    def seal(self, **fields):
        data = dict(buildRoot=str(self.run), assetRoot=str(self.assets), exe=str(self.exe), pac=str(self.main),
                    packageKind="eight", sourceExeSha256=second.SECOND_EXE,
                    exeSha256=base.record(self.exe)["sha256"], pacSha256=base.record(self.main)["sha256"])
        data.update(fields)
        self.build.write_bytes(base.jsonbytes(data))
        owner = dict(schema="nexas.bhe-playable-managed/v1", state="COMPLETE", projectRoot=str(base.ROOT),
                     buildsRoot=str(named.BUILDS), runName=self.run.name, receiptSha256=base.record(self.build)["sha256"])
        (self.run / ".bhe-playable-owned.json").write_bytes(base.jsonbytes(owner))

    def cases(self):
        for name, package in (("normal8", self.main), ("repeat8", self.main)):
            case = base.RUNTIME / name
            case.mkdir(exist_ok=True)
            files = {f.name: base.record(f) for f in named.NAMED.iterdir()}
            for f in named.ORIGINAL:
                files[f] = base.record(self.game / f)
            files[base.EXE], files[named.PATCH] = base.record(self.exe), base.record(package)
            manifest = dict(case=str(case), game_files=files)
            (case / "manifest.json").write_bytes(base.jsonbytes(manifest))
            state = dict(**manifest, status="exited", exit_code=0, background_complete=True, guard_violations=[],
                         external_write_count=0, game_files_after=files, failure=None,
                         manifest_sha256=base.record(case / "manifest.json")["sha256"])
            (case / "state.json").write_bytes(base.jsonbytes(state))

    def generate(self):
        return named.generate(self.build, self.guide, self.proof, ["normal8", "repeat8"])

    def cli(self, *args):
        with patch.object(sys, "argv", ["named.py", *map(str, args)]), redirect_stdout(StringIO()) as out:
            named.main()
        return out.getvalue().strip()

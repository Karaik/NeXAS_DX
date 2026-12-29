"""Temporary trio installation. The parent test owns all patches and cleanup."""
from pathlib import Path
from unittest.mock import patch
import tempfile
import unittest

import publish as base
import trio

from .archives import archive


class TrioInstall:
    def __init__(self, owner: unittest.TestCase):
        scratch = trio.TARGET / "bfe-trio-tmp/delivery-tests"
        scratch.mkdir(parents=True, exist_ok=True)
        temp = tempfile.TemporaryDirectory(dir=scratch)
        owner.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.release = self.root / "模拟 试玩"
        self.game = self.release / "game"
        self.game.mkdir(parents=True)
        owner.enterContext(patch.multiple(base, RELEASE=self.release, RUNTIME=self.root / "cases",
                                          game_closed=lambda: None))
        owner.enterContext(patch.multiple(trio, WORK=self.root / "delivery", BUILDS=self.root / "builds"))
        for file in ("Update3.pac", "Update4.pac", "Update5.pac", "BaldrSky.exe"):
            (self.game / file).write_bytes(b"old-" + file.encode())
        (self.release / base.MANUAL).write_bytes(b"old manual")
        files = base.inventory(self.game)
        self.previous = dict(sourceBuild="old", entry="game/BaldrSky.exe", playerManual=base.MANUAL,
                             manualSha256=base.record(self.release / base.MANUAL)["sha256"], gameFiles=files,
                             fileCount=len(files), bytes=sum(f["size"] for f in files.values()),
                             incrementalUpdate=dict(sha256=files[base.DELTA]["sha256"]),
                             tooruVoice=dict(defaultBank="TOORU.DAT", group=41, clips=24))
        (self.release / base.BUILD).write_bytes(base.jsonbytes(self.previous))
        self.guide, self.proof = self.root / "guide.md", self.root / "proof.json"
        self.guide.write_bytes(base.textbytes("# 三机试玩\n"))
        self.proof.write_bytes(base.jsonbytes(dict(cases=["normal", "other"])))
        self.run = trio.BUILDS / "run_test"
        self.build = self.run / base.BUILD
        self.assets = self.run / "assets"
        self.assets.mkdir(parents=True)
        self.exe = self.run / base.EXE
        self.exe.write_bytes(b"new exe")
        self.primary = self.run / trio.PATCH
        self.members = {"BatVoice.grp": b"main", "Genha.mek": b"g" * 256, "Yagisawa.mek": b"y", "Bachelor.mek": b"b"}
        for file, value in self.members.items():
            (self.assets / file).write_bytes(value)
        self.primary.write_bytes(archive(self.members))
        self.seal_build()

    def seal_build(self):
        data = dict(buildRoot=str(self.run), assetRoot=str(self.assets), exe=str(self.exe), pac=str(self.primary),
                    exeSha256=base.record(self.exe)["sha256"],
                    pacSha256=base.record(self.primary)["sha256"])
        self.build.write_bytes(base.jsonbytes(data))
        marker = dict(schema="nexas.bhe-playable-managed/v1", state="COMPLETE", projectRoot=str(trio.ROOT),
                      buildsRoot=str(trio.BUILDS), runName=self.run.name, receiptSha256=base.record(self.build)["sha256"])
        (self.run / ".bhe-playable-owned.json").write_bytes(base.jsonbytes(marker))
        for name, package in (("normal", self.primary), ("other", self.primary)):
            case = base.RUNTIME / name
            case.mkdir(parents=True, exist_ok=True)
            files = self.previous["gameFiles"].copy()
            files[base.EXE] = base.record(self.exe)
            files[trio.PATCH] = base.record(package)
            manifest = dict(case=str(case), game_files=files)
            (case / "manifest.json").write_bytes(base.jsonbytes(manifest))
            state = dict(**manifest, status="exited", background_complete=True, exit_code=0, guard_violations=[],
                         external_write_count=0, game_files_after=files, failure=None,
                         manifest_sha256=base.record(case / "manifest.json")["sha256"])
            (case / "state.json").write_bytes(base.jsonbytes(state))

    def generate(self):
        return trio.generate(self.build, self.guide, self.proof, ["normal", "other"])

    def inventory(self):
        return {p.relative_to(self.release): p.read_bytes() for p in self.release.rglob("*") if p.is_file()}

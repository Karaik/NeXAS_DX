"""Verify the single-patch upgrade against private PAC fixtures."""
from pathlib import Path
import struct
import tempfile
import unittest
from unittest.mock import patch
import zlib

import pac
import publish as base
import trio


def archive(files):
    """Make a mode-4 PAC with a balanced eight-bit Huffman tree for the directory."""
    data = bytearray(struct.pack("<4sII", b"PAC\0", len(files), 4))
    directory = bytearray()
    for name, blob in files.items():
        packed = zlib.compress(blob)
        if len(packed) >= len(blob):
            packed = blob
        directory.extend(pac.ENTRY.pack(name.encode("cp932"), len(data), len(blob), len(packed)))
        data.extend(packed)

    def tree(value, depth):
        if depth == 8:
            return f"0{value:08b}"
        return "1" + tree(value * 2, depth + 1) + tree(value * 2 + 1, depth + 1)

    bits = tree(0, 0) + "".join(f"{n:08b}" for n in directory)
    bits += "0" * (-len(bits) % 8)
    encoded = bytes(255 ^ int(bits[i:i + 8], 2) for i in range(0, len(bits), 8))
    return bytes(data) + encoded + struct.pack("<I", len(encoded))


class TrioDeliveryTest(unittest.TestCase):
    def setUp(self):
        scratch = trio.TARGET / "bfe-trio-tmp/delivery-tests"
        scratch.mkdir(parents=True, exist_ok=True)
        temp = tempfile.TemporaryDirectory(dir=scratch)
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.release = self.root / "模拟 试玩"
        self.game = self.release / "game"
        self.game.mkdir(parents=True)
        self.enterContext(patch.multiple(base, RELEASE=self.release, RUNTIME=self.root / "cases",
                                          game_closed=lambda: None))
        self.enterContext(patch.multiple(trio, WORK=self.root / "delivery", BUILDS=self.root / "builds"))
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

    def test_roundtrip(self):
        before = self.inventory()
        candidate = self.generate()
        trio.verify_candidate(candidate)
        self.assertEqual(before, self.inventory())
        trio.install(candidate)
        after = trio.check_installed()
        self.assertEqual(self.primary.read_bytes(), (self.game / trio.PATCH).read_bytes())
        self.assertEqual({"game", base.MANUAL, base.BUILD}, {p.name for p in self.release.iterdir()})
        self.assertIn("三机验收记录", (self.release / base.MANUAL).read_text(encoding="utf-8"))
        self.assertEqual(4, len(after["trioUpdate"]["members"]))
        for file in ("Update3.pac", "Update4.pac", "Update5.pac"):
            self.assertEqual(before[Path("game", file)], (self.game / file).read_bytes())
        trio.rollback(candidate)
        self.assertEqual(before, self.inventory())
        self.assertEqual(self.previous, base.check_release())

    def test_refuses_parked_or_enabled_voice_archives(self):
        for location in (self.game, self.release):
            path = location / base.VOICE
            path.write_bytes(b"old variant")
            with self.assertRaises(ValueError):
                self.generate()
            path.unlink()

    def test_rejects_nonmatching_action_data(self):
        (self.assets / "Genha.mek").write_bytes(b"wrong")
        with self.assertRaisesRegex(ValueError, "Loose bytes differ"):
            trio.inspect(self.build)

    def test_evidence_and_runtime_hashes_required(self):
        with self.assertRaisesRegex(ValueError, "At least one"):
            trio.generate(self.build, self.guide, self.proof, [])
        candidate = self.generate()
        self.proof.write_bytes(b'{"changed":true}')
        with self.assertRaisesRegex(ValueError, "changed"):
            trio.verify_candidate(candidate)
        path = base.RUNTIME / "other/state.json"
        state = base.load(path)
        state["game_files_after"][trio.PATCH] = base.info(b"different")
        path.write_bytes(base.jsonbytes(state))
        with self.assertRaisesRegex(ValueError, "Runtime bytes"):
            self.generate()

    def test_no_overwrites_on_conflicts(self):
        candidate = self.generate()
        (self.game / trio.PATCH).write_bytes(b"unrelated file")
        before = self.inventory()
        with self.assertRaises(ValueError):
            trio.install(candidate)
        self.assertEqual(before, self.inventory())

    def test_reject_unsafe_case_and_tampered_build(self):
        case = base.RUNTIME / "normal" / "state.json"
        state = base.load(case)
        state["external_write_count"] = 1
        case.write_bytes(base.jsonbytes(state))
        with self.assertRaisesRegex(ValueError, "unsafe"):
            self.generate()
        self.seal_build()
        self.exe.write_bytes(b"unexpected exe")
        with self.assertRaisesRegex(ValueError, "Build hash"):
            self.generate()
        self.seal_build()
        marker = self.run / ".bhe-playable-owned.json"
        marker.write_bytes(base.jsonbytes(dict(base.load(marker), state="FAILED")))
        with self.assertRaisesRegex(ValueError, "incomplete"):
            self.generate()

    def test_reject_backup_candidate_mismatch(self):
        candidate = self.generate()
        trio.install(candidate)
        installed = self.inventory()
        data = base.load(candidate)
        data["inputs"]["cases"] = []
        candidate.write_bytes(base.jsonbytes(data))
        with self.assertRaisesRegex(ValueError, "Candidate changed"):
            trio.rollback(candidate)
        self.assertEqual(installed, self.inventory())

    def test_failure_after_writes_recovers_entire_prior_installation(self):
        before = self.inventory()
        candidate = self.generate()
        with patch.object(trio, "check_installed", side_effect=ValueError("injected")):
            with self.assertRaisesRegex(ValueError, "injected"):
                trio.install(candidate)
        self.assertEqual(before, self.inventory())
        trio.install(candidate)
        installed = self.inventory()
        with patch.object(base, "check_release", side_effect=ValueError("injected")):
            with self.assertRaisesRegex(ValueError, "injected"):
                trio.rollback(candidate)
        self.assertEqual(installed, self.inventory())
        (candidate.parent / "rollback" / base.MANUAL).write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "Invalid backup"):
            trio.rollback(candidate)
        self.assertEqual(installed, self.inventory())


if __name__ == "__main__":
    unittest.main()

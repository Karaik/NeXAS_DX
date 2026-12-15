"""Exercise the local Hell delivery on small, private PACs and an isolated six-file export."""
from contextlib import redirect_stdout
from io import StringIO
from pathlib import Path
import struct
import sys
import tempfile
import unittest
from unittest.mock import patch

import hell
import mod_zip
import named
import publish as base
from test_named import RESERVE, voice_table
from test_trio import archive
import verify_assembly
from voice_groups import read_groups


def mek(name, extended):
    old_table = b"DEFAULT\0DEFAULT\0" + struct.pack("<I", 0)

    def event(kind):
        common = struct.pack("<H6Ih26ih2i2h", kind, 20, 0, 0, 0, 0, 0,
                             kind, 8, 0, 500, 0, 100, *([0] * 21), 1, 0, 0, 0, 0)
        return common + bytes(48 if kind == 1 else 4)

    suffix = "地獄\0HELL_EX\0".encode("cp932") + struct.pack("<I", 2) + event(1) + event(2)
    ai = struct.pack("<I", 1 + extended) + old_table + (suffix if extended else b"")
    head = struct.pack("<6I", 24, 28, 32, 36, 36 + len(ai), 40 + len(ai))
    return head + b"bodypair" + struct.pack("<I", 1) + ai + b"vocal" + name.encode("ascii")


def stage_data(stages, append):
    def row(title="", level=1, mapId=2, description="", **_):
        return (title.encode("cp932") + b"\0" + struct.pack("<21i", level, mapId, *([0] * 19))
                + description.encode("cp932") + b"\0")

    names = [f"HellEX{s['slot']:03}" for s in stages]
    scripts = {name + ".bin": struct.pack("<4I", 0, 1, 27, 1000) + b"code" for name in names}
    rows = [row(**s) for s in stages]
    if append:
        rows = [row()] * 100 + rows
        names = ["Original"] * 100 + names
    else:
        rows += [row()] * 80
        names += ["Original"] * 80
    scripts["HellConfig.dat"] = struct.pack("<24I", 23, 1, *([2] * 21), 1) + b"".join(rows)
    scripts["Hell.bin"] = (struct.pack("<5I", 0, 1, 27, 0, len(names) + 3) + b"\0" * 3
                           + b"".join(name.encode("ascii") + b"\0" for name in names))
    return scripts


class HellDeliveryTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory(dir=base.TARGET)
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.enterContext(patch.multiple(base, RELEASE=self.root / "installed", RUNTIME=self.root / "runtime",
                                          game_closed=lambda: None))
        self.enterContext(patch.multiple(named, HELL=self.root / "builds", WORK=self.root / "delivery"))
        self.enterContext(patch.object(mod_zip, "OUTPUT", self.root / "six.zip"))
        self.game = base.RELEASE / "game"
        self.game.mkdir(parents=True)
        official = (base.ROOT / "src/main/resources/game/bsdx/dat/System.dat").read_bytes()
        (self.game / base.EXE).write_bytes(b"fixture")
        (self.game / named.CONFIG).write_bytes(archive({"system.dat": b"\0" + named.NEW_NAMES}))
        (self.game / "Update.pac").write_bytes(b"official")
        update = self.game / "Update2.pac"
        update.write_bytes(archive({"system.dat": official}))
        self.enterContext(patch.object(named, "UPDATE2_SHA256", base.record(update)["sha256"]))
        self.base_packs = []
        self.foundation = {}
        for name in named.RENAMES.values():
            path = self.game / name
            entries = {name + ".dat": name.encode()}
            if name == "03ModBfe.pac":
                entries.update({n + ".ogg": b"active" for n in read_groups(voice_table())[41][1]})
            self.foundation.update(entries)
            path.write_bytes(archive(entries))
            self.base_packs.append(path)
        self.original = {"system.dat": named.renamed_system(official), "BatVoice.grp": voice_table(),
                         "asset.ogg": b"unchanged"}
        self.original.update({"Tooru" + n + ".ogg": b"reserve" for n in RESERVE})
        self.original.update({key.capitalize(): mek(key, False) for key in hell.MEKS})
        self.old = self.root / "previous.pac"
        self.old.write_bytes(archive(self.original))
        live = self.game / named.PATCH
        live.write_bytes(self.old.read_bytes())
        manual = base.RELEASE / base.MANUAL
        manual.write_bytes(b"old guide")
        files = base.inventory(self.game)
        receipt = dict(entry="game/" + base.EXE, playerManual=base.MANUAL, gameFiles=files, sourceBuild="old",
                       manualSha256=base.record(manual)["sha256"], fileCount=len(files),
                       bytes=sum(v["size"] for v in files.values()), incrementalUpdate=dict(file="03ModBfe.pac"),
                       eightAcceptance=dict(cases={"baseline": {}}), tooruVoice=named.check_tooru(live),
                       eightUpdate=dict(file=named.PATCH, members={
                           k.casefold(): base.info(v)["sha256"] for k, v in self.original.items()}))
        (base.RELEASE / base.BUILD).write_bytes(base.jsonbytes(receipt))
        self.inputs = self.root / "compiled"
        self.assets = self.inputs / "assets"
        self.assets.mkdir(parents=True)
        self.pac = self.inputs / named.PATCH
        self.project = self.inputs / "project.json"
        self.stages = [dict(slot=i, title=f"関門{i}", level=101, mapId=i, description=f"迎撃{i}") for i in range(1, 21)]
        self.project.write_bytes(base.jsonbytes({"stages": self.stages}))
        self.guide = self.root / "guide.md"
        self.guide.write_text("# Guide", encoding="utf-8")
        self.proof = self.root / "evidence.json"
        self.proof.write_bytes(base.jsonbytes({"case": "test"}))
        self.write()

    def write(self, *, append=True, changes=None, extra=None):
        data = {k: mek(k, True) for k in hell.MEKS}
        data.update(stage_data(self.stages, append))
        data.update(changes or {})
        members = dict(self.original)
        names = {key.casefold(): key for key in members}
        for name, blob in data.items():
            (self.assets / name).write_bytes(blob)
            members[names.get(name, name)] = blob
        members.update(extra or {})
        self.pac.write_bytes(archive(members))

    def prepare(self):
        return hell.prepare(self.assets, self.pac, self.project)

    def case(self, *, valid=True):
        folder = base.RUNTIME / "test"
        folder.mkdir(parents=True, exist_ok=True)
        files = base.inventory(self.game)
        if valid:
            files[named.PATCH] = base.record(self.pac)
        manifest = dict(case=str(folder), game_files=files)
        (folder / "manifest.json").write_bytes(base.jsonbytes(manifest))
        state = dict(**manifest, status="exited", exit_code=0, background_complete=True, guard_violations=[],
                     external_write_count=0, game_files_after=files, failure=None,
                     manifest_sha256=base.record(folder / "manifest.json")["sha256"])
        (folder / "state.json").write_bytes(base.jsonbytes(state))

    def test_native_rows_and_repeated_prepare(self):
        for append in (True, False):
            self.write(append=append)
            build = self.prepare()
            argv = ["hell.py", "prepare", "--assets", self.assets, "--pac", self.pac, "--project", self.project]
            with patch.object(sys, "argv", list(map(str, argv))), redirect_stdout(StringIO()) as output:
                hell.main()
            self.assertEqual(Path(output.getvalue().strip()), build)
            self.assertEqual({build}, set(build.parent.iterdir()))
            previous, src, members = named.inspect(build)
            self.assertEqual(self.pac, src["pac"])
            self.assertEqual(len(previous["eightUpdate"]["members"]) + 22, len(members))
            self.assertEqual(100 if append else 0, base.load(build)["hellUpdate"]["menuOffset"])
        changed = [dict(s, title="Wrong") for s in self.stages]
        self.project.write_bytes(base.jsonbytes({"stages": changed}))
        with self.assertRaises(ValueError):
            named.inspect(build)

    def test_unrelated_member_or_loose_change_rejected(self):
        for change in ({"asset.ogg": b"changed"}, {"extra.dat": b"extra"}, {"Hell.bin": b"changed"}):
            self.write(extra=change)
            with self.assertRaises(ValueError):
                self.prepare()
        self.write()
        build = self.prepare()
        (self.assets / "HellEX006.bin").write_bytes(b"different")
        with self.assertRaises(ValueError):
            named.inspect(build)
        self.write()
        (self.assets / "unrelated.dat").write_bytes(b"extra")
        with self.assertRaises(ValueError):
            self.prepare()

    def test_damaged_dispatch_and_script_rejected_even_when_assets_match(self):
        stages = stage_data(self.stages, True)
        for changes in ({"Hell.bin": stages["Hell.bin"].replace(b"HellEX002", b"HellEX003")},
                        {"HellEX002.bin": b"short"}, {"HellConfig.dat": stages["HellConfig.dat"][:-1]}):
            self.write(changes=changes)
            with self.assertRaises(ValueError):
                self.prepare()

    def test_rejects_receipt_mismatch_after_stage_inputs_are_gone(self):
        _, src, _ = named.inspect(self.prepare())
        update = src["hellUpdate"]
        wrong_rows = dict(update, menuOffset=0)
        broken = dict(update, members=update["members"] | {"hell.bin": "changed"})
        unowned = dict(update, members=update["members"] | {"extra.dat": "changed"})
        for value in (wrong_rows, broken, unowned):
            with self.assertRaises(ValueError):
                verify_assembly.compare_layers([self.pac], [self.old], hell_update=value)

    def test_matched_pac_and_assets_still_cannot_change_existing_mek(self):
        source = mek("sou.mek", True)
        for before, after in ((b"body", b"Body"), (b"pair", b"Pair"), (b"DEFAULT", b"CHANGE!"),
                              (b"HELL_EX", b"INVALID"), (b"vocal", b"Vocal")):
            self.write(changes={"sou.mek": source.replace(before, after)})
            with self.assertRaises(ValueError):
                self.prepare()

    def verify_pipeline(self):
        # The rebuilt Java layers intentionally have no stage files. Build all four linked
        # receipts, so verify() runs its usual source, voice and installed ZIP checks.
        self.enterContext(patch.object(base, "TARGET", self.root))
        self.enterContext(patch.object(named, "BUILDS", self.root / "bfe-eight-builds"))
        prior = None
        for kind, field in (("playable", None), ("trio", "tooruBuild"),
                            ("second", "trioBuild"), ("eight", "secondBuild")):
            builds = self.root / f"bfe-{kind}-builds"
            run = builds / ("run_" + kind)
            run.mkdir(parents=True)
            package = run / named.PATCH
            package.write_bytes(archive(self.foundation) if field is None else self.old.read_bytes())
            exe = run / base.EXE
            exe.write_bytes((self.game / base.EXE).read_bytes())
            data = dict(buildRoot=str(run), packageKind="full" if field is None else kind, exe=str(exe),
                        exeSha256=base.record(exe)["sha256"], pac=str(package), pacSha256=base.record(package)["sha256"],
                        assetRoot=str(run / "assets"))
            if field:
                data.update(sourceExe=prior["exe"], sourceExeSha256=prior["exeSha256"], **{field: prior["buildRoot"]})
            path = run / base.BUILD
            path.write_bytes(base.jsonbytes(data))
            owner = dict(schema="nexas.bhe-playable-managed/v1", state="COMPLETE", projectRoot=str(base.ROOT),
                         buildsRoot=str(builds), runName=run.name, receiptSha256=base.record(path)["sha256"])
            (run / ".bhe-playable-owned.json").write_bytes(base.jsonbytes(owner))
            prior = data
        (named.BUILDS / "latest.json").write_bytes(base.jsonbytes(prior))
        with patch.object(named.second, "SECOND_EXE", prior["sourceExeSha256"]), redirect_stdout(StringIO()) as out:
            verify_assembly.verify()
        self.assertIn("Verified the installed six-file export", out.getvalue())
        self.assertIn("Hell overlay", out.getvalue())

    def test_install_export_assembly_and_rollback_after_source_cleanup(self):
        # Only the temporary fixture is installed or exported. The real game is never opened.
        prior = named.check_installed()
        zip_before = mod_zip.export().read_bytes()
        build = self.prepare()
        self.case(valid=False)
        with self.assertRaisesRegex(ValueError, "Runtime bytes"):
            named.generate(build, self.guide, self.proof, ["test"])
        self.case()
        candidate = named.generate(build, self.guide, self.proof, ["test"])
        named.verify_candidate(candidate)
        named.install(candidate)
        mod_zip.export(replace_verified=True)
        for path in (build, self.project, self.pac, *self.assets.iterdir()):
            path.unlink()
        current = named.check_installed()
        incomplete = dict(current)
        incomplete.pop("hellUpdate")
        (base.RELEASE / base.BUILD).write_bytes(base.jsonbytes(incomplete))
        with self.assertRaises(ValueError):
            named.check_installed()
        (base.RELEASE / base.BUILD).write_bytes(base.jsonbytes(current))
        mod_zip.export(check=True)
        installed = [*self.base_packs, self.game / named.PATCH]
        fresh = [*self.base_packs, self.old]
        with self.assertRaises(ValueError):
            verify_assembly.compare_layers(installed, fresh)
        size = verify_assembly.compare_layers(installed, fresh, hell_update=current["hellUpdate"])
        self.assertEqual(len(self.original) + len(self.foundation) + 22, size)
        self.verify_pipeline()
        for change in ({"asset.ogg": b"changed"}, {"Sou.mek": b"changed"}):
            self.old.write_bytes(archive(self.original | change))
            with self.assertRaises(ValueError):
                verify_assembly.compare_layers(installed, fresh, hell_update=current["hellUpdate"])
        named.rollback(candidate)
        mod_zip.restore(candidate)
        self.assertEqual(prior, named.check_installed())
        self.assertEqual(zip_before, mod_zip.OUTPUT.read_bytes())

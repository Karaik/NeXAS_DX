"""Exercise the local Hell delivery on small, private PACs and an isolated six-file export."""
from contextlib import ExitStack, redirect_stdout
from io import StringIO
from pathlib import Path
import struct
import sys
import tempfile
import unittest
from unittest.mock import patch

import bhe_init
import hell
from campaign.maps import radar_hashes
import mod_zip
import named
import publish as base
from pac import Archive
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


def map_group(lanes=1, *, native=1, value=17, fill=(), sprite=11):
    def group(resource, count, se_value, padding):
        # Each active map has an object record and a sprite, SE and voice lane bank.
        row = struct.pack("<I", 1) + b"Name\0Code\0" + resource + b"\0"
        row += struct.pack("<6i", 1, 1, 4, 3, 2, 1)
        row += struct.pack("<3i", 1, 1, sprite)
        row += struct.pack("<3i", count, 1, se_value)
        for _ in range(count - 1):
            row += struct.pack(f"<I{len(padding)}i", len(padding), *padding)
        return row + struct.pack("<3i", 1, 1, 42)

    return (struct.pack("<II", 4, 0) + group(b"native", native, 9, ())
            + group(b"bhe_area", lanes, value, fill) + group(b"BHE_already_full", 4, 7, ()))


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
                         "asset.ogg": b"unchanged", "MapGroup.grp": map_group(),
                         "SeGroup.grp": struct.pack("<5I", 4, 0, 0, 0, 0)}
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

    def write(self, *, append=True, changes=None, extra=None, stages_only=False):
        data = {k: mek(k, True) for k in hell.MEKS}
        data.update(stage_data(self.stages, append))
        data.update(changes or {})
        members = dict(self.original)
        names = {key.casefold(): key for key in members}
        for name, blob in data.items():
            if not stages_only or name.casefold() not in hell.MEKS:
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

    def test_story_variants_must_never_be_used_as_menu_names(self):
        assets = {k.lower(): v for k, v in stage_data(self.stages, True).items()}
        menu = bytearray(assets["hellconfig.dat"])
        assets["hellconfig.dat"] = menu
        first_enemy = menu.index(0, 96) + 9
        for hidden in (10, -20, 23, 49, 127):
            with self.subTest(hidden=hidden):
                struct.pack_into("<i", menu, first_enemy, hidden)
                with self.assertRaisesRegex(ValueError, "Unavailable preview unit in Hell row 1$"):
                    hell.menu_offset(assets)
        struct.pack_into("<8i", menu, first_enemy, 9, -19, 22, 48, 0, 126, -999, -999)
        self.assertEqual(100, hell.menu_offset(assets))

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

    def install_fixture(self):
        previous_zip = base.record(mod_zip.OUTPUT)
        build = self.prepare()
        self.case()
        candidate = named.generate(build, self.guide, self.proof, ["test"])
        self.assertEqual(previous_zip, named.verify_candidate(candidate)[0]["inputs"]["previousZip"])
        named.install(candidate)
        mod_zip.export(replace_verified=True)
        mod_zip.export(check=True)
        return candidate

    def test_repeated_stage_refresh_preserves_first_meks_and_rollback_chain(self):
        mod_zip.export()
        self.install_fixture()
        original = named.check_installed()
        history = []
        for number, compact in enumerate((True, False), start=1):
            previous = named.check_installed()
            before = base.record(mod_zip.OUTPUT)
            self.assets = self.inputs / f"refresh-{number}"
            self.assets.mkdir()
            self.stages[0].update(mapId=number + 30, title=f"再戦{number}")
            self.project.write_bytes(base.jsonbytes({"stages": self.stages}))
            code = stage_data(self.stages, True)["HellEX001.bin"] + bytes([number])
            self.write(changes={"HellEX001.bin": code}, stages_only=compact)
            self.assertEqual(22 if compact else 42, len(list(self.assets.iterdir())))
            candidate = self.install_fixture()
            current = named.check_installed()
            history.append((candidate, previous, before))
            self.assertEqual(current["hellUpdate"]["originalMeks"], original["hellUpdate"]["originalMeks"])
            self.assertEqual(current["eightUpdate"]["previousInstallationBuild"], previous["sourceBuild"])
            self.assertEqual(current["gameFiles"][named.CONFIG], original["gameFiles"][named.CONFIG])
            old = previous["eightUpdate"]["members"]
            new = current["eightUpdate"]["members"]
            self.assertEqual(old.keys(), new.keys())
            self.assertEqual({key for key in old if old[key] != new[key]}, {"hellconfig.dat", "hellex001.bin"})
        self.verify_pipeline()
        for candidate, previous, before in reversed(history):
            named.rollback(candidate)
            mod_zip.restore(candidate)
            self.assertEqual(previous, named.check_installed())
            self.assertEqual(before, base.record(mod_zip.OUTPUT))

    def test_stage_refresh_rejects_mek_drift_partial_inputs_and_unrelated_changes(self):
        full = self.assets
        self.assets = self.inputs / "stages-only"
        self.assets.mkdir()
        self.write(stages_only=True)
        with self.assertRaises(ValueError):
            self.prepare()  # A first installation still needs every AI patch.
        compact = self.assets
        self.assets = full
        mod_zip.export()
        self.install_fixture()
        before = named.check_installed()
        altered = mek("sou.mek", True).replace(struct.pack("<I", 500), struct.pack("<I", 501), 1)
        for folder in (compact, full):
            self.assets = folder
            self.write(changes={"sou.mek": altered}, stages_only=folder == compact)
            with self.assertRaisesRegex(ValueError, "sou.mek"):
                self.prepare()
        self.write()
        (self.assets / "sou.mek").write_bytes(altered)
        with self.assertRaisesRegex(ValueError, "sou.mek"):
            self.prepare()
        self.assets = compact
        for changes in ({"asset.ogg": b"changed"}, {"extra.dat": b"extra"}):
            self.write(stages_only=True, extra=changes)
            with self.assertRaises(ValueError):
                self.prepare()
        self.write(stages_only=True)
        (compact / "sou.mek").write_bytes(mek("sou.mek", True))
        with self.assertRaises(ValueError):
            self.prepare()
        self.assertEqual(before, named.check_installed())

    def arena_fixture(self):
        # One usable arena, one with an occupied bank, and one with a missing foreground.
        def entry(name, busy):
            result = struct.pack("<I", 1) + b"Name\0Code\0" + name + b"\0"
            return (result + struct.pack("<4I", 1, 0, 1, busy) + bytes(4 * busy)
                    + struct.pack("<6I", 4, 0, 0, 0, 0, 0))

        self.original["MapGroup.grp"] = (struct.pack("<I", 375) + bytes(4 * 372)
                                         + entry(b"bhe_area", 0) + entry(b"bhe_busy", 1) + entry(b"bhe_bad", 0))
        scroll = "../../00：オブジェクト素材/20：スクロール背景/".encode("cp932")
        image = b"bhe_bg.png"
        source = (b"MAPDATA VER-0.90\0" + struct.pack("<II", 1, 1) + bytes(10 + 6 * 4)
                  + (b"\0" + bytes(20)) * 4 + scroll + image + b"\0" + bytes(20)
                  + (b"\0" + bytes(20)) * 3 + bytes(9 * 4) + b"fg.png\0bhe_sprite.spm\0")
        sprite = (b"SPM VER-2.00\0" + struct.pack("<II", 1, 1) + bytes(36) + struct.pack("<I", 1)
                  + bytes(28 + 56) + struct.pack("<I", 1) + b"Native.PNG\0" + bytes(8))
        bank = {"bhe_area.map": source, "fg.png": b"foreground", "bhe_bg.png": b"scroll",
                "bhe_sprite.spm": sprite, "bhe_busy.map": source.replace(b"bhe_sprite", b"bhe_busy"),
                "bhe_busy.spm": sprite.replace(b"Native.PNG", b"Private.PNG"),
                "bhe_bad.map": source.replace(b"fg.png", b"missing.png")}
        self.base_packs[0].write_bytes(archive(bank))
        (self.game / named.PATCH).write_bytes(archive(self.original))
        receipt = base.load(base.RELEASE / base.BUILD)
        receipt["gameFiles"] = files = base.inventory(self.game)
        receipt["bytes"] = sum(v["size"] for v in files.values())
        receipt["eightUpdate"]["members"]["mapgroup.grp"] = base.info(self.original["MapGroup.grp"])["sha256"]
        (base.RELEASE / base.BUILD).write_bytes(base.jsonbytes(receipt))
        self.write()
        mod_zip.export()
        self.install_fixture()
        self.assets = self.inputs / "compact-arena"
        self.assets.mkdir()
        self.media = self.root / "BHE"
        self.media.mkdir()
        image = b"\x89PNG\r\n\x1a\nsample"
        (self.media / "NATIVE.png").write_bytes(image)
        (self.media / "private.png").write_bytes(image)
        return {"bhe_area.map": source.replace(scroll, b""), "native.png": image}

    def test_arena_png_rejects_nested_compression_and_local_overlay_keeps_png_raw(self):
        extras = self.arena_fixture()
        data = extras["native.png"] + bytes(1024)
        (self.media / "NATIVE.png").write_bytes(data)
        self.write(stages_only=True, extra=extras | {"native.png": data})
        with self.assertRaisesRegex(ValueError, "uncompressed"):
            hell.prepare(self.assets, self.pac, self.project, bhe_resources=self.media)
        overlay = self.inputs / "local.pac"
        # Editing an image in a subsequent run must not reintroduce a compressed PNG.
        replacement = data + b"edited"
        bhe_init.overlay(self.pac, overlay, {"native.png": ("NATIVE.PNG", replacement)})
        with ExitStack() as stack:
            patch_file = Archive(overlay, stack)
            self.assertEqual(patch_file.read("native.png"), replacement)
            self.assertEqual(patch_file.members["native.png"][2:], (len(replacement), len(replacement)))

    def test_combat_radar_requires_its_own_spm_and_both_uncompressed_images(self):
        # The menu BMP and the main map do not satisfy the R_/S_ lookups.
        source = base.ROOT / "src/main/resources/game/bhe/spm/r_mapb06_kouya01.spm"
        resource = "bhe_mapb06_kouya01"
        sprite = source.read_bytes().replace(b"mapB06_Kouya01", b"bhe_mapB06_Kouya01")

        def image(width, height):
            return b"\x89PNG\r\n\x1a\n\0\0\0\rIHDR" + struct.pack(">II", width, height)

        files = {f"r_{resource}.spm": sprite, f"r_{resource}.png": image(48, 79),
                 f"s_{resource}.png": image(44, 75)}
        path = self.root / "radar.pac"

        def check(entries):
            path.write_bytes(archive(entries))
            with ExitStack() as stack:
                return radar_hashes(Archive(path, stack), resource)

        self.assertEqual(files.keys(), check(files).keys())
        for name in files:
            with self.assertRaises(ValueError):
                check({k: v for k, v in files.items() if k != name})
        for bad in [image(48, 79), image(44, 75) + bytes(200)]:
            with self.assertRaises(ValueError):
                check({**files, f"s_{resource}.png": bad})

    def test_exact_native_arena_images_and_only_scroll_slot_changes(self):
        extras = self.arena_fixture()
        before = named.check_installed()
        for bad in ({"native.png": extras["native.png"]},
                    {"bhe_area.map": extras["bhe_area.map"]},
                    extras | {"private.png": extras["native.png"]},
                    extras | {"native.png": extras["native.png"] + b"change"},
                    extras | {"bhe_area.map": extras["bhe_area.map"].replace(b"fg.png", b"wrong.png")}):
            self.write(stages_only=True, extra=bad)
            with self.assertRaises(ValueError):
                hell.prepare(self.assets, self.pac, self.project, bhe_resources=self.media)
        self.write(stages_only=True, extra=extras)
        with self.assertRaises(ValueError):
            self.prepare()
        build = hell.prepare(self.assets, self.pac, self.project, bhe_resources=self.media)
        _, _, members = named.inspect(build)
        self.assertEqual(members.keys() - before["eightUpdate"]["members"].keys(), extras.keys())
        self.case()
        candidate = named.generate(build, self.guide, self.proof, ["test"])
        (self.media / "NATIVE.png").write_bytes(b"wrong")
        with self.assertRaises(ValueError):
            named.verify_candidate(candidate)
        (self.media / "NATIVE.png").write_bytes(extras["native.png"])
        named.install(candidate)
        mod_zip.export(replace_verified=True)
        (self.media / "NATIVE.png").unlink()
        current = named.check_installed()
        self.assertEqual([372], current["hellUpdate"]["arenaMedia"]["maps"])
        self.assertEqual({"bhe_area.map": [4]}, current["hellUpdate"]["arenaMedia"]["scrollSlots"])
        self.assertEqual(members, current["eightUpdate"]["members"])
        self.assertEqual(members, named.inspect(self.prepare())[2])
        named.rollback(candidate)
        mod_zip.restore(candidate)
        self.assertEqual(before, named.check_installed())

    def test_se_lane_count_uses_last_mounted_bank_when_absent_from_05(self):
        for count, path in enumerate(self.base_packs, start=1):
            path.write_bytes(archive({"SeGroup.grp": struct.pack("<I", count) + bytes(count * 4)}))
        self.pac.write_bytes(archive({"MapGroup.grp": map_group()}))
        with ExitStack() as stack:
            mounted = Archive(self.pac, stack)
            self.assertEqual(3, hell.se_group_count(mounted))
            self.assertEqual(map_group(lanes=3), hell.padded_maps(map_group(), hell.se_group_count(mounted)))

    def test_map_refresh_accepts_only_empty_bhe_se_lanes_and_keeps_pipeline_comparison(self):
        mod_zip.export()
        self.install_fixture()
        prior = named.check_installed()
        self.assets = self.inputs / "with-map"
        self.assets.mkdir()
        padded = map_group(lanes=4)
        for wrong in (map_group(lanes=3), map_group(lanes=5), map_group(lanes=4, native=4),
                      map_group(lanes=4, value=666), map_group(lanes=4, fill=(0,)),
                      map_group(lanes=4, sprite=12), padded + b"junk"):
            self.write(changes={"MapGroup.grp": wrong}, stages_only=True)
            with self.assertRaisesRegex(ValueError, "MapGroup"):
                self.prepare()
        self.write(changes={"MapGroup.grp": padded}, stages_only=True)
        candidate = self.install_fixture()
        current = named.check_installed()
        self.assertEqual(current["eightUpdate"]["members"]["mapgroup.grp"], base.info(padded)["sha256"])
        self.assertEqual(prior["hellUpdate"]["originalMeks"], current["hellUpdate"]["originalMeks"])
        installed = [*self.base_packs, self.game / named.PATCH]
        fresh = [*self.base_packs, self.old]
        with self.assertRaisesRegex(ValueError, "mapgroup.grp"):
            verify_assembly.compare_layers(installed, fresh, hell_update=current["hellUpdate"])
        self.old.write_bytes(archive(self.original | {"MapGroup.grp": padded}))
        verify_assembly.compare_layers(installed, fresh, hell_update=current["hellUpdate"])
        # A later 22-file update must preserve the repair without needing the original loose MapGroup.
        self.assets = self.inputs / "next-stage"
        self.assets.mkdir()
        self.write(stages_only=True, extra={"MapGroup.grp": padded})
        next_build = self.prepare()
        self.assertEqual(named.inspect(next_build)[2]["mapgroup.grp"], base.info(padded)["sha256"])
        named.rollback(candidate)
        mod_zip.restore(candidate)
        self.assertEqual(prior, named.check_installed())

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

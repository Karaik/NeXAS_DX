"""Offline initializer refresh with small synthetic PACs and private installation roots."""
from contextlib import ExitStack
import unittest
from unittest.mock import patch
from zipfile import ZipFile

import bhe_init as init
import mod_zip
import named
import publish as base
import test_named
from pac import Archive
from test_trio import archive


class InitializerTest(unittest.TestCase):
    def test_existing_picture_only_and_original_canvas_size(self):
        import io
        from PIL import Image
        picture = "portrait.png"
        canvas = io.BytesIO()
        Image.new("RGBA", (16, 16)).save(canvas, format="PNG")
        self.add_picture(picture, canvas.getvalue())
        staged = init.prepare_local(picture) / picture
        self.assertIsNone(init.pack_local(picture))
        Image.new("RGBA", (12, 12)).save(staged)
        with self.assertRaisesRegex(ValueError, "dimensions"):
            init.pack_local(picture)
        Image.new("RGBA", (16, 16), "white").save(staged)
        build = init.pack_local(picture)
        self.assertEqual({picture}, set(base.load(build)["identity"]["patched"]))
        named.inspect(build)
        for path in ("../portrait.png", "new.png", "BatVoice.grp", "system.dat"):
            with self.assertRaises(ValueError):
                init.prepare_local(path)
        self.assertEqual(self.initial, self.fixture.inventory())

    def add_picture(self, name, data):
        receipt = named.check_installed()
        path = self.game / "02ModBhe.pac"
        with ExitStack() as stack:
            old = Archive(path, stack)
            items = {entry[0]: old.read(key) for key, entry in old.members.items()}
        path.write_bytes(archive({**items, name: data}))
        receipt["gameFiles"][path.name] = base.record(path)
        receipt["bytes"] = sum(f["size"] for f in receipt["gameFiles"].values())
        (self.root / base.BUILD).write_bytes(base.jsonbytes(receipt))
        self.initial = self.fixture.inventory()

    def test_local_edit_reuses_both_banks_and_changes_one_member(self):
        edits = init.prepare_local("yuri")
        self.assertEqual({"yuri.waz", "yuri.mek", "yuri.spm"}, {p.name.lower() for p in edits.iterdir()})
        self.assertIsNone(init.pack_local("yuri", validate=lambda _: None))
        self.assertFalse((self.work / "runs").exists())
        edited = edits / "yuri.waz"
        edited.write_bytes(b"edited skill")
        self.assertEqual(edits, init.prepare_local("yuri"))
        self.assertEqual(b"edited skill", edited.read_bytes())
        build = init.pack_local("yuri", validate=lambda _: None)
        self.assertEqual({"yuri.waz"}, set(base.load(build)["identity"]["patched"]))
        self.assertEqual(build, init.pack_local("yuri", validate=lambda _: None))
        _, src, _, _ = named.inspect(build)
        with ExitStack() as stack:
            for key in ("pac", "alternateVoicePac"):
                self.assertEqual(Archive(src[key], stack).read("yuri.waz"), b"edited skill")
        self.assertEqual(self.initial, self.fixture.inventory())
        with self.assertRaisesRegex(ValueError, "during validation"):
            init.pack_local("yuri", validate=lambda _: edited.write_bytes(b"changed again"))
        (edits.parent / "original" / "yuri.waz").write_bytes(b"stale source")
        with self.assertRaisesRegex(ValueError, "Installed"):
            init.prepare_local("yuri")

    def test_local_akao_mirrors_aliases_and_rejects_unrelated_or_stale_edits(self):
        edits = init.prepare_local("akao")
        (edits / "akao.waz").write_bytes(b"local")
        build = init.pack_local("akao", validate=lambda _: None)
        self.assertEqual({"akao.waz", "赤緒.waz"}, set(base.load(build)["identity"]["patched"]))
        named.inspect(build)
        (edits / "Tama02.waz").write_bytes(b"unrelated")
        with self.assertRaises(ValueError):
            init.pack_local("akao", validate=lambda _: None)
        with self.assertRaises(ValueError):
            init.prepare_local("../game")
        self.assertEqual(self.initial, self.fixture.inventory())

    def setUp(self):
        fixture = self.fixture = test_named.NamedDeliveryTest()
        self.addCleanup(fixture.doCleanups)
        fixture.setUp()
        self.root, self.game = fixture.release, fixture.game
        self.work = fixture.root / "bhe-init-build"
        self.enterContext(patch.object(named, "INIT", self.work))
        self.enterContext(patch.object(mod_zip, "OUTPUT", fixture.root / "BHE_BFE_Mod.zip"))
        meks = {name.title() + ".mek": b"final mek" for name in init.ACTORS}
        others = "Genha Yagisawa Bachelor Quwon Ayane Tukina Leviathan Leviathan2".split()
        extra = {name + ".waz": b"existing move" for name in others}
        extra.update({name + ".mek": b"unchanged" for name in ("Akao", "Sou", "Tooru")})
        fixture.fixture("run_r7", extra={**meks, **extra, "SpriteGroup.grp": b"sprites", "SeGroup.grp": b"se",
                                         "WeaponEquip.dat": b"equip", "赤緒.waz": b"untouched" * 200,
                                         "Akao.waz": b"untouched" * 200})
        named.install(fixture.generate())
        receipt = named.check_installed()
        tables = {name + ".spm": b"sprite" for name in init.ACTORS}
        actions = {name + ".waz": b"second layer" for name in init.ACTORS}
        for key, entries in (("01ModBhe.pac", {**tables, "Yuri.waz": b"obsolete"}),
                             ("02ModBhe.pac", {**actions, "sou.waz": b"second Sou"}),
                             ("03ModBfe.pac", {"Yuri.mek": b"obsolete", "Tooru.waz": b"third Tooru"})):
            path = self.game / key
            path.write_bytes(archive(entries))
            receipt["gameFiles"][key] = base.record(path)
        receipt["bytes"] = sum(f["size"] for f in receipt["gameFiles"].values())
        (self.root / base.BUILD).write_bytes(base.jsonbytes(receipt))
        self.initial = self.fixture.inventory()
        mod_zip.export(default_only=True)
        self.old_zip = mod_zip.OUTPUT.read_bytes()
        self.inputs = self.work / "inputs"
        self.patched = self.work / "patched"

    def patch_files(self):
        init.prepare()
        self.patched.mkdir()
        for path in self.inputs.iterdir():
            if path.suffix in (".mek", ".waz"):
                (self.patched / path.name.lower()).write_bytes(path.read_bytes() + b" patched")

    def test_explicit_layers_flat_inputs_exact_updates_and_repeatable_pack(self):
        self.patch_files()
        self.assertEqual(len(list(self.inputs.iterdir())), 31)
        self.assertEqual((self.inputs / "Yuri.mek").read_bytes(), b"final mek")
        self.assertEqual((self.inputs / "yuri.waz").read_bytes(), b"second layer")
        build = init.pack()
        before = {p: p.stat().st_mtime_ns for p in build.parent.rglob("*")}
        self.assertEqual(init.pack(), build)
        self.assertEqual(before, {p: p.stat().st_mtime_ns for p in build.parent.rglob("*")})
        _, src, _, _ = named.inspect(build)
        with ExitStack() as stack:
            primary = Archive(src["pac"], stack)
            alternate = Archive(src["alternateVoicePac"], stack)
            self.assertEqual({"batvoice.grp"}, {k for k in primary.members if primary.read(k) != alternate.read(k)})
            self.assertEqual(primary.read("赤緒.waz"), b"untouched" * 200)
            for path in self.patched.iterdir():
                self.assertEqual(primary.read(path.name), path.read_bytes())
        self.assertEqual(self.initial, self.fixture.inventory())
        self.assertEqual(self.old_zip, mod_zip.OUTPUT.read_bytes())

    def test_drift_and_foreign_inputs_are_not_replaced(self):
        self.patch_files()
        (self.patched / "foreign.dat").write_bytes(b"unexpected")
        with self.assertRaises(ValueError):
            init.pack()
        (self.inputs / "yuri.waz").write_bytes(b"changed")
        with self.assertRaises(ValueError):
            init.prepare()
        self.assertEqual((self.inputs / "yuri.waz").read_bytes(), b"changed")
        self.assertEqual(self.initial, self.fixture.inventory())

    def line_files(self):
        source = init.prepare(lines=True)
        destination = self.work / "lines-patched"
        destination.mkdir()
        for path in source.iterdir():
            if path.suffix == ".waz" or (path.suffix == ".mek" and path.stem.lower() in init.ACTORS):
                extra = b"" if path.stem == "Genha" else b" lines"
                (destination / path.name.lower()).write_bytes(path.read_bytes() + extra)
        return source, destination

    def test_lines_keep_b1_unchanged_and_both_aliases_in_both_banks(self):
        self.patch_files()
        old = init.pack()
        before = {p: p.stat().st_mtime_ns for d in (old.parent, self.inputs, self.patched) for p in d.rglob("*")}
        source, patched = self.line_files()
        self.assertEqual(self.work / "lines-inputs", source)
        self.assertEqual(54, len(list(source.iterdir())))
        self.assertEqual(b"second Sou", (source / "sou.waz").read_bytes())
        self.assertEqual(b"third Tooru", (source / "Tooru.waz").read_bytes())
        build = init.pack(lines=True)
        self.assertTrue(build.parent.name.startswith("run_b2_"))
        self.assertEqual(30, len(base.load(build)["identity"]["patched"]))
        self.assertEqual(init.pack(lines=True), build)
        named.inspect(old)
        _, src, _, _ = named.inspect(build)
        with ExitStack() as stack:
            for key in ("pac", "alternateVoicePac"):
                new = Archive(src[key], stack)
                self.assertEqual(new.read("akao.waz"), new.read("赤緒.waz"))
                for path in patched.iterdir():
                    self.assertEqual(path.read_bytes(), new.read(path.name.casefold()))
                for path in source.glob("*.mek"):
                    if path.stem.lower() not in init.ACTORS:
                        self.assertEqual(path.read_bytes(), new.read(path.name.casefold()))
        self.assertEqual(before, {p: p.stat().st_mtime_ns for p in before})
        self.assertEqual(self.initial, self.fixture.inventory())

    def test_lines_refuse_diverging_aliases_and_sou_mek(self):
        _, patched = self.line_files()
        (patched / "赤緒.waz").write_bytes(b"different")
        with self.assertRaisesRegex(ValueError, "Akao"):
            init.pack(lines=True)
        (patched / "赤緒.waz").write_bytes((patched / "akao.waz").read_bytes())
        (patched / "sou.mek").write_bytes(b"forbidden")
        with self.assertRaisesRegex(ValueError, "Unexpected initializer"):
            init.pack(lines=True)
        self.assertFalse((self.work / "runs").exists())

    def test_corrupted_output_is_not_adopted_on_rerun(self):
        self.patch_files()
        build = init.pack()
        path = build.parent / "alternate" / named.PATCH
        path.write_bytes(b"foreign")
        for call in (lambda: named.inspect(build), init.pack):
            with self.assertRaises(ValueError):
                call()
        self.assertEqual(path.read_bytes(), b"foreign")

    def candidate(self):
        self.patch_files()
        build = init.pack()
        f = self.fixture
        f.build = build
        f.main, f.alt = build.parent / named.PATCH, build.parent / "alternate" / named.PATCH
        for key in ("01ModBhe.pac", "02ModBhe.pac", "03ModBfe.pac"):
            (named.NAMED / key).write_bytes((self.game / key).read_bytes())
        f.cases()
        return f.generate()

    def test_foreign_zip_refused_before_any_installation_change(self):
        mod_zip.OUTPUT.write_bytes(b"foreign")
        with self.assertRaises(ValueError):
            self.candidate()
        self.assertEqual(self.initial, self.fixture.inventory())
        self.assertEqual(mod_zip.OUTPUT.read_bytes(), b"foreign")

    def test_changed_export_blocks_replacement_and_stale_backup_blocks_restoration(self):
        path = self.candidate()
        named.install(path)
        mod_zip.OUTPUT.write_bytes(b"foreign")
        with self.assertRaises(ValueError):
            mod_zip.export(default_only=True, replace_verified=True)
        self.assertEqual(mod_zip.OUTPUT.read_bytes(), b"foreign")
        mod_zip.OUTPUT.write_bytes(self.old_zip)
        mod_zip.export(default_only=True, replace_verified=True)
        final = mod_zip.OUTPUT.read_bytes()
        with self.assertRaises(ValueError):
            mod_zip.restore(path)
        named.rollback(path)
        (path.parent / "rollback" / mod_zip.OUTPUT.name).write_bytes(b"corrupt")
        with self.assertRaises(ValueError):
            mod_zip.restore(path)
        self.assertEqual(final, mod_zip.OUTPUT.read_bytes())

    def test_alternate_active_and_six_file_zip_rollback_without_prior_build_tree(self):
        f = self.fixture
        f.alternate_layout()
        prior = f.inventory()
        path = self.candidate()
        named.install(path)
        named.check_installed()
        self.assertIn("初始器验收记录", (self.root / base.MANUAL).read_text(encoding="utf-8"))
        self.assertTrue(named.alternate_active())
        self.assertEqual(f.alt.read_bytes(), (self.game / named.PATCH).read_bytes())
        mod_zip.export(default_only=True, replace_verified=True)
        mod_zip.export(default_only=True, check=True)
        with ZipFile(mod_zip.OUTPUT) as data:
            self.assertEqual(len(data.namelist()), 6)
            self.assertEqual(data.read("game/" + named.PATCH), f.main.read_bytes())
        named.rollback(path)
        mod_zip.restore(path)
        self.assertEqual(prior, f.inventory())
        self.assertEqual(self.old_zip, mod_zip.OUTPUT.read_bytes())
        mod_zip.export(default_only=True, check=True)


if __name__ == "__main__":
    unittest.main()

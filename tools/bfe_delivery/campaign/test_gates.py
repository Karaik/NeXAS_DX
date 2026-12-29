"""Offline checks for the two BHE Hell Gate arenas, including legacy-package rejection."""
from contextlib import ExitStack
from pathlib import Path
import struct
import unittest

import publish as base
from campaign import arenas, maps
from campaign import gates
from pac import Archive


def row(resource, obj, payload):
    item = struct.pack("<5I", 1, *obj) if obj else bytes(4)
    lane = struct.pack("<II", 1, len(payload)) + b"".join(struct.pack("<I", n) for n in payload)
    return (struct.pack("<I", 1) + b"Map\0Code\0" + resource.encode() + b"\0"
            + struct.pack("<I", 1) + item + lane + struct.pack("<4I", 1, 0, 1, 0))


def groups(native=107, imported=148):
    rows = [bytes(4)] * 509
    rows[35] = row("mapRoadARK_L01", (43, 8, native, 1), [7, 12])
    rows[506] = row(gates.GATES[506], (0, 0, 8, imported), [6, 0, 6, 1])
    rows[507] = row(gates.GATES[507], None, [])
    return struct.pack("<I", len(rows)) + b"".join(rows)


def arena(sprite):
    return (b"MAPDATA VER-0.90\0" + struct.pack("<II", 1, 1) + bytes(10 + 6 * 4 + 8 * 21)
            + struct.pack("<Iiii", 1, 367, 2233, 4236) + bytes(8 * 4) + b"fg.png\0"
            + sprite.encode("cp932") + b"\0")


class Overlay:
    def __init__(self, source, changes):
        self.source = source
        self.extra = {name.casefold(): blob for name, blob in changes.items()}
        self.members = dict(source.members)
        for name, blob in changes.items():
            self.members[name.casefold()] = (name, 0, len(blob), len(blob))

    def read(self, key):
        return self.extra[key] if key in self.extra else self.source.read(key)


class NightmareMapsTest(unittest.TestCase):
    def test_only_506_body_changes_and_resolving_a_bound_row_is_idempotent(self):
        old = groups()
        new = gates.bind_roadark(old)
        self.assertEqual(new, gates.bind_roadark(new))
        spans = lambda data: {i: span for i, *_, span in maps.map_rows(data, body=True)}
        lo, hi = spans(old)[506]
        native, end = spans(old)[35]
        self.assertEqual(old[:lo] + old[native:end] + old[hi:], new)
        self.assertTrue(new.startswith(gates.DX_ITEM, lo))
        self.assertEqual(len([*maps.map_rows(new)]), 3)
        for bad in (groups(native=104), groups(imported=147), old[:-4]):
            with self.assertRaises(ValueError):
                gates.bind_roadark(bad)

    def test_only_the_known_lotus_authoring_path_is_shortened(self):
        name = "bhe_設置物.spm"
        source = arena("../../00：オブジェクト素材/03：設置物/" + name)
        first = type("First", (), {"members": {name}})
        self.assertFalse(maps.map_resources(source, first)[3])
        foreground, sprite, _, data = maps.map_resources(source, first, lotus=True)
        self.assertEqual((foreground, sprite, bytes(data)), ("fg.png", name, arena(name)))
        with self.assertRaises(ValueError):
            maps.map_resources(arena("../other/" + name), first, lotus=True)

    def test_old_arenas_pass_but_any_incomplete_gate_pair_fails(self):
        source = type("Empty", (), {"members": {}})
        self.assertFalse(gates.verify_gate_pack(source))
        files = {"MapGroup.grp": gates.bind_roadark(groups())}
        for name in gates.GATES.values():
            for prefix, extension in (("", ".map"), ("R_", ".spm"), ("R_", ".png"), ("S_", ".png")):
                files[prefix + name + extension] = b"fixture"
        self.assertTrue(gates.verify_gate_pack(Overlay(source, files)))
        for key in list(files)[1:]:
            with self.assertRaises(ValueError):
                gates.verify_gate_pack(Overlay(source, {k: v for k, v in files.items() if k != key}))
        files["MapGroup.grp"] = groups()
        with self.assertRaises(ValueError):
            gates.verify_gate_pack(Overlay(source, files))

    def test_local_game_matches_bhe_media_without_changing_original_arenas(self):
        game = base.RELEASE / "game"
        media = Path("D:/BDY/NeXAS_Resources/bhe_resources")
        if not (game / "05ModBfe.pac").is_file() or not (media / "r_mapb06_hellgate02.spm").is_file():
            self.skipTest("Requires local full 127-unit layer and user BHE resources")
        changes = gates.collect(game, media)
        with ExitStack() as stack:
            active = Archive(game / "05ModBfe.pac", stack)
            legacy = not gates.verify_gate_pack(active)
            self.assertEqual(len(changes), 9 if legacy else 0)
            combined = Overlay(active, changes)
            before, hashes = arenas.arena_media(active, require_radars=True)
            after, updated = arenas.arena_media(combined, media, require_radars=True)
            self.assertEqual(after["radarCount"], 114)
            self.assertEqual(after["maps"][-2:], [506, 507])
            self.assertEqual(len(updated) - len(hashes), 8 if legacy else 0)
            self.assertTrue(hashes.items() <= updated.items())
            self.assertEqual(before["sprites"] | {"bhe_設置物.spm": []}, after["sprites"])
            for index, stem in gates.GATES.items():
                self.assertEqual(after["scrollSlots"][stem.casefold() + ".map"], [1])
                self.assertEqual(len(maps.radar_hashes(combined, stem.casefold())), 3)


if __name__ == "__main__":
    unittest.main()

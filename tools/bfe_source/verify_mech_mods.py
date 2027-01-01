"""Cross-check the actual mounted actions against the published BsdxMechMods v3 weapon tables."""
import argparse
from contextlib import ExitStack
import csv
from hashlib import sha256
import json
from pathlib import Path
import sys
import tempfile

from johalon import pinned
from johalon.bridge import Bridge, stock
from johalon.combat_check import compare_actor, reference_actors
from prepare import ROOT, require

sys.path.insert(0, str(ROOT / "tools/bfe_delivery"))
from pac import Archive

TARGET = ROOT / "target"
ACTORS = {
    "Akao": ("moribito", 103, 110, 30),
    "Tooru": ("tooru", 114, 121, 41),
    "Genha": ("genha", 115, 122, 42),
    "Leviathan": ("leviathan", 121, 128, 48),
    "Leviathan2": ("leviathan", 122, 129, 49),
}
SHARED = ("Effect", "Tama01", "Tama02", "Tama03", "Tama04", "Tama05", "Laser", "Bomb")


def reference(name):
    """Match the menu label, independent of the production remapping and the new table order."""
    key, *_ = ACTORS[name]
    source = pinned.MOD / pinned.TABLES[key][0]
    with source.open(encoding="utf-8-sig", newline=None) as stream:
        header, *rows = csv.reader(stream)
    if name == "Leviathan":
        rows = [r for r in rows if r[1] not in ("糸", "永遠の世界（FC）")]
    return header, rows


def compare(name, header, rows):
    expected, ref = reference(name)
    require(expected == header and len(ref) == len(rows), f"Unexpected {name} row count")
    changes = []
    # The two hidden Marker Missile levels have the same title. Keep their source order.
    remaining = list(ref)
    for position, row in enumerate(rows):
        require(int(row[0]) == position and len(row) == len(header), f"{name} missing row {position}")
        index = next((i for i, item in enumerate(remaining) if item[1] == row[1]), None)
        require(index is not None, f"{name} #{position} unknown move {row[1]}")
        original = remaining.pop(index)
        for k in range(2, len(header)):
            if str(row[k]).replace("<br>", "\n") != original[k]:
                changes.append(f"{name} #{position} {row[1]} · {header[k]}")
    require(not changes, "Different from v3: " + ", ".join(changes))
    return len(rows)


def decode(bridge, game, patch):
    folder, raw = bridge.home / "tables", bridge.home / "raw"
    folder.mkdir()
    raw.mkdir()
    files = [f"{n}.{ext}" for n in ACTORS for ext in ("mek", "waz")]
    files += ["WazaGroup.grp", "MekaGroup.grp", "BatVoice.grp", "SpriteGroup.grp", "SeGroup.grp",
              *(n + ".waz" for n in SHARED)]
    with ExitStack() as stack:
        order = [patch, *(game / n for n in ("03ModBfe.pac", "02ModBhe.pac", "01ModBhe.pac"))]
        layers = [Archive(p, stack) for p in order]
        for file in files:
            key = file.lower()
            layer = next((p for p in layers if key in p.members), None)
            require(layer or file in [f"{n}.waz" for n in SHARED], f"Missing {file} in the MOD layers")
            data = layer.read(key) if layer else Path(stock(file)).read_bytes()
            (raw / file).write_bytes(data)
        patch_index = layers[0]
        require(patch_index.read("akao.waz") == patch_index.read("赤緒.waz"), "Inconsistent Akao actions")
        gear = patch_index.read("weaponequip.dat")
        require(len(gear) == 60 + 127 * 56, "Changed equipment capacity")
    bridge.convert(*[("b2j", "bsdx", raw / n, folder / (n + ".json")) for n in files])
    return folder


def verify(kit, game, patch, *, combat=False):
    pinned.tables()
    with tempfile.TemporaryDirectory(dir=TARGET, prefix="v3-check-") as work:
        private = Path(work)
        pinned.write_sources(private, pinned.sources(kit))
        bridge = Bridge(private)
        bridge.compile()
        folder = decode(bridge, game, patch)
        references = reference_actors(bridge) if combat else {}
        sys.path.insert(0, str(private / "tools"))
        try:
            import weapon_table as author

            # Read our decoded layers, not a stand-alone Update3. Do not write the tool's global cache.
            author.pac_json = lambda *args: ("local", str(folder))
            roster = bridge.load(folder / "MekaGroup.grp.json")["mekaList"]
            sounds = bridge.load(folder / "BatVoice.grp.json")["voiceList"]
            sprites = bridge.load(folder / "SpriteGroup.grp.json")["spriteList"]
            require(len(roster) == 127 and len(sounds) == 55 and len(sprites) == 166,
                    "Unexpected registration counts")
            results = {}
            for name, (_, actor, group, voice) in ACTORS.items():
                actor_data = author.Data("", name, False)
                mek = actor_data.mek
                require(actor_data.self_file == group and mek["mekBasicInfo"]["wazFileSequence"] == group
                        and roster[actor]["mekaName"].casefold() == name.casefold()
                        and mek["mekVoiceInfo"]["version"] == voice, f"Wrong player binding {name}")
                header, rows, _ = author.table(author.rows_of(actor_data))
                count = compare(name, header, rows)
                ai = mek["mekAiInfoList"][0]
                require(ai["aiTypeEnglish"] == "DEFAULT" and ai["cpuEventList"], f"Missing default CPU {name}")
                results[name] = dict(actor=actor, rows=count, defaultEvents=len(ai["cpuEventList"]),
                                     tableHash=sha256(json.dumps(rows, ensure_ascii=False).encode()).hexdigest())
                if combat and name != "Akao":
                    donor = references["Leviathan" if name == "Leviathan2" else name]
                    current = bridge.load(folder / (name + ".mek.json"))
                    results[name]["combat"] = compare_actor(name, donor, current)
            return results
        finally:
            sys.path.pop(0)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--kit", type=Path, default=pinned.SNAPSHOT)
    parser.add_argument("--game", type=Path, default=TARGET / "bhe-user-playable/game")
    parser.add_argument("--pac", type=Path, help="Override the installed cumulative 05 for a candidate check")
    parser.add_argument("--combat", action="store_true", help="Also compare cached BFE stats, weapon data and CPU events")
    args = parser.parse_args()
    report = verify(args.kit, args.game, args.pac or args.game / "05ModBfe.pac", combat=args.combat)
    print(json.dumps(report, ensure_ascii=False))

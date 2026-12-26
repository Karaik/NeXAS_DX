"""Upgrade a 114-ID replacement or 123-ID appended Config.dat to a new 127-ID copy. Never edit the original Save."""
import argparse
from contextlib import ExitStack
from pathlib import Path
import struct
import sys
import zlib

from pac import Archive, require
import publish as base
from roster import verify_roster

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from bhe_background_test import EQUIPMENT_SLOTS

# Replacement releases used these nine IDs in voice group order, independently of selection row.
FROM = (10, 77, 76, 65, 56, 33, 39, 53, 35)
BEFORE, APPENDED, AFTER = 114, 123, 127
REMAP = dict(zip(FROM, range(BEFORE, APPENDED), strict=True))
# DX 1.08 Config serialization at 452F30 / 454982. Five 168-byte statistics tables
# precede variable data. Each equipment record ends with two 512-byte vectors.
STAT_LENGTH = 4 + 0x4434
STATS = STAT_LENGTH + 4
SELECTED = 16940
GEAR = struct.Struct("<14i")
RECORD = 0x1080 + 4 + 2 * 512
PRESETS = (4, *(0x7C + i * 0xD0 for i in range(20)))
EMPTY = (-1,) * 14


def integer(data, offset):
    return struct.unpack_from("<I", data, offset)[0]


def unpack_config(source):
    require(len(source) >= 16 and integer(source, 0) == 101, "Expected a DX Config.dat")
    pos = 4
    # The first ten chunks include one empty slot. An opaque DWORD precedes chunk 11.
    for index in range(12):
        if index == 10:
            pos += 4
        require(pos + 8 <= len(source), "Truncated Config.dat header")
        size, packed = struct.unpack_from("<II", source, pos)
        end = pos + 8 + packed
        require(end <= len(source) and size <= 8 * 1024 * 1024, "Invalid config chunk")
        if packed:
            dec = zlib.decompressobj()
            raw = dec.decompress(source[pos+8:end], size + 1)
            require(dec.eof and len(raw) == size and not dec.unused_data, "Invalid config payload")
        else:
            require(size == 0, "Invalid empty chunk")
            raw = b""
        if index == 11:
            require(end == len(source), "Unknown data after the actor settings")
            return source[:pos], raw
        pos = end


def equipment_start(raw, count):
    require(len(raw) >= STATS and integer(raw, 0) == 0x4CEC
            and integer(raw, STAT_LENGTH) == count * 168, f"Expected a {count}-ID character config")
    require(integer(raw, len(raw) - 4) == 0, "Unsupported extra records after equipment")
    start = len(raw) - 4 - count * RECORD
    require(start >= STATS + 5 * count * 168 and all(
        integer(raw, start + i * RECORD + 0x1080) == 512 for i in range(count)),
        "Unrecognized preset sizes, original file retained")
    return start


def gear_for_actor(row, actor):
    normal, fc, init = EQUIPMENT_SLOTS[actor]
    return (all(n == -1 or n in normal for n in row[:12]) and
            (row[12] == -1 or row[12] in fc) and row[13] in (-1, init))


def fresh_record(actor, factory):
    """Do not copy another actor's XP, play history or custom preset names."""
    row = GEAR.unpack_from(factory, 60 + actor * GEAR.size)
    require(gear_for_actor(row, actor), f"Invalid default equipment for {actor}")
    record = bytearray(RECORD)
    struct.pack_into("<I", record, 0x1080, 512)
    for index, offset in enumerate(PRESETS):
        GEAR.pack_into(record, offset, *row)
        if index:
            digits = "".join(chr(ord("０") + int(d)) for d in f"{index:02}")
            label = ("装備セット" + digits).encode("cp932")
            record[offset - 64:offset - 64 + len(label)] = label
    return record


def migrate(source, factory):
    prefix, data = unpack_config(source)
    require(len(data) >= STATS, "Missing actor settings")
    before = integer(data, STAT_LENGTH) // 168
    require(before in (BEFORE, APPENDED), "Expected a 114- or 123-ID config")
    begin = equipment_start(data, before)
    # The 123-ID release has already restored every original slot. Applying
    # the nine replacement moves twice would destroy existing presets.
    move = REMAP if before == BEFORE else {}
    require(len(factory) == 60 + GEAR.size * AFTER and integer(factory, 0) == 14,
            "Expected the new WeaponEquip.dat")
    header = bytearray(data[:STATS])
    struct.pack_into("<I", header, STAT_LENGTH, AFTER * 168)
    selected = integer(header, SELECTED)
    if selected in move:
        struct.pack_into("<I", header, SELECTED, move[selected])
    result = header
    pos = STATS
    for _ in range(5):
        rows = [data[pos+i*168:pos+(i+1)*168] for i in range(before)]
        rows.extend(rows[i] for i in move)
        rows.extend(bytes(168) for _ in range(AFTER - APPENDED))
        for i in move:
            rows[i] = bytes(168)
        result.extend(b"".join(rows))
        pos += before * 168
    result.extend(data[pos:begin])
    records = [bytearray(data[begin+i*RECORD:begin+(i+1)*RECORD]) for i in range(before)]
    for old, new in move.items():
        restored, player = records[old], records[old].copy()
        original = GEAR.unpack_from(factory, 60 + old * GEAR.size)
        default = GEAR.unpack_from(factory, 60 + new * GEAR.size)
        require(gear_for_actor(default, new), f"Invalid default equipment for {new}")
        # The old executable could leave the original NPC preset in slots 1..20.
        # Keep valid manual loadouts, and give new characters usable defaults instead of NPC-only rows.
        for offset in PRESETS:
            row = GEAR.unpack_from(player, offset)
            if row in (original, EMPTY) or not gear_for_actor(row, new):
                GEAR.pack_into(player, offset, *default)
            GEAR.pack_into(restored, offset, *original)
        struct.pack_into("<I", restored, 0x107C, 0)
        restored[0x1084:] = bytes(1024)
        records.append(player)
    records.extend(fresh_record(i, factory) for i in range(APPENDED, AFTER))
    result.extend(b"".join(records))
    result.extend(data[-4:])
    equipment_start(result, AFTER)
    compressed = zlib.compress(result)
    output = prefix + struct.pack("<II", len(result), len(compressed)) + compressed
    require(unpack_config(output) == (prefix, result), "Migration readback failed")
    return output


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=Path.home() / "Documents/GIGA/BALDRSKY_DIVEX/Save/Config.dat")
    parser.add_argument("--pac", type=Path, default=base.RELEASE / "game/05ModBfe.pac")
    parser.add_argument("--output", type=Path, default=base.TARGET / "BFE-roster-save-127/Config.dat")
    args = parser.parse_args()
    base.game_closed()
    target = base.bounded(args.output, base.TARGET)
    require(not target.is_relative_to(base.RELEASE) and not target.exists(), "Use a fresh destination in target")
    require(args.source.is_file() and args.source.stat().st_size <= 8*1024*1024, "Missing or unexpected Config.dat")
    with ExitStack() as stack:
        pac = Archive(base.bounded(args.pac, base.TARGET), stack)
        verify_roster(pac.read)
        converted = migrate(args.source.read_bytes(), pac.read("weaponequip.dat"))
    target.parent.mkdir(parents=True, exist_ok=True)
    with target.open("xb") as stream:
        stream.write(converted)
    require(target.read_bytes() == converted, "Saved file differs from the verified copy")
    print(f"Verified 127-ID config at {target}. Original save untouched.")


if __name__ == "__main__":
    main()

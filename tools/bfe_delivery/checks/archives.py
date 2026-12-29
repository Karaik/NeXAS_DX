"""Synthetic PAC and voice tables, with no installer or game directory dependency."""
import struct
import zlib

import pac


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


RESERVE = "0111 0211 0311 0411 0511 0611 0711 0911 0811 Story630062 Story538030 Story646022 Story674000".split()


def voice_table(genha=b"normal", *, reserve=True):
    """Minimal real BatVoice encoding with the original group boundaries."""
    def num(value):
        return struct.pack("<I", value)

    def group(code, clips):
        return num(1) + code + b"\0" + code + b"\0" + num(len(clips)) + b"".join(
            num(1) + (clip + b"\0") * 3 for clip in clips)

    normal = [("Tooru" + v).encode() for v in (
        "0101A 0102B 0103B 0104A 0201B 0202A 0301B 0302B 0401A 0402A 0501A 0502A "
        "0601A 0602B 0701A 0702A 0901 0902 0801A 0802B Story500008 Story604020 Story633004 Story743018"
    ).split()]
    extra = [("Tooru" + v).encode() for v in RESERVE]
    return (num(0) + num(51 if reserve else 50) + num(0) * 41
            + group(b"TOORU", normal if reserve else normal + extra)
            + group(b"GENHA", genha.split(b"\0")) + num(0) * 7
            + (group(b"TOORU2", extra) if reserve else b""))

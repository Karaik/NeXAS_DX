"""Check and reverse the trailing CPU tables without re-encoding a MEK."""
import struct

from campaign.binary import uint
from pac import require

PILOTS = ("tooru akao tsukuyomi yuri freja nagi misaki naoto katou wilhelm motoki sou "
          "genha yagisawa bachelor quwon ayane tukina leviathan leviathan2").split()
MEKS = {name + ".mek" for name in PILOTS}
# A legacy installation has the 20 imported HELL_EX tables. NIGHTMARE also
# appends a last table for 28 stock opponents and the four guest pilots.
NIGHTMARE_MEKS = MEKS | {name + ".mek" for name in (
    "masa rain_past rain nanoha chinatsu1 chinatsu2 aki makoto sora sora2 gilberto naoki "
    "sidsel mohawk eizi isao gregory noi chris sizuka yukie zako127a zako203a zako015b "
    "kou muramasa tranquilizer neunzehn shindou kiyoka hiyori fau").split()}


def profiles(keys):
    present = set(keys) & NIGHTMARE_MEKS
    require(present in (MEKS, NIGHTMARE_MEKS), "Partial or mixed campaign AI set")
    return present


AI_NAME = "地獄\0HELL_EX\0".encode("cp932")
EVENT = struct.Struct("<h26ih2i2h")



BFE_NAME = "ＢＦＥ地獄\0BFE_HELL\0".encode("cp932")
BFE_ACTORS = frozenset(name + ".mek" for name in
                       "rain gilberto sidsel mohawk tooru tukina leviathan leviathan2 kiyoka hiyori".split())

def _consume(table, actions, key, name):
    """Check one complete CCpuEvent table, including the variable-length attachment."""
    require(table.startswith(name), f"Unrecognized CPU table in {key}")
    count = uint(table, len(name))
    pos = len(name) + 4
    active = set()
    for _ in range(count):
        require(pos + 2 <= len(table), f"Truncated CPU profile in {key}")
        kind = struct.unpack_from("<H", table, pos)[0]
        pos += 2 + 4
        for _ in range(4):
            pos += 4 + 4 * uint(table, pos)
        pos += 4
        require(kind in (1, 2) and pos + EVENT.size <= len(table), f"Invalid CPU event in {key}")
        fields = EVENT.unpack_from(table, pos)
        require(fields[0] == kind and 0 <= fields[3] <= 10_000, f"Invalid CPU activation in {key}")
        pos += EVENT.size
        if fields[3] > 0:
            active.add(kind)
        if kind == 2:
            require(uint(table, pos) < actions, f"Unknown CPU action in {key}")
            pos += 4
        else:
            pos += 12 * 4
    require(active == {1, 2} and pos <= len(table), f"Incomplete CPU profile in {key}")
    return pos


def check_ai(table, actions, key):
    """Normal imports append HELL_EX. Only ten BFE roles may also append BFE_HELL."""
    size = _consume(table, actions, key, AI_NAME)
    if size == len(table):
        return 1
    require(key.casefold() in BFE_ACTORS, f"Unexpected second CPU profile in {key}")
    size += _consume(table[size:], actions, key, BFE_NAME)
    require(size == len(table), f"Trailing CPU data in {key}")
    return 2


def original_mek(key, data, size):
    """Remove only the recognized additions. The caller also checks the entire recovered MEK."""
    require(24 <= size < len(data), f"Missing appended AI in {key}")
    head = struct.unpack_from("<6I", data)
    weapons, ai, voice, material = head[2:]
    end = voice - (len(data) - size)
    require(head[0] == 24 and tuple(sorted(head)) == head and weapons + 4 <= ai
            and ai + 4 <= end < voice <= material <= len(data), f"Bad MEK offsets in {key}")
    count = uint(data, ai)
    require(count > 1, f"Missing original AI in {key}")
    extra = check_ai(data[end:voice], uint(data, weapons), key)
    require(count > extra, f"Missing original AI profile in {key}")
    original = bytearray(data[:end])
    struct.pack_into("<II", original, 16, end, material - (voice - end))
    struct.pack_into("<I", original, ai, count - extra)
    original.extend(data[voice:])
    return bytes(original)

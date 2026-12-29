"""Small bounded readers shared by the independent release checks."""
import struct

from pac import require


def uint(data, pos):
    require(0 <= pos <= len(data) - 4, "Truncated integer")
    return struct.unpack_from("<I", data, pos)[0]

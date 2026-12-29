"""Bounded MAP, GRP and radar readers. No install or media writes."""
from hashlib import sha256
from pathlib import PureWindowsPath
import struct

from campaign.binary import uint
from pac import require

MAP_GROUP = "mapgroup.grp"


def map_rows(data, *, body=False):
    """Yield the enabled entries and array2 byte span without re-encoding CP932 strings."""
    pos = 4
    for index in range(uint(data, 0)):
        enabled = uint(data, pos)
        pos += 4
        if not enabled:
            continue
        for _ in range(2):
            pos = data.index(0, pos) + 1
        end = data.index(0, pos)
        resource = data[pos:end].decode("cp932").casefold()
        pos = end + 1
        body_start = pos + 4  # item count, items, then the three material vectors
        pos += 8 + uint(data, pos + 4) * 16
        occupied = False
        for bank in range(3):
            offset = pos
            count = uint(data, pos)
            pos += 4
            for _ in range(count):
                length = uint(data, pos)
                occupied |= length != 0
                pos += 4 + length * 4
            if bank == 1:
                se_span = offset, count, pos
        row = index, resource, occupied, se_span
        yield (*row, (body_start, pos)) if body else row
    require(pos == len(data), "Truncated or trailing MapGroup.grp data")


def padded_maps(data, lanes):
    """Rebuild only each BHE array2 count and append zero-length arrays in place."""
    result = bytearray()
    start = 0
    for _, resource, _, (offset, count, pos) in map_rows(data):
        if resource.startswith("bhe_") and count < lanes:
            result.extend(data[start:offset])
            result.extend(struct.pack("<I", lanes))
            result.extend(data[offset + 4:pos])
            result.extend(bytes((lanes - count) * 4))
            start = pos
    result.extend(data[start:])
    return bytes(result)


def map_resources(data, first, *, lotus=False):
    """Locate only the eight resource slots, then the foreground and sprite map."""
    require(data.startswith(b"MAPDATA "), "Invalid BHE map")
    pos = data.index(0) + 1
    pos += 8 + 10 * uint(data, pos) * uint(data, pos + 4)
    for stride in (16, 8, 8, 16, 16, 16):
        pos += 4 + stride * uint(data, pos)
    slots = []
    patched = bytearray()
    start = 0
    # The DX archive resolves filenames in a flat namespace. Strip the old
    # scroll-directory prefix only from the background fields used by these maps.
    prefix = "../../00：オブジェクト素材/20：スクロール背景/"
    for index in range(8):
        end = data.index(0, pos)
        title = data[pos:end].decode("cp932").replace("\\", "/")
        if index in (0, 1, 4) and title.startswith(prefix):
            name = title[len(prefix):]
            key = name.casefold()
            if key.startswith("bhe_") and key.endswith(".png") and key in first.members:
                slots.append(index)
                patched.extend(data[start:pos])
                patched.extend(name.encode("cp932"))
                start = end
        pos = end + 1 + 5 * 4
    for _ in range(9):
        pos += 4 + 12 * uint(data, pos)
    tail = data[pos:].split(b"\0")
    require(len(tail) == 3 and not tail[-1], "Invalid BHE map tail")
    sprite = tail[1].decode("cp932")
    if lotus:
        # Only HellGate03 has been checked against this exact installed SPM and its page 367.
        expected = "../../00：オブジェクト素材/03：設置物/bhe_設置物.spm"
        require(sprite.replace("\\", "/") == expected and "bhe_設置物.spm" in first.members,
                "Unexpected HellGate03 sprite path")
        sprite = "bhe_設置物.spm"
        patched.extend(data[start:pos + len(tail[0]) + 1])
        patched.extend(sprite.encode("cp932") + b"\0")
    elif slots:
        patched.extend(data[start:])
    return tail[0].decode("cp932").casefold(), sprite.casefold(), slots, patched


def sprite_images(data):
    """Skip the page records, hit rectangles and chips to read the SPM image table."""
    version = data.partition(b"\0")[0]
    require(version in (b"SPM VER-2.00", b"SPM VER-2.02"), "Unexpected map SPM format")
    extra = int(version == b"SPM VER-2.02")
    pos = len(version) + 1
    pages = uint(data, pos)
    pos += 4
    for _ in range(pages):
        chips = uint(data, pos)
        hits = uint(data, pos + 40).bit_count()
        pos += 44 + extra + hits * 28 + chips * (56 + extra)
    count = uint(data, pos)
    pos += 4
    images = set()
    for _ in range(count):
        end = data.index(0, pos)
        key = data[pos:end].decode("cp932").casefold()
        require(key.endswith(".png") and PureWindowsPath(key).name == key and ":" not in key,
                f"Expected a flat BHE image name: {key}")
        images.add(key)
        pos = end + 1
    return images


def radar_hashes(patch, resource):
    """5FAF50 looks up R_<MapGroup resource>.spm independently of map layers and T_ previews."""
    key = f"r_{resource}.spm"
    require(key in patch.members, f"Missing combat radar {key}")
    sprite = patch.read(key)
    require(sprite.startswith(b"SPM VER-2.00\0") and uint(sprite, 13) == 1 and uint(sprite, 17) == 2,
            f"Unexpected combat radar page: {key}")
    width, height = struct.unpack_from("<II", sprite, 21)
    pair = {f"r_{resource}.png": (width, height), f"s_{resource}.png": (width - 4, height - 4)}
    require(sprite_images(sprite) == pair.keys() and pair.keys() <= patch.members.keys(),
            f"Incomplete frame or terrain for {key}")
    result = {key: sha256(sprite).hexdigest()}
    for image, size in pair.items():
        _, _, plain, stored = patch.members[image]
        png = patch.read(image)
        require(plain == stored and len(png) >= 24 and png.startswith(b"\x89PNG\r\n\x1a\n")
                and struct.unpack_from(">II", png, 16) == size, f"Invalid combat radar image: {image}")
        result[image] = sha256(png).hexdigest()
    return result

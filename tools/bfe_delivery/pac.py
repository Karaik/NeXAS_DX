"""Read the mode-4 NeXAS archives directly, without staging another full package."""
from contextlib import ExitStack
from hashlib import sha256
from pathlib import PureWindowsPath
import struct
import zlib

ENTRY = struct.Struct("<64sIII")


def require(ok, message):
    if not ok:
        raise ValueError(message)


def decode_directory(data, length):
    cursor = 0

    def bit():
        nonlocal cursor
        if cursor >= len(data) * 8:
            raise ValueError("Truncated PAC directory")
        byte, shift = divmod(cursor, 8)
        cursor += 1
        return 1 ^ ((data[byte] >> (7 - shift)) & 1)

    def decode_node(depth=0):
        require(depth < 256, "Invalid PAC tree")
        if bit():
            return decode_node(depth + 1), decode_node(depth + 1)
        symbol = 0
        for _ in range(8):
            symbol = 2 * symbol + bit()
        return symbol

    root = decode_node()
    result = bytearray(length)
    for i in range(length):
        node = root
        while isinstance(node, tuple):
            node = node[bit()]
        result[i] = node
    return result


class Archive:
    def __init__(self, path, stack):
        self.stream = stack.enter_context(path.open("rb"))
        data = self.stream
        magic, count, mode = struct.unpack("<4sII", data.read(12))
        require(magic == b"PAC\0" and mode == 4 and 0 < count <= 100000, f"Unsupported archive {path}")
        end = data.seek(-4, 2)
        size, = struct.unpack("<I", data.read(4))
        start = end - size
        require(12 <= start and 0 < size < 16 * 1024 * 1024, f"Invalid PAC directory {path}")
        data.seek(start)
        entries = decode_directory(data.read(size), ENTRY.size * count)
        self.members = {}
        for raw, offset, plain, stored in ENTRY.iter_unpack(entries):
            name = raw.partition(b"\0")[0].decode("cp932")
            key = name.casefold()
            require(name not in ("", ".", "..") and PureWindowsPath(name).name == name
                    and ":" not in name and key not in self.members, f"Invalid or duplicate PAC name {name}")
            require(12 <= offset <= offset + stored <= start and max(plain, stored) < 256 * 1024 * 1024,
                    f"Invalid member range {path} {name}")
            self.members[key] = (name, offset, plain, stored)

    def read(self, key):
        name, offset, plain, stored = self.members[key]
        self.stream.seek(offset)
        data = self.stream.read(stored)
        require(len(data) == stored, f"Truncated {name}")
        if plain != stored:
            decoder = zlib.decompressobj()
            data = decoder.decompress(data, plain + 1)
            require(decoder.eof and not decoder.unused_data, f"Invalid compressed stream {name}")
        require(len(data) == plain, f"Wrong size {name}")
        return data


def loose_members(archive, directory):
    require(directory.absolute() == directory.resolve(), f"Redirected directory {directory}")
    members = {}
    for path in directory.iterdir():
        require(path.is_file() and not path.is_symlink() and path.absolute() == path.resolve(), f"Invalid loose file {path}")
        key = path.name.casefold()
        require(key in archive.members and key not in members and path.name == archive.members[key][0],
                f"Loose filename differs {path}")
        members[key] = path
    require(members.keys() == archive.members.keys(), f"Missing loose files {directory}")
    return members


def compare_loose(pac, directory):
    with ExitStack() as stack:
        archive = Archive(pac, stack)
        members = loose_members(archive, directory)
        hashes = {}
        for key, path in members.items():
            data = archive.read(key)
            require(path.read_bytes() == data, f"Loose bytes differ {path}")
            hashes[key] = sha256(data).hexdigest()
        return dict(sorted(hashes.items()))


def compare(game, full, assets, overlay, trial_assets):
    with ExitStack() as stack:
        base = Archive(game / "Update3.pac", stack)
        old = Archive(game / "Update4.pac", stack)
        delta = Archive(overlay, stack)
        final = Archive(full, stack)
        loose = loose_members(final, assets)
        trial = loose_members(delta, trial_assets)
        keys = set(base.members) | set(old.members) | set(delta.members)
        require(keys == set(final.members), f"Missing or unexpected effective members {sorted(keys ^ set(final.members))[:8]}")
        changes, hashes = {}, {}
        differences = []
        for key in sorted(keys):
            expected = final.read(key)
            require(loose[key].read_bytes() == expected, f"Full PAC differs from loose file {key}")
            previous = old if key in old.members else base
            if key in delta.members:
                effective = delta.read(key)
                require(effective == trial[key].read_bytes(), f"Trial loose bytes differ {key}")
                hashes[key] = sha256(effective).hexdigest()
                before = previous.read(key) if key in previous.members else None
                if before != effective:
                    changes[key] = {"previous": sha256(before).hexdigest() if before is not None else None,
                                    "current": hashes[key]}
            else:
                effective = previous.read(key)
            if effective != expected:
                differences.append(key)
        require(not differences, f"{len(differences)} effective resource differences {differences[:32]}")
        return len(keys), hashes, changes

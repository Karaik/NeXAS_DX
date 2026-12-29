"""Validate the menu tree independently from the Java assembler and the old flat installation."""
import struct

from pac import require

# Numeric IDs are stable across save versions. Only the list order defines a parent.
HEAD = struct.Struct("<6i")
PAID = (
    (307, "追加耐久ゲージ１", 500, "耐久力ブロック"),
    (308, "追加耐久ゲージ２", 1000, "耐久力ブロック"),
    (309, "追加ブースター１", 500, "ブースター"),
    (310, "追加ブースター２", 1000, "ブースター"),
)
CAMERA = (
    (311, "戦闘カメラ距離", 2),
    (312, "ワイド", 3),
    (313, "超ワイド", 3),
    (314, "空中の自機追従", 1),
)


def verify_plugins(read, stock):
    original = (stock / "PlugIn.dat").read_bytes()
    table = read("plugin.dat")
    order = read("pluginlist.dat")
    old_order = (stock / "PlugInList.dat").read_bytes()
    require(table.startswith(original) and table.endswith(b"\0"), "Changed original plug-in IDs")
    require(order[:8] == old_order[:8] and (len(order) - 8) % 4 == 0, "Invalid plug-in list")
    ids = [row for row, in struct.iter_unpack("<I", old_order[8:])]
    position = len(original)

    def verify(header, title, parent=None):
        nonlocal position
        expected = HEAD.pack(*header) + title.encode("cp932") + b"\0"
        require(table.startswith(expected, position), f"Invalid price, type or title for {title}")
        position += len(expected)
        end = table.index(0, position)
        text = table[position:end].decode("cp932")
        require(text and (not header[-1] or str(header[-1]) + "コイン" in text), f"Missing description for {title}")
        position = end + 1
        prefix = f"【{parent}】" if parent else ""
        name = f"{prefix}【{title}】.png"
        picture = read(name.casefold())
        size = (64, 48) if parent else (80, 60)
        require(len(picture) >= 24 and picture.startswith(b"\x89PNG\r\n\x1a\n")
                and struct.unpack_from(">II", picture, 16) == size, f"Incorrect plug-in artwork {name}")

    def insert(after, *children):
        start = ids.index(after) + 1
        ids[start:start] = children

    verify((1, 1, 1, 1, 1, 0), "自機の早期退場")
    insert(36, 306)
    # Older 127-unit games can still be checked before upgrading or rolling back.
    tree = len(order) == len(old_order) + 9 * 4
    if position < len(table):
        for _, name, price, parent in PAID:
            verify((3 if tree else 1, 1, 0, 0, 0, price), name, parent if tree else None)
        if tree:
            insert(15, 309, 310)
            insert(24, 307, 308)
            for _, name, kind in CAMERA:
                parent = "戦闘カメラ距離" if kind == 3 else None
                verify((kind, 1, int(parent is None), 1, 0, 0), name, parent)
            insert(45, *(ident for ident, _, _ in CAMERA))
        else:
            insert(306, *(ident for ident, *_ in PAID))
    actual = [row for row, in struct.iter_unpack("<I", order[8:])]
    require(position == len(table) and ids == actual, "Unexpected extra plug-in or menu order")
    return tree

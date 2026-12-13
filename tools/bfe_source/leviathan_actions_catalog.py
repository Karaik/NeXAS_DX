"""Player equipment for the two Leviathans, preserving each disc WAZ order."""
from prepare import require
from trio_actions_catalog import title


ROSTER = {
    "LEVIATHAN": ("BLV", [7, 1, 0, 10, 2, 5, 3, 8, 6, 9, 14, 4], 12),
    "LEVIATHAN2": ("BL2", [7, 1, 0, 10, 2, 5, 3, 8, 6, 9, 16, 15], 12),
}

# Kou equipment template, DX heat and original Japanese menu copy. The shared
# names below describe a move, never a choice between the two disc WAZ files.
MOVES = {
    "星": (44, 13, "外殻を閉じて跳び上がり、落下と同時に周囲へ衝撃波を放つ。"),
    "月": (28, 12, "障壁をまとって突進し、周囲に衝撃波を放つ。"),
    "花": (72, 15, "相手を追いかけるウイルス弾を放つ。着弾すると小さな弾が次々と生まれる。"),
    "虹": (95, 14, "前方にうねるレーザーを照射し、射線上の相手に連続でダメージを与える。"),
    "無": (43, 8, "残像を残して斜め前方へ跳ぶ。空中からの攻撃につなげよう。"),
    "雷": (88, 10, "左右から交互に電撃弾を放つ。弧を描いて相手を追い詰める。"),
    "光": (84, 18, "光球を五発撃ち上げる。上空から相手を引き寄せ、爆発に巻き込む。"),
    "殻": (21, 6, "全身を障壁で覆い、周囲の相手を巻き込む。近距離での連撃の起点に。"),
    "闇": (66, 12, "左右へ闇の弾を連射する。弾は旋回しながら相手に迫る。"),
    "魂": (71, 16, "四つの光球を展開する。相手に接近してから一斉に解き放とう。"),
    "幻": (26, 6, "残像を残し、前方へ素早く移動する。接近してすぐに攻撃に移れる。"),
    "夢": (47, 5, "その場で一気に上昇する。足元に迫る攻撃をかわし、空中戦に持ち込む。"),
    "揺": (27, 6, "残像を残して横に移動する。射線を外し、相手の側面へ回り込もう。"),
    "永遠の世界": (117, 80, "外殻を開いて周囲の相手を引き寄せる。間近まで引き込むと強烈な一撃を加える。"),
    "安らぎの歌": (141, 80, "光を集めて巨大なレーザーを放つ。射線上の相手を巻き込み、連続で攻撃する。"),
    "輪廻": (135, 80, "外殻を開いて爆発する光弾を連射し、最後に全方位へ一斉に放つ。"),
    "糸": (95, 18, "前方に三本のレーザーを同時に放つ。相手の逃げ道をふさごう。"),
}
TRAPS = {
    "LEVIATHAN": (109, 12, "足元に雷の罠を仕掛けて跳び上がる。相手が近づくと地面から雷が走る。"),
    "LEVIATHAN2": (109, 12, "足元に雷の罠を仕掛けて後退する。追いかけてくる相手を狙おう。"),
}


def catalog(mech, sources):
    prefix, normal, fc = ROSTER[mech]
    weapons = []
    for i, skill in enumerate(sources[mech]):
        name, info = title(skill), skill["header"]
        template, heat, description = TRAPS[mech] if name == "惑" else MOVES[name]
        require(len(name.encode("cp932")) <= 39 and description.encode("cp932"), name)
        super_move = info["group"] == 1
        require(skill["index"] == i and super_move == (113 <= template <= 150) == (heat == 80), name)
        weapons.append(dict(name=name, description=description, source=mech, sourceIndex=i,
                            template=template, kind=info["kind"], skill=12 + i, code=prefix + f"{i:03}",
                            fc=super_move, heat=heat, heatMin=0 if super_move else max(1, round(heat / 3))))
    expected = set(MOVES) | {"惑"}
    if mech == "LEVIATHAN":
        expected -= {"永遠の世界", "糸"}
    require(len(weapons) == len(expected) and {w["name"] for w in weapons} == expected, mech)
    require(len(normal) == len(set(normal)) == 12 and not any(weapons[i]["fc"] for i in normal)
            and weapons[fc]["fc"], f"Invalid initial loadout for {mech}")
    return dict(file=mech.title() + ".waz", initializer=12 + len(weapons),
                weapons=weapons, loadout=normal, fc=fc)

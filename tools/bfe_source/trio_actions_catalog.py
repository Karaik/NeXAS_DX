"""Kou.mek template indices and equipment text for the SLPM-65904 CPU arsenals.

The disc only contains player equipment descriptions for Tooru. These short descriptions
are based on the enemy WAZ events, hit phases, projectiles and firing patterns.
"""
import unicodedata

from prepare import require


ROSTER = {
    "GENHA": ("BGH", None, [0, 1, 2, 3, 4, 7, 5, 8, 12, 10, 11, 16], 17),
    "YAGISAWA": ("BYS", "YAGISAWA_MOGI", [0, 1, 7, 8, 6, 12, 9, 10, 11, 17, 18, 29], 23),
    "BACHELOR": ("BBC", "BACHELOR_BOSS", [0, 1, 2, 3, 4, 18, 5, 6, 7, 8, 9, 24], 17),
}

# Each source block is ordered by the zero-based WAZ index on the disc. Duplicates
# in a secondary source are deliberately absent. Their names are checked below.
EQUIPMENT = {
    "GENHA": {
        0: (0, "素早く突きを放つ。連続攻撃の起点に向く。"),
        1: (1, "正面に深く突き込む。突きからの追撃に使いやすい。"),
        2: (2, "二段の打撃で相手を浮かせる。空中で追撃しよう。"),
        3: (47, "相手を打ち上げ、自らも跳び上がって追撃する。"),
        4: (48, "一気に間合いを詰め、すれ違いざまに斬りつける。"),
        5: (30, "正面の相手を鋭い刃で斬り払う。"),
        6: (35, "刃を振り抜き、重い一撃を叩き込む。"),
        7: (26, "地を這うように突進し、足元を斬り払う。"),
        8: (36, "回転しながら突進し、巻き込んだ相手を何度も斬る。"),
        9: (33, "素早く回転して連続で斬りつける。密着して使うと効果的。"),
        10: (88, "地を這って相手に迫り、接触すると爆発する弾を放つ。"),
        11: (75, "正面に砲弾を撃ち込む。着弾時の爆風でも攻撃できる。"),
        12: (18, "回転する刃を前方に飛ばし、相手を切り刻む。"),
        13: (18, "左右に回転刃を放ち、相手の進路をふさぐ。"),
        14: (18, "周囲に次々と回転刃を放つ。複数の敵を相手にする時に有効。"),
        15: (18, "目の前を斬りつけ、さらに地面から棘を突き出す。"),
        16: (109, "地雷を設置する。追ってくる相手を爆風に巻き込もう。"),
        17: (113, "打ち上げた相手に空中で連撃を浴びせ、強烈な一撃で締めくくる。"),
        18: (127, "高速で斬り込み、回転する刃に相手を巻き込んで斬り飛ばす。"),
        19: (137, "巨大な回転刃を放つ。相手を切り刻んだ後、爆発する。"),
        20: (121, "次々と地面を貫く棘で、前方の相手を串刺しにする。"),
        21: (137, "大量のゴキブリ弾を連射する。逃げる相手を弾幕で追い詰める。"),
        22: (109, "ワイヤーを伸ばして相手を捕らえる機雷を射出する。"),
        23: (144, "全方位にワイヤーマインを放ち、周囲の敵を一網打尽にする。"),
    },
    "YAGISAWA": {
        0: (0, "最小限の動作で拳を突き出す。手早く連続攻撃に移れる。"),
        1: (23, "踏み込んで肘を叩き込む。短打に続けて使いやすい。"),
        2: (5, "両手で力強く打ち込み、相手を突き飛ばす。"),
        3: (13, "掌を振り下ろし、浮いた相手を叩き落とす。"),
        4: (1, "身をひねり、拳の甲で鋭く打ち払う。"),
        5: (4, "振り向きざまに後ろ蹴りを叩き込む。"),
        6: (9, "一気に踏み込み、全身の力を込めた一撃を放つ。"),
        7: (2, "掌で相手を浮かせ、続けてもう一撃を加える。"),
        8: (49, "下から突き上げ、相手を高く打ち上げる。"),
        9: (27, "踏み込みと同時に素早い二段蹴りを放つ。"),
        10: (6, "間合いを詰め、正面の相手に拳の連打を浴びせる。"),
        11: (54, "蹴り上げた相手を空中で追い、落下しながら蹴り込む。"),
        12: (52, "鋭い踏み切りで一気に間合いを詰め、飛び蹴りを放つ。"),
        13: (43, "軽やかに宙を舞い、連続で蹴りを繰り出す。"),
        14: (57, "宙に飛び上がり、勢いをつけて相手に蹴りかかる。"),
        15: (5, "両腕を突き出して前方の相手を打ち抜く。"),
        16: (21, "気を練って身を固め、そのまま体当たりを仕掛ける。"),
        17: (66, "五つの気弾を扇状に放ち、正面の広い範囲を攻撃する。"),
        18: (74, "地を走る気を放つ。進路に沿って次々に爆発が起きる。"),
        19: (135, "左右の掌から交互に気弾を撃ち出し、連続で爆発させる。"),
        20: (74, "広がる衝撃波を前方に放ち、進路上の敵を薙ぎ払う。"),
        21: (83, "気を刃のように研ぎ澄まし、正面の相手に向けて放つ。"),
        22: (113, "相手を突き上げ、続けて強烈な光の奔流を浴びせる。"),
        23: (115, "相手の懐へ飛び込み、拳と蹴りを織り交ぜた五連撃を放つ。"),
        24: (70, "八方に気を放ち、周囲の敵を爆発に巻き込む。"),
    },
    "YAGISAWA_MOGI": {
        1: (5, "踏み込んで両掌を叩きつける。間合いの近い相手に有効。"),
        6: (25, "体を寄せ、肩から鋭く当たりにいく。"),
        7: (28, "勢いよく突進し、肩からぶつかって相手を弾き飛ばす。"),
        8: (3, "低く身をかがめ、相手の足元を蹴り払う。"),
        9: (84, "掌に集めた気を弾にして放つ。離れた相手への牽制に。"),
        10: (108, "四つの機雷を放つ。機雷は漂いながら相手を追う。"),
        11: (117, "両掌を突き出し、広がる気の塊で相手に連続攻撃を加える。"),
    },
    "BACHELOR": {
        0: (0, "素早く手刀を打ち込む。近距離での連続攻撃の起点に。"),
        1: (1, "手刀を横に振り抜き、正面の相手を打ち払う。"),
        2: (4, "身をひねって後ろ蹴りを繰り出す。"),
        3: (51, "前方に飛び込み、両足で相手を蹴り飛ばす。"),
        4: (54, "宙返りしながら蹴り上げ、落下する勢いでもう一度蹴り込む。"),
        5: (60, "正面に一発撃ち込む。ビットを展開する前の牽制に使いやすい。"),
        6: (62, "ビームを五連射する。動く相手に追い撃ちをかけよう。"),
        7: (66, "七つの光弾を扇状に放ち、正面の広い範囲を覆う。"),
        8: (100, "左右に展開したビットがガトリングで相手を狙う。"),
        9: (101, "二機のビットが別々の方向からレーザーを照射する。"),
        10: (102, "上空のビットが真下に雷を落とす。"),
        11: (103, "ビットが相手の上空から爆弾を投下する。"),
        12: (100, "二機のビットが相手に吸着して爆発する機雷を放つ。"),
        13: (100, "左右のビットがバズーカ砲を撃ち込む。着弾時の爆風も強力。"),
        14: (103, "接触すると爆発する爆弾をビットから射出する。"),
        15: (104, "ビットが真上に向けて機銃を連射する。空中の相手に有効。"),
        16: (100, "魔法陣からウィルスを呼び出し、相手を襲わせる。"),
        17: (147, "次々にビットを展開し、旋回しながら砲撃を浴びせる。"),
    },
    "BACHELOR_BOSS": {
        2: (52, "ミサイルのように一直線に飛び、相手を蹴り抜く。"),
        3: (54, "相手の頭上から勢いよく踏みつける。"),
        7: (112, "シールドを展開して身を守る。接近を許した時の切り返しに。"),
        17: (100, "四機のビットを同時に展開し、ガトリングで弾幕を張る。"),
        18: (100, "四機のビットで相手を囲み、吸着する機雷を撃ち出す。"),
        19: (103, "四機のビットが一斉にコンタクトボムを放つ。"),
        20: (101, "速度の異なる二組のビットを放ち、時間差でレーザーを照射する。"),
        21: (148, "巨大なオブジェクトを呼び出し、繰り返し相手に叩きつける。"),
        23: (100, "ビットから追尾ミサイルを撃ち出し、逃げる相手を追い詰める。"),
        24: (101, "ビットが電撃を帯びたレーザーで相手を貫く。"),
        25: (100, "左右のビットから特殊な砲弾を放ち、炸裂した弾で周囲を攻撃する。"),
    },
}


def title(skill):
    return unicodedata.normalize("NFC", "".join(
        unicodedata.normalize("NFKC", x) if "\uff61" <= x <= "\uff9f" else x
        for x in skill["header"]["name"].strip()))


def catalog(mech, sources):
    prefix, variant, normal, fc = ROSTER[mech]
    weapons, names = [], set()
    for source in filter(None, (mech, variant)):
        for index, skill in enumerate(sources[source]):
            name, info = title(skill), skill["header"]
            if name in names:
                require(index not in EQUIPMENT[source], f"Duplicate {source}/{index} {name}")
                continue
            names.add(name)
            template, description = EQUIPMENT[source][index]
            require(len(name.encode("cp932")) <= 39, name)
            super_move = info["group"] == 1
            require(super_move == (113 <= template <= 150), f"Template category {name}")
            # Keep light attacks in Tooru's 3..9 range. For CPU-only moves the disc
            # often charges the entire bar even for a normal deployable.
            heat = 80 if super_move else max(3, min(18 if info["kind"] == 0 else 24,
                                                    round((info["heat"] or 30) * 0.30)))
            weapons.append(dict(name=name, description=description, source=source, sourceIndex=index,
                                template=template, kind=info["kind"], skill=12 + len(weapons),
                                code=prefix + f"{len(weapons):03}", fc=super_move, heat=heat,
                                heatMin=0 if super_move else max(1, round(heat / 3))))
    require(len(normal) == len(set(normal)) == 12 and not any(weapons[i]["fc"] for i in normal)
            and weapons[fc]["fc"], f"Invalid initial loadout for {mech}")
    return dict(file=mech.title() + ".waz", initializer=12 + len(weapons),
                weapons=weapons, loadout=normal, fc=fc)

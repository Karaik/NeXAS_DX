"""PS2 bonus roles. Keys are equipment slots, not shared WAZ projectile numbers."""
from dataclasses import dataclass

from trio_actions_tuning import timing_limits


@dataclass(frozen=True)
class Specialty:
    slots: frozenset
    heat_percent: int
    direct_percent: int
    startup: int
    recovery: int


# Shared bullets remain byte-for-byte common. Ranged roles gain cheaper,
# faster casts. Only a hit owned by the actor can receive a damage bonus.
ROLES = {
    # Shindou pushes through close range with the neck, guitar and rapid fire.
    "Shindou": (
        Specialty(frozenset((1, 3, 8, 18, 20, 21, 24)), 72, 112, 4, 5),
        Specialty(frozenset((34, 36, 40)), 75, 100, 5, 5),
        Specialty(frozenset((72, 76, 78)), 85, 105, 10, 8)),
    # Kiyoka's long-range satellite fire has a cheap close-range fan escape.
    "Kiyoka": (
        Specialty(frozenset((19, 24)), 65, 110, 3, 4),
        Specialty(frozenset((31, 32, 39, 50, 51, 52, 53, 54)), 64, 106, 5, 5),
        Specialty(frozenset((83, 84)), 80, 100, 9, 8)),
    # Hiyori alternates short melee strings with independent support units.
    "Hiyori": (
        Specialty(frozenset((2, 9, 17, 20, 21, 23, 24, 25)), 62, 106, 3, 4),
        Specialty(frozenset((58, 60, 61)), 57, 100, 4, 4),
        Specialty(frozenset((67, 72)), 82, 105, 8, 7)),
    # Fau pins a target with a stun or vortex before a heavy needle strike.
    "Fau": (
        Specialty(frozenset((17, 19, 23, 24, 25)), 62, 109, 3, 4),
        Specialty(frozenset((20, 21)), 80, 115, 5, 6),
        Specialty(frozenset((59, 62)), 72, 100, 5, 5),
        Specialty(frozenset((72, 82)), 84, 108, 10, 8)),
}


def specialty(actor, slot):
    return next((role for role in ROLES[actor] if slot in role.slots), None)


def tune(actor, slot, heat):
    role = specialty(actor, slot)
    return max(3, (heat * role.heat_percent + 50) // 100) if role else heat


def direct_power(actor, slot, power):
    role = specialty(actor, slot)
    return (power * role.direct_percent + 50) // 100 if role and power > 0 else power


def event_limits(skill, item, actor, slot):
    limits = timing_limits(skill, item)
    role = specialty(actor, slot)
    if not role:
        return limits
    events = [event for phase in skill["phases"] for event in phase["events"]]
    active = [i for i, event in enumerate(events) if event["attack_rects"] or event["flags"] & 8]
    if not active:
        return limits
    # Compress only the wind-up and recovery. Leave every moving hitbox,
    # emission, loop, landing and gap between attacks on the original timeline.
    for i, event in enumerate(events):
        if id(event) not in limits or active[0] <= i <= active[-1]:
            continue
        cap = max(2, role.startup // active[0]) if i < active[0] else role.recovery
        limits[id(event)] = min(limits[id(event)], cap)
    return limits


# These fixed-level MEKs have no experience progression. Explicit names also
# distinguish the source variants that share a slot with Tooru's weapons.
TEXT = {
    "ローキック": "足元を払う下段蹴り。倒れた相手にも届くので、起き上がる前に追撃できる。",
    "スタンロッド": "帯電したロッドを突き出す。相手の動きが止まったら、強い一撃を重ねよう。",
    "まじかる☆孫の手": "孫の手を伸ばして相手をしびれさせる。止まったところへハンマーを振り下ろそう。",
    "スタンランプ": "ランプを押し当てて相手をしびれさせる。動きを止めてから注射器で追撃しよう。",
    "ローズネック": "一歩踏み込み、ローズネックをまっすぐ突き出す。拳の届かない間合いで狙おう。",
    "ビームソード": "光の刃で正面を横に払う。近くで左右に動く相手を巻き込める。",
    "ビームメス": "光のメスを横に振り、正面を切り払う。横へ逃げる相手を近距離で捉えよう。",
    "フライングV": "フライングＶを大きく振り下ろす。少し間を空けて、倒れた相手を狙おう。",
    "まじかる☆ハンマー": "ハンマーを頭上から振り下ろして地面を叩く。倒れた相手への追撃にも使える。",
    "注射器クラッシュ": "巨大な注射器を真下に振り下ろす。寝かせた相手に少し離れてから叩き込もう。",
    "MSG": "ＭＳＧを斜め上へ突き出す。相手を浮かせてから、その下に潜り込んで狙おう。",
    "まじかる☆ランス": "槍を斜め上へ突き上げる。間合いを詰めれば地上の相手にも連続で当たる。",
    "ニードルアッパー": "鋭い針で下からすくい上げる。浮かせた相手に下から追撃を重ねよう。",
    "ガトリングロッド": "踏み込んでロッドを連続で叩き込む。相手を近くに残せるので次の一撃に移りやすい。",
    "まじかる☆ロッド": "相手との距離を詰めながら、ロッドで素早く連打する。近距離の連撃のつなぎに。",
    "ガトリングプラント": "間合いを詰め、プラントで立て続けに攻撃する。最後の一撃からメスで追い打ちを。",
    "稲妻リーチ棒": "相手を追いながらリーチ棒を左右から叩き込む。横に動く相手にも向きを合わせる。",
    "ハリセン": "相手に駆け寄ってハリセンで左右から連打する。間合いに入ってきた敵の迎撃に。",
    "まじかる☆ミニハンマー": "両手の小さなハンマーを交互に振る。敵を追いかけながら間合いを詰められる。",
    "メス": "相手の動きに合わせて踏み込み、左右のメスで素早く切りつける。",
    "ダブルセイバー": "両端に刃のついた棒を回し、近くの相手を何度も切る。地上で動きを止めてから狙おう。",
    "まじかる☆セイバー": "セイバーを回して周囲を切り払う。地上で足を止めた相手に連続で当てよう。",
    "体温計": "長い体温計を振り回して連続で叩く。スタンランプで相手を止めてから使うと当てやすい。",
    "モーニングスター": "分銅のついたワイヤーを前方へ伸ばす。離れた相手に先端を当てよう。",
    "エネルギーフィールド": "前方にエネルギーの塊を放つ。広い範囲を覆い、飛んでくる弾を打ち消せる。",
    "バズーカ砲": "前方へ砲弾を発射する。着弾時の爆風に周囲の敵も巻き込む。",
    "ホーミングミサイル": "敵を追尾するミサイルを放つ。障害物の少ない場所で、横に動く敵を狙おう。",
    "ラインレーザー": "前方に一直線のレーザーを撃つ。敵を貫通しないので、狙う相手と正面で向き合おう。",
    "ブロックバリア": "前方に電子の柱を立て、飛んでくる弾を防ぐ。敵に当てるより射撃をしのぐのに向く。",
    "グリガント・MSG": "ＭＳＧを斜め上へ何度も突き上げる。根元から当てて相手を逃がさないようにしよう。",
    "まじかる☆超ランス": "巨大な槍で相手を何度も突き上げる。密着してから放つと連続で当てやすい。",
    "グリガント・ニードル": "長い針で斜め上へ連続で突き上げる。至近距離で相手の足元から狙おう。",
    "ガトリング T-180": "ガトリング砲で正面に長い弾幕を張る。相手の進路を読んで連射を浴びせよう。",
    "ガトリング T-90": "ガトリング砲で正面を集中的に撃つ。相手の動きを止めてから連射を重ねよう。",
}


def description(name, default):
    return TEXT.get(name, default)

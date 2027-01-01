"""Check the maintained player tables against the packaged campaign, without a game session."""
from collections import defaultdict
import json
import re
import unittest

from nightmare_assets import BHE, ROOT, STOCK, TRACKS, music_rows

DOCS = ROOT / "docs/project-deep-dive/bhe-playable-rework"
STAGE = ROOT / "src/main/resources/stage"
# Short names in the Japanese roster columns, indexed by actual MEK, not the shared menu portraits.
PILOTS = {
    0: "甲", 1: "雅", 2: "レイン（過去）", 3: "レイン", 4: "菜ノ葉", 5: "千夏（凛）",
    6: "千夏（ロータス）", 7: "亜季", 8: "真", 9: "空", 10: "黒空", 11: "ジルベルト", 12: "直樹",
    13: "シゼル", 14: "モホーク", 15: "永二", 16: "勲", 17: "グレゴリー", 18: "トランキライザー",
    19: "ノインツェーン", 21: "ノイ", 22: "クリス", 24: "しずか", 25: "由紀江", 26: "村正",
    50: "ミラージュ", 54: "アーチャン", 91: "ハノマーグⅡ", 103: "赤緒", 104: "月詠",
    105: "ユーリ", 106: "フレイア", 107: "凪", 108: "みさき", 109: "直翔", 110: "カトウ",
    111: "ヴィルヘルム", 112: "礎", 113: "蒼", 114: "透", 115: "ゲンハ", 116: "宗次",
    117: "バチェラ", 118: "クーウォン", 119: "彩音", 120: "月菜", 121: "玲佳", 122: "憐",
    123: "進藤", 124: "清香", 125: "ひよりん", 126: "ファウ",
}


def table(path):
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.startswith("| ") and line.endswith(" |"):
            yield [column.strip() for column in line[1:-1].split("|")]


def names(cell):
    if cell == "—":
        return []
    result = []
    for token in re.split("、| → ", cell.removeprefix("清场后同批 · ")):
        name, _, count = token.partition("×")
        result.extend([name] * int(count or 1))
    return result


class StageGuideTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.stages = json.loads((STAGE / "nightmare.json").read_bytes())["stages"]
        cls.rows = [row for row in table(DOCS / "nightmare-stages.md")
                    if len(row) == 7 and row[0].isdigit()]
        cls.media = list(table(DOCS / "nightmare-bfe-media.md"))

    def test_stage_numbers_maps_music_and_rosters(self):
        entries = (STAGE / "maps.tsv").read_text(encoding="utf-8").splitlines()
        maps = {}
        for line in entries:
            if line and not line.startswith("#"):
                key, _, _, name = line.split("\t")
                maps[int(key)] = name
        dx = list(music_rows((STOCK / "BGM.dat").read_bytes()))
        bhe = list(music_rows((BHE / "bgm.dat").read_bytes()))
        tracks = {i: row[1] for i, row in enumerate(dx + [bhe[index] for index in TRACKS])}
        tracks.update({int(row[0]): row[2] for row in self.media
                       if len(row) == 7 and row[0].isdigit() and 115 <= int(row[0]) <= 124})
        self.assertEqual(list(range(101, 257)), [int(row[0]) for row in self.rows])
        for stage, row in zip(self.stages, self.rows, strict=True):
            with self.subTest(stage=row[0]):
                self.assertEqual(100 + stage["slot"], int(row[0]))
                self.assertEqual(stage["title"], row[1].strip("*"))
                self.assertEqual(stage["level"], int(row[2]))
                self.assertEqual(maps[stage["mapId"]], row[3])
                self.assertEqual([PILOTS[e["mekaId"]] for e in stage["opening"]], names(row[4]))
                self.assertEqual([PILOTS[e["mekaId"]] for wave in stage["waves"] for e in wave["enemies"]],
                                 names(row[5]))
                self.assertEqual(tracks[stage["bgm"]], row[6])

    def test_ps2_arena_numbers_player_coordinates_and_track_reuse(self):
        stages = {100 + s["slot"]: s for s in self.stages}
        tracks = defaultdict(list)
        for number, stage in stages.items():
            tracks[stage["bgm"]].append(str(number))
        arenas = set()
        cues = set()
        for row in self.media:
            if len(row) != 7 or not row[0].isdigit():
                continue
            key = int(row[0])
            if key >= 201:
                arenas.add(key)
                self.assertEqual(key, 200 + int(row[3]))
                self.assertEqual(stages[key]["mapId"], int(row[1]))
                cx, cy = map(int, row[5].split(","))
                if key == 235:
                    # V3 uses Hell361's formation anchor, with the player 400 below.
                    self.assertEqual((1552, 1216), (cx, cy))
                    self.assertEqual((cx, cy), (stages[key]["centerX"], stages[key]["centerY"]))
                    legacy = json.loads((ROOT / "src/test/resources/stage/legacy-235.json").read_bytes())
                    self.assertEqual((cx - 15, cy), (legacy["centerX"], legacy["centerY"] + 400))
                else:
                    self.assertEqual((cx - 15, cy), (stages[key]["centerX"], stages[key]["centerY"] + 400))
            else:
                cues.add(key)
                self.assertEqual(tracks[key], row[4].split("、"))
        self.assertEqual({213, 217, 229, 230, 235}, arenas)
        self.assertEqual(set(range(115, 125)), cues)

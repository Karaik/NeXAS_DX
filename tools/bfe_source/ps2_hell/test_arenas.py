"""Exercise the SLPM-65904 data route directly, without writing any extracted media."""
from collections import Counter
from io import BytesIO
import shutil
import struct
import subprocess
import unittest

import numpy as np
from PIL import Image

from ps2_hell import arenas as maps
from prepare import DISC, Disc
from pilots.trio.sprites import decode_sheet


def decode(raw, codec):
    cmd = ["ffmpeg", "-v", "error", "-nostdin", "-threads", "1", "-f", codec,
           "-i", "pipe:0", "-map", "0:a:0", "-f", "s16le", "pipe:1"]
    pcm = subprocess.run(cmd, input=raw, stdout=subprocess.PIPE, timeout=90, check=True).stdout
    return np.frombuffer(pcm, "<i2").reshape(-1, 2)


def similarity(a, b):
    # ADX and Vorbis are lossy. Compare the samples around each exact join,
    # including the start of the first repeat, without adjusting the delay.
    x, y = a.astype(np.float64), b.astype(np.float64)
    return (x * y).sum() / max(1, np.sqrt((x * x).sum() * (y * y).sum()))


class TableTest(unittest.TestCase):
    def test_map_literals_runs_and_truncation(self):
        self.assertEqual([3, 0, 0, 0, 1], maps._expand(bytes((3, 0, 0, 3, 0, 1, 255)), 1, 5))
        data = struct.pack("<6H", 0, 0, 3, 10, 11, 65535)
        self.assertEqual([0, 0, 0, 10, 11], maps._expand(data, 2, 5))
        for bad in (data[:-1], data + b"x", data[:4], struct.pack("<4H", 1, 1, 65535, 65535)):
            with self.assertRaises(ValueError):
                maps._expand(bad, 2, 5)

    def test_music_order_keeps_the_final_hell_cue_at_115(self):
        self.assertEqual(115, maps.MUSIC[25])
        self.assertEqual(("NXBFHELL", "運命の皮肉", 1178592, 100), maps.BGM_ROWS[0])
        self.assertEqual(set(range(115, 125)), set(maps.MUSIC.values()))
        self.assertEqual(10, len(set(k for k, *_ in maps.BGM_ROWS)))
        self.assertTrue(all(title.encode("cp932") for _, title, _, _ in maps.BGM_ROWS))


@unittest.skipUnless(DISC.exists(), "Use the supplied SLPM-65904 game disc")
class MapCollectionTest(unittest.TestCase):
    def test_actual_game_hell_table_and_all_enemy_slots(self):
        rows = maps.hell_rows(DISC)
        self.assertEqual(list(range(1, 36)), [row["stage"] for row in rows])
        self.assertEqual([22, 22, 2, 22, 22, 23, 24, 23, 23, 23, 7, 21, 23, 20, 22, 22, 21, 24,
                          22, 11, 21, 24, 21, 21, 21, 21, 23, 25, 26, 26, 21, 24, 26, 24, 25],
                         [row["bgm"] for row in rows])
        self.assertEqual(set(range(115, 125)), {r["dxBgm"] for r in rows})
        self.assertEqual([(0, "相馬 透", 1), (74, "リバイアサン", 1), (79, "雪希", 1)],
                         [(e["id"], e["name"], e["count"]) for e in rows[-1]["enemies"]])
        self.assertEqual((1537, 1216), rows[-1]["player"])
        self.assertEqual((945, 816), rows[16]["player"])
        self.assertEqual([73, 74], [e["id"] for e in rows[29]["enemies"]])
        self.assertEqual([20], [e["count"] for e in rows[0]["enemies"]])

    def test_every_tile_camera_and_native_position_survives_dx_conversion(self):
        expected = {
            35: ((3104, 2048), (1552, 1216), {0: 12044, 1: 12788}, 0),
            13: ((1920, 1440), (960, 864), {0: 5020, 1: 580, 3: 5200}, 2),
            17: ((1920, 1440), (960, 816), {0: 3511, 1: 657, 3: 154, 5: 6478}, 2),
            29: ((1600, 1536), (800, 1040), {0: 5616, 1: 400, 3: 2432, 5: 1152}, 4),
            30: ((2000, 1600), (1024, 752), {0: 7625, 1: 1500, 3: 3375}, 0),
        }
        with Disc(DISC) as image:
            read = maps._reader(image)
            for key, (number, code) in zip(maps.MAPS, maps.ARENAS, strict=True):
                with self.subTest(stage=number):
                    size, center, counts, props = expected[number]
                    field = maps.terrain(read(code + ".MAP"))
                    self.assertEqual((size, center, counts, props),
                                     ((field.width, field.height), field.center, Counter(field.flags), len(field.placements)))
                    self.assertTrue(all(field.open_at(*p) for p in (*field.points, center)))
                    self.assertFalse(any(field.open_at(x, y) for x, y in ((-1, 0), (0, 0), (99, -1), size)))
                    data = maps.map_bytes(key, field)
                    self.assertEqual(b"MAPDATA VER-0.90\0", data[:17])
                    cols, rows = struct.unpack_from("<ii", data, 17)
                    self.assertEqual(size, (cols * 16, rows * 16))
                    end = 25 + cols * rows * 10
                    grid = struct.iter_unpack("<iiBB", data[25:end])
                    self.assertTrue(all(row == (i % cols * 16, i // cols * 16, 0, field.flags[i])
                                        for i, row in enumerate(grid)))
                    self.assertEqual((1, *field.camera), struct.unpack_from("<5i", data, end))
                    self.assertEqual(len(field.points), struct.unpack_from("<I", data, end + 20)[0])
                    end += 24
                    stop = end + len(field.points) * 8
                    self.assertEqual(field.points, tuple(struct.iter_unpack("<ii", data[end:stop])))
                    self.assertEqual((1, *center), struct.unpack_from("<3i", data, stop))
                    self.assertTrue(data.endswith((key + "_f.png\0\0").encode()))

    @unittest.skipUnless(shutil.which("ffmpeg"), "FFmpeg decodes the game's own ADX recordings")
    def test_exact_five_original_previews_and_ten_loop_boundaries(self):
        assets = maps.collect(DISC)
        expected = {stem + ".ogg" for stem, *_ in maps.BGM_ROWS}
        for key in maps.MAPS:
            expected.update({key + ".map", key + "_f.png", "T_" + key + ".bmp"})
        self.assertEqual(expected, set(assets))
        with Disc(DISC) as image:
            read = maps._reader(image)
            for key, (_, code) in zip(maps.MAPS, maps.ARENAS, strict=True):
                field = maps.terrain(read(code + ".MAP"))
                native = decode_sheet(read(code + ".MPS")).convert("RGB")
                with Image.open(BytesIO(assets["T_" + key + ".bmp"])) as icon:
                    self.assertEqual(("BMP", (64, 48)), (icon.format, icon.size))
                    self.assertEqual(native.resize(icon.size, Image.Resampling.LANCZOS).tobytes(), icon.tobytes())
                with Image.open(BytesIO(assets[key + "_f.png"])) as floor:
                    self.assertEqual(("PNG", "RGB", (field.width, field.height)),
                                     (floor.format, floor.mode, floor.size))
                    if key == maps.MAP_KEY:
                        self.assertEqual(decode_sheet(read("09_01_F.GRP")).convert("RGB").tobytes(), floor.tobytes())
            for key, adx, start, end in maps._music(image, read):
                with self.subTest(track=key):
                    reference = decode(adx, "adx")
                    out = decode(assets[key + ".ogg"], "ogg")
                    self.assertEqual((end, 2), out.shape)
                    self.assertEqual(end - start, len(out[start:]))
                    self.assertGreater(similarity(reference[:8192], out[:8192]), .96)
                    self.assertGreater(similarity(reference[start:start + 8192], out[start:start + 8192]), .96)
                    joined = np.vstack([out[-2048:], out[start:start + 2048]])
                    original = np.vstack([reference[end - 2048:end], reference[start:start + 2048]])
                    self.assertGreater(similarity(original, joined), .96)


if __name__ == "__main__":
    unittest.main()

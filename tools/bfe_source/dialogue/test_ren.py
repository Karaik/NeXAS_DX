"""Verify the four separate story clips without replacing the Leviathan2 media index."""
import json
from pathlib import Path
import struct
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

from prepare import DISC, ROOT, Disc, digest, publish
from dialogue.ren import OUTPUT, collect
from dialogue.voices import archive_index, decode_lv, ffmpeg, script_index


class RennStoryTest(unittest.TestCase):
    def test_disc_cues_and_published_audio(self):
        expected = {
            "108472": ("REN03.BIN", 2480, 54, 10662, "うんっ！", 6430, 29374),
            "109682": ("REN37.BIN", 2514, 181, 49705, "うん……！", 9054, 29969),
            "109196": ("REN27.BIN", 2504, 34, 10937, "待って……！", 7934, 29969),
            "108491": ("REN05.BIN", 2482, 19, 5051, "あっ………！", 6481, 18076),
        }
        with Disc(DISC) as disc:
            files = collect(disc)
            self.assertEqual({"renn-story.json", *(f"RennStory{k}.ogg" for k in expected)}, files.keys())
            self.assertEqual(0, publish(OUTPUT, files, check=True))
            meta = json.loads(files["renn-story.json"])
            self.assertEqual("Leviathan2", meta["role"])
            self.assertEqual(6, meta["anchor"]["speaker"])
            self.assertIn("水坂 憐", meta["anchor"]["text"])
            self.assertEqual(list(expected), [c["id"] for c in meta["clips"]])
            members = archive_index(disc)
            scripts = {m.index: m for m in disc.allpac()}
            for clip in meta["clips"]:
                code = clip["id"]
                with self.subTest(id=code):
                    self.assertEqual(expected[code], tuple(clip[k] for k in (
                        "script", "scriptIndex", "line", "textOffset", "dialogue", "index", "samples")))
                    self.assertEqual(6, clip["speaker"])
                    script = scripts[clip["scriptIndex"]]
                    self.assertEqual(clip["script"], script.name)
                    offset = clip["textOffset"]
                    line = disc.read(script)[offset:].split(b"\0", 1)[0].decode("cp932")
                    self.assertEqual(clip["text"], line)
                    bank, member = members[code]
                    self.assertEqual("VOICE2", bank)
                    self.assertEqual((bank, member.index, member.offset, member.size),
                                     (clip["bank"], clip["index"], clip["offset"], clip["size"]))
                    raw = disc.read(member)
                    self.assertEqual(digest(raw), clip["lvSha"])
                    self.assertEqual(clip["samples"] * 2, len(decode_lv(raw)))
                    self.assertEqual(round(clip["samples"] / 24000, 3), clip["seconds"])
                    ogg = (OUTPUT / clip["audio"]).read_bytes()
                    self.assertEqual(digest(ogg), clip["oggSha"])
                    self.assertEqual((1, 24000), struct.unpack_from("<BI", ogg, ogg.index(b"\x01vorbis") + 11))
                    decoded = ffmpeg(ogg, "-f", "ogg", "-i", "pipe:0", "-f", "s16le")
                    self.assertTrue(any(decoded))
                    self.assertLessEqual(abs(len(decoded) // 2 - clip["samples"]), 1024)

    def test_reject_different_speaker(self):
        with Disc(DISC) as disc:
            rows = script_index(disc)
            rows["108472"]["speaker"] = 0
            with patch("dialogue.ren.script_index", return_value=rows), self.assertRaisesRegex(ValueError, "108472"):
                collect(disc)

    def test_conflict_never_changes_existing_media(self):
        work = ROOT / "target/bfe-second-tmp/renn-voice"
        work.mkdir(parents=True, exist_ok=True)
        with TemporaryDirectory(dir=work) as tmp:
            folder = Path(tmp)
            index = folder / "media.json"
            index.write_bytes(b"untouched")
            (folder / "renn-story.json").write_bytes(b"previous")
            with self.assertRaises(FileExistsError):
                publish(folder, {"RennStory108472.ogg": b"audio", "renn-story.json": b"new"})
            self.assertEqual(b"untouched", index.read_bytes())
            self.assertEqual(b"previous", (folder / "renn-story.json").read_bytes())
            self.assertFalse((folder / "RennStory108472.ogg").exists())


if __name__ == "__main__":
    unittest.main()

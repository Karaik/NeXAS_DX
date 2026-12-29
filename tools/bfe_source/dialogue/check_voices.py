import unittest

from prepare import DISC, Disc
from dialogue import voices as story_voice


@unittest.skipUnless(DISC.exists(), "Requires the local SLPM-65904 disc")
class StoryVoiceTest(unittest.TestCase):
    def test_story_uses_speaker_zero_and_not_the_tr_narration(self):
        with Disc(DISC) as disc:
            scripts = story_voice.script_index(disc)
        intro = scripts["578016"]
        self.assertEqual((intro["script"], intro["speaker"]), ("TSUKINA06.BIN", 0))
        self.assertIn("相馬透です", intro["text"])
        self.assertIn("相馬透だ", scripts["624040"]["text"])
        self.assertEqual(scripts["TR0001"]["speaker"], 19)
        self.assertEqual(scripts["TR0012"]["speaker"], 19)
        self.assertEqual(scripts["100000"]["speaker"], 3)
        self.assertTrue(all(scripts[key]["speaker"] == 0 for key in story_voice.PICKS))

    def test_lv_mzx_odd_length_and_both_archives(self):
        with Disc(DISC) as disc:
            members = story_voice.archive_index(disc)
            for name, samples in (("TR0001", 0x20c5f), ("578016", 42444), ("630062", 57003)):
                raw = disc.read(members[name][1])
                pcm = story_voice.decode_lv(raw)
                self.assertEqual(2 * samples, len(pcm))
                self.assertTrue(any(pcm))
                with self.assertRaises((ValueError, IndexError)):
                    story_voice.decode_lv(raw[:64])


class ProofTest(unittest.TestCase):
    def test_only_menu_dispatch_to_same_voice_and_one_success_is_a_selection(self):
        from dialogue.coverage import audit
        clip = dict(id="500008", script="JYOSYO01.BIN", text="よし、仕掛けるぞ", scene="select",
                    ordinal=20, audio="TooruStory500008.ogg")
        base = dict(playSeq=2, group=41, voiceNo=20, dispatchSeq=1, association="menu_table",
                    fileName="TooruStory500008", sample="0x1", tick=300)
        dispatch = dict(type="background_voice_dispatch", row=6, category=0, ordinal=0, dispatchSeq=1,
                        table=dict(defaultGroup=41))
        load = dict(base, type="background_voice_clip", loaded=True)
        play = dict(base, type="background_voice_audio", volume=-10000, hresult=0)
        result = audit([dispatch, load, play], [clip], False)
        self.assertEqual(len(result["selections"]), 1)
        self.assertFalse(result["issues"])
        self.assertTrue(audit([dispatch, load, play, play], [clip], False)["issues"])
        self.assertTrue(audit([dispatch, play], [clip], False)["issues"])
        self.assertTrue(audit([dispatch, load, dict(play, hresult=-1)], [clip], False)["issues"])
        self.assertTrue(audit([dispatch, load, dict(play, fileName=None)], [clip], False)["issues"])
        self.assertTrue(audit([dispatch, load, dict(play, sample=None)], [clip], False)["issues"])
        self.assertTrue(audit([dispatch, load, play], [clip], True)["issues"])


if __name__ == "__main__":
    unittest.main()

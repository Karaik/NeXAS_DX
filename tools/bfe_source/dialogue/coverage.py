"""Reconcile Tooru's story clips with the actual per-case DirectSound observations."""
import argparse
from collections import Counter
import json
from pathlib import Path

from dialogue.voices import WORK


def audit(events, clips, alternate):
    expected = {c["ordinal"]: c for c in clips
                if c["ordinal"] is not None and c["scene"].endswith("_alt") == alternate}
    loaded, tables, selections, plays, issues = {}, {}, Counter(), [], []
    for event in events:
        kind = event["type"]
        if kind == "background_voice_dispatch" and event["table"].get("defaultGroup") == 41:
            tables[event["dispatchSeq"]] = event
        if kind not in ("background_voice_clip", "background_voice_audio") or event["voiceNo"] < 20:
            continue
        seq, ordinal = event["playSeq"], event["voiceNo"]
        sample = (event.get("fileName"), event.get("sample"), event["group"], ordinal)
        if kind == "background_voice_clip":
            if event["loaded"]:
                loaded[seq] = sample
            continue
        clip = expected.get(ordinal)
        if not clip or event["group"] != 41 or not sample[0] or sample[0] + ".ogg" != clip["audio"]:
            issues.append([seq, "wrong file or bank"])
            continue
        if (not sample[1] or sample[1] == "0x0" or loaded.pop(seq, None) != sample
                or event["hresult"] < 0 or event["volume"] != -10000):
            issues.append([seq, "missing load, failed Play or unconfirmed mute"])
            continue
        actor = event.get("actor") or {}
        dispatch = event.get("dispatchSeq")
        table = tables.get(dispatch, {})
        if event.get("association") == "menu_table":
            if ordinal != 20 or table.get("row") != 6 or table.get("category") != 0 or table.get("ordinal") != 0:
                issues.append([seq, "unexpected menu selection"])
                continue
            selections[dispatch] += 1
        elif actor.get("meka") != 10 or (
                ordinal == 21 and actor.get("skill") != 99 or
                ordinal != 21 and table.get("row") != {20: 6, 22: 11, 23: 12}.get(ordinal)):
            issues.append([seq, "wrong actor or trigger"])
            continue
        plays.append(dict(id=clip["id"], script=clip["script"], text=clip["text"], file=clip["audio"],
                          tick=event["tick"], playSeq=seq, dispatchSeq=dispatch, skill=actor.get("skill"),
                          row=table.get("row"), trigger=event["association"], hresult=event["hresult"]))
    for seq, table in tables.items():
        if table.get("argsRaw", [1])[0] == 0 and table["row"] == 6 and selections[seq] != 1:
            issues.append([seq, "expected one play per selection", selections[seq]])
    return dict(plays=plays, selections=dict(selections), issues=issues, loadedOnly=list(loaded))


def events(path):
    with path.open(encoding="utf-8") as stream:
        for line in stream:
            if "background_voice_" not in line:
                continue
            message = json.loads(line).get("message", {})
            if message.get("type") == "send":
                yield message["payload"]


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("logs", nargs="+", type=Path, help="Game case events.jsonl files")
    args = parser.parse_args()
    clips = json.loads((WORK / "story-voice-index.json").read_bytes())["clips"]
    for path in args.logs:
        manifest = json.loads((path.parent / "manifest.json").read_bytes())
        alternate = "Update6.pac" in manifest["game_files"]
        result = audit(events(path), clips, alternate)
        print(json.dumps(dict(case=path.parent.name, alternate=alternate, **result)))

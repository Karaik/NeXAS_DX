"""Read the named release's BatVoice.grp and validate Tooru's two independent groups."""
from contextlib import ExitStack
from io import BytesIO

from pac import Archive, require


def read_groups(data):
    stream = BytesIO(data)

    def number():
        raw = stream.read(4)
        require(len(raw) == 4, "Truncated BatVoice.grp")
        return int.from_bytes(raw, "little")

    def string():
        start = stream.tell()
        end = data.find(b"\0", start)
        require(end != -1, "Unterminated string in BatVoice.grp")
        stream.seek(end + 1)
        return data[start:end].decode("cp932")

    for _ in range(number()):
        string()  # Event label and code
        string()
    groups = {}
    for index in range(number()):
        if not number():
            continue
        string()  # Display name
        code = string()
        clips = []
        for _ in range(number()):
            if not number():
                clips.append(None)
                continue
            string()  # Label
            string()  # Code
            clips.append(string())
        groups[index] = (code, clips)
    require(stream.tell() == len(data), "Trailing data in BatVoice.grp")
    return groups


def check_tooru(path, *, mounted=None):
    """Check that the 05 supplies the reserve and 03 still supplies the active clips."""
    with ExitStack() as stack:
        patch = Archive(path, stack)
        groups = read_groups(patch.read("batvoice.grp"))
        for index, code, count in ((41, "TOORU", 24), (50, "TOORU2", 13)):
            require([i for i, (name, _) in groups.items() if name == code] == [index],
                    f"Missing, duplicate or misplaced {code} group")
            clips = groups[index][1]
            require(len(clips) == count and all(clips) and len(set(clips)) == count,
                    f"Incorrect {code} clip slots")
        active, reserve = groups[41][1], groups[50][1]
        require(active[20:] == ["TooruStory" + n for n in ("500008", "604020", "633004", "743018")],
                "Incorrect TOORU story slots")
        # The PS2 table puts entry (09) before KO (08).
        battle = [f"Tooru{n:02d}11" for n in (1, 2, 3, 4, 5, 6, 7, 9, 8)]
        story = ["TooruStory" + n for n in ("630062", "538030", "646022", "674000")]
        require(reserve == battle + story and set(reserve).isdisjoint(active), "Mixed TOORU/TOORU2 slots")
        for clip in reserve:
            require(clip.casefold() + ".ogg" in patch.members, f"Missing TOORU2 file {clip}")
        if mounted is not None:
            for clip in active:
                require(clip.casefold() + ".ogg" in mounted, f"Missing TOORU file {clip}")
    return dict(defaultBank="TOORU.DAT", group=41, clips=len(active),
                reserve=dict(code="TOORU2", group=50, clips=len(reserve)))

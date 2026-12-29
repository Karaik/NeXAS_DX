"""SLPM-65904 bonus actors · actual title frames, selection art, HUD and voice banks."""
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor
import json
from pathlib import Path
import struct
import subprocess
from types import SimpleNamespace

from PIL import Image, ImageOps

from pilots.neko.sprites import ROSTER
from prepare import Disc, cstring, digest, json_bytes, require, transcode
from prepare_art import png, silhouette
from pilots.trio.media import panels, sprite_pose
from pilots.trio.sprites import decode_sheet

# PSS frames before the English credits cross the faces. The coordinates are
# in the original 640×448 video, prior to the 2× upscale. X anchors put the
# eyes near the centre of DX's 270-pixel left pane, independent of ribbons.
# (frame, NMEKAPNL cell, eye crop, standby/selected frames, action pose, voice count)
ART = {
    "Shindou": (2147, 61, (194, 75, 135), (1, 40), 40, 59),
    "Kiyoka": (1515, 60, (165, 111, 130), (1, 32), 32, 32),
    "Hiyori": (1937, 62, (450, 138, 139), (1, 40), 40, 37),
    "Fau": (1727, 63, (380, 85, 130), (1, 24), 1, 33),
}

# Border paths trace the source art. Preserve the gaps behind hair and arms
# so the selected unit can be seen through them in the game.
OUTLINES = {
    "Shindou": [
        "92,0 310,0 316,56 317,118 299,152 303,115 288,144 271,176 299,193 344,224 338,244 "
        "368,315 321,334 315,361 313,376 363,404 340,416 333,445 335,448 77,448 77,429 54,402 "
        "38,394 25,364 0,354 0,214 34,254 62,220 63,209 120,176 100,150 88,130 80,97 84,54 "
        "69,98 70,114 67,85 71,56",
        "126,172 114,117 147,149 160,154",
    ],
    "Kiyoka": [
        "82,0 388,0 343,26 314,33 281,31 350,75 386,99 422,143 472,222 536,346 384,246 349,208 "
        "382,278 454,332 506,387 547,448 540,448 504,396 475,365 419,324 463,382 481,429 484,448 "
        "474,448 464,402 431,349 393,308 383,300 365,318 370,331 369,346 390,376 374,400 382,413 "
        "350,411 289,448 43,448 49,413 57,389 57,372 62,352 64,337 58,325 64,318 21,293 0,304 "
        "0,292 51,256 0,269 0,203 75,128 72,97 75,74 83,46 97,41 108,22 119,20",
        "142,173 167,186 145,196", "254,196 269,166 302,216",
    ],
    "Hiyori": [
        "291,7 311,1 361,15 379,31 389,19 400,23 406,5 424,15 431,9 440,17 456,0 465,2 475,16 "
        "484,10 495,19 511,12 524,30 549,16 580,7 599,13 593,35 640,55 640,67 591,48 588,57 "
        "603,71 612,103 640,86 640,99 619,115 614,151 619,173 640,185 640,191 610,176 619,207 "
        "640,221 640,233 616,217 630,254 640,269 640,312 614,286 640,331 640,341 600,363 576,360 "
        "586,384 576,395 579,412 607,423 588,448 298,448 306,428 300,407 322,398 325,378 310,369 "
        "319,357 284,331 281,349 293,381 269,361 259,324 256,355 264,374 252,349 252,317 261,293 "
        "242,311 217,347 222,363 215,377 205,354 208,328 229,298 256,275 286,260 310,212 313,186 "
        "275,204 247,237 284,189 320,175 325,162 291,168 259,179 231,200 223,199 256,172 304,157 "
        "312,155 312,133 302,135 296,92 274,59 301,45",
        "313,17 353,33 371,50 325,42", "284,60 300,54 305,83",
        "365,156 381,148 393,194 389,216 366,206 370,177",
        "403,174 430,194 419,196 406,212", "512,191 547,156 560,213 515,229 496,217",
        "563,49 548,54 559,40",
    ],
    "Fau": [
        "280,0 499,0 516,28 523,125 532,196 555,254 612,351 640,414 640,448 590,448 568,399 "
        "567,448 544,448 548,421 529,424 525,448 503,448 507,426 480,440 431,445 431,448 "
        "242,448 249,421 190,448 181,448 243,376 280,292 297,244 318,219 328,145 305,128 "
        "299,148 281,99 266,119 250,81 253,46 266,16",
        "346,149 374,164 359,199 335,204",
    ],
}


def title_poses(disc):
    frames = sorted(item[0] for item in ART.values())
    expr = "+".join(f"eq(n,{frame})" for frame in frames)
    args = ["ffmpeg", "-v", "error", "-nostdin", "-threads", "2", "-f", "mpeg", "-i", "pipe:0",
            "-map", "0:v:0", "-an", "-vf", "select='" + expr + "'", "-fps_mode", "passthrough",
            "-frames:v", "4", "-pix_fmt", "rgb24", "-f", "rawvideo", "pipe:1"]
    raw = subprocess.run(args, input=disc.read(disc.files["BALD_NEK.PSS"]), stdout=subprocess.PIPE, check=True).stdout
    stride = 640 * 448 * 3
    require(len(raw) == stride * len(frames), "Missing BALD_NEK.PSS pilot frames")
    return {f: Image.frombytes("RGB", (640, 448), raw[i * stride:(i + 1) * stride]) for i, f in enumerate(frames)}


def art(name, poses, panel, sprites, model):
    from upscale_meka import upscale
    index, cell, eyes, frames, pose, _ = ART[name]
    role = SimpleNamespace(name=name, panel=cell, eyes=eyes, frames=frames)
    paths = [[tuple(map(int, pt.split(","))) for pt in path.split()] for path in OUTLINES[name]]
    pilot = silhouette(poses[index], paths[0], paths[1:])
    images = panels(role, pilot, panel)
    # Keep both the gameplay HUD strips and the original source large enough
    # for the second selector view. Borders are applied once by MenuOutlines.
    left = max(0, min(pilot.width - 380, eyes[0] - 190))
    stand = pilot.crop((left, 0, left + 380, 448))
    images[name.upper() + "_STAND.png"] = upscale(stand, model)
    for state, (frame, width) in enumerate(zip(frames, (72, 80)), 1):
        icon, _ = sprite_pose(role, sprites, frame)
        # SD bodies are taller than the original 48-pixel cells. Keep the
        # regular form in a single cell, allow the focus state to expand.
        box = (46, 49) if state == 1 else (68, 73)
        small = ImageOps.contain(icon.crop(icon.getbbox()), box, Image.Resampling.LANCZOS)
        thumb = Image.new("RGBA", (width, 96))
        thumb.paste(small, ((width - small.width) // 2, (96 - small.height) // 2))
        images[f"s_{name.lower()}_{state}.png"] = thumb
    mech, source = sprite_pose(role, sprites, pose)
    mech = mech.crop(mech.getbbox())
    while mech.height < 480:
        mech = upscale(mech, model)
    images[name.upper() + "_MEKA.png"] = mech
    height = 385 if name != "Kiyoka" else 342
    width = round(mech.width * height / mech.height)
    return {k: png(v) for k, v in images.items()}, dict(
        stand=[-round((eyes[0] - left) * 462 / 448), -462, 392, 462], meka=[-width // 2, -height - 16, width, height],
        standSources=[f"BALD_NEK.PSS#{index}"], mekaSources=[source], panel=cell, frames=list(frames))


def voice_sources(disc):
    archive = disc.files["VSE.AFS"]
    signature, count = struct.unpack("<4sI", disc.read(archive.child("header", 0, 0, 8)))
    require(signature == b"AFS\0" and 0 < count < 10000, "Invalid VSE archive")
    offsets = disc.read(archive.child("offsets", 0, 8, 8 * (count + 1)))
    aliases = disc.aliases()
    members = defaultdict(list)
    for i in range(count):
        members[aliases[i]].append(archive.child(aliases[i], i, *struct.unpack_from("<II", offsets, 8 * i)))
    return members


def voices(name, table, disc, members):
    # These four DATs contain 13 categories × 8 variants. An empty first byte
    # denotes an unused row even when nonzero bytes follow it.
    require(len(table) == 13 * 8 * 32, "Unexpected voice table for " + name)
    rows, tracks = [], {}
    for slot, (row,) in enumerate(struct.iter_unpack("32s", table)):
        if not row[0]:
            continue
        category, choice = divmod(slot, 8)
        alias = cstring(row)
        key = Path(alias).stem.upper()
        options = members[key]
        require(key not in tracks and len(options) in (1, 2), "Missing or ambiguous voice " + key)
        # Physical last is the additional recording bank, also used for the
        # prior eight BFE ports. Identical duplicate ADX files are encoded once.
        src = options[-1]
        data = disc.read(src)
        tracks[key] = data
        rows.append(dict(alias=alias, category=category, choice=choice, afs=src.index, sourceSha=digest(data),
                         audio=f"Neko_{name}_{slot:03d}.ogg"))
    require(len(rows) == ART[name][-1], "Wrong number of declared voice rows")
    with ThreadPoolExecutor(max_workers=3) as pool:
        result = {}
        for clip, (ogg, duration) in zip(rows, pool.map(transcode, tracks.values()), strict=True):
            result[clip["audio"]] = ogg
            clip.update(seconds=duration, oggSha=digest(ogg))
    return result, rows


def build(iso, root, sprites, weights):
    import torch

    require(digest(weights.read_bytes()) == "8e5e66b0826607d29c038d5b8399b71fe9cc23950eb5ec57be5ab1f865f1ca31",
            "Expected the waifu2x upconv_7 art model")
    torch.set_num_threads(3)
    model = json.loads(weights.read_bytes())
    with Disc(iso) as disc:
        members = {m.name.upper(): m for m in disc.allpac()}
        panel = decode_sheet(disc.read(members["NMEKAPNL.GRP"]))
        poses, afs = title_poses(disc), voice_sources(disc)
        for name, (stem, _, pilot) in ROSTER.items():
            dest = root / name
            dest.mkdir(exist_ok=True, parents=True)
            files, meta = art(name, poses, panel, sprites, model)
            audio, clips = voices(name, disc.read(members[stem + ".DAT"]), disc, afs)
            for filename, payload in {**files, **audio}.items():
                (dest / filename).write_bytes(payload)
            meta.update(role=name, pilot=pilot, clips=clips, source=stem + ".DAT")
            (dest / "media.json").write_bytes(json_bytes(meta))
            print(name, len(clips), "voice clips", flush=True)

"""Recover Tooru's character art from the user's SLPM-65904 disc."""
from io import BytesIO
from pathlib import Path
import argparse
import struct
import subprocess

from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageOps

from prepare import DISC, MEDIA, ROOT, Disc, decode_mzx, digest, publish, require

WORK = ROOT / "target/bfe-tmp/art"

# Original coordinates in ALLPAC's 640 x 480 event illustration VISUAL_119.
STORY = [
    (35,137),(37,128),(40,125),(64,111),(73,105),(85,101),(93,91),(108,90),
    (117,83),(126,80),(131,81),(142,92),(161,92),(167,88),(169,78),(175,71),(186,65),
    (194,63),(203,63),(211,67),(218,76),(222,86),(222,99),(220,107),(220,114),
    (218,109),(218,102),(213,111),(208,115),(212,107),(205,113),(201,110),(198,114),
    (190,117),(181,119),(184,124),(184,145),(188,151),(188,166),(185,170),(181,178),
    (181,183),(174,188),(166,191),(158,202),(153,210),(149,224),(144,227),(147,228),
    (148,235),(145,240),(139,241),(140,248),(135,260),(134,268),(132,267),(133,297),
    (100,308),(94,286),(88,267),(87,251),(78,252),(66,257),(0,319),(0,260),
    (23,237),(35,223),(38,211),(45,204),(40,201),(39,181),(40,170),(35,154)
]
STORY_HOLES = [[(63,166),(65,150),(73,139),(82,136),(97,134),(90,149),(80,156),(77,162),(75,161),(70,166)]]

# Original frame coordinates. Use the clean frame immediately preceding the name animation.
STAND = [
    (89,448),(92,430),(95,426),(116,413),(135,389),(144,385),(151,375),(161,357),
    (165,344),(174,326),(172,311),(174,303),(190,290),(198,259),(206,242),(216,227),
    (220,220),(246,206),(264,192),(269,185),(277,168),(301,139),(309,132),(314,131),
    (308,113),(305,101),(304,83),(307,68),(300,80),(291,101),(285,122),(289,101),
    (295,83),(302,66),(312,45),(302,54),(289,64),(303,50),(317,39),(282,61),
    (304,44),(328,24),(346,12),(359,6),(341,3),(332,3),(340,1),(365,0),(375,3),
    (385,2),(398,2),(407,4),(418,9),(429,16),(438,24),(447,34),(454,44),(460,56),
    (465,68),(468,83),(467,91),(460,110),(458,123),(466,128),(480,132),(493,139),
    (506,152),(516,165),(521,175),(520,193),(532,213),(541,239),(533,229),(527,219),
    (521,218),(505,229),(509,244),(508,248),(496,258),(493,263),(506,263),(514,266),
    (505,301),(515,307),(517,320),(530,340),(541,347),(544,355),(566,384),(573,391),
    (572,398),(570,400),(577,416),(582,426),(589,436),(592,448),(579,448),(571,439),
    (577,448),(548,448),(547,439),(545,448),(529,448),(539,438),(540,434),(532,435),
    (527,432),(525,418),(510,433),(505,428),(497,436),(500,448),(339,448),(278,417),
    (280,399),(287,388),(288,377),(273,331),(257,357),(237,378),(217,401),(201,424),
    (163,448)
]
STAND_HOLES = [[(480,380),(500,385),(502,400),(490,416)]]

# ALLPAC MEKACG001. Keep the original pixels and remove the city behind the joints.
MEKA = [
    (49,240),(58,232),(72,224),(61,217),(61,213),(68,211),(78,212),(81,216),
    (86,213),(87,206),(92,198),(98,195),(112,197),(125,181),(127,167),(134,156),
    (132,145),(132,130),(129,121),(129,104),(128,89),(133,81),(139,77),(143,69),
    (154,66),(186,61),(194,66),(196,70),(207,62),(219,57),(220,50),(235,26),
    (239,25),(244,28),(243,34),(232,58),(242,63),(249,72),(252,81),(263,84),
    (263,59),(268,35),(267,29),(270,21),(281,0),(353,0),(353,10),(369,21),
    (378,8),(394,12),(409,18),(417,15),(421,21),(428,12),(433,11),(441,0),
    (455,0),(482,14),(523,38),(553,54),(562,51),(576,62),(595,58),(604,62),
    (611,75),(611,90),(622,92),(631,106),(640,113),(640,157),(635,160),(627,162),
    (622,167),(611,170),(606,175),(578,183),(565,181),(562,174),(566,132),
    (552,128),(544,120),(542,107),(542,94),(516,79),(491,67),(471,60),(445,55),
    (430,48),(423,56),(417,59),(401,81),(391,80),(385,75),(369,86),(373,113),
    (356,122),(340,128),(334,146),(331,154),(348,161),(360,179),(369,168),
    (379,159),(386,159),(399,173),(407,193),(410,204),(419,190),(428,185),
    (436,185),(446,190),(456,201),(462,214),(475,215),(489,221),(486,224),
    (476,223),(477,226),(509,234),(517,233),(566,249),(576,242),(570,238),
    (566,239),(541,202),(555,193),(578,223),(584,223),(592,226),(611,244),
    (621,256),(623,273),(626,278),(620,286),(612,287),(597,294),(578,297),
    (559,291),(544,282),(552,275),(512,276),(509,271),(509,260),(470,253),
    (465,264),(457,272),(449,277),(438,277),(426,274),(415,269),(415,261),
    (402,253),(391,245),(386,250),(375,256),(355,261),(348,259),(363,273),
    (372,282),(376,278),(377,272),(386,269),(393,273),(394,293),(399,292),
    (404,294),(411,307),(410,314),(401,324),(412,331),(423,337),(434,350),
    (431,365),(422,369),(410,378),(398,383),(387,377),(377,368),(379,359),
    (385,354),(380,341),(384,337),(392,340),(391,331),(396,324),(386,319),
    (353,323),(327,334),(298,350),(270,356),(263,370),(260,387),(252,403),
    (244,408),(232,402),(221,387),(212,368),(216,356),(212,343),(213,336),
    (203,318),(202,310),(205,294),(201,283),(199,271),(200,259),(206,255),
    (219,256),(212,244),(216,234),(205,223),(196,218),(185,219),(173,215),
    (163,206),(156,191),(140,206),(134,218),(128,221),(126,231),(121,236),
    (104,238),(103,246),(98,245),(98,239),(94,238),(92,244),(87,243),(89,236),
    (80,235),(53,246)
]
MEKA_HOLES = [
    [(293,177),(313,170),(303,190),(293,193)],
    [(317,267),(326,254),(328,242),(338,244),(341,243),(344,253),(338,249),
     (325,262),(349,282),(347,286),(348,292),(356,303),(314,310),(305,320),
     (285,328),(307,310),(306,305),(298,298),(290,301),(278,287),(285,280),
     (293,281),(300,286),(319,277)]
]


def bitmap(raw):
    require(raw[:6] == b"mrgd00", "Expected MRG image")
    count, = struct.unpack_from("<H", raw, 6)
    parts = []
    for i in range(count):
        sector, extra, _, size = struct.unpack_from("<4H", raw, 8 + i * 8)
        start = 8 + count * 8 + sector * 2048 + extra
        require(0 < size <= len(raw) - start, "Invalid MRG image extent")
        parts.append(raw[start:start + size])
    header = parts[0]
    width, height, tw, th, across, down, kind, _ = struct.unpack_from("<8H", header)
    require(kind in (1, 3) and count == across * down + 1, "Unsupported MRG texture layout")
    image = Image.new("RGBA", (width, height))
    for index, tile in enumerate(parts[1:]):
        content = decode_mzx(tile)
        if kind == 3:
            require(content[:4] == b"HEP\0", "Expected HEP tile")
            pixels = content[32:-1024]
            palette = content[-1024:]
        else:
            pixels = content
            palette = header[16:1040]
        require(len(pixels) == tw * th, "Invalid indexed texture size")
        colors = list(struct.iter_unpack("4B", palette))
        lookup = []
        for j in range(256):
            r, g, b, a = colors[(j & 0xe7) | ((j & 8) << 1) | ((j & 16) >> 1)]
            lookup.extend((r, g, b, min(255, round(a * 255 / 127))))
        block = Image.frombytes("P", (tw, th), pixels)
        block.putpalette(bytes(lookup), "RGBA")
        image.paste(block.convert("RGBA"), (index % across * tw, index // across * th))
    return image


def silhouette(source, outline, holes):
    factor = 4
    mask = Image.new("L", (source.width * factor, source.height * factor))
    draw = ImageDraw.Draw(mask)
    for points in [outline, *holes]:
        draw.polygon([(x * factor, y * factor) for x, y in points], fill=255 if points is outline else 0)
    mask = mask.resize(source.size, Image.Resampling.BOX)
    result = Image.new("RGBA", source.size)
    result.paste(source.convert("RGB"), mask=mask.point(lambda a: 255 if a else 0))
    result.putalpha(mask)
    return result


def frame(disc):
    movie = disc.read(disc.files["BALD_HKK.PSS"])
    cmd = ["ffmpeg", "-v", "error", "-nostdin", "-threads", "2", "-f", "mpeg", "-i", "pipe:0",
           "-an", "-vf", r"select=eq(n\,898)", "-frames:v", "1", "-pix_fmt", "rgb24", "-f", "rawvideo", "pipe:1"]
    raw = subprocess.run(cmd, input=movie, stdout=subprocess.PIPE, check=True).stdout
    return Image.frombytes("RGB", (640, 448), raw)


def png(image):
    data = BytesIO()
    image.save(data, format="PNG")
    return data.getvalue()


def hud(stand, panel):
    """Keep the original C_Kou / M_Kou / G_Kou source rectangles and two-pixel gutters."""
    face = silhouette(stand, [
        (191, 55), (266, 24), (360, 32), (394, 106), (378, 113), (372, 125),
        (360, 135), (346, 140), (335, 152), (339, 140), (322, 158), (300, 176),
        (280, 182), (258, 172), (239, 150), (232, 136), (225, 133), (214, 138),
        (210, 115), (195, 115)
    ], [])
    # Intersect with the original character matte so the hair boundary remains transparent.
    face.putalpha(ImageChops.darker(face.getchannel("A"), stand.getchannel("A")))

    def portrait(area, w, h, dark=False):
        tile = ImageOps.mirror(face.crop(area)).resize((w, h), Image.Resampling.LANCZOS)
        if dark:
            tile = tile.point([i // 2 for i in range(256)] * 3 + list(range(256)))
        atlas = Image.new("RGBA", (w + 2, h + 2))
        atlas.paste(tile)
        return atlas

    machine = panel.crop((0, 0, 48, 48))
    machine = machine.crop(machine.getbbox())
    atlas = Image.new("RGBA", (58, 36))
    for x, w, h in ((0, 30, 34), (32, 24, 27)):
        icon = Image.new("RGBA", (w, h))
        icon.paste(machine.resize((w - 2, h - 2), Image.Resampling.LANCZOS), (1, 1))
        halo = Image.new("RGBA", (w, h), "white")
        halo.putalpha(icon.getchannel("A").filter(ImageFilter.MaxFilter(3)).point(lambda a: a // 2))
        atlas.paste(Image.alpha_composite(halo, icon), (x, 0))
    return {
        "C_TOORU.png": atlas,
        "MG_Tooru.png": portrait((199, 70, 383, 142), 51, 20),
        "SG_Tooru.png": portrait((199, 66, 383, 145), 35, 15),
        "M_Tooru.png": portrait((178, 87, 407, 177), 92, 36, dark=True),
    }


def extract(disc):
    entries = disc.allpac()
    source = lambda name: bitmap(disc.read(next(e for e in entries if e.name == name)))
    story = silhouette(source("VISUAL_119.BMP"), STORY, STORY_HOLES)
    story = story.rotate(22, resample=Image.Resampling.BICUBIC, expand=True)
    story = story.crop(story.getbbox()).crop((0, 0, 168, 216))
    stand = silhouette(frame(disc), STAND, STAND_HOLES).crop((86, 0, 596, 448))
    for y in range(8):
        for x in range(240, 325):
            r, g, b, a = stand.getpixel((x, y))
            if a and g > r:
                stand.putpixel((x, y), (max(r, b), min(g, max(r, b)), b, a))
    return {
        **hud(stand, source("MEKAPNL.GRP")),
        "TOORU_STORY.png": story,
        "TOORU_MEKA_SOURCE.png": silhouette(source("MEKACG001.BMP"), MEKA, MEKA_HOLES).crop((46, 0, 640, 410)),
        "TOORU_STAND.png": stand,
        "TOORU_PILOT.png": source("PILOTPNL.GRP").crop((0, 0, 48, 48)),
        "TOORU_DATABASE.png": source("DATABASEFACE.BMP").crop((4, 4, 99, 113)),
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disc", type=Path, default=DISC)
    parser.add_argument("--publish", action="store_true")
    args = parser.parse_args()
    WORK.mkdir(parents=True, exist_ok=True)
    with Disc(args.disc) as disc:
        art = extract(disc)
    files = {}
    for name, image in art.items():
        data = png(image)
        (WORK / name).write_bytes(data)
        print(name, image.size, digest(data))
        files[name] = data
    if args.publish:
        print("Created", publish(MEDIA / "image", files))


if __name__ == "__main__":
    main()

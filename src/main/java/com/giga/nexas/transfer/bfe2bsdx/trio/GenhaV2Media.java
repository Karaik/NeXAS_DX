package com.giga.nexas.transfer.bfe2bsdx.trio;

import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.grp.groupmap.SeGroupGrp;
import com.giga.nexas.dto.bsdx.grp.groupmap.SpriteGroupGrp;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.service.BsdxBinService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Register only the battle media from BsdxMechMods v2.0.0 in the cumulative eight-player overlay. */
public final class GenhaV2Media {
    public static final int BODY = 152, EFFECT = 133, VOICE = 42;
    private static final int SORA = 6, FIRST_CLIP = 109, SE = 37, FIRST_SOUND = 168;
    private static final List<String> VOICE_IDS = List.of(
            "0101", "0102", "0103", "0104", "0201", "0202", "0301", "0401", "0402",
            "0501", "0502", "0503", "0601", "0602", "0701", "0702", "0703", "0801", "0802", "0901");
    private static final List<String> EXTRA_SOUNDS = List.of("BFE_musi", "BFE_muti4");
    private static final Pattern BODY_SHEET = Pattern.compile("genha_(?:0(?:[01][0-9]|2[01])_0001|000_0002)\\.png");
    private static final Pattern EFFECT_SHEET = Pattern.compile("genha_eft_00[0-3]_0001\\.png");

    private GenhaV2Media() {}

    /** Old battle sheets include two unused cuts of sheet 021. Keep the HUD and every menu picture. */
    public static boolean supersedes(String filename) {
        String key = filename.toLowerCase(Locale.ROOT);
        if (key.equals("genha.spm") || BODY_SHEET.matcher(key).matches()
                || key.equals("genha_021_0002.png") || key.equals("genha_021_0003.png")) return true;
        return key.matches("genha[0-9]{4}_v1\\.ogg") && VOICE_IDS.contains(key.substring(5, 9));
    }

    /** Convert the donor's row indices for both event payloads and material preloads. */
    public record Mapping(int firstExtraSe) {
        public int sprite(int old) {
            return switch (old) {
                case 133 -> EFFECT;
                case 134 -> BODY;
                default -> old;
            };
        }

        public int se(int group, int old) {
            if (group != SE || old < FIRST_SOUND) return old;
            if (old >= FIRST_SOUND + EXTRA_SOUNDS.size()) throw new IllegalArgumentException("Unknown donor SE " + old);
            return firstExtraSe + old - FIRST_SOUND;
        }

        public int voice(int old) {
            // The final entry is GenhaSilent. Its four COMBOEND choices must stay valid.
            if (old < FIRST_CLIP || old > FIRST_CLIP + VOICE_IDS.size()) {
                throw new IllegalArgumentException("Not a donor Genha voice " + old);
            }
            return old - FIRST_CLIP;
        }
    }

    /** The caller owns table serialization, including the separate Tooru alternate voice bank. */
    public static Mapping register(Path donor, Path output, SpriteGroupGrp sprites, SeGroupGrp sounds,
                                   BatVoiceGrp voices) throws IOException {
        Path source = donor.toRealPath(), target = output.toAbsolutePath().normalize();
        require(!target.startsWith(source) && !source.startsWith(target), "donor and output overlap");
        var io = new BsdxBinService();
        var originalSprites = read(io, source, "SpriteGroup.grp", SpriteGroupGrp.class).getSpriteList();
        // R6 has two empty entries at 133/134. Reuse 133 for the donor effect
        // and leave 134 vacant: the installed body already has slot 152.
        require(originalSprites.size() == 138 && sprites.getSpriteList().size() == 161
                && sprites.getSpriteList().get(EFFECT).getExistFlag() == 0
                && sprites.getSpriteList().get(134).getExistFlag() == 0
                && "GENHA".equals(sprites.getSpriteList().get(BODY).getSpriteCodeName())
                && "TRIO_EFT".equals(sprites.getSpriteList().get(155).getSpriteCodeName()),
                "expected the eight-player sprite layout");
        Map<String, Path> pending = new LinkedHashMap<>();
        var body = originalSprites.get(134);
        var effect = originalSprites.get(133);
        stageSprite(io, source, body, "Genha", BODY_SHEET, 23, pending);
        stageSprite(io, source, effect, "Genha_eft", EFFECT_SHEET, 4, pending);

        // v2 appends 21 calls to the 109 original SORA voices. Preserve group 6
        // exactly and transfer only the appended range to the existing group 42.
        var originalVoices = read(io, source, "BatVoice.grp", BatVoiceGrp.class);
        require(voices.getVoiceList().size() == 50 && originalVoices.getVoiceList().size() == 30
                && originalVoices.getVoiceTypeList().equals(voices.getVoiceTypeList()), "voice table shape");
        var sora = originalVoices.getVoiceList().get(SORA);
        var old = voices.getVoiceList().get(VOICE);
        require("SORA".equals(sora.getCharacterCodeName()) && "GENHA".equals(old.getCharacterCodeName())
                && sora.getVoices().size() == FIRST_CLIP + VOICE_IDS.size() + 1
                && sora.getVoices().subList(0, FIRST_CLIP).equals(voices.getVoiceList().get(SORA).getVoices()),
                "unknown Sora or Genha bank");
        var genha = new BatVoiceGrp.BatVoiceGroup();
        genha.setExistFlag(1);
        genha.setCharacterCodeName(old.getCharacterCodeName());
        genha.setCharacterName(old.getCharacterName());
        for (int i = 0; i <= VOICE_IDS.size(); i++) {
            String id = i == VOICE_IDS.size() ? "Silent" : VOICE_IDS.get(i);
            var clip = sora.getVoices().get(FIRST_CLIP + i);
            String name = "Genha" + id;
            require(name.equals(clip.getVoiceFileName())
                    && ("GENHA_" + id.toUpperCase(Locale.ROOT)).equals(clip.getVoiceCodeName()), "voice " + id);
            genha.getVoices().add(clip);
            pending.put(name + ".ogg", source.resolve(name + ".ogg"));
        }

        // The 71 shared BFE_ sounds are already supplied by Tooru. The two
        // donor additions collide numerically with the BFE3_ sounds at 168/169.
        var originalSounds = read(io, source, "SeGroup.grp", SeGroupGrp.class).getSeList();
        var current = sounds.getSeList();
        require(originalSounds.size() == 38 && current.size() == 82
                && originalSounds.subList(0, SE).equals(current.subList(0, SE)), "shared sound group mismatch");
        var donorItems = originalSounds.get(SE).getSeItems();
        var items = current.get(SE).getSeItems();
        require(donorItems.size() == FIRST_SOUND + EXTRA_SOUNDS.size() && items.size() >= FIRST_SOUND
                && donorItems.subList(0, FIRST_SOUND).equals(items.subList(0, FIRST_SOUND)), "SE 37 prefix mismatch");
        var mapping = new Mapping(items.size());
        var additions = new ArrayList<SeGroupGrp.SeGroupItem>();
        for (int i = 0; i < EXTRA_SOUNDS.size(); i++) {
            String name = EXTRA_SOUNDS.get(i);
            var item = donorItems.get(FIRST_SOUND + i);
            require(name.equals(item.getSeFileName())
                    && items.stream().noneMatch(s -> name.equalsIgnoreCase(s.getSeFileName())), "conflicting SE " + name);
            additions.add(item);
            pending.put(name + ".ogg", source.resolve(name + ".ogg"));
        }

        // No table writes here. A missing input or output collision must be
        // reported before the first copy and before mutating any caller DTO.
        Files.createDirectories(target);
        require(target.toRealPath().equals(target), "redirected output");
        for (var entry : pending.entrySet()) {
            Path file = entry.getValue();
            require(Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && Files.size(file) > 0, "missing " + file);
            require(Files.notExists(target.resolve(entry.getKey()), LinkOption.NOFOLLOW_LINKS),
                    "existing output " + entry.getKey());
        }
        for (var entry : pending.entrySet()) Files.copy(entry.getValue(), target.resolve(entry.getKey()));
        sprites.getSpriteList().set(BODY, body);
        sprites.getSpriteList().set(EFFECT, effect);
        voices.getVoiceList().set(VOICE, genha);
        items.addAll(additions);
        return mapping;
    }

    private static void stageSprite(BsdxBinService io, Path donor, SpriteGroupGrp.SpriteGroupEntry entry,
                                    String name, Pattern sheet, int count, Map<String, Path> pending) throws IOException {
        String filename = name + ".spm";
        require(filename.equalsIgnoreCase(entry.getSpriteFileName())
                && name.toUpperCase(Locale.ROOT).equals(entry.getSpriteCodeName()), "sprite " + name);
        String original = entry.getSpriteFileName();
        var spm = read(io, donor, original, Spm.class);
        require(spm.getImageData().size() == count, "sheet count " + name);
        pending.put(filename, donor.resolve(original));
        entry.setSpriteFileName(filename);
        for (var image : spm.getImageData()) {
            String file = image.getImageName();
            require(sheet.matcher(file).matches() && pending.putIfAbsent(file, donor.resolve(file)) == null,
                    "unexpected or repeated sheet " + file);
        }
    }

    private static <T> T read(BsdxBinService io, Path root, String file, Class<T> type) throws IOException {
        Path path = root.resolve(file);
        require(Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS), "missing " + path);
        return type.cast(io.parse(path.toString(), "windows-31j").getData());
    }

    private static void require(boolean valid, String reason) throws IOException {
        if (!valid) throw new IOException("Genha v2 media - " + reason);
    }
}

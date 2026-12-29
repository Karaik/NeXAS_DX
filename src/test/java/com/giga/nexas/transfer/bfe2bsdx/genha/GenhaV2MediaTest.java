package com.giga.nexas.transfer.bfe2bsdx.genha;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.grp.groupmap.SeGroupGrp;
import com.giga.nexas.dto.bsdx.grp.groupmap.SpriteGroupGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.service.BsdxBinService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class GenhaV2MediaTest {
    private static final String ENCODING = "windows-31j";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Path DONOR = Path.of(System.getProperty("bfe.resourceRoot",
            "D:/BDY/NeXAS_Resources/bfe_resources")).resolve("genha-v2");
    private final BsdxBinService io = new BsdxBinService();
    private Path baseline;
    private SpriteGroupGrp sprites;
    private SeGroupGrp sounds;
    private BatVoiceGrp voices;
    @TempDir Path output;

    private <T> T read(Path folder, String name, Class<T> type) throws IOException {
        return type.cast(io.parse(folder.resolve(name).toString(), ENCODING).getData());
    }

    private static Path assets(String stage) throws IOException {
        var metadata = JSON.readTree(Path.of("target/bfe-" + stage + "-builds/latest.json").toFile());
        return Path.of(metadata.required("assetRoot").asText());
    }

    @BeforeEach
    void reconstructBeforeGenhaReplacement() throws IOException {
        baseline = assets("second");
        reconstruct(assets("eight"));
    }

    private void reconstruct(Path eight) throws IOException {
        // The six-player stage still contains the original 46 Genha files, empty
        // sprite 133 and old voice bank 42. Reuse only the two independent
        // Leviathan additions from the current eight-player stage, even after R7.
        sprites = read(baseline, "SpriteGroup.grp", SpriteGroupGrp.class);
        sounds = read(baseline, "SeGroup.grp", SeGroupGrp.class);
        voices = read(baseline, "BatVoice.grp", BatVoiceGrp.class);
        assertEquals(159, sprites.getSpriteList().size());
        assertEquals(48, voices.getVoiceList().size());
        assertEquals(186, sounds.getSeList().get(37).getSeItems().size());
        var newSprites = read(eight, "SpriteGroup.grp", SpriteGroupGrp.class).getSpriteList();
        var newVoices = read(eight, "BatVoice.grp", BatVoiceGrp.class).getVoiceList();
        for (String code : List.of("LEVIATHAN", "LEVIATHAN2")) {
            var sprite = newSprites.get(sprites.getSpriteList().size());
            var voice = newVoices.get(voices.getVoiceList().size());
            assertEquals(code, sprite.getSpriteCodeName());
            assertEquals(code, voice.getCharacterCodeName());
            sprites.getSpriteList().add(sprite);
            voices.getVoiceList().add(voice);
        }
        var newSounds = read(eight, "SeGroup.grp", SeGroupGrp.class).getSeList().get(37).getSeItems();
        var items = sounds.getSeList().get(37).getSeItems();
        for (String name : List.of("BFE5_beam03", "BFE5_beam04", "BFE5_meka02", "BFE5_renSp")) {
            var sound = newSounds.get(items.size());
            assertEquals(name, sound.getSeFileName());
            items.add(sound);
        }
    }

    private GenhaV2Media.Mapping register() throws IOException {
        return GenhaV2Media.register(DONOR, output, sprites, sounds, voices);
    }

    @Test
    void selectOnlyTheOldBattleMediaForReplacement() throws IOException {
        Set<String> obsolete;
        try (var files = Files.list(baseline)) {
            obsolete = files.map(f -> f.getFileName().toString()).filter(GenhaV2Media::supersedes)
                    .collect(Collectors.toSet());
        }
        assertEquals(46, obsolete.size());
        var original = read(baseline, "Genha.spm", Spm.class);
        assertTrue(obsolete.contains("Genha.spm"));
        for (var image : original.getImageData()) assertTrue(obsolete.contains(image.getImageName()));
        for (var voice : voices.getVoiceList().get(42).getVoices()) {
            assertTrue(obsolete.contains(voice.getVoiceFileName() + ".ogg"));
        }
        for (String name : List.of("Genha.mek", "Genha.waz", "C_GENHA.png", "GenhaSilent.ogg",
                "Genha0101.ogg", "Genha0901_v0.ogg", "Genha9999_v1.ogg", "genha_eft_000_0001.png",
                "GENHA_MEKA.png", "GENHA_STAND.png", "MG_Genha.png", "s_genha_1.png", "s_genha_2.png")) {
            assertFalse(GenhaV2Media.supersedes(name), name);
        }
    }

    @Test
    void mapTheDonorBankWithoutTouchingSoraTooruOrOtherPlayers() throws IOException {
        var before = JSON.convertValue(voices, BatVoiceGrp.class);
        var oldSprites = JSON.convertValue(sprites, SpriteGroupGrp.class);
        var oldSounds = JSON.convertValue(sounds, SeGroupGrp.class);
        var original = read(DONOR, "BatVoice.grp", BatVoiceGrp.class).getVoiceList().get(6).getVoices();
        var mapping = register();
        assertEquals(50, voices.getVoiceList().size());
        for (int i = 0; i < 50; i++) {
            if (i != 42) assertEquals(before.getVoiceList().get(i), voices.getVoiceList().get(i));
        }
        var bank = voices.getVoiceList().get(42);
        assertEquals("GENHA", bank.getCharacterCodeName());
        assertEquals("ゲンハ", bank.getCharacterName());
        assertEquals(original.subList(109, 130), bank.getVoices());
        for (int i = 109; i < 130; i++) {
            var clip = bank.getVoices().get(mapping.voice(i));
            assertEquals(original.get(i), clip);
            assertTrue(Files.isRegularFile(output.resolve(clip.getVoiceFileName() + ".ogg")));
        }
        var source = read(DONOR, "Genha.mek", Mek.class).getMekVoiceInfo();
        for (var cell : source.getTable().get(10)) {
            assertEquals(4, cell.size());
            for (var entry : cell) {
                assertEquals("GenhaSilent", bank.getVoices().get(mapping.voice(entry.getGroupId())).getVoiceFileName());
            }
        }
        assertThrows(IllegalArgumentException.class, () -> mapping.voice(108));
        assertThrows(IllegalArgumentException.class, () -> mapping.voice(130));
        assertFalse(Files.exists(output.resolve("BatVoice.grp")));
        io.generate(output.resolve("BatVoice.grp").toString(), voices, ENCODING);
        assertEquals(voices.getVoiceList(), read(output, "BatVoice.grp", BatVoiceGrp.class).getVoiceList());

        // Emulate an already migrated latest.json using just the three R7 tables.
        // No real build receipt, earlier output or original artwork is modified.
        io.generate(output.resolve("SpriteGroup.grp").toString(), sprites, ENCODING);
        io.generate(output.resolve("SeGroup.grp").toString(), sounds, ENCODING);
        reconstruct(output);
        assertEquals(before.getVoiceList(), voices.getVoiceList());
        assertEquals(oldSprites.getSpriteList(), sprites.getSpriteList());
        assertEquals(oldSounds.getSeList(), sounds.getSeList());
    }

    @Test
    void preserveEveryExistingSeAndResolveTheTwoCollidingIndices() throws IOException {
        var before = JSON.convertValue(sounds, SeGroupGrp.class).getSeList();
        var donor = read(DONOR, "SeGroup.grp", SeGroupGrp.class).getSeList();
        var mapping = register();
        assertEquals(82, sounds.getSeList().size());
        for (int i = 0; i < before.size(); i++) {
            var old = before.get(i).getSeItems();
            var actual = sounds.getSeList().get(i).getSeItems();
            assertEquals(old, actual.subList(0, old.size()));
            assertEquals(old.size() + (i == 37 ? 2 : 0), actual.size());
            if (i >= donor.size()) continue;
            var source = donor.get(i).getSeItems();
            for (int j = 0; j < source.size(); j++) assertEquals(source.get(j), actual.get(mapping.se(i, j)));
        }
        assertEquals(190, mapping.se(37, 168));
        assertEquals(191, mapping.se(37, 169));
        assertThrows(IllegalArgumentException.class, () -> mapping.se(37, 170));
        assertTrue(Files.isRegularFile(output.resolve("BFE_musi.ogg")));
        assertTrue(Files.isRegularFile(output.resolve("BFE_muti4.ogg")));
        io.generate(output.resolve("SeGroup.grp").toString(), sounds, ENCODING);
        assertEquals(sounds.getSeList(), read(output, "SeGroup.grp", SeGroupGrp.class).getSeList());
    }

    @Test
    void keepSpriteWidthAndValidateBothAtlasCrops() throws IOException {
        var before = JSON.convertValue(sprites, SpriteGroupGrp.class).getSpriteList();
        var mapping = register();
        assertEquals(161, sprites.getSpriteList().size());
        assertEquals(133, mapping.sprite(133));
        assertEquals(152, mapping.sprite(134));
        assertEquals(-1, mapping.sprite(-1));
        for (int i = 0; i < before.size(); i++) {
            if (i != 133 && i != 152) assertEquals(before.get(i), sprites.getSpriteList().get(i));
            if (i != 134) assertEquals(i, mapping.sprite(i));
        }
        for (int slot : List.of(133, 152)) {
            var file = sprites.getSpriteList().get(slot).getSpriteFileName();
            assertEquals(slot == 133 ? "Genha_eft.spm" : "Genha.spm", file);
            var spm = read(output, file, Spm.class);
            assertEquals(slot == 133 ? 4 : 23, spm.getImageData().size());
            var sizes = new ArrayList<int[]>();
            for (var image : spm.getImageData()) {
                try (var stream = Files.newInputStream(output.resolve(image.getImageName()))) {
                    var header = ByteBuffer.wrap(stream.readNBytes(24));
                    assertEquals(0x89504e47, header.getInt(0));
                    sizes.add(new int[]{header.getInt(16), header.getInt(20)});
                }
            }
            for (var page : spm.getPageData()) for (var chip : page.getChipData()) {
                var src = chip.getSrcRect();
                var extent = sizes.get(chip.getImageNo());
                assertTrue(0 <= src.getLeft() && src.getLeft() < src.getRight() && src.getRight() <= extent[0]);
                assertTrue(0 <= src.getTop() && src.getTop() < src.getBottom() && src.getBottom() <= extent[1]);
            }
        }
        try (var list = Files.list(output)) {
            var files = list.toList();
            assertEquals(52, files.size());
            for (Path path : files) assertEquals(-1L, Files.mismatch(DONOR.resolve(path.getFileName()), path));
        }
        io.generate(output.resolve("SpriteGroup.grp").toString(), sprites, ENCODING);
        assertEquals(sprites.getSpriteList(), read(output, "SpriteGroup.grp", SpriteGroupGrp.class).getSpriteList());
    }

    @Test
    void refuseConflictsBeforeChangingCallerTablesOrWritingOtherFiles() throws IOException {
        Path occupied = output.resolve("BFE_muti4.ogg");
        Files.writeString(occupied, "existing");
        assertThrows(IOException.class, this::register);
        assertEquals("existing", Files.readString(occupied));
        assertEquals(0, sprites.getSpriteList().get(133).getExistFlag());
        assertEquals(20, voices.getVoiceList().get(42).getVoices().size());
        assertEquals(190, sounds.getSeList().get(37).getSeItems().size());
        try (var stream = Files.list(output)) {
            assertEquals(List.of(occupied), stream.toList());
        }
    }
}

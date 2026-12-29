package com.giga.nexas.transfer.bfe2bsdx.campaign;

import com.giga.nexas.dto.bsdx.grp.groupmap.MapGroupGrp;
import com.giga.nexas.dto.bsdx.map.MapData;
import com.giga.nexas.dto.bsdx.spm.parser.SpmParser;
import com.giga.nexas.io.BinaryWriter;
import com.giga.nexas.stage.model.StageMaps;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class BheArenaAssetsTest {
    @TempDir Path temp;
    private Path inherited;
    private Path media;
    private Path output;
    private final MapGroupGrp groups = new MapGroupGrp();

    @BeforeEach
    void folders() throws IOException {
        inherited = Files.createDirectory(temp.resolve("baseline"));
        media = Files.createDirectory(temp.resolve("bhe_resources"));
        output = Files.createDirectory(temp.resolve("assets"));
    }

    @Test
    void resolvesSharedSpmOnceAndPreservesTheCaseOfEachFile() throws Exception {
        group("bhe_Alpha", true);
        group("bhe_Beta", true);
        Files.writeString(inherited.resolve("Cloud.png"), "flat slot");
        Files.writeString(inherited.resolve("Foreground.png"), "foreground");
        Files.writeString(inherited.resolve("Already.png"), "earlier pack");
        Files.writeString(output.resolve("Overlay.png"), "other player media");
        Files.writeString(media.resolve("New.PNG"), "new image");
        Files.writeString(media.resolve("Unused.png"), "unrelated");
        Files.write(inherited.resolve("Sky.spm"), sprite("ALREADY.png", "overlay.png", "new.png", "NEW.png"));
        Files.write(inherited.resolve("Unused.spm"), sprite("Missing.png"));
        byte[] source = map("foreground.png", "sky.spm", "../../物体/Cloud.png", "..\\背景\\cloud.PNG");
        Files.write(inherited.resolve("bhe_Alpha.map"), source);
        Files.write(inherited.resolve("bhe_Beta.map"), map("", "SKY.spm", "Cloud.png"));

        BheArenaAssets.install(groups, 3, inherited, media, output);

        assertEquals(Set.of("bhe_Alpha.map", "New.PNG", "Overlay.png"), members());
        assertEquals("new image", Files.readString(output.resolve("New.PNG")));
        assertEquals("other player media", Files.readString(output.resolve("Overlay.png")));
        assertArrayEquals(source, Files.readAllBytes(inherited.resolve("bhe_Alpha.map")));
        assertArrayEquals(map("foreground.png", "sky.spm", "Cloud.png", "cloud.PNG"),
                Files.readAllBytes(output.resolve("bhe_Alpha.map")));
    }

    @Test
    void padsEveryImportedSeTableButSkipsExcludedMapsAndUnreferencedSprites() throws Exception {
        var nativeMap = group("Native", true);
        var backdrop = group("bhe_Backdrop", false);
        var first = group("bhe_Sprite", true);
        var second = group("bhe_Sound", true);
        var third = group("bhe_Voice", true);
        first.getArray1().get(0).getValues().add(7);
        second.getArray2().get(0).getValues().add(9);
        third.getArray3().get(0).getValues().add(0);
        for (var map : List.of(nativeMap, backdrop, first, second, third)) {
            Files.write(inherited.resolve(map.getGroupResourceName() + ".map"), map("", "unused.spm", "../missing.png"));
        }
        group("bhe_MissingFg", true);
        Files.write(inherited.resolve("bhe_MissingFg.map"), map("absent.png", "unused.spm"));
        group("bhe_RelativeSpm", true);
        Files.write(inherited.resolve("bhe_RelativeSpm.map"), map("", "../../unused.spm", "../missing.png"));
        Files.write(inherited.resolve("unused.spm"), sprite("Missing.png"));

        BheArenaAssets.install(groups, 4, inherited, media, output);
        BheArenaAssets.install(groups, 2, inherited, media, output);

        assertTrue(members().isEmpty());
        assertEquals(1, nativeMap.getArray2().size());
        for (var map : groups.getGroupList().subList(1, groups.getGroupList().size())) {
            assertEquals(4, map.getArray2().size());
            assertTrue(map.getArray2().subList(1, 4).stream().allMatch(lane -> lane.getValues().isEmpty()));
        }
        assertEquals(List.of(9), second.getArray2().get(0).getValues());
    }

    @Test
    void reportsTheImageMissingFromASelectedArena() throws Exception {
        group("bhe_Alpha", true);
        Files.write(inherited.resolve("bhe_Alpha.map"), map("", "Sky.spm"));
        Files.write(inherited.resolve("Sky.spm"), sprite("Required.png"));
        IOException problem = assertThrows(IOException.class,
                () -> BheArenaAssets.install(groups, 2, inherited, media, output));
        assertTrue(problem.getMessage().contains("Required.png"));
    }

    @Test
    void suppliesTheRuntimeRadarForEverySelectableBheMapWithoutChangingTheChips() throws Exception {
        // A map preview (T_*.bmp) and the combat radar (R_*.spm) are
        // independent. Reuse the shipped geometry, with tiny stand-in PNG payloads.
        var catalog = StageMaps.all().stream().filter(entry -> StageMaps.isBhe(entry.id())).toList();
        assertEquals(114, catalog.size());
        while (groups.getGroupList().size() < 35) groups.getGroupList().add(new MapGroupGrp.MapGroup());
        var nativeMap = group("mapRoadARK_L01", false);
        addObject(nativeMap, 43, 8, 107, 1);
        Files.write(inherited.resolve("bhe_設置物.spm"), sprite());
        for (var entry : catalog) {
            while (groups.getGroupList().size() < entry.id()) groups.getGroupList().add(new MapGroupGrp.MapGroup());
            String resource = entry.resource();
            var map = group(resource, true);
            if (entry.id() == 506) addObject(map, 0, 0, 8, 148);
            Files.write(inherited.resolve(resource + ".map"), map("", entry.id() == 507 ? "bhe_設置物.spm" : ""));
            String stem = resource.substring(4).toLowerCase(java.util.Locale.ROOT);
            String filename = "r_" + stem + ".spm";
            Files.copy(Path.of("src/main/resources/game/bhe/spm", filename), media.resolve(filename));
            for (String prefix : List.of("r_", "s_")) {
                Files.writeString(media.resolve(prefix + stem + ".png"), prefix + stem);
            }
        }
        BheArenaAssets.install(groups, 4, inherited, media, output);
        assertEquals(3 * catalog.size(), members().size());
        for (var entry : catalog) {
            String name = entry.resource();
            String stem = name.substring(4).toLowerCase(java.util.Locale.ROOT);
            var parser = new SpmParser();
            var before = parser.parse(Files.readAllBytes(media.resolve("r_" + stem + ".spm")), stem, "windows-31j");
            var after = parser.parse(Files.readAllBytes(output.resolve("R_" + name + ".spm")), name, "windows-31j");
            assertEquals(before.getPageData(), after.getPageData());
            assertEquals(before.getAnimData(), after.getAnimData());
            for (int i = 0; i < 2; i++) {
                String prefix = i == 0 ? "R_" : "S_";
                String image = after.getImageData().get(i).getImageName();
                assertEquals(prefix + name + ".png", image);
                assertEquals(prefix.toLowerCase(java.util.Locale.ROOT) + stem, Files.readString(output.resolve(image)));
            }
        }
        assertTrue(Files.exists(output.resolve("R_bhe_mapB06_NogamiN02 .spm")));
        assertFalse(Files.exists(output.resolve("RadarMap.spm")));
    }

    private void addObject(MapGroupGrp.MapGroup group, int page, int waz, int action, int flag) {
        var item = new MapGroupGrp.Item();
        item.setInt1(page);
        item.setInt2(waz);
        item.setInt3(action);
        item.setInt4(flag);
        group.getItems().add(item);
        group.getArray1().get(0).getValues().add(action);
    }

    @Test
    void rebindsOnlyTheKnownRoadarkObjectAndPreservesNativeGroups() throws Exception {
        while (groups.getGroupList().size() < 35) groups.getGroupList().add(new MapGroupGrp.MapGroup());
        var nativeMap = group("mapRoadARK_L01", false);
        addObject(nativeMap, 43, 8, 107, 1);
        nativeMap.getArray2().get(0).getValues().add(3);
        while (groups.getGroupList().size() < 506) groups.getGroupList().add(new MapGroupGrp.MapGroup());
        var gate = group("bhe_mapB06_HellGate02", true);
        addObject(gate, 0, 0, 8, 148);
        BheArenaAssets.bindRoadark(groups);
        BheArenaAssets.bindRoadark(groups);
        assertEquals(nativeMap.getItems(), gate.getItems());
        assertEquals(nativeMap.getArray1(), gate.getArray1());
        assertEquals(nativeMap.getArray2(), gate.getArray2());
        assertEquals(nativeMap.getArray3(), gate.getArray3());
        assertEquals("bhe_mapB06_HellGate02", gate.getGroupResourceName());
        gate.getArray1().get(0).getValues().add(17);
        gate.getItems().get(0).setInt3(44);
        assertEquals(List.of(107), nativeMap.getArray1().get(0).getValues());
        assertEquals(107, nativeMap.getItems().get(0).getInt3());
        assertThrows(IOException.class, () -> BheArenaAssets.bindRoadark(groups));
    }

    @Test
    void flattensOnlyTheCheckedHellGateLotusSprite() throws Exception {
        var map = new MapData("test.map");
        map.setSpriteMap("..\\..\\00：オブジェクト素材\\03：設置物\\bhe_設置物.spm");
        assertTrue(BheArenaAssets.flattenLotusSprite(map));
        assertEquals("bhe_設置物.spm", map.getSpriteMap());
        assertFalse(BheArenaAssets.flattenLotusSprite(map));
        map.setSpriteMap("../../other/bhe_設置物.spm");
        assertThrows(IOException.class, () -> BheArenaAssets.flattenLotusSprite(map));
    }

    private Set<String> members() throws IOException {
        try (var files = Files.list(output)) {
            return files.map(file -> file.getFileName().toString()).collect(Collectors.toSet());
        }
    }

    private MapGroupGrp.MapGroup group(String name, boolean preview) throws IOException {
        var group = new MapGroupGrp.MapGroup();
        group.setExistFlag(1);
        group.setGroupResourceName(name);
        group.getArray1().add(new MapGroupGrp.IntArray());
        group.getArray2().add(new MapGroupGrp.IntArray());
        group.getArray3().add(new MapGroupGrp.IntArray());
        groups.getGroupList().add(group);
        if (preview) Files.createFile(inherited.resolve("T_" + name + ".bmp"));
        return group;
    }

    private static byte[] sprite(String... images) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new BinaryWriter(bytes, "windows-31j")) {
            out.writeNullTerminatedString("SPM VER-2.02");
            out.writeInt(0);
            out.writeInt(images.length);
            for (String image : images) out.writeNullTerminatedString(image);
            out.writeInt(1);
            out.writeInt(0);
        }
        return bytes.toByteArray();
    }

    /** One tile, no geometry groups, eight named slots and nine empty script groups. */
    private static byte[] map(String foreground, String sprite, String... slots) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new BinaryWriter(bytes, "windows-31j")) {
            out.writeNullTerminatedString("MAPDATA VER-0.90");
            out.writeInt(1);
            out.writeInt(1);
            out.writeBytes(new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10});
            for (int i = 0; i < 6; i++) out.writeInt(0);
            for (int i = 0; i < MapData.RESOURCE_SLOT_COUNT; i++) {
                out.writeNullTerminatedString(i < slots.length ? slots[i] : "");
                for (int j = 0; j < 5; j++) out.writeInt(5 * i + j);
            }
            for (int i = 0; i < MapData.SCRIPT_GROUP_COUNT; i++) out.writeInt(0);
            out.writeNullTerminatedString(foreground);
            out.writeNullTerminatedString(sprite);
        }
        return bytes.toByteArray();
    }
}

package com.giga.nexas.transfer.bfe2bsdx.trio;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVoice;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bfe2bsdx.voice.TooruVoiceInstaller;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** Check the assembled player resources against the previous Tooru-only stage. */
public class TrioMediaTest {
    private static final String ENCODING = "windows-31j";
    private static final List<String> NAMES = List.of("Genha", "Yagisawa", "Bachelor");
    private static final int[] IDS = {77, 76, 65};
    private static final Path MEDIA = Path.of(System.getProperty("bfe.resourceRoot",
            "D:/BDY/NeXAS_Resources/bfe_resources")).resolve("trio/media");
    private final BsdxBinService codec = new BsdxBinService();
    @TempDir Path output;

    private Path baseline() throws IOException {
        var latest = new ObjectMapper().readTree(Path.of("target/bfe-playable-builds/latest.json").toFile());
        Path root = Path.of(latest.required("assetRoot").asText());
        return Path.of(System.getProperty("bfe.tooruAssets", root.toString()));
    }

    private <T> T read(Path base, String name, Class<T> type) throws IOException {
        return type.cast(codec.parse(base.resolve(name).toString(), ENCODING).getData());
    }

    @Test
    void preserveEveryUnrelatedSelectionAndPilot() throws IOException {
        Path base = baseline();
        var before = read(base, "SelectMekaMenu.dat", Dat.class);
        var pilots = read(base, "MekaPilot.dat", Dat.class);
        var grid = read(base, "SelectMekaMenuMeka.spm", Spm.class);
        var portraits = read(base, "MekaPilot.spm", Spm.class);
        TrioMenu.install(base, output, MEDIA, IDS);
        var menu = read(output, "SelectMekaMenu.dat", Dat.class);
        var people = read(output, "MekaPilot.dat", Dat.class);
        var newGrid = read(output, "SelectMekaMenuMeka.spm", Spm.class);
        var newPortraits = read(output, "MekaPilot.spm", Spm.class);
        int[] oldSlots = {95, 94, 73}, pilotRows = {27, 34, 35};
        for (int i = 0; i < IDS.length; i++) {
            int row = i + 36;
            assertEquals(IDS[i], before.getData().get(oldSlots[i]).get(0));
            before.getData().set(oldSlots[i], before.getData().get(row));
            before.getData().set(row, List.of(IDS[i], 99 + i, -1));
            pilots.getData().set(pilotRows[i], List.of(IDS[i]));
            String name = NAMES.get(i);
            String lower = name.toLowerCase(Locale.ROOT), upper = name.toUpperCase(Locale.ROOT);
            assertEquals(List.of("s_" + lower + "_1.png", "s_" + lower + "_2.png"), images(newGrid, 99 + i));
            assertEquals(List.of(upper + "_STAND.png", upper + "_MEKA.png"), images(newPortraits, pilotRows[i]));
            for (String prefix : List.of("C", "G", "M")) {
                var panel = read(output, prefix + "_" + name + ".spm", Spm.class);
                var source = read(base, prefix + "_Tooru.spm", Spm.class);
                assertEquals(source.getPageData(), panel.getPageData());
                assertEquals(source.getAnimData(), panel.getAnimData());
                for (var image : panel.getImageData()) {
                    assertTrue(image.getImageName().toUpperCase(Locale.ROOT).contains(upper));
                    assertEquals(-1L, Files.mismatch(MEDIA.resolve(name).resolve(image.getImageName()),
                            output.resolve(image.getImageName())));
                }
            }
        }
        assertEquals(before.getData(), menu.getData());
        assertEquals(99, menu.getData().stream().map(row -> row.get(0)).distinct().count());
        assertEquals(pilots.getData(), people.getData());
        assertEquals(grid.getAnimData(), newGrid.getAnimData().subList(0, grid.getNumAnimData()));
        for (int i = 0; i < portraits.getNumAnimData(); i++) {
            if (!Set.of(27, 34, 35).contains(i)) {
                assertEquals(portraits.getAnimData().get(i), newPortraits.getAnimData().get(i));
            }
        }
        assertFalse(Files.exists(output.resolve("Meka.dat")));
        assertFalse(Files.exists(output.resolve("WeaponEquip.dat")));
    }

    private static List<String> images(Spm model, int animation) {
        return model.getAnimData().get(animation).getPatData().stream().map(p -> {
            var page = model.getPageData().get(p.getPageNo().get(0));
            return model.getImageData().get(page.getChipData().get(0).getImageNo()).getImageName();
        }).toList();
    }

    @Test
    void refuseConflictingMenuBeforeWriting() throws IOException {
        Path file = output.resolve("MekaPilot.spm");
        Files.writeString(file, "existing");
        assertThrows(IOException.class, () -> TrioMenu.install(baseline(), output, MEDIA, IDS));
        assertEquals("existing", Files.readString(file));
        assertTrue(Files.notExists(output.resolve("C_Genha.spm")));
    }

    @Test
    void roundTripEveryVoiceAndMaterial() throws IOException {
        Path base = baseline(), actions = MEDIA.resolveSibling("actions");
        var catalog = new ObjectMapper().readTree(actions.resolve("actions.json").toFile()).required("characters");
        var table = read(base, "BatVoice.grp", BatVoiceGrp.class);
        for (int i = 0; i < NAMES.size(); i++) {
            String name = NAMES.get(i);
            int group = 42 + i;
            var spec = catalog.required(name.toLowerCase(Locale.ROOT));
            Mek mek = TrioMek.build(base, name, spec, 122 + i, 152 + i, group);
            var waz = read(actions, name + ".waz", Waz.class);
            TrioVoice.install(table, mek, waz, name, MEDIA, output);
            assertFalse(Files.exists(output.resolve(name + ".mek")));
            assertFalse(Files.exists(output.resolve(name + ".waz")));
            assertFalse(Files.exists(output.resolve("BatVoice.grp")));
            codec.generate(output.resolve(name + ".mek").toString(), mek, ENCODING);
            codec.generate(output.resolve(name + ".waz").toString(), waz, ENCODING);
            Mek parsed = read(output, name + ".mek", Mek.class);
            var voices = table.getVoiceList().get(group).getVoices();
            assertEquals(List.of(20, 15, 22).get(i).intValue(), voices.size());
            assertEquals(mek.getMekVoiceInfo(), parsed.getMekVoiceInfo());
            assertEquals(group, parsed.getMekVoiceInfo().getVersion());
            int enter = parsed.getMekVoiceInfo().getTable().get(6).get(0).get(0).getGroupId();
            assertEquals(name + "0901_v1", voices.get(enter).getVoiceFileName());
            for (var voice : voices) {
                String file = voice.getVoiceFileName() + ".ogg";
                assertEquals(-1L, Files.mismatch(MEDIA.resolve(name).resolve(file), output.resolve(file)));
            }
            checkPreloads(parsed, read(output, name + ".waz", Waz.class), group, voices.size(),
                    45, List.of(26, 31, 30).get(i));
        }
        codec.generate(output.resolve("BatVoice.grp").toString(), table, ENCODING);
        var result = read(output, "BatVoice.grp", BatVoiceGrp.class);
        assertEquals(45, result.getVoiceList().size());
        assertEquals(table.getVoiceList(), result.getVoiceList());
        assertEquals(read(base, "BatVoice.grp", BatVoiceGrp.class).getVoiceList(), result.getVoiceList().subList(0, 42));
        TooruVoiceInstaller.switchBank(result, Path.of("src/main/resources/game/bfe/ps2"),
                MEDIA.getParent().getParent().resolve("voice"), true);
        assertEquals("TooruStory630062", result.getVoiceList().get(41).getVoices().get(20).getVoiceFileName());
        assertEquals(table.getVoiceList().subList(42, 45), result.getVoiceList().subList(42, 45));
    }

    static void checkPreloads(Mek mek, Waz waz, int group, int count, int width, int expectedEvents) {
        var material = mek.getMekMaterialBlock();
        for (var entry : material.getEntries()) {
            assertEquals(width, entry.getVoiceGroups().size());
            for (int i = 0; i < width; i++) if (i != group) assertEquals(0, entry.getVoiceGroups().get(i).length);
        }
        Set<Integer> nativeIds = new TreeSet<>();
        for (var type : mek.getMekVoiceInfo().getTable()) {
            for (var cell : type) {
                int sum = 0;
                for (var entry : cell) {
                    assertTrue(entry.getGroupId() >= 0 && entry.getGroupId() < count);
                    nativeIds.add(entry.getGroupId());
                    sum += entry.getWeight();
                }
                assertEquals(cell.isEmpty() ? 0 : 100, sum);
            }
        }
        for (int i = 7; i < 10; i++) {
            assertArrayEquals(nativeIds.stream().mapToInt(Integer::intValue).toArray(),
                    material.getRegularEntries().get(i).getVoiceGroups().get(group));
        }
        Set<Integer> loaded = new TreeSet<>(nativeIds);
        int events = 0;
        for (int seq = 0; seq < waz.getSkillList().size(); seq++) {
            var skill = waz.getSkillList().get(seq);
            Set<Integer> used = new TreeSet<>();
            for (var phase : skill.getPhasesInfo()) {
                for (var unit : phase.getSkillUnitCollection()) {
                    if (unit.getUnitQuantity() != 53) continue;
                    for (var object : unit.getSkillInfoObjectList()) {
                        assertTrue(seq >= 12);
                        var event = (CEventVoice) object;
                        int weight = 0;
                        for (byte[] bytes : event.getByteDataList()) {
                            var tuple = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
                            assertEquals(group, tuple.getInt());
                            int id = tuple.getInt();
                            assertTrue(id >= 0 && id < count);
                            used.add(id);
                            weight += tuple.getInt();
                        }
                        assertTrue(weight > 0 && weight <= 100);
                        events++;
                    }
                }
            }
            if (seq >= 12) {
                loaded.addAll(used);
                int[] actual = material.getTrailingEntries().get(seq - 12).getVoiceGroups().get(group);
                assertArrayEquals(used.stream().mapToInt(Integer::intValue).toArray(), actual);
            }
        }
        assertEquals(expectedEvents, events);
        assertEquals(count, loaded.size());
    }
}

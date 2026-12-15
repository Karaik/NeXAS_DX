package com.giga.nexas.transfer.bfe2bsdx.voice;

import com.giga.nexas.dto.bsdx.grp.generator.impl.BatVoiceGrpGenerator;
import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.grp.parser.impl.BatVoiceGrpParser;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.generator.MekGenerator;
import com.giga.nexas.dto.bsdx.mek.parser.MekParser;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.generator.WazGenerator;
import com.giga.nexas.dto.bsdx.waz.parser.WazParser;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVoice;
import com.giga.nexas.io.BinaryReader;
import com.giga.nexas.io.BinaryWriter;
import com.giga.nexas.util.PacUtil;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TooruVoiceInstallerTest {
    private static final Path PS2 = Path.of("src/main/resources/game/bfe/ps2");
    private static final Path AUDIO = Path.of("D:/BDY/NeXAS_Resources/bfe_resources/voice");
    private static final Path MOD = Path.of("D:/Code/BsdxMechMods/release/v1.1.0/Update3.pac");
    private static final String ENCODING = "MS932";
    @TempDir static Path work;
    private static byte[] sourceMek, sourceWaz;
    private Mek mek;
    private Waz waz;
    private BatVoiceGrp bank;
    private int group;

    @BeforeAll
    static void extractTooru() throws IOException {
        assumeTrue(Files.isRegularFile(MOD) && Files.isDirectory(AUDIO) && Files.exists(PS2.resolve("voice-index.json")));
        var copy = Files.copy(MOD, work.resolve("Update3.pac"));
        PacUtil.unpack(copy.toString(), work);
        sourceMek = Files.readAllBytes(work.resolve("Update3/Tooru.mek"));
        sourceWaz = Files.readAllBytes(work.resolve("Update3/Tooru.waz"));
    }

    @BeforeEach
    void read() throws IOException {
        mek = new MekParser().parse(sourceMek, "Tooru.mek", ENCODING);
        waz = new WazParser().parse(sourceWaz, "Tooru.waz", ENCODING);
        bank = readBank(Files.readAllBytes(Path.of("src/main/resources/game/bsdx/grp/BatVoice.grp")));
        group = bank.getVoiceList().size();
    }

    @Test
    void activeGroupKeepsItsOwnTwentyFourClipsAndIndices() throws Exception {
        byte[] inherited = bankBytes();
        var first = TooruVoiceInstaller.install(mek, waz, bank, PS2, AUDIO);
        assertEquals(24, new HashSet<>(first).size());
        var original = bankBytes();
        var voices = readBank(original).getVoiceList().get(group).getVoices();
        assertEquals(24, voices.size());
        assertEquals("TooruStory500008", voices.get(20).getVoiceFileName());
        assertTrue(first.contains(AUDIO.resolve("story/TooruStory500008.ogg")));
        assertEquals("Tooru0101A", voices.get(0).getVoiceFileName());
        assertEquals("Tooru0901", voices.get(16).getVoiceFileName());
        assertEquals("Tooru0801A", voices.get(18).getVoiceFileName());
        assertEquals(24, voices.stream().map(BatVoiceGrp.BatVoice::getVoiceCodeName).distinct().count());
        assertTrue(first.stream().allMatch(Files::isRegularFile));
        assertEquals(first, TooruVoiceInstaller.register(bank, PS2, AUDIO));
        assertArrayEquals(original, bankBytes());
        bank.getVoiceList().remove(group);
        assertArrayEquals(inherited, bankBytes());
    }

    @Test
    void reserveRegistrationDoesNotOverwriteThePlayerOrDuplicateGroups() throws Exception {
        TooruVoiceInstaller.install(mek, waz, bank, PS2, AUDIO);
        var original = bankBytes();
        var files = TooruVoiceInstaller.registerReserve(bank, PS2, AUDIO);
        assertEquals(13, files.size());
        var registered = bankBytes();
        assertEquals("TOORU2", readBank(registered).getVoiceList().get(group + 1).getCharacterCodeName());
        assertEquals(files, TooruVoiceInstaller.registerReserve(bank, PS2, AUDIO));
        TooruVoiceInstaller.register(bank, PS2, AUDIO);
        assertThrows(IOException.class, () -> TooruVoiceInstaller.registerReserve(bank, PS2, work));
        assertArrayEquals(registered, bankBytes());
        bank.getVoiceList().remove(group + 1);
        assertArrayEquals(original, bankBytes());
    }

    @Test
    void missingRecordingDoesNotReplaceTheExistingBank() throws Exception {
        TooruVoiceInstaller.install(mek, waz, bank, PS2, AUDIO);
        byte[] before = bankBytes();
        assertThrows(IOException.class, () -> TooruVoiceInstaller.register(bank, PS2, work));
        assertArrayEquals(before, bankBytes());
        assertEquals(24, TooruVoiceInstaller.register(bank, PS2, AUDIO).size());
        assertEquals(group + 1, bank.getVoiceList().size());
    }

    @Test
    void nativeSlotsAndMaterialReplaceEveryKouDependencyAfterBinaryRoundTrip() throws IOException {
        TooruVoiceInstaller.install(mek, waz, bank, PS2, AUDIO);
        var file = work.resolve("Tooru.mek");
        new MekGenerator().generate(file.toString(), mek, ENCODING);
        var parsed = new MekParser().parse(Files.readAllBytes(file), "Tooru.mek", ENCODING);
        var info = parsed.getMekVoiceInfo();
        assertEquals(group, info.getVersion());
        assertEquals(3, info.getVoiceSlots().size());
        assertEquals(13, info.getBuiltinEmotionCount());
        var block = parsed.getMekMaterialBlock();
        assertEquals(88, block.getTrailingEntries().size());
        for (var entry : block.getEntries()) {
            var groups = entry.getVoiceGroups();
            assertEquals(group + 1, groups.size());
            for (int id : groups.get(group)) assertTrue(id >= 0 && id < 24, "reserved voice preloaded " + id);
            for (int i = 0; i < group; i++) assertEquals(0, groups.get(i).length);
        }
        int[] firstLine = {10, 12, 14, 18, 4, 6};
        for (int slot = 0; slot < info.getVoiceSlots().size(); slot++) {
            int[] loaded = block.getRegularEntries().get(7 + slot).getVoiceGroups().get(group);
            assertEquals(slot == 0 ? List.of(20) : List.of(16, 17), info.getTable().get(6).get(slot).stream()
                    .map(Mek.MekVoiceInfo.Entry::getGroupId).toList());
            assertEquals(22, info.getTable().get(11).get(slot).get(0).getGroupId());
            assertEquals(List.of(16, 17, 23), info.getTable().get(12).get(slot).stream()
                    .map(Mek.MekVoiceInfo.Entry::getGroupId).toList());
            for (var row : info.getTable()) {
                for (var entry : row.get(slot)) assertTrue(Arrays.stream(loaded).anyMatch(id -> id == entry.getGroupId()));
            }
            // 61B640 根据连段伤害指定 0..3，65C03E 直接使用查表结果。
            var combo = info.getTable().get(10).get(slot);
            assertEquals(4, combo.size());
            for (var entry : combo) assertTrue(Arrays.stream(loaded).anyMatch(id -> id == entry.getGroupId()));
            for (int row = 0; row < firstLine.length; row++) {
                var cell = info.getTable().get(row).get(slot);
                assertEquals(firstLine[row], cell.get(0).getGroupId());
                assertEquals(firstLine[row] + 1, cell.get(1).getGroupId());
                assertEquals(100, cell.stream().mapToInt(Mek.MekVoiceInfo.Entry::getWeight).sum());
                for (var entry : cell) {
                    assertEquals(-1, entry.getVoiceType());
                    assertTrue(Arrays.stream(loaded).anyMatch(id -> id == entry.getGroupId()));
                }
            }
        }
    }

    @Test
    void gravityFieldSpeaksOnlyInTheSharedAirAndGroundPhase() throws IOException {
        TooruVoiceInstaller.install(mek, waz, bank, PS2, AUDIO);
        var calls = calls(62);
        assertEquals(1, calls.size());
        var shared = waz.getSkillList().get(74).getPhasesInfo().get(2);
        assertTrue(shared.getSkillUnitCollection().stream()
                .anyMatch(unit -> unit.getSkillInfoObjectList().contains(calls.get(0))));
        assertEquals(0, calls.get(0).getStartFrame());
        assertEquals(Set.of(1), ids(calls.get(0)));
        assertEquals(100, probability(calls.get(0)));
        assertArrayEquals(new int[]{1}, mek.getMekMaterialBlock().getTrailingEntries().get(62).getVoiceGroups().get(group));
        assertEquals(3, calls(25).size());
        assertEquals(2, calls(42).size());
    }

    @Test
    void remapsSourcePhasesAndSpecialChoicesAndKeepsEachSuperOutsideItsLoops() throws Exception {
        TooruVoiceInstaller.install(mek, waz, bank, PS2, AUDIO);
        var path = work.resolve("Tooru.waz");
        new WazGenerator().generate(path.toString(), waz, ENCODING);
        byte[] first = Files.readAllBytes(path);
        waz = new WazParser().parse(first, "Tooru.waz", ENCODING);
        for (int row = 0; row < 88; row++) {
            var calls = calls(row);
            if (Set.of(63, 64).contains(row)) assertTrue(calls.isEmpty());
            else assertFalse(calls.isEmpty(), "row " + row);
            if (row == 87) {
                assertEquals(1, calls.size());
                assertEquals(3, calls.get(0).getInt3());
                assertEquals(Set.of(21), ids(calls.get(0)));
            }
            if (row >= 66 && row <= 86) {
                assertEquals(1, calls.size(), "super " + row);
                assertEquals(3, calls.get(0).getInt3());
                assertEquals(Set.of(8, 9), ids(calls.get(0)));
                assertEquals(100, probability(calls.get(0)));
            }
            var loaded = new HashSet<Integer>();
            for (var call : calls) {
                if (row < 66) assertEquals(8, call.getInt3());
                assertEquals(call.getStartFrame(), call.getEndFrame());
                loaded.addAll(ids(call));
            }
            var dependencies = mek.getMekMaterialBlock().getTrailingEntries().get(row).getVoiceGroups().get(group);
            assertArrayEquals(loaded.stream().mapToInt(Integer::intValue).sorted().toArray(), dependencies);
        }
        assertEquals(2, calls(0).get(0).getStartFrame());
        assertEquals(30, payload(calls(0).get(0).getByteDataList().get(0)).getInt(8));
        assertEquals(2, calls(1).size()); // 两条互斥空地分支
        assertEquals(2, calls(35).size());
        assertTrue(calls(35).stream().allMatch(call -> call.getStartFrame() == 22));
        assertEquals(4, calls(48).get(0).getStartFrame());
        assertEquals(List.of(100, 30), calls(42).stream().map(TooruVoiceInstallerTest::probability).toList());
        assertEquals(30, probability(calls(23).get(0)));
        assertEquals(100, probability(calls(46).get(0)));
        // E・フィンガー 11/3、クラッシュハンマー 10/5 没有后续录音，仅保留各自的首次攻击。
        assertEquals(1, calls(16).size());
        assertEquals(1, calls(20).size());
        for (int row : List.of(23, 24, 46, 65)) assertEquals(Set.of(0, 1, 2, 3), ids(calls(row).get(0)));
        for (int row : List.of(56, 57)) assertEquals(Set.of(6, 7), ids(calls(row).get(0)));
        TooruVoiceInstaller.install(mek, waz, bank, PS2, AUDIO);
        new WazGenerator().generate(path.toString(), waz, ENCODING);
        assertArrayEquals(first, Files.readAllBytes(path));
        assertEquals(group + 1, bank.getVoiceList().size());
    }

    private List<CEventVoice> calls(int row) {
        int skill = mek.getMekWeaponInfoMap().get(row).getWazSequence();
        return waz.getSkillList().get(skill).getPhasesInfo().stream()
                .flatMap(phase -> phase.getSkillUnitCollection().stream())
                .filter(unit -> unit.getUnitQuantity() == 53)
                .flatMap(unit -> unit.getSkillInfoObjectList().stream())
                .map(CEventVoice.class::cast).toList();
    }

    private Set<Integer> ids(CEventVoice call) {
        var ids = new HashSet<Integer>();
        assertEquals(call.getResult(), call.getByteDataList().size());
        for (byte[] bytes : call.getByteDataList()) {
            assertEquals(group, payload(bytes).getInt(0));
            ids.add(payload(bytes).getInt(4));
        }
        return ids;
    }

    private static ByteBuffer payload(byte[] raw) {
        return ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static int probability(CEventVoice call) {
        return call.getByteDataList().stream().mapToInt(bytes -> payload(bytes).getInt(8)).sum();
    }

    private static BatVoiceGrp readBank(byte[] bytes) {
        return (BatVoiceGrp) new BatVoiceGrpParser().parse(new BinaryReader(bytes, ENCODING));
    }

    private byte[] bankBytes() throws IOException {
        var out = new ByteArrayOutputStream();
        try (var writer = new BinaryWriter(out, ENCODING)) {
            new BatVoiceGrpGenerator().generate(writer, bank);
        }
        return out.toByteArray();
    }
}

package com.giga.nexas.transfer.bhe2bsdx.meka.initializer;

import com.giga.nexas.dto.bsdx.Bsdx;
import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.dto.bsdx.grp.groupmap.BatVoiceGrp;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventRadialLine;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventSprite;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVoice;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.util.InitializerRadialLines;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** 用当前试玩包的实际生效文件复测，输入由 tools/bfe_delivery/bhe_init.py prepare 提供。 */
class TestBheInitializerOverlay {
    private static final Path WORK = Path.of("target/bhe-init-build");
    private static final String ENCODING = "windows-31j";
    private final BsdxBinService io = new BsdxBinService();
    @TempDir Path temp;

    private record Actor(String name, int slot, int skill, int motion, int voice) {}
    private static final List<Actor> ACTORS = List.of(
            new Actor("tsukuyomi", 18, 31, 60, 15), new Actor("yuri", 14, 26, 65, 15),
            new Actor("freja", 16, 31, 61, 18), new Actor("nagi", 17, 28, 66, 29),
            new Actor("misaki", 20, 32, 60, 4), new Actor("naoto", 19, 30, 60, 37),
            new Actor("katou", 19, 30, 62, 46), new Actor("wilhelm", 16, 30, 60, 29),
            new Actor("motoki", 16, 30, 62, 37));

    private <T> T read(Path file, Class<T> type) throws IOException {
        return type.cast(io.parse(file.toString(), ENCODING).getData());
    }

    private Path encode(Path file, Bsdx value) throws IOException {
        io.generate(file.toString(), value, ENCODING);
        return file;
    }

    @Test
    void writeOverlay() throws Exception {
        writeOverlay(false);
    }

    @Test
    void writeLinesOverlay() throws Exception {
        writeOverlay(true);
    }

    private void writeOverlay(boolean lines) throws Exception {
        String prefix = lines ? "lines-" : "";
        Path input = WORK.resolve(prefix + "inputs").toRealPath();
        Path target = Path.of("target").toRealPath();
        assertEquals(target.resolve("bhe-init-build/" + prefix + "inputs"), input);
        var voices = read(input.resolve("BatVoice.grp"), BatVoiceGrp.class);
        var gear = read(input.resolve("WeaponEquip.dat"), Dat.class).getData();
        var files = new ArrayList<Path>();
        for (int i = 0; i < ACTORS.size(); i++) {
            Actor actor = ACTORS.get(i);
            String name = actor.name();
            var spm = read(input.resolve(name + ".spm"), Spm.class);
            var mek = read(input.resolve(name + ".mek"), Mek.class);
            var waz = read(input.resolve(name + ".waz"), Waz.class);
            assertEquals(actor.slot(), gear.get(104 + i).get(13));
            int count = waz.getSkillList().size();
            var weapon = mek.getMekWeaponInfoMap().get(actor.slot());
            assertEquals(actor.skill(), weapon.getWazSequence());
            assertEquals(2, weapon.getWeaponCategory());
            var mat = mek.getMekMaterialBlock();
            int index = mat.getRegularCount() + actor.slot();
            var original = mat.getEntries().get(index);
            var oldTail = mat.getTrailingEntries().get(actor.slot());
            var phase = waz.getSkillList().get(actor.skill()).getPhasesInfo().get(0);
            var oldPresentation = phase.getSkillUnitCollection().stream()
                    .filter(TestBheInitializerOverlay::presentation).toList();
            var sprites = Map.of(name + ".spm", spm);
            InitializerPresentation.apply(name + ".waz", mek, waz, sprites, voices);
            boolean added = lines && checkLine(name, waz, actor.skill());
            assertEquals(count, waz.getSkillList().size());
            Path f1 = encode(temp.resolve(name + ".waz"), waz);
            Path f2 = encode(temp.resolve(name + ".mek"), mek);
            var actual = read(f1, Waz.class).getSkillList().get(actor.skill()).getPhasesInfo().get(0);
            var units = actual.getSkillUnitCollection();
            assertEquals(1, units.stream().filter(u -> u.getUnitQuantity() == 53).count());
            var calls = units.stream().filter(u -> u.getUnitQuantity() == 53).findFirst().orElseThrow().getSkillInfoObjectList();
            assertEquals(1, calls.size());
            var call = (CEventVoice) calls.get(0);
            assertEquals(3, call.getStartFrame());
            assertEquals(3, call.getEndFrame());
            var data = ByteBuffer.wrap(call.getByteDataList().get(0)).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(31 + i, data.getInt());
            assertEquals(actor.voice(), data.getInt());
            assertEquals(100, data.getInt());
            var result = read(f2, Mek.class).getMekMaterialBlock().getTrailingEntries().get(actor.slot());
            assertArrayEquals(new int[]{actor.voice()}, result.getVoiceGroups().get(31 + i));
            assertArrayEquals(new int[]{88}, result.getSeGroups().get(0));
            assertArrayEquals(new int[]{85}, result.getSeGroups().get(25));
            var images = result.getSpriteGroups().get(142 + i);
            var poses = units.get(0).getSkillInfoObjectList();
            int first = 0;
            for (var event : poses) {
                var pose = (CEventSprite) event;
                assertEquals(first, pose.getStartFrame());
                assertEquals(-1, pose.getSpmFileSequence());
                if (first < 17) assertEquals(actor.motion(), pose.getActionGroupNumber());
                first = pose.getEndFrame() + 1;
                var pattern = spm.getAnimData().get(pose.getActionGroupNumber()).getPatData().get(pose.getActionNumber());
                for (int base : pattern.getPageNo()) for (int dir = 0; dir <= 4; dir++) {
                    for (var chip : spm.getPageData().get(base + dir).getChipData()) {
                        assertTrue(Arrays.stream(images).anyMatch(n -> n == chip.getImageNo()), name);
                    }
                }
            }
            assertEquals(50, first);
            assertEquals(0, ((CEventSprite) poses.get(poses.size() - 1)).getActionGroupNumber());
            // 二次安装必须稳定，双重索引、技能数量、装备槽和所有非目标字节都要保持不变。
            InitializerPresentation.apply(name + ".waz", mek, waz, sprites, voices);
            assertEquals(-1, Files.mismatch(f1, encode(temp.resolve("twice.waz"), waz)));
            assertEquals(-1, Files.mismatch(f2, encode(temp.resolve("twice.mek"), mek)));
            // 只撤销本次写入的事件。直接换回整段会漏掉误删的 63、取消、重置或 SE。
            var remaining = phase.getSkillUnitCollection();
            remaining.removeIf(u -> presentation(u) || added && u.getUnitQuantity() == 64);
            remaining.addAll(oldPresentation);
            remaining.sort(Comparator.comparingInt(SkillUnit::getUnitQuantity));
            mat.getEntries().set(index, original);
            mat.getTrailingEntries().set(actor.slot(), oldTail);
            assertEquals(-1, Files.mismatch(input.resolve(name + ".waz"), encode(temp.resolve("restore.waz"), waz)), name);
            assertEquals(-1, Files.mismatch(input.resolve(name + ".mek"), encode(temp.resolve("restore.mek"), mek)), name);
            files.add(f1);
            files.add(f2);
        }
        if (lines) {
            for (String name : List.of("Akao", "Sou", "Tooru", "Genha", "Yagisawa", "Bachelor",
                    "Quwon", "Ayane", "Tukina", "Leviathan", "Leviathan2")) {
                var src = input.resolve(name + ".waz");
                var waz = read(src, Waz.class);
                var mek = read(input.resolve(name + ".mek"), Mek.class);
                var items = mek.getMekWeaponInfoMap().entrySet().stream()
                        .filter(e -> e.getValue() != null && e.getValue().getWeaponCategory() == 2).toList();
                assertEquals(1, items.size(), name);
                var item = items.get(0);
                if (name.equals("Sou")) {
                    // The initializer stays at the original ordinal for both the historical
                    // hidden bank and the expanded menu. FEI category distinguishes them.
                    var backstep = mek.getMekWeaponInfoMap().get(175);
                    assertEquals("SP_BACKSTEP", backstep.getWeaponSequence());
                    assertEquals(174, item.getKey());
                    assertEquals(backstep.getWeaponCategory() == 0 ? 0 : 2, item.getValue().getWeaponIdentifier() & 2);
                }
                var skill = waz.getSkillList().get(item.getValue().getWazSequence());
                assertEquals(name.equals("Akao") ? "INITILIZER" : "INITIALIZER", skill.getSkillNameEnglish());
                var phase = skill.getPhasesInfo().get(0);
                boolean added = checkLine(name, waz, item.getValue().getWazSequence());
                Path result = encode(temp.resolve(name + ".waz"), waz);
                files.add(result);
                if (name.equals("Akao")) {
                    assertEquals(-1L, Files.mismatch(src, input.resolve("赤緒.waz")));
                    files.add(Files.copy(result, temp.resolve("赤緒.waz")));
                }
                // 移除本次事件后必须还原原始二进制，普通 FC 和其他武装不能发生差分。
                if (added) assertTrue(phase.getSkillUnitCollection().removeIf(u -> u.getUnitQuantity() == 64));
                assertEquals(-1L, Files.mismatch(src, encode(temp.resolve("restore.waz"), waz)), name);
            }
        }
        Path output = WORK.resolve(prefix + "patched");
        Files.createDirectories(output);
        assertEquals(target.resolve("bhe-init-build/" + prefix + "patched"), output.toRealPath());
        for (Path file : files) {
            Path dest = output.resolve(file.getFileName());
            if (Files.exists(dest)) assertEquals(-1, Files.mismatch(file, dest), dest.toString());
            else Files.copy(file, dest);
        }
    }

    private static boolean presentation(SkillUnit unit) {
        return unit.getUnitQuantity() == 0 || unit.getUnitQuantity() == 53;
    }

    private static boolean checkLine(String name, Waz waz, int index) {
        var init = waz.getSkillList().get(index);
        assertEquals("イニシャライザ", init.getSkillNameJapanese(), name);
        boolean present = init.getPhasesInfo().stream().flatMap(p -> p.getSkillUnitCollection().stream())
                .anyMatch(u -> u.getUnitQuantity() == 64 && (!u.getSkillInfoObjectList().isEmpty()
                        || !u.getSkillInfoUnknownList().isEmpty()));
        boolean added = InitializerRadialLines.addMissing(name + ".waz", waz);
        assertEquals(!present, added, name);
        assertFalse(InitializerRadialLines.addMissing(name + ".waz", waz));
        if (present) return false; // 既有演出允许任意阶段及数量，后面的原始字节比对会校验完整性。
        var slots = init.getPhasesInfo().stream().flatMap(p -> p.getSkillUnitCollection().stream())
                .filter(u -> u.getUnitQuantity() == 64).toList();
        assertEquals(1, slots.size(), name);
        var events = slots.get(0).getSkillInfoObjectList();
        assertEquals(1, events.size(), name);
        var line = assertInstanceOf(CEventRadialLine.class, events.get(0), name);
        int start = name.equals("Sou") ? 20 : 14;
        assertEquals(start, line.getStartFrame(), name);
        assertEquals(start + 2, line.getEndFrame(), name);
        return true;
    }
}

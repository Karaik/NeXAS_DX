package com.giga.nexas.transfer.bfe2bsdx.voice;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVoice;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** Cross-batch assertions for MEK voice banks and WAZ preloads. */
public final class VoiceAssertions {
    private VoiceAssertions() {}

    public static void checkPreloads(Mek mek, Waz waz, int group, int count, int width, int expectedEvents) {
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

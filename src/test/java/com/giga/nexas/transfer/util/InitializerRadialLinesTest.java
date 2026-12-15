package com.giga.nexas.transfer.util;

import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.parser.WazParser;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventRadialLine;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.SkillInfoUnknown;
import com.giga.nexas.io.BinaryWriter;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class InitializerRadialLinesTest {
    private Waz kou() throws IOException {
        return new WazParser().parse(Files.readAllBytes(Path.of("src/main/resources/game/bsdx/waz/Kou.waz")),
                "Kou", "windows-31j");
    }

    private byte[] event(CEventRadialLine line) throws IOException {
        var buffer = new ByteArrayOutputStream();
        try (var writer = new BinaryWriter(buffer)) {
            line.writeInfo(writer);
        }
        return buffer.toByteArray();
    }

    @Test
    void nativeCoordinatesAndOnlyTheInitializer() throws Exception {
        var waz = kou();
        var source = waz.getSkillList().get(366).getPhasesInfo().stream()
                .flatMap(p -> p.getSkillUnitCollection().stream()).filter(u -> u.getUnitQuantity() == 64)
                .flatMap(u -> u.getSkillInfoObjectList().stream()).map(CEventRadialLine.class::cast)
                .findFirst().orElseThrow();
        var init = waz.getSkillList().get(403).getPhasesInfo().get(0);
        assertFalse(InitializerRadialLines.addMissing("Kou.waz", waz));
        assertTrue(InitializerRadialLines.addMissing("Tsukuyomi.waz", waz));
        var line = init.getSkillUnitCollection().stream().filter(u -> u.getUnitQuantity() == 64)
                .flatMap(u -> u.getSkillInfoObjectList().stream()).map(CEventRadialLine.class::cast)
                .findFirst().orElseThrow();
        assertEquals(14, line.getStartFrame());
        assertEquals(16, line.getEndFrame());
        source.setStartFrame(14);
        source.setEndFrame(16);
        assertArrayEquals(event(source), event(line));
        line.setInt4(73);
        assertFalse(InitializerRadialLines.addMissing("Tsukuyomi.waz", waz));
        assertEquals(73, line.getInt4());
        assertEquals(100, source.getInt4());
    }

    @Test
    void respectsAHandmadeEffectInALaterPhase() throws Exception {
        var waz = kou();
        var init = waz.getSkillList().get(403);
        var later = new Waz.Skill.SkillPhase();
        var unit = new SkillUnit(64, "集中線");
        var existing = new CEventRadialLine(29);
        unit.getSkillInfoObjectList().add(existing);
        later.getSkillUnitCollection().add(unit);
        init.getPhasesInfo().add(later);
        assertFalse(InitializerRadialLines.addMissing("Sou.waz", waz));
        assertSame(existing, later.getSkillUnitCollection().get(0).getSkillInfoObjectList().get(0));
        assertTrue(init.getPhasesInfo().get(0).getSkillUnitCollection().stream().noneMatch(u -> u.getUnitQuantity() == 64));
    }

    @Test
    void retainsUnknownDataAndIgnoresUnrelatedSkills() throws Exception {
        var waz = kou();
        var init = waz.getSkillList().get(403);
        var units = init.getPhasesInfo().get(0).getSkillUnitCollection();
        var slot = new SkillUnit(64, "集中線");
        slot.getSkillInfoUnknownList().add(new SkillInfoUnknown(29));
        units.add(slot);
        assertFalse(InitializerRadialLines.addMissing("Akao.waz", waz));
        assertSame(units, init.getPhasesInfo().get(0).getSkillUnitCollection());
        assertSame(slot, units.get(units.size() - 1));
        units.remove(slot);
        init.setSkillNameEnglish("INITILIZER");
        assertFalse(InitializerRadialLines.addMissing("Tooru.waz", waz));
        assertTrue(InitializerRadialLines.addMissing("赤緒.waz", waz));
        assertFalse(InitializerRadialLines.addMissing("Akao.waz", waz));
    }
}

package com.giga.nexas.transfer.bhe2bsdx.meka.sou;

import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventWazaSelect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.SkillInfoObject;
import com.giga.nexas.service.BheBinService;
import com.giga.nexas.service.BsdxBinService;
import com.giga.nexas.transfer.bhe2bsdx.meka.bhecommon.term.BheInfoCollectionObjectGraphRewriter;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.convert.waz.BheToBsdxWazConverter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SouHomingLaserLockTest {
    @TempDir Path temp;

    @Test
    void chargedLaserUsesItsOwnLockCountAndConsumesItBeforeRepeating() throws Exception {
        var source = (com.giga.nexas.dto.bhe.waz.Waz)new BheBinService().parse(
                "src/main/resources/game/bhe/waz/sou/sou.waz", "windows-31j").getData();
        var small = new com.giga.nexas.dto.bhe.waz.Waz("sou");
        for (String id : List.of("H_LASER02", "H_LASER03"))
            small.getSkillList().add(source.getSkillList().stream()
                    .filter(s -> s != null && id.equals(s.getSkillNameEnglish())).findFirst().orElseThrow());
        var target = new BheToBsdxWazConverter().convert(small);
        target.setExtensionName("waz");
        new BheInfoCollectionObjectGraphRewriter().rewrite(target, "SouHomingLaserLockTest");
        var priorLevel = target.getSkillList().get(0);
        var originalBeam = events(target.getSkillList().get(1), 2, 48, CEventEffect.class).stream()
                .filter(effect -> effect.getInt1() == 1).findFirst().orElseThrow();
        int flags = originalBeam.getInt3();
        SouHomingLaserLockFixer.install(target, small, 23);
        assertEquals(3, target.getSkillList().size(), "the equipped level gets one independent sampler");
        assertSame(priorLevel, target.getSkillList().get(0));
        var caller = target.getSkillList().get(1);
        var sampler = target.getSkillList().get(2);
        var first = events(caller, 0, 48, CEventEffect.class).get(0);
        var ref = first.getCeventEffectUnitList().stream().filter(u -> u.getUnitSlotNum() == 3)
                .map(u -> (CEventWazaSelect)u.getData()).findFirst().orElseThrow();
        assertEquals(23, ref.getWazFileNo());
        assertSame(sampler, target.getSkillList().get(ref.getWazSequenceNo()));
        assertTrue(events(caller, 0, 71, CEventChange.class).stream().anyMatch(e ->
                e.getBsdxInfoCollectionList1().stream().anyMatch(t -> t.getTypeList().equals(List.of(2, 4, 3)))));
        var repeat = events(caller, 2, 71, CEventChange.class).get(0);
        assertTrue(repeat.getBsdxInfoCollectionList1().stream().anyMatch(t ->
                t.getTypeList().equals(List.of(2, 0, 0, 5)) && t.getParamList().equals(List.of(0))));
        var beam = events(caller, 2, 48, CEventEffect.class).stream().filter(e -> e.getInt1() == 1).findFirst().orElseThrow();
        assertEquals(flags & ~32, beam.getInt3());
        assertEquals(flags, originalBeam.getInt3());
        var codec = new BsdxBinService();
        var file = temp.resolve("sou.waz");
        codec.generate(file.toString(), target, "windows-31j");
        var parsed = (Waz)codec.parse(file.toString(), "windows-31j").getData();
        SouHomingLaserLockFixer.install(parsed, small, 23);
        var output = temp.resolve("again.waz");
        codec.generate(output.toString(), parsed, "windows-31j");
        assertEquals(-1L, Files.mismatch(file, output));
    }

    private static <T extends SkillInfoObject> List<T> events(Waz.Skill skill, int phase, int slot, Class<T> type) {
        return skill.getPhasesInfo().get(phase).getSkillUnitCollection().stream()
                .filter(u -> u.getUnitQuantity() == slot).flatMap(u -> u.getSkillInfoObjectList().stream())
                .map(type::cast).toList();
    }
}

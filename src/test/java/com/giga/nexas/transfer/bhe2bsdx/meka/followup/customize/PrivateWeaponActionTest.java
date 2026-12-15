package com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize;

import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PrivateWeaponActionTest {
    @Test
    void phaseClockKeepsPoseOrderAndRelocatesTheLocalEmissionWindowAndLoop() {
        var skill = new Waz.Skill();
        var phase = new Waz.Skill.SkillPhase();
        skill.getPhasesInfo().add(phase);
        var poses = new SkillUnit(0, "");
        var pose = frames(new CEventSprite(13), 7, 9);
        var recoil = frames(new CEventSprite(13), 10, 14);
        poses.getSkillInfoObjectList().add(pose);
        poses.getSkillInfoObjectList().add(recoil);
        var emissions = new SkillUnit(48, "");
        var burst = frames(new CEventEffect(19), 7, 14);
        var sub = new CEventEffect.CEventEffectUnit();
        sub.setBuffer(1);
        sub.setUnitSlotNum(3);
        var emission = frames(new CEventWazaSelect(4), 3, 7);
        sub.setData(emission);
        burst.getCeventEffectUnitList().add(sub);
        emissions.getSkillInfoObjectList().add(burst);
        var loop = frames(new SkillInfoUnknown(255), 7, 14);
        loop.setInt1(-1); loop.setInt2(1); loop.setInt3(-2);
        emissions.getSkillInfoUnknownList().add(loop);
        phase.getSkillUnitCollection().add(poses);
        phase.getSkillUnitCollection().add(emissions);

        PrivateWeaponAction.retimePhase(skill, 0, n -> n < 8 ? n / 4 : 2 + (n - 8) / 5);
        assertTrue(pose.getEndFrame() < recoil.getStartFrame());
        assertEquals(recoil.getStartFrame(), burst.getStartFrame() + emission.getStartFrame());
        assertEquals(burst.getEndFrame(), burst.getStartFrame() + emission.getEndFrame());
        assertEquals(burst.getStartFrame(), loop.getStartFrame());
        assertEquals(burst.getEndFrame(), loop.getEndFrame());
        assertEquals(-2, loop.getInt3());
    }

    @Test
    void onlyPositiveAbsoluteHeatOnThisActorChanges() {
        var skill = new Waz.Skill();
        var phase = new Waz.Skill.SkillPhase();
        skill.getPhasesInfo().add(phase);
        var heat = new SkillUnit(40, "");
        var source = value(0, 0, 0, 200);
        var cooling = value(0, 0, 0, -30);
        var unknown = value(1, 0, 0, 200);
        heat.getSkillInfoObjectList().addAll(java.util.List.of(source, cooling, unknown));
        phase.getSkillUnitCollection().add(heat);
        var counter = new SkillUnit(35, "");
        counter.getSkillInfoObjectList().add(value(0, 0, 0, 200));
        phase.getSkillUnitCollection().add(counter);

        PrivateWeaponAction.clearActionHeat(skill);
        assertEquals(0, source.getInt4());
        assertEquals(-30, cooling.getInt4());
        assertEquals(200, unknown.getInt4());
        assertEquals(200, ((CEventVal) counter.getSkillInfoObjectList().get(0)).getInt4());
    }

    private static CEventVal value(int a, int b, int c, int d) {
        var value = frames(new CEventVal(0), 0, 0);
        value.setInt1(a); value.setInt2(b); value.setInt3(c); value.setInt4(d);
        return value;
    }

    private static <T extends SkillInfoObject> T frames(T event, int start, int end) {
        event.setStartFrame(start);
        event.setEndFrame(end);
        return event;
    }
}

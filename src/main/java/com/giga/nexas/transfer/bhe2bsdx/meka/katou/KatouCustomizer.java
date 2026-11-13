package com.giga.nexas.transfer.bhe2bsdx.meka.katou;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.CharacterWeaponVariants;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaCustomizer;

import java.util.ArrayList;
import java.util.List;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

public final class KatouCustomizer implements FollowupMekaCustomizer {

    public static final KatouCustomizer INSTANCE = new KatouCustomizer();

    private KatouCustomizer() {
    }

    @Override
    public void customizeBeforeWrite(FollowupMekaContext context) {
        Mek mek = requireMek(context, "Katou");
        Waz waz = requireWaz(context, "Katou");
        var movement = movement(mek, List.of(6, 11, 23, 21));
        Waz.Skill original = skill(waz, "トンファー：トンファー連打", "T_AXE04", 6);
        Waz.Skill stance = skill(waz, "トンファー：構え中", "0010", 2);
        Waz.Skill storage = skill(waz, "トンファー：収納", "0009", 1);
        Mek.MekWeaponInfo source = weapon(mek, waz, original, "トンファー連打", "PUNCH2");
        Mek.MekWeaponInfo donor = weapon(mek, waz, storage, "トンファー収納", "0008");
        Integer group = mek.getMekBasicInfo().getWazFileSequence();
        if (group == null || group < 0) throw drift("最终WAZ组缺失");

        int stanceIndex = waz.getSkillList().indexOf(stance);
        int storageIndex = waz.getSkillList().indexOf(storage);
        CharacterWeaponVariants.append(mek, waz, source, original,
                "トンファー・二連打", "DX_TONFA_TWO_HIT", 7,
                "左右の二撃を出し切り、トンファーを収納する。長い連打に付き合わず、短い攻めから距離を取り直したい。",
                copy -> makeFixedTwoHits(copy, group, stanceIndex, storageIndex), donor);
        KatouAdditionalVariants.append(mek, waz);
        movement.run();
    }

    private static void makeFixedTwoHits(Waz.Skill copy, int group, int stance, int storage) {
        CEventChange firstLoop = event(copy, 3, 71, CEventChange.class, 3, 3, 3, 3);
        CEventChange firstEnd = event(copy, 3, 71, CEventChange.class, 40, 40, 40, 40);
        CEventChange secondLoop = event(copy, 5, 71, CEventChange.class, 3, 3, 3, 3);
        CEventChange secondEnd = event(copy, 5, 71, CEventChange.class, 40, 40, 40, 40);
        CEventChange exit = event(copy, 6, 71, CEventChange.class, 15, 15, 15, 15);



        // 只移除已确认的按键循环；其余Change和事件保持原样。
        copy.getPhasesInfo().get(2).getSkillUnitCollection().stream()
                .filter(u -> Integer.valueOf(71).equals(u.getUnitQuantity())).findFirst().orElseThrow()
                .getSkillInfoObjectList().remove(firstLoop);
        copy.getPhasesInfo().get(4).getSkillUnitCollection().stream()
                .filter(u -> Integer.valueOf(71).equals(u.getUnitQuantity())).findFirst().orElseThrow()
                .getSkillInfoObjectList().remove(secondLoop);
        firstEnd.setStartFrame(12);
        firstEnd.setEndFrame(12);
        firstEnd.getBsdxInfoCollectionList2().get(0).setParamList(new ArrayList<>(List.of(3)));
        secondEnd.setStartFrame(12);
        secondEnd.setEndFrame(12);
        exit.getBsdxInfoCollectionList2().get(0).setParamList(new ArrayList<>(List.of(group, storage)));
    }

    private static IllegalStateException drift(String message) {
        return new IllegalStateException("Katou变体输入版本不符: " + message);
    }
}

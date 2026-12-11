package com.giga.nexas.transfer.bhe2bsdx.meka.naoto;

import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventHit;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.CharacterWeaponVariants;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaCustomizer;

import java.util.List;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.PrivateWeaponAction.retimePhase;
import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

public final class NaotoCustomizer implements FollowupMekaCustomizer {

    public static final NaotoCustomizer INSTANCE = new NaotoCustomizer();

    private NaotoCustomizer() {
    }

    @Override
    public void customizeBeforeWrite(FollowupMekaContext context) {
        Mek mek = requireMek(context, "Naoto");
        Waz waz = requireWaz(context, "Naoto");
        var movement = movement(mek, List.of(6, 12, 20, 18));
        Waz.Skill straight = skill(waz, "ストレートパンチ", "STRAIGHT04", 1);
        var straightWeapon = weapon(mek, waz, straight, "ストレートパンチ", "0003");
        Runnable originalStraight = NaotoStraightRework.prepare(straight, straightWeapon);
        NaotoAdditionalVariants.append(mek, waz, context);
        originalStraight.run();
        movement.run();
    }

    static void appendJab(Mek mek, Waz waz, int quickStraight, Mek.MekWeaponInfo straightMaterial) {
        var jab = skill(waz, "ジャブ", "STRAIGHT07", 1);
        CharacterWeaponVariants.append(mek, waz, weapon(mek, waz, jab, "ジャブ", "0001"), jab,
                "ワンツー・コンファーム", "DX_HIT_CONFIRM_ONE_TWO", 2,
                "踏み込んで素早いジャブを放つ。命中すれば短いストレートが続き、空振りでもすぐに動ける。",
                copy -> addHitConfirm(copy, mek.getMekBasicInfo().getWazFileSequence(), quickStraight), straightMaterial);
    }

    private static void addHitConfirm(Waz.Skill copy, int group, int straightIndex) {

        var unit = copy.getPhasesInfo().get(0).getSkillUnitCollection().stream()
                .filter(u -> Integer.valueOf(71).equals(u.getUnitQuantity())).findFirst().orElseThrow();
        if (unit.getSkillInfoObjectList().size() != 1) throw drift("原jab存在未确认的额外Change");

        CEventChange hit = new CEventChange(0x22);
        hit.setSlotNum(71);
        retimePhase(copy, 0, 1, 3);
        var punch = singleEvent(copy, 1, 41, CEventHit.class);
        punch.setInt13(0);
        punch.setInt16(0);
        punch.setSelfStunFrame(1);
        hit.setStartFrame(punch.getStartFrame());
        hit.setEndFrame(punch.getEndFrame());
        NaotoAdditionalVariants.openCancel(copy, 0, punch.getEndFrame() + 1);
        hit.setFlag(1);
        hit.setInt1(0);
        // 原版Yuri命中派生经当前Term重编译后的条件；本角色测试独立解析该原生样本对照。
        BsdxInfoCollection condition = new BsdxInfoCollection();
        condition.setInt1(0);
        condition.setInt2(0);
        condition.getTypeList().addAll(List.of(2, 6, 0, 0));
        condition.getParamList().add(0);
        condition.getIntList3().addAll(List.of(0, 0));
        hit.getBsdxInfoCollectionList1().add(condition);
        BsdxInfoCollection destination = new BsdxInfoCollection();
        destination.setInt1(16);
        destination.setInt2(0);
        destination.getTypeList().add(1);
        destination.getParamList().addAll(List.of(group, straightIndex));
        hit.getBsdxInfoCollectionList2().add(destination);
        // The confirmation is valid while the jab Hit is active. Its natural exit handles a whiff.
        unit.getSkillInfoObjectList().add(0, hit);
    }

    private static IllegalStateException drift(String message) {
        return new IllegalStateException("Naoto变体输入版本不符: " + message);
    }
}

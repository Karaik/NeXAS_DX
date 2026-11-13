package com.giga.nexas.transfer.bhe2bsdx.meka.naoto;

import com.giga.nexas.dto.bsdx.BsdxInfoCollection;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.CharacterWeaponVariants;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaCustomizer;

import java.util.List;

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
        Waz.Skill jab = skill(waz, "ジャブ", "STRAIGHT07", 1);
        Waz.Skill straight = skill(waz, "ストレートパンチ", "STRAIGHT04", 1);
        Mek.MekWeaponInfo source = weapon(mek, waz, jab, "ジャブ", "0001");
        Mek.MekWeaponInfo donor = weapon(mek, waz, straight, "ストレートパンチ", "0003");
        Integer group = mek.getMekBasicInfo().getWazFileSequence();
        if (group == null || group < 0) throw drift("最终WAZ组缺失");
        // 保留原Skill身份/索引，先准备完整时间轴，所有新增成功后再发布。
        Runnable originalStraight = NaotoStraightRework.prepare(straight, donor);
        int straightIndex = waz.getSkillList().indexOf(straight);
        CharacterWeaponVariants.append(mek, waz, source, jab,
                "ワンツー・コンファーム", "DX_HIT_CONFIRM_ONE_TWO", 8,
                "ジャブの命中時だけストレートへつなぐ。空振りでは追撃せず、近距離の確認から次の展開を選ぶ。",
                copy -> addHitConfirm(copy, group, straightIndex), donor);
        NaotoAdditionalVariants.append(mek, waz);
        originalStraight.run();
        movement.run();
    }

    private static void addHitConfirm(Waz.Skill copy, int group, int straightIndex) {

        var unit = copy.getPhasesInfo().get(0).getSkillUnitCollection().stream()
                .filter(u -> Integer.valueOf(71).equals(u.getUnitQuantity())).findFirst().orElseThrow();
        if (unit.getSkillInfoObjectList().size() != 1) throw drift("原jab存在未确认的额外Change");

        CEventChange hit = new CEventChange(0x22);
        hit.setSlotNum(71);
        hit.setStartFrame(11);
        hit.setEndFrame(16);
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
        // 保持原37f落空出口；只有命中条件成立才提前进入既有Straight。
        unit.getSkillInfoObjectList().add(0, hit);
    }

    private static IllegalStateException drift(String message) {
        return new IllegalStateException("Naoto变体输入版本不符: " + message);
    }
}

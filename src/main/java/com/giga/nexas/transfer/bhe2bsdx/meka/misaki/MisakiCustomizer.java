package com.giga.nexas.transfer.bhe2bsdx.meka.misaki;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.SkillUnit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.CharacterWeaponVariants;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaCustomizer;

import java.util.List;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

/**
 * みさき（Misaki）专属移植定制器入口
 *
 * <p>作为顶层定制入口，调度专门的修复器处理みさき专属的移植逻辑。</p>
 */
public final class MisakiCustomizer implements FollowupMekaCustomizer {

    public static final MisakiCustomizer INSTANCE = new MisakiCustomizer();
    // 与共享武装副本工具一致，忽略isEmpty等只读派生属性，不改变全局DTO或解析器配置。
    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private MisakiCustomizer() {
    }

    @Override
    public void customizeBeforeWrite(FollowupMekaContext context) {
        // 保留公共源身份与append计划驱动的发射数修复。
        MisakiSkillGlitchFixer.INSTANCE.fix(context);
        // 既有公共修复探针不包含角色载荷；真实落盘上下文不能只缺其中一项。
        if (context.getReboundMek() == null && context.getReboundWaz() == null) return;
        Mek mek = requireMek(context, "Misaki");
        Waz waz = requireWaz(context, "Misaki");
        var movement = movement(mek, List.of(5, 8, 17, 15));
        Waz.Skill front = skill(waz, "転移手：前方ビターン", "WARP_P1_11", 3);
        Waz.Skill rear = skill(waz, "転移手：後方ビターン", "WARP_P1_09", 3);
        Mek.MekWeaponInfo source = weapon(mek, waz, front, "転移手：前方ビターン", "0037");
        Mek.MekWeaponInfo donor = weapon(mek, waz, rear, "転移手：後方ビターン", "0033");
        CharacterWeaponVariants.append(mek, waz, source, front,
                "転移手・挟撃", "DX_PINCER_HANDS", 14,
                "前方、続いて後方から転移手を叩き込む二段の挟撃。床召還で動きを制限し、手を避けた相手には掴みを重ねたい。",
                copy -> addRearBeat(copy, rear), donor);
        mek.getMekBasicInfo().setMekDescription(
                "リンカネーターと融合したみさき。転移手による前後の挟撃や床召還で相手を牽制し、掴みや血水晶の武装を使い分ける。");
        MisakiAdditionalVariants.append(mek, waz, context);
        movement.run();
    }

    private static void addRearBeat(Waz.Skill copy, Waz.Skill rear) {
        CEventSprite lastPose = event(copy, 2, 0, CEventSprite.class, 3, 20, 3, 20);
        CEventChange end = event(copy, 2, 71, CEventChange.class, 20, 20, 20, 20);

        // donor技能也深复制；新增四条Effect及其动态位置/方向对象不能与原后方手共享。
        Waz.Skill rearCopy = JSON.convertValue(rear, Waz.Skill.class);
        List<CEventEffect> delayed = emitters(rearCopy);
        for (CEventEffect effect : delayed) {
            effect.setStartFrame(12);
            effect.setEndFrame(12);
        }
        effectUnit(copy).getSkillInfoObjectList().addAll(delayed);
        lastPose.setEndFrame(32);
        end.setStartFrame(32);
        end.setEndFrame(32);
    }

    private static List<CEventEffect> emitters(Waz.Skill skill) {
        return effectUnit(skill).getSkillInfoObjectList().stream()
                .filter(CEventEffect.class::isInstance).map(CEventEffect.class::cast).toList();
    }

    private static SkillUnit effectUnit(Waz.Skill skill) {
        var units = skill.getPhasesInfo().get(1).getSkillUnitCollection().stream()
                .filter(u -> Integer.valueOf(48).equals(u.getUnitQuantity())).toList();
        if (units.size() != 1 || units.get(0).getSkillInfoObjectList() == null) throw drift("P2 Effect槽缺失或重复");
        return units.get(0);
    }

    private static IllegalStateException drift(String message) {
        return new IllegalStateException("Misaki变体输入版本不符: " + message);
    }
}

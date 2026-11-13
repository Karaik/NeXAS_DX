package com.giga.nexas.transfer.bhe2bsdx.meka.tsukuyomi;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.*;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.CharacterWeaponVariants;

import java.util.ArrayList;
import java.util.List;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

/** 桜火：只处理本角色已重绑资源，由现有主流程在写出前调用。 */
public final class TsukuyomiCustomizer {
    public static final TsukuyomiCustomizer INSTANCE = new TsukuyomiCustomizer();

    private TsukuyomiCustomizer() { }

    public void customizeBeforeWrite(Mek mek, Waz waz) {
        if (mek == null || waz == null || mek.getMekBasicInfo() == null) {
            throw new IllegalStateException("Tsukuyomi变体缺少已重绑MEK/WAZ");
        }
        var movement = movement(mek, List.of(4, 11, 20, 18));
        var source = skill(waz, "袈裟", "PUNCH", 1);
        var sourceWeapon = weapon(mek, waz, source, "袈裟", "PUNCH");
        var sheath = skill(waz, "納刀", "0008", 1);
        var sheathWeapon = weapon(mek, waz, sheath, "納刀", "0003");

        int group = mek.getMekBasicInfo().getWazFileSequence();
        int target = waz.getSkillList().indexOf(sheath);

        CharacterWeaponVariants.append(mek, waz, sourceWeapon, source,
                "袈裟・一閃", "DX_KESA_ISSEN", 4,
                "踏み込んで一刀を放ち、納刀して仕切り直す。抜刀中の連撃とは使い分け、短い接近戦から次の間合いを作る。", copy -> {
                    CEventValRandom speed = event(copy, 1, 18, CEventValRandom.class, 8, 11, 8, 11);
                    CEventHit hit = event(copy, 1, 41, CEventHit.class, 10, 11, 10, 11);
                    var units = hit.getCeventHitUnitList().stream()
                            .filter(value -> Integer.valueOf(6).equals(value.getUnitSlotNum())).toList();
                    CEventTerm term = (CEventTerm) units.get(0).getData();
                    CEventChange exit = event(copy, 1, 71, CEventChange.class, 38, 38, 38, 38);

                    speed.setInt2(48);
                    term.getBsdxInfoCollectionList().get(0).setParamList(new ArrayList<>(List.of(60)));
                    exit.getBsdxInfoCollectionList2().get(0).setParamList(new ArrayList<>(List.of(group, target)));
                }, sheathWeapon);
        TsukuyomiAdditionalVariants.appendAll(mek, waz);
        movement.run();
    }

}

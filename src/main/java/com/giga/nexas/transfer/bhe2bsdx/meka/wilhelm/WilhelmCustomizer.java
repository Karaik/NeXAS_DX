package com.giga.nexas.transfer.bhe2bsdx.meka.wilhelm;

import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaCustomizer;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.CharacterWeaponVariants;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventEffect;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventTerm;

import java.util.ArrayList;
import java.util.List;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

public final class WilhelmCustomizer implements FollowupMekaCustomizer {

    public static final WilhelmCustomizer INSTANCE = new WilhelmCustomizer();

    private WilhelmCustomizer() {
    }

    @Override
    public void customizeBeforeWrite(FollowupMekaContext context) {
        var mek = requireMek(context, "Wilhelm");
        var waz = requireWaz(context, "Wilhelm");
        var movement = movement(mek, List.of(4, 8, 16, 16));
        WilhelmAdditionalVariants.appendAll(mek, waz);
        movement.run();
    }

    static void appendBase(com.giga.nexas.dto.bsdx.mek.Mek mek, com.giga.nexas.dto.bsdx.waz.Waz waz) {

        var source = skill(waz, "キャタピラ：主砲斉射", "0017", 2);
        var sourceWeapon = weapon(mek, waz, source, "主砲斉射", "0007");
        var ending = skill(waz, "キャタピラ：終了", "TACKLE05", 1);
        var endingWeapon = weapon(mek, waz, ending, "キャタピラ：終了", "0022");

        int group = mek.getMekBasicInfo().getWazFileSequence();
        int target = waz.getSkillList().indexOf(ending);
        CharacterWeaponVariants.append(mek, waz, sourceWeapon, source,
                "交互砲撃・離脱", "DX_ALTERNATE_CANNON_EXIT", 14,
                "左右の主砲を時間差で撃ち、四脚形態へ戻る。ミサイルで相手を動かし、二拍の砲撃を置いて間合いを取り直す。", copy -> {
                    var effects = copy.getPhasesInfo().get(1).getSkillUnitCollection().stream()
                            .filter(value -> Integer.valueOf(48).equals(value.getUnitQuantity()))
                            .flatMap(value -> value.getSkillInfoObjectList().stream()).toList();
                    List<CEventEffect> right = new ArrayList<>();
                    for (var object : effects) {
                        if (!(object instanceof CEventEffect effect)) continue;
                        var position = effect.getCeventEffectUnitList().stream()
                                .filter(value -> Integer.valueOf(7).equals(value.getUnitSlotNum()))
                                .map(value -> value.getData()).filter(CEventTerm.class::isInstance).map(CEventTerm.class::cast)
                                .findFirst();
                        if (position.isEmpty() || position.get().getBsdxInfoCollectionList().isEmpty()) continue;
                        var expression = position.get().getBsdxInfoCollectionList().get(0);
                        // Term辞書のPOS/OBJECT: object0のmemory2は右砲口。
                        if (Integer.valueOf(20).equals(expression.getInt1()) && List.of(1).equals(expression.getTypeList())
                                && List.of(0, 2).equals(expression.getIntList3())) right.add(effect);
                    }
                    CEventChange exit = event(copy, 2, 71, CEventChange.class, 50, 50, 50, 50);

                    for (CEventEffect effect : right) {
                        effect.setStartFrame(8);
                        effect.setEndFrame(8);
                    }
                    exit.getBsdxInfoCollectionList2().get(0).setParamList(new ArrayList<>(List.of(group, target)));
                    WilhelmAdditionalVariants.prepareAlternate(copy);
                }, endingWeapon);
    }

}

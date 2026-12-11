package com.giga.nexas.transfer.bhe2bsdx.meka.wilhelm;

import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaCustomizer;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.CharacterWeaponVariants;

import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.PrivateWeaponAction;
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
        CharacterWeaponVariants.append(mek, waz, sourceWeapon, source,
                "交互砲撃・離脱", "DX_ALTERNATE_CANNON_EXIT", 3,
                "左右の主砲で正面へ一発ずつ撃つ。一発目から武装を切り替えられ、撃ち切ると反動で一歩下がる。", target -> {
                    var action = PrivateWeaponAction.begin(target, 1, 11);
                    action.pose(source, 1, 0, 0, 0);
                    action.pose(source, 1, 1, 1, 2);
                    action.pose(source, 1, 3, 3, 6);
                    action.pose(source, 1, 33, 7, 11);
                    action.shot(source, 1, 0, 0, 0, 54, -8);
                    action.shot(source, 1, 0, 1, 3, 54, 8);
                    action.sound(source, 1, 0, 0);
                    action.sound(source, 1, 0, 3);
                    action.step(6, 8, -8);
                });
    }
}

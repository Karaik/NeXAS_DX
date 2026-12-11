package com.giga.nexas.transfer.bhe2bsdx.meka.katou;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.PrivateWeaponAction;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.CharacterWeaponVariants;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaCustomizer;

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
        var source = weapon(mek, waz, original, "トンファー連打", "PUNCH2");
        CharacterWeaponVariants.append(mek, waz, source, original,
                "トンファー・二連打", "DX_TONFA_TWO_HIT", 2,
                "正面へ踏み込み、左右のトンファーを続けて打ち込む。一撃目から次の武装に切り替えられる。", target -> {
                    var action = PrivateWeaponAction.begin(target, 5, 13);
                    action.step(0, 5, 22);
                    action.pose(original, 2, 0, 0, 0);
                    action.pose(original, 2, 1, 1, 2);
                    action.pose(original, 2, 3, 3, 4);
                    action.pose(original, 2, 5, 5, 5);
                    action.pose(original, 4, 1, 6, 7);
                    action.pose(original, 4, 3, 8, 9);
                    action.pose(original, 4, 5, 10, 11);
                    action.pose(original, 4, 7, 12, 13);
                    action.strike(original, 2, 1, 1, 5, 30);
                    action.strike(original, 4, 1, 6, 11, 34);
                    action.sound(original, 2, 0, 1);
                    action.sound(original, 4, 0, 6);
                });
        KatouAdditionalVariants.append(mek, waz);
        movement.run();
    }
}

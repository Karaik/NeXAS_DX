package com.giga.nexas.transfer.bhe2bsdx.meka.nagi;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventChange;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventHit;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventSprite;
import com.giga.nexas.dto.bsdx.waz.wazfactory.wazinfoclass.obj.CEventVal;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.CharacterWeaponVariants;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaCustomizer;

import java.util.List;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

public final class NagiCustomizer implements FollowupMekaCustomizer {

    public static final NagiCustomizer INSTANCE = new NagiCustomizer();

    private NagiCustomizer() {
    }

    @Override
    public void customizeBeforeWrite(FollowupMekaContext context) {
        Mek mek = requireMek(context, "Nagi");
        Waz waz = requireWaz(context, "Nagi");
        var movement = movement(mek, List.of(4, 9, 16, 17));
        NagiAdditionalVariants.appendAll(context);
        movement.run();
    }

    static void appendBase(Mek mek, Waz waz) {

        Waz.Skill original = skill(waz, "シールド：ディフレクト", "0016", 2);
        Mek.MekWeaponInfo source = weapon(mek, waz, original, "シールド：ディフレクト", "0018");

        CharacterWeaponVariants.append(mek, waz, source, original,
                "瞬間ディフレクト", "DX_QUICK_DEFLECT", 5,
                "短い受付で攻撃を受け止め、成功時に斬り返す。反撃後は盾を解き、斬上げなど次の攻めへつなぐ。",
                NagiCustomizer::shortenGuardWindow);
    }

    private static void shortenGuardWindow(Waz.Skill copy) {
        CEventSprite hold = event(copy, 1, 0, CEventSprite.class, 4, 93, 4, 93);
        CEventSprite release = event(copy, 1, 0, CEventSprite.class, 94, 113, 94, 113);
        CEventVal armorOff = event(copy, 1, 36, CEventVal.class, 94, 94, 94, 94);
        CEventVal cancel = event(copy, 1, 47, CEventVal.class, 79, 113, 79, 113);
        CEventChange counter = event(copy, 1, 71, CEventChange.class, 5, 93, 5, 93);
        CEventChange timeout = event(copy, 1, 71, CEventChange.class, 113, 113, 113, 113);



        // 强化私有反击本体的威力，保留原判定窗、命中取消和退出路径。
        attack(event(copy, 2, 41, CEventHit.class, 19, 35, 19, 35), 19, 35, 240).run();

        // 窗口、装甲关闭、恢复动画和取消窗口一起收束，避免缩窗后遗留防御状态。
        hold.setEndFrame(19);
        release.setStartFrame(20);
        release.setEndFrame(39);
        armorOff.setStartFrame(20);
        armorOff.setEndFrame(20);
        cancel.setStartFrame(20);
        cancel.setEndFrame(39);
        counter.setEndFrame(19);
        timeout.setStartFrame(39);
        timeout.setEndFrame(39);
        NagiAdditionalVariants.releaseCounterArmor(copy);
    }

    private static IllegalStateException drift(String message) {
        return new IllegalStateException("Nagi变体输入版本不符: " + message);
    }
}

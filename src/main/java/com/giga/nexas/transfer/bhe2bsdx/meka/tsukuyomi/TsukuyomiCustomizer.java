package com.giga.nexas.transfer.bhe2bsdx.meka.tsukuyomi;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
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
        TsukuyomiAdditionalVariants.appendAll(mek, waz);
        movement.run();
    }

}

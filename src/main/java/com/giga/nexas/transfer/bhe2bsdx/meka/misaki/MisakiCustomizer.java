package com.giga.nexas.transfer.bhe2bsdx.meka.misaki;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.waz.Waz;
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
        MisakiAdditionalVariants.append(mek, waz, context);
        movement.run();
    }
}

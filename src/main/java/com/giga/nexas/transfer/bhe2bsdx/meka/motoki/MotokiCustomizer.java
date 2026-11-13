package com.giga.nexas.transfer.bhe2bsdx.meka.motoki;

import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaContext;
import com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.FollowupMekaCustomizer;

import java.util.List;

import static com.giga.nexas.transfer.bhe2bsdx.meka.followup.customize.ProtectedCharacterEdits.*;

public final class MotokiCustomizer implements FollowupMekaCustomizer {

    public static final MotokiCustomizer INSTANCE = new MotokiCustomizer();

    private MotokiCustomizer() {
    }

    @Override
    public void customizeBeforeWrite(FollowupMekaContext context) {
        var mek = requireMek(context, "Motoki");
        var waz = requireWaz(context, "Motoki");
        var movement = movement(mek, List.of(2, 4, 10, 10), List.of(4, 9, 18, 18));
        MotokiAdditionalVariants.appendAll(mek, waz);
        movement.run();
    }
}

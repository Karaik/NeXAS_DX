package com.giga.nexas.transfer.bhe2bsdx.meka.nagi;

import com.giga.nexas.dto.bsdx.mek.Mek;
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
        requireWaz(context, "Nagi");
        var movement = movement(mek, List.of(4, 9, 16, 17));
        NagiAdditionalVariants.appendAll(context);
        movement.run();
    }
}

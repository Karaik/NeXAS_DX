package com.giga.nexas.bhe2bsdx.byJinki;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.dto.bsdx.waz.Waz;
import com.giga.nexas.service.BsdxBinService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ActorUpdateTest {
    private final BsdxBinService io = new BsdxBinService();

    @Test
    @EnabledIfEnvironmentVariable(named = "NEXAS_LOCAL_ACTOR", matches = ".+")
    void validateEdit() throws IOException {
        ActorUpdate.validate(System.getenv("NEXAS_LOCAL_ACTOR"));
    }

    private Object source(String extension) throws IOException {
        return io.parse("src/main/resources/game/bsdx/" + extension + "/Kou." + extension, "windows-31j").getData();
    }

    @Test void onlyLocalEditsCanKeepExistingGroupAndSlotNumbers() throws Exception {
        var old = (Waz) source("waz");
        var action = (Waz) source("waz");
        ActorUpdate.checkActions(old, action);
        action.getSkillList().remove(0);
        assertThrows(IllegalArgumentException.class, () -> ActorUpdate.checkActions(old, action));

        var before = (Mek) source("mek");
        var after = (Mek) source("mek");
        ActorUpdate.checkMek(before, after);
        after.getMekWeaponInfoMap().values().iterator().next().setWazSequence(-1);
        assertThrows(IllegalArgumentException.class, () -> ActorUpdate.checkMek(before, after));
    }

    @Test void movingPixelsIsLocalButReplacingTheImageTableRequiresAFullBuild() throws Exception {
        Spm before = (Spm) source("spm");
        Spm after = (Spm) source("spm");
        ActorUpdate.checkSprites(before, after);
        after.getImageData().get(0).setImageName("changed.png");
        assertThrows(IllegalArgumentException.class, () -> ActorUpdate.checkSprites(before, after));
    }
}

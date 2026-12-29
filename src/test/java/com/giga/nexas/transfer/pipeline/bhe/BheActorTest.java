package com.giga.nexas.transfer.pipeline.bhe;

import com.giga.nexas.transfer.bhe2bsdx.meka.BheActor;
import com.giga.nexas.transfer.bhe2bsdx.meka.tsukuyomi.menu.MenuLayoutPolicy;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BheActorTest {
    @Test
    void preserveEveryLegacyRowPortraitAndMachineName() {
        var names = List.of("TSUKUYOMI", "YURI", "FREJA", "NAGI", "MISAKI",
                "NAOTO", "KATOU", "WILHELM", "MOTOKI", "SOU");
        var machines = List.of("Sakurabi", "GrimmTail", "Strjeljets", "EdelWeiss", "Misaki",
                "Shiden", "MorgueMan", "Gestoeber", "Shinatsuhiko", "Schwertiger");
        assertEquals(names, BheActor.ORDER);
        for (int i = 0; i < names.size(); i++) {
            var menu = BheActor.values()[i].menu();
            String name = names.get(i);
            String machine = "MOD_001_SelectMekaMenuMeka_" + machines.get(i);
            assertEquals(25 + i, menu.getVisibleSlotIndex());
            assertEquals(24 + i, menu.getStateDonorRowIndex());
            assertEquals(List.of("MOD_001_HELL_" + name + "_001.png", "MOD_001_HELL_MEKA_" + name + "_001.png"),
                    menu.getMekaPilotImageNames());
            assertEquals(List.of(machine + "_001.png", machine + "_002.png"), menu.getSelectMenuMekaImageNames());
            assertEquals(MenuLayoutPolicy.valueOf("HELL_" + name), menu.getMekaPilotLayoutPolicy());
            assertEquals(MenuLayoutPolicy.ORIGIN_CENTER, menu.getSelectMenuMekaLayoutPolicy());
        }
    }

    @Test
    void checkpointInvalidationFollowsNestedActorPackages() {
        var deferred = List.of("MOTOKI", "SOU");
        assertTrue(BheCheckpoint.belongsToLaterActor(Path.of("transfer/bhe2bsdx/meka/sou/targeting/Action.class"), deferred));
        assertTrue(BheCheckpoint.belongsToLaterActor(Path.of("mek/motoki/source.mek"), deferred));
        assertFalse(BheCheckpoint.belongsToLaterActor(Path.of("transfer/bhe2bsdx/meka/yuri/Action.class"), deferred));
        assertFalse(BheCheckpoint.belongsToLaterActor(Path.of("shared/Sou.class"), deferred));
        assertFalse(BheCheckpoint.belongsToLaterActor(Path.of("table.grp"), deferred));
    }
}

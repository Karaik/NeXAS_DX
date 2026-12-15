package com.giga.nexas.bhe2bsdx.byJinki;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ModPipelinePlanTest {
    @Test void resumesAtTheEarliestMissingPrerequisite(@TempDir Path target) throws Exception {
        assertEquals("JINKI", ModPipelinePlan.availableFrom(target, "Eight").get(0));
        for (String stage : List.of("playable", "trio", "second")) {
            var folder = Files.createDirectory(target.resolve("bfe-" + stage + "-builds"));
            Files.createFile(folder.resolve("latest.json"));
            assertEquals(switch (stage) {
                case "playable" -> "TRIO";
                case "trio" -> "SECOND";
                default -> "EIGHT";
            }, ModPipelinePlan.availableFrom(target, "Eight").get(0));
        }
        assertEquals("MISAKI", ModPipelinePlan.availableFrom(target, "Misaki").get(0));
        assertEquals("TOORU", ModPipelinePlan.availableFrom(target, "Tooru").get(0));
    }

    @Test void resumesAtTheRequestedBatchIncludingItsConsumers() {
        assertEquals(List.of("TRIO", "SECOND", "EIGHT"), ModPipelinePlan.from("Trio"));
        assertEquals(List.of("SECOND", "EIGHT"), ModPipelinePlan.from("second"));
        assertEquals(List.of("EIGHT"), ModPipelinePlan.from("EIGHT"));
        assertEquals(List.of("JINKI", "TRIO", "SECOND", "EIGHT"), ModPipelinePlan.from("Jinki"));
        assertEquals(List.of("TOORU", "TRIO", "SECOND", "EIGHT"), ModPipelinePlan.from("Tooru"));
        assertEquals(List.of("SOU", "TRIO", "SECOND", "EIGHT"), ModPipelinePlan.from("Sou"));
        assertEquals(List.of("NAGI", "TRIO", "SECOND", "EIGHT"), ModPipelinePlan.from("Nagi"));
        assertThrows(IllegalArgumentException.class, () -> ModPipelinePlan.from("typo"));
    }
}

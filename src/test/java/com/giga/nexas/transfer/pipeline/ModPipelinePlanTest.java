package com.giga.nexas.transfer.pipeline;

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
        assertEquals("EIGHT", ModPipelinePlan.availableFrom(target, "Neko").get(0));
        Files.createFile(Files.createDirectory(target.resolve("bfe-eight-builds")).resolve("latest.json"));
        assertEquals("NEKO", ModPipelinePlan.availableFrom(target, "Neko").get(0));
        assertEquals("MISAKI", ModPipelinePlan.availableFrom(target, "Misaki").get(0));
        assertEquals("TOORU", ModPipelinePlan.availableFrom(target, "Tooru").get(0));
    }

    @Test void resumesAtTheRequestedBatchIncludingItsConsumers() {
        assertEquals(List.of("TRIO", "SECOND", "EIGHT", "NEKO"), ModPipelinePlan.from("Trio"));
        assertEquals(List.of("SECOND", "EIGHT", "NEKO"), ModPipelinePlan.from("second"));
        assertEquals(List.of("EIGHT", "NEKO"), ModPipelinePlan.from("EIGHT"));
        assertEquals(List.of("JINKI", "TRIO", "SECOND", "EIGHT", "NEKO"), ModPipelinePlan.from("Jinki"));
        assertEquals(List.of("TOORU", "TRIO", "SECOND", "EIGHT", "NEKO"), ModPipelinePlan.from("Tooru"));
        assertEquals(List.of("SOU", "TRIO", "SECOND", "EIGHT", "NEKO"), ModPipelinePlan.from("Sou"));
        assertEquals(List.of("NAGI", "TRIO", "SECOND", "EIGHT", "NEKO"), ModPipelinePlan.from("Nagi"));
        assertEquals(List.of("NEKO"), ModPipelinePlan.from("Neko"));
        assertThrows(IllegalArgumentException.class, () -> ModPipelinePlan.from("typo"));
    }
}

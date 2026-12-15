package com.giga.nexas.bhe2bsdx.byJinki;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ModPipelinePlanTest {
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

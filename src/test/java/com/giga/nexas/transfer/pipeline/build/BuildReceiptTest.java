package com.giga.nexas.transfer.pipeline.build;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BuildReceiptTest {
    @Test
    void everyReceiptIsTheCumulativeRosterInPlayableIdOrder() {
        var actors = List.of("akao", "tsukuyomi", "yuri", "freja", "nagi", "misaki", "naoto", "katou",
                "wilhelm", "motoki", "sou", "tooru", "genha", "yagisawa", "bachelor", "quwon", "ayane",
                "tukina", "leviathan", "leviathan2", "shindou", "kiyoka", "hiyori", "fau");
        assertEquals(actors.subList(0, 11), BuildReceipt.characters(null));
        assertEquals(actors.subList(0, 12), BuildReceipt.characters("full"));
        assertEquals(actors.subList(0, 12), BuildReceipt.characters("overlay"));
        assertEquals(actors.subList(0, 15), BuildReceipt.characters("trio"));
        assertEquals(actors.subList(0, 18), BuildReceipt.characters("second"));
        assertEquals(actors.subList(0, 20), BuildReceipt.characters("eight"));
        assertEquals(actors, BuildReceipt.characters("neko"));
        assertThrows(IllegalArgumentException.class, () -> BuildReceipt.characters("unknown"));
    }
}

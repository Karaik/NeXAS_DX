package com.giga.nexas.bhe2bsdx.byJinki;

import java.util.List;
import java.util.Locale;

final class ModPipelinePlan {
    static final List<String> BHE = List.of("TSUKUYOMI", "YURI", "FREJA", "NAGI", "MISAKI",
            "NAOTO", "KATOU", "WILHELM", "MOTOKI", "SOU");
    private static final List<String> BATCHES = List.of("TRIO", "SECOND", "EIGHT");

    private ModPipelinePlan() {}

    static List<String> from(String name) {
        String first = name.toUpperCase(Locale.ROOT);
        int index = BATCHES.indexOf(first);
        if (index >= 0) return BATCHES.subList(index, BATCHES.size());
        if (first.equals("JINKI") || first.equals("TOORU") || BHE.contains(first))
            return List.of(first, "TRIO", "SECOND", "EIGHT");
        throw new IllegalArgumentException("Unknown stage: " + name);
    }
}

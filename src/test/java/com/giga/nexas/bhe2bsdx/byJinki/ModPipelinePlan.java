package com.giga.nexas.bhe2bsdx.byJinki;

import java.util.List;
import java.util.Locale;

final class ModPipelinePlan {
    private static final List<String> STAGES = List.of("JINKI", "TRIO", "SECOND", "EIGHT");

    private ModPipelinePlan() {}

    static List<String> from(String name) {
        int start = STAGES.indexOf(name.toUpperCase(Locale.ROOT));
        if (start < 0) throw new IllegalArgumentException("Unknown stage: " + name);
        return STAGES.subList(start, STAGES.size());
    }
}

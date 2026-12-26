package com.giga.nexas.bhe2bsdx.byJinki;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

final class ModPipelinePlan {
    static final List<String> BHE = List.of("TSUKUYOMI", "YURI", "FREJA", "NAGI", "MISAKI",
            "NAOTO", "KATOU", "WILHELM", "MOTOKI", "SOU");
    private static final List<String> BATCHES = List.of("TRIO", "SECOND", "EIGHT", "NEKO");

    private ModPipelinePlan() {}

    /** 仅对缺失前序回执回退。已存在但不完整或校验失败的回执交给受管入口报错。 */
    static List<String> availableFrom(Path target, String name) {
        var requested = from(name);
        int batch = BATCHES.indexOf(requested.get(0));
        if (batch < 0 && !requested.get(0).equals("TOORU")) return requested;
        if (Files.notExists(target.resolve("bfe-playable-builds/latest.json"))) return from("JINKI");
        for (int i = 0; i < batch; i++) {
            String prior = BATCHES.get(i).toLowerCase(Locale.ROOT);
            if (Files.notExists(target.resolve("bfe-" + prior + "-builds/latest.json"))) return from(prior);
        }
        return requested;
    }

    static List<String> from(String name) {
        String first = name.toUpperCase(Locale.ROOT);
        int index = BATCHES.indexOf(first);
        if (index >= 0) return BATCHES.subList(index, BATCHES.size());
        if (first.equals("JINKI") || first.equals("TOORU") || BHE.contains(first))
            return List.of(first, "TRIO", "SECOND", "EIGHT", "NEKO");
        throw new IllegalArgumentException("Unknown stage: " + name);
    }
}

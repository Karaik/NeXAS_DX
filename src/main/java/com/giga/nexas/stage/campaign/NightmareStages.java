package com.giga.nexas.stage.campaign;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.stage.campaign.bfe.Ps2Encounter;
import com.giga.nexas.stage.campaign.bhe.BheMirrors;
import com.giga.nexas.stage.campaign.dx.DxNightmares;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.model.StageFormat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Canonical campaign definitions are also the lossless import templates. Neither
 * a stage number alone nor an arbitrary script from a PAC selects a template. */
public final class NightmareStages {
    public static final int FIRST_BHE_TRACK = 92;
    public static final int LAST_BHE_TRACK = 114;
    public static final int LAST_TRACK = 124;
    private static final Map<Integer, HellStage> STAGES = load();

    private NightmareStages() {}

    private static Map<Integer, HellStage> load() {
        var mapper = new ObjectMapper();
        var result = new LinkedHashMap<Integer, HellStage>();
        try (var in = NightmareStages.class.getResourceAsStream("/stage/nightmare.json")) {
            if (in == null) throw new IOException("Missing NIGHTMARE project");
            var rows = mapper.readTree(in).required("stages");
            for (var item : rows) {
                var stage = mapper.treeToValue(item, HellStage.class);
                if (stage.slot() != result.size() + 1) throw new IOException("Unordered NIGHTMARE stages");
                result.put(stage.slot(), stage.snapshot());
            }
            if (result.size() != StageFormat.APPENDED_CAPACITY)
                throw new IOException("Incomplete NIGHTMARE project");
            for (int slot : List.of(80, 94, 100)) {
                if (!DxNightmares.matches(result.get(slot))) throw new IOException("Changed DX template " + slot);
            }
            for (var scene : Ps2Encounter.values()) {
                var stage = result.get(scene.slot());
                if (!Ps2Encounter.recognises(stage) || stage.bgm() != scene.track()) {
                    throw new IOException("Changed BFE template " + scene.slot());
                }
            }
            for (var mirror : BheMirrors.stages()) {
                if (!mirror.equals(result.get(mirror.slot()))) throw new IOException("Changed BHE template " + mirror.slot());
            }
            return java.util.Collections.unmodifiableMap(result);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static boolean matches(HellStage stage) {
        return stage != null && stage.equals(STAGES.get(stage.slot()));
    }

    /** Preserve elite AI for a rebalanced copy of a named fight. A blank user
     * project with the same slot number continues to use ordinary profiles. */
    public static boolean usesSpecialAi(HellStage stage) {
        var template = STAGES.get(stage.slot());
        if (Ps2Encounter.recognises(stage)) return false;
        if (DxNightmares.matches(stage)) return stage.slot() != 100;
        return template != null && template.title().equals(stage.title());
    }

    public static HellStage template(int slot) {
        return STAGES.get(slot);
    }
}

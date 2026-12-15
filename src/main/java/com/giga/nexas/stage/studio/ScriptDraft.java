package com.giga.nexas.stage.studio;

import com.giga.nexas.stage.compiler.EncounterScript;
import com.giga.nexas.stage.compiler.HellStage;
import com.giga.nexas.stage.compiler.NativeStageScript;

import java.io.IOException;
import java.util.EnumMap;

/** Convert through the stage model, retaining comments until the other language changes the data. */
final class ScriptDraft {
    enum Language {
        HIGH("High-level"), LOW("Low-level");
        final String label;
        Language(String label) { this.label = label; }

        String render(HellStage stage) {
            return this == HIGH ? EncounterScript.format(stage) : NativeStageScript.format(stage);
        }

        HellStage read(HellStage stage, String text) throws IOException {
            return this == HIGH ? EncounterScript.parse(stage, text) : NativeStageScript.parse(stage, text);
        }
    }

    private record Source(HellStage stage, String text) {}

    private final HellStage original;
    private final EnumMap<Language, Source> sources = new EnumMap<>(Language.class);
    private Language language = Language.HIGH;

    ScriptDraft(HellStage stage) {
        original = stage;
        reset();
    }

    void reset() {
        sources.clear();
        sources.put(language, new Source(original, language.render(original)));
    }

    Language language() { return language; }
    String text() { return sources.get(language).text(); }

    boolean hasEdits(String current) {
        var source = sources.get(language);
        return !text().equals(current) || !original.equals(source.stage());
    }

    HellStage check(String current) throws IOException {
        return language.read(sources.get(language).stage(), current);
    }

    void convert(Language to, String current) throws IOException {
        if (to == language) return;
        HellStage parsed = check(current);
        Source target = sources.get(to);
        if (target == null || !target.stage().equals(parsed)) target = new Source(parsed, to.render(parsed));
        sources.put(language, new Source(parsed, current));
        sources.put(to, target);
        language = to;
    }
}

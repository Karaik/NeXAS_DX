package com.giga.nexas.stage.studio.script;

import com.giga.nexas.stage.compiler.EncounterScript;
import com.giga.nexas.stage.compiler.NativeStageScript;
import com.giga.nexas.stage.model.HellStage;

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
    private final EnumMap<Language, String> initial = new EnumMap<>(Language.class);
    private Language language;

    ScriptDraft(HellStage stage) {
        this(stage, Language.HIGH);
    }

    ScriptDraft(HellStage stage, Language initial) {
        original = stage;
        language = initial;
        reset();
    }

    void reset() {
        sources.clear();
        sources.put(language, new Source(original, canonical(language)));
    }

    Language language() { return language; }
    String text() { return sources.get(language).text(); }

    private String canonical(Language value) {
        return initial.computeIfAbsent(value, key -> key.render(original));
    }

    boolean hasEdits(String current) {
        if (!current.equals(canonical(language))) return true;
        // A comment in the inactive language also needs protection when moving to another stage.
        var other = language == Language.HIGH ? Language.LOW : Language.HIGH;
        var source = sources.get(other);
        return source != null && !source.text().equals(canonical(other));
    }

    HellStage check(String current) throws IOException {
        return language.read(sources.get(language).stage(), current);
    }

    void convert(Language to, String current) throws IOException {
        if (to == language) return;
        // A previously converted source was already checked. Never bypass parsing a new draft.
        HellStage parsed = text().equals(current) ? sources.get(language).stage() : check(current);
        Source target = sources.get(to);
        if (target == null || !target.stage().equals(parsed)) {
            target = new Source(parsed, parsed.equals(original) ? canonical(to) : to.render(parsed));
        }
        sources.put(language, new Source(parsed, current));
        sources.put(to, target);
        language = to;
    }
}

package com.giga.nexas.stage.studio.script;

import com.giga.nexas.stage.project.StageProject;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static com.giga.nexas.stage.studio.script.ScriptDraft.Language.*;
import static org.junit.jupiter.api.Assertions.*;

class ScriptDraftTest {
    @Test
    void switchConvertsEditsButKeepsSourceUntilItIsStale() throws Exception {
        var original = StageProject.example().stages().get(0);
        var draft = new ScriptDraft(original);
        String changed = "// tuning\n" + draft.text().replace("level " + original.level(), "level 79").replace("music 48", "music 4");
        draft.convert(LOW, changed);
        assertEquals(LOW, draft.language());
        assertTrue(draft.text().contains("BGMPlay(4,"));
        assertTrue(draft.hasEdits(draft.text()));
        draft.convert(HIGH, draft.text());
        assertEquals(changed, draft.text());
        draft.convert(LOW, changed);
        draft.convert(HIGH, draft.text().replace("BGMPlay(4,", "BGMPlay(8,"));
        assertTrue(draft.text().contains("music 8"));
        assertEquals(79, draft.check(draft.text()).level());
        assertEquals(StageProject.example().stages().get(0).level(), original.level());
        assertEquals(original.title(), draft.check(draft.text()).title());
        draft.reset();
        assertFalse(draft.hasEdits(draft.text()));
    }

    @Test
    void commentsAloneKeepTheDraftPendingAcrossLanguageSwitches() throws Exception {
        var stage = StageProject.example().stages().get(0);
        var draft = new ScriptDraft(stage);
        var commented = "// keep this note\n" + draft.text();
        draft.convert(LOW, commented);
        assertTrue(draft.hasEdits(draft.text()));
        draft.convert(HIGH, draft.text());
        assertEquals(commented, draft.text());
        draft.reset();
        draft.convert(LOW, draft.text());
        assertFalse(draft.hasEdits(draft.text()));
    }

    @Test
    void invalidEditsStayInTheActiveModeAndLeaveOriginalUntouched() throws Exception {
        var stage = StageProject.example().stages().get(0);
        var draft = new ScriptDraft(stage);
        var old = draft.text();
        assertThrows(IOException.class, () -> draft.convert(LOW, "map missing"));
        assertEquals(HIGH, draft.language());
        assertEquals(old, draft.text());
        assertEquals(stage, draft.check(old));
        assertTrue(draft.hasEdits("map missing"));
        draft.convert(LOW, old);
        assertThrows(IOException.class, () -> draft.convert(HIGH, draft.text() + "\nUnknownCall(34)"));
        assertEquals(LOW, draft.language());
        assertEquals(stage, draft.check(draft.text()));
    }
}

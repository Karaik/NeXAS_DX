package com.giga.nexas.stage.studio;

import com.giga.nexas.stage.compiler.HellStageCompiler;
import com.giga.nexas.stage.game.GameLibrary;
import com.giga.nexas.stage.project.StageProject;
import com.giga.nexas.stage.project.edit.StageEdit;
import com.giga.nexas.stage.studio.names.NameMode;
import com.giga.nexas.stage.studio.names.PilotCatalog;
import com.giga.nexas.stage.studio.names.StageLabels;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EnglishStudioTest {
    private static void english(String text) {
        assertFalse(text.isBlank());
        assertTrue(text.codePoints().noneMatch(c -> c >= 0x3000 && c <= 0x9fff), text);
    }

    @Test
    void newlyCreatedStageAndRosterUseEnglishLabels() {
        var stage = StageEdit.empty(1);
        english(stage.title());
        english(stage.description());
        for (int id : PilotCatalog.ids(null)) english(PilotCatalog.label(null, id));
        assertEquals("Genha", PilotCatalog.label(null, 115));
    }

    @Test
    void diagnosticsExplainDuplicateSlotsAndEncodingInEnglish() {
        var edit = new StageEdit(StageEdit.empty(1));
        edit.setTitle("🛰");
        var issues = new HellStageCompiler().validate(List.of(StageEdit.empty(1), edit.freeze()));
        assertEquals(2, issues.size());
        issues.forEach(EnglishStudioTest::english);
        assertTrue(issues.stream().anyMatch(s -> s.contains("Windows-31J")));
    }

    @Test
    void englishSampleCaptionsFollowTheOriginalTextWithoutChangingGameData() throws Exception {
        var project = StageProject.example();
        var original = project.stages().get(0);
        for (var stage : project.stages()) {
            english(StageLabels.title(stage));
            english(StageLabels.briefing(stage));
        }
        var copy = new StageEdit(original);
        copy.setSlot(27);
        assertEquals("Point Blank", StageLabels.title(copy.freeze()));
        assertEquals(original.title(), copy.freeze().title());
        assertEquals(original.description(), copy.freeze().description());
        copy.setTitle("My stage");
        assertEquals("My stage", StageLabels.title(copy.freeze()));
        assertEquals(StageLabels.briefing(original), StageLabels.briefing(copy.freeze()));
    }

    @Test
    void displayNameSwitchDoesNotRewriteGameTextOrEngineIds() throws Exception {
        var row = StageProject.example().stages().get(0);
        var original = row.title();
        assertEquals("Point Blank", NameMode.EN.title(row));
        assertEquals("零距離の挨拶", NameMode.JP.title(row));
        assertEquals("Wasteland 1", NameMode.EN.map(373));
        assertEquals("荒野01", NameMode.JP.map(373));
        assertEquals("Genha", NameMode.EN.unit(null, 115));
        assertEquals("ゲンハ", NameMode.JP.unit(null, 115));
        assertEquals(373, row.mapId());
        assertEquals(original, row.title());
        var custom = new StageEdit(row);
        custom.setTitle("My new stage");
        assertEquals(custom.freeze().title(), NameMode.JP.title(custom.freeze()));
        assertEquals(custom.freeze().title(), NameMode.EN.title(custom.freeze()));
    }

    @Test
    void installedMapAndUnitNamesUseEnglish() throws Exception {
        Path game = Path.of("target/bhe-user-playable/game");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isRegularFile(game.resolve("05ModBfe.pac")));
        var library = GameLibrary.open(game);
        for (var map : library.maps()) english(map.label());
        for (int id : PilotCatalog.ids(library)) english(PilotCatalog.label(library, id));
        assertEquals("Colosseum", library.map(7).label());
    }
}

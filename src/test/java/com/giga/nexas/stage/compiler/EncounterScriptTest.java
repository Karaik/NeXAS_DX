package com.giga.nexas.stage.compiler;

import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.project.StageProject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EncounterScriptTest {
    private static final String PATTERN = """
            // Reuse a health setting and create a line in one statement.
            let bulk = 640
            map 373 at (1784, 3288)
            level 100
            music 48
            player energy 80

            opening {
              line tooru, GENHA from (-60, 32) step (120, 0) hp bulk energy 180
            }
            when enemies <= 1 wait 90 {
              unit 104 hp 400 energy 140
            }
            when clear wait 120 {
              unit Sou hp bulk energy 100
            }
            """;

    @Test
    void allSampleStagesRoundTripThroughBothLanguages() throws Exception {
        for (var stage : StageProject.example().stages()) {
            var high = EncounterScript.format(stage);
            assertEquals(stage, EncounterScript.parse(stage, high));
            var low = NativeStageScript.format(stage);
            assertEquals(stage, NativeStageScript.parse(stage, low));
        }
    }

    @Test
    void customFormationAndWavesReachTheCompiledGame(@TempDir Path temp) throws Exception {
        var original = StageProject.example().stages().get(0);
        var stage = EncounterScript.parse(original, PATTERN);
        assertEquals(original.title(), stage.title());
        assertEquals(original.description(), stage.description());
        assertEquals(100, stage.level());
        assertEquals(80, stage.playerEnergy());
        assertEquals(List.of(new HellStage.Enemy(114, -60, 32, 640, 180),
                new HellStage.Enemy(115, 60, 32, 640, 180)), stage.opening());
        assertEquals(new HellStage.Wave(1, 90, List.of(new HellStage.Enemy(104, 0, 0, 400, 140))), stage.waves().get(0));
        assertEquals(113, stage.waves().get(1).enemies().get(0).mekaId());
        var nativeText = NativeStageScript.format(stage);
        var edited = NativeStageScript.parse(stage, nativeText.replace("LoadMap(373,", "LoadMap(505,"));
        assertTrue(EncounterScript.format(edited).contains("map 505"));
        var compiler = new HellStageCompiler();
        var base = Path.of("src/main/resources/game/bsdx");
        compiler.compileAppended(base, temp, List.of(edited));
        assertEquals(List.of(edited), compiler.readBackAppended(base, temp, List.of(1)));
    }

    @Test
    void realMistakesGetActionableLineNumbers() throws Exception {
        var original = StageProject.example().stages().get(0);
        for (String invalid : List.of(
                PATTERN.replace("bulk = 640", "bulk = 640\nlet bulk = 10"),
                PATTERN.replace("tooru", "UnknownPilot"),
                PATTERN.replace("373", "444"),
                PATTERN.replace("120, 0", "99999999999, 0"),
                PATTERN.replace("unit 104", "unit 104 at (2, 5)"),
                PATTERN.replace("when clear", "when timer").replace("wait 120", "wait 0"),
                PATTERN.replace("level 100", "level 100\nlevel 12"),
                PATTERN.replace("unit Sou", "unit Sou extra"),
                PATTERN.strip().substring(0, PATTERN.strip().length() - 1))) {
            var ex = assertThrows(IOException.class, () -> EncounterScript.parse(original, invalid), invalid);
            assertTrue(ex.getMessage().contains("Line "), ex.getMessage());
        }
    }

    @Test
    void timedWavesRemainAvailableToCustomProjects() throws Exception {
        var original = StageProject.example().stages().get(0);
        var stage = EncounterScript.parse(original, PATTERN.replace("when clear", "when timer"));
        assertEquals(99, stage.waves().get(1).remaining());
        assertEquals(stage, EncounterScript.parse(original, EncounterScript.format(stage)));
    }
}

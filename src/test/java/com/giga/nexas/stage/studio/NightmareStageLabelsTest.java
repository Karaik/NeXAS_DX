package com.giga.nexas.stage.studio;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.project.StageProject;
import com.giga.nexas.stage.project.edit.StageEdit;
import com.giga.nexas.stage.studio.names.NameMode;
import com.giga.nexas.stage.studio.names.StageLabels;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The text picker uses game strings as input. No game files or FX toolkit are needed. */
class NightmareStageLabelsTest {
    private static final List<HellStage> rows = new ArrayList<>();

    @Test void aiLabelsFollowTheActualSpecialProfileAndOriginalBranches() {
        assertEquals("HELL_EX  ·  Custom AI", StageInspector.cpuLabel(slot(68), true, 19));
        assertEquals("HELL_EX  ·  Custom AI", StageInspector.cpuLabel(slot(150), true, 124));
        assertEquals("BFE_HELL  ·  PS2 AI", StageInspector.cpuLabel(slot(117), true, 124));
        assertEquals("BFE_HELL  ·  PS2 AI", StageInspector.cpuLabel(slot(113), true, 14));
        assertEquals("DEFAULT  ·  V3 AI", StageInspector.cpuLabel(slot(135), true, 122));
        assertEquals("DEFAULT  ·  V3 AI", StageInspector.cpuLabel(slot(135), true, 114));
        assertEquals("BFE_HELL  ·  PS2 AI", StageInspector.cpuLabel(slot(135), true, 125));
        assertEquals("Default AI", StageInspector.cpuLabel(slot(117), false, 124));
        assertEquals("Default AI", StageInspector.cpuLabel(slot(150), false, 124));
        assertEquals("HELL_EX  ·  Custom AI", StageInspector.cpuLabel(slot(80), true, 0));
        for (int id : List.of(8, 24, 18, 19)) {
            assertEquals("HELL_EX  ·  Custom AI", StageInspector.cpuLabel(slot(94), true, id));
        }
        assertEquals("LIGHT  ·  Original AI", StageInspector.cpuLabel(slot(100), true, 8));
        assertEquals("Default AI", StageInspector.cpuLabel(slot(100), true, 25));
    }

    @BeforeAll
    static void readOriginals() throws IOException {
        var mapper = new ObjectMapper();
        try (var in = StageLabels.class.getResourceAsStream("/stage/nightmare.json")) {
            assertNotNull(in);
            for (var item : mapper.readTree(in).required("stages")) {
                rows.add(mapper.treeToValue(item, HellStage.class));
            }
        }
        assertEquals(156, rows.size());
    }

    private static HellStage slot(int id) {
        return rows.get(id - 1);
    }

    @Test
    void all156CaptionsSwitchWithoutChangingTheJapaneseGameText() {
        var names = new HashSet<String>();
        var tips = new HashSet<String>();
        for (int id = 1; id <= rows.size(); id++) {
            var row = slot(id);
            assertEquals(id, row.slot());
            var title = row.title();
            var text = row.description();
            String english = NameMode.EN.title(row);
            String tip = NameMode.EN.briefing(row);
            assertTrue(names.add(english), english);
            assertTrue(tips.add(tip), tip);
            assertTrue(english.length() <= 32 && tip.length() <= 110, english);
            for (String line : List.of(english, tip)) {
                assertFalse(line.isBlank());
                assertTrue(line.chars().allMatch(c -> c >= 32 && c <= 126 && c != ':' && c != ';'),
                        "Slot " + id + " · " + line);
            }
            assertEquals(title, NameMode.JP.title(row));
            assertEquals(text, NameMode.JP.briefing(row));
            assertEquals(title, row.title());
            assertEquals(text, row.description());
        }
    }

    @Test
    void nightmareVariantsAndTheTwoRevisedBfeFightsHaveDistinctLabels() {
        assertEquals("Eternal Nightmare", NameMode.EN.title(slot(68)));
        assertEquals("Nightmare", NameMode.EN.title(slot(80)));
        assertEquals("Another Nightmare", NameMode.EN.title(slot(94)));
        assertEquals("Nightmare Zero", NameMode.EN.title(slot(100)));
        assertTrue(NameMode.EN.briefing(slot(80)).contains("Two Tranquilizers"));
        assertTrue(NameMode.EN.briefing(slot(94)).contains("Makoto, Shizuka"));
        assertTrue(NameMode.EN.briefing(slot(100)).contains("Yukie"));
        assertEquals("Five at the Taiji Arena", NameMode.EN.title(slot(113)));
        assertEquals("A Nightmare in Cyberspace", NameMode.EN.title(slot(135)));
        assertEquals("電子の世界で悪夢をみた", NameMode.JP.title(slot(135)));
        assertEquals("……。", NameMode.JP.briefing(slot(135)));
        assertTrue(NameMode.EN.briefing(slot(135)).contains("Tooru and Hiyori"));
        assertEquals("Endless Dawn", NameMode.EN.title(slot(156)));
    }

    @Test
    void olderDepthsImportsKeepTheirOwnCaptionAndAiLabels() throws IOException {
        var stage = new ObjectMapper().readValue(java.nio.file.Path.of("src/test/resources/stage/legacy-235.json")
                .toFile(), HellStage.class);
        assertEquals("The Depths of Hell", NameMode.EN.title(stage));
        assertTrue(NameMode.EN.briefing(stage).contains("Tooru and Ren"));
        for (int id : List.of(114, 122, 125)) {
            assertEquals("BFE_HELL  ·  PS2 AI", StageInspector.cpuLabel(stage, true, id));
        }
    }

    @Test
    void theSlotAndEachOriginalFieldMustMatchIndependently() {
        var row = slot(68);
        var edit = new StageEdit(row);
        edit.setTitle(slot(80).title());
        assertEquals(edit.freeze().title(), NameMode.EN.title(edit.freeze()));
        assertEquals(NameMode.EN.briefing(row), NameMode.EN.briefing(edit.freeze()));
        edit.setTitle(row.title());
        edit.setDescription("My own tactics@n二段目");
        assertEquals(edit.freeze().description(), NameMode.EN.briefing(edit.freeze()));
        assertEquals(NameMode.EN.title(row), NameMode.EN.title(edit.freeze()));
        edit.setDescription(row.description());
        edit.setSlot(100);
        assertEquals(edit.freeze().title(), NameMode.EN.title(edit.freeze()));
        assertEquals(edit.freeze().description(), NameMode.EN.briefing(edit.freeze()));
        edit.setSlot(0);
        assertEquals(edit.freeze().description(), NameMode.EN.briefing(edit.freeze()));
    }

    @Test
    void customRostersMapsAndWaveTimingDoNotReceiveUnrelatedAdvice() {
        var original = slot(150);
        var changes = new StageEdit(original);
        changes.removeEnemy(0, 1);
        assertEquals(original.description(), NameMode.EN.briefing(changes.freeze()));
        changes = new StageEdit(original);
        changes.setMapId(slot(1).mapId());
        assertEquals(original.description(), NameMode.EN.briefing(changes.freeze()));
        changes = new StageEdit(original);
        var wave = original.waves().get(0);
        changes.setDelay(1, wave.delay() + 1);
        assertEquals(original.description(), NameMode.EN.briefing(changes.freeze()));
        assertEquals(NameMode.EN.title(original), NameMode.EN.title(changes.freeze()));
    }

    @Test
    void overdriveCopiesKeepTheirOriginalPreviewEvenAtANightmareSlot() throws IOException {
        var stages = StageProject.example().stages();
        assertEquals(50, stages.size());
        assertEquals("Point Blank", NameMode.EN.title(stages.get(0)));
        assertEquals("The Last Two Shells", NameMode.EN.title(stages.get(49)));
        for (var stage : stages) {
            var copy = new StageEdit(stage);
            copy.setSlot(stage.slot() + 100);
            assertEquals(NameMode.EN.title(stage), NameMode.EN.title(copy.freeze()));
            assertEquals(NameMode.EN.briefing(stage), NameMode.EN.briefing(copy.freeze()));
        }
    }
}

package com.giga.nexas.stage.studio;

import com.giga.nexas.SfwMode;
import com.giga.nexas.stage.project.StageProject;
import com.giga.nexas.stage.studio.script.ScriptEditor;

import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises actual selection, history, field commits and script controls without foreground input. */
class StudioInteractionTest {
    @BeforeAll
    static void startToolkit() {
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException running) {
            // Other desktop suites share the same toolkit.
        }
    }

    @Test
    void filterKeepsProjectIndicesAndEditsReuseRowsAndWaves() throws Exception {
        inStudio(view -> {
            var stages = (ListView<?>) view.lookup("#stage-list");
            var filter = (TextField) view.lookup("#stage-search");
            assertNotNull(stages);
            assertEquals(50, stages.getItems().size());
            assertTrue(stages.lookupAll(".level-entry").size() < 30);
            var first = stages.getItems().get(0);
            var wave = view.lookup(".wave");
            for (int i = 1; i < 80; i++) {
                int level = i;
                view.field(e -> e.level = level);
            }
            assertSame(first, stages.getItems().get(0));
            assertNotNull(wave);
            assertSame(wave, view.lookup(".wave"));
            filter.setText("Cherry Blossom");
            assertEquals(1, stages.getItems().size());
            assertEquals(1, view.stage().slot());
            stages.getSelectionModel().selectFirst();
            assertEquals(2, view.stage().slot());
            filter.setText(view.project().stages().get(3).title());
            assertEquals(1, stages.getItems().size());
            filter.fireEvent(new ActionEvent());
            assertEquals(4, view.stage().slot());
            filter.setText("no such stage.");
            assertTrue(stages.getItems().isEmpty());
            assertEquals(4, view.stage().slot());
            filter.clear();
            assertEquals(3, stages.getSelectionModel().getSelectedIndex());
            view.append(false);
            filter.setText("004");
            assertEquals(1, stages.getItems().size());
            button(view, "Copy").fire();
            assertEquals(51, view.project().stages().size());
            assertEquals(51, view.stage().slot());
            assertEquals(4, stages.getSelectionModel().getSelectedIndex());
            button(view, "Delete").fire();
            assertEquals(50, view.project().stages().size());
            button(view, "↶").fire();
            assertEquals(51, view.stage().slot());
            button(view, "↷").fire();
            assertEquals(5, view.stage().slot());
        });
    }

    @Test
    void singleEditMustRefreshHealthLabelAndRefuseInvalidValues() throws Exception {
        inStudio(view -> {
            var hp = (TextField) view.lookup("#unit-health");
            assertNotNull(hp);
            hp.setText("732");
            hp.fireEvent(new ActionEvent());
            assertEquals(732, view.members().get(0).health());
            assertTrue(view.lookup(".unit-row.selected").lookupAll(".label").stream()
                    .anyMatch(node -> node instanceof Label label && "732".equals(label.getText())));
            hp.setText("1000");
            hp.fireEvent(new ActionEvent());
            assertEquals(732, view.members().get(0).health());
            assertEquals("732", hp.getText());
            assertThrows(IllegalArgumentException.class, () -> view.field(e -> e.slot = 3));
            assertEquals(1, view.stage().slot());
            view.pickUnit(1);
            view.addUnit();
            assertEquals(5, view.members().size());
            assertEquals(4, view.unit());
            view.removeUnit();
            assertEquals(4, view.members().size());
            assertEquals(3, view.unit());
        });
    }

    @Test
    void frozenExampleDoesNotLeakAnEditOrAcceptListMutation() throws Exception {
        var example = StageProject.example();
        var original = example.stages().get(0);
        assertThrows(UnsupportedOperationException.class, () -> original.opening().clear());
        assertThrows(UnsupportedOperationException.class, () -> original.waves().clear());
        var history = new ProjectHistory(example);
        var edit = new StageEdit(original);
        edit.addWave();
        history.replace(0, edit.freeze());
        var wave = history.current().stages().get(0).waves().get(0);
        assertThrows(UnsupportedOperationException.class, () -> wave.enemies().clear());
        assertEquals(original, StageProject.example().stages().get(0));
    }

    @Test
    void referenceFiltersAcrossNamesAndInsertsInBothLanguages() throws Exception {
        inStudio(view -> {
            var editor = new ScriptEditor(view);
            var scene = new Scene(editor, 980, 680);
            scene.getStylesheets().add(StageStudioApplication.stylesheet());
            editor.applyCss();
            editor.layout();
            var source = (TextArea) editor.lookup("#script-source");
            var query = (TextField) editor.lookup("#reference-search");
            var results = (ListView<?>) editor.lookup("#reference-results");
            assertNotNull(query);
            button(editor, "Units").fire();
            assertEquals(24, results.getItems().size());
            query.setText("tooru");
            assertEquals(1, results.getItems().size());
            source.selectRange(0, 0);
            query.fireEvent(new ActionEvent());
            assertTrue(source.getText().startsWith("tooru"));
            source.deleteText(0, "tooru".length());
            button(editor, "Low-level").fire();
            assertTrue(source.getText().contains("InitDeployMek("));
            assertSame(results, editor.lookup("#reference-results"));
            assertEquals("tooru", query.getText());
            source.selectRange(0, 0);
            results.getSelectionModel().selectFirst();
            results.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER,
                    false, false, false, false));
            assertTrue(source.getText().startsWith("114"));
            button(editor, "Maps").fire();
            assertEquals(189, results.getItems().size());
            query.setText("Wasteland");
            assertFalse(results.getItems().isEmpty());
            query.setText("373");
            assertEquals(1, results.getItems().size());
            source.selectRange(0, 3);
            query.fireEvent(new ActionEvent());
            assertTrue(source.getText().startsWith("373"));
            button(editor, "Guide").fire();
            assertFalse(results.isVisible());
        });
    }

    @Test
    void keyboardRowsAndRepeatedEditsKeepFocusAndDeploymentSynchronized() throws Exception {
        inStudio(view -> {
            ((ToggleButton) view.lookup("#sfw-toggle")).fire();
            view.applyCss();
            view.layout();
            var deployment = view.lookup(".deployment-row.selected");
            assertNotNull(deployment);
            view.field(edit -> edit.level = 86);
            assertSame(deployment, view.lookup(".deployment-row.selected"));
            assertTrue(deployment.isFocusTraversable());
            view.pickUnit(1);
            deployment.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER,
                    false, false, false, false));
            assertEquals(0, view.unit());
            assertSame(deployment, view.lookup(".deployment-row.selected"));
            view.field(edit -> edit.centerX = 2110);
            assertTrue(deployment.lookupAll(".label").stream()
                    .anyMatch(node -> node instanceof Label l && "2035".equals(l.getText())));
            button(view, "+ Wave").fire();
            view.addUnit();
            assertEquals(2, view.members().size());
            button(view, "+ Wave").fire();
            assertEquals(2, view.wave());
            view.moveWave(-1);
            assertEquals(1, view.wave());
            assertEquals(1, view.members().size());
            view.removeWave();
            assertEquals(2, view.members().size());
            view.removeWave();
            assertEquals(0, view.wave());
            assertEquals(4, view.members().size());
        });
    }

    @Test
    void fieldAndBatchValidationAgreeAndHistoryRemainsBounded() throws Exception {
        var sample = StageProject.example();
        var history = new ProjectHistory(sample);
        for (int i = 0; i < 500; i++) {
            var edit = new StageEdit(history.current().stages().get(0));
            edit.level = i % 102;
            history.replace(0, edit.freeze());
        }
        for (int i = 0; i < 120; i++) {
            assertTrue(history.canUndo());
            history.undo();
        }
        assertFalse(history.canUndo());
        var unchanged = history.current();
        for (int invalid : List.of(-1, 102, Integer.MAX_VALUE)) {
            var edit = new StageEdit(unchanged.stages().get(0));
            edit.level = invalid;
            assertThrows(IllegalArgumentException.class, () -> history.replace(0, edit.freeze()));
            assertSame(unchanged, history.current());
        }
        var copy = new StageEdit(unchanged.stages().get(0));
        copy.slot = 50;
        assertThrows(IllegalArgumentException.class, () -> history.replace(0, copy.freeze()));
        assertTrue(history.canRedo());
        assertSame(unchanged, history.current());
    }

    private static Button button(Parent view, String name) {
        return view.lookupAll(".button").stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> name.equals(b.getText())).findFirst().orElseThrow(() -> new AssertionError(name));
    }

    private static void inStudio(Consumer<StudioView> test) throws Exception {
        var task = new FutureTask<Void>(() -> {
            var window = new Stage();
            var view = new StudioView(window, StageProject.example(), new SfwMode(List.of()));
            try {
                var scene = new Scene(view, 1240, 780);
                window.setScene(scene);
                scene.getStylesheets().add(StageStudioApplication.stylesheet());
                view.applyCss();
                view.layout();
                test.accept(view);
            } finally {
                view.close();
            }
            return null;
        });
        Platform.runLater(task);
        task.get(25, TimeUnit.SECONDS);
    }
}

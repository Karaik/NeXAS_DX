package com.giga.nexas.stage.studio;

import com.giga.nexas.SfwMode;
import com.giga.nexas.controller.MainViewController;
import com.giga.nexas.stage.project.StageProject;

import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToggleButton;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** Exercise the real JavaFX controls without showing a window or requiring any game assets. */
class SfwModeTest {
    @BeforeAll
    static void startToolkit() {
        try {
            Platform.startup(() -> {});
        } catch (IllegalStateException alreadyRunning) {
            // Other desktop suites may have started JavaFX in this JVM.
        }
    }

    @Test
    void recommendedSetsDefaultToTwentyAndSkipNamedOrCustomSets() throws Exception {
        onFx(() -> {
            var picker = new PresetPicker(id -> "Unit " + id, (id, slot) -> !(id == 108 && slot == 20));
            assertEquals(20, picker.set());
            assertEquals(8, picker.selected().size());
            assertFalse(picker.selected().contains(103));
            assertFalse(picker.selected().contains(108));
            assertFalse(picker.selected().contains(113));
            ((javafx.scene.control.CheckBox) picker.lookup("#preset-103")).fire();
            assertTrue(picker.selected().contains(103));
            ((javafx.scene.control.ComboBox<?>) picker.lookup("#set-number")).getSelectionModel().select(0);
            assertEquals(1, picker.set());
            assertTrue(picker.selected().contains(108));
            assertTrue(picker.selected().contains(103));
            assertTextOnly(picker);
            return null;
        });
    }

    @Test
    void childWindowsShareOnlyTheirOwnersPaletteAndFollowOnce() throws Exception {
        onFx(() -> {
            var theme = new SfwMode(List.of()).theme();
            var owner = new Stage();
            var parent = new javafx.scene.layout.VBox();
            owner.setScene(new Scene(parent));
            theme.follow(parent);
            theme.follow(parent);
            assertSame(theme, com.giga.nexas.UiTheme.forOwner(owner));
            var dialog = new Stage();
            dialog.initOwner(owner);
            assertSame(theme, com.giga.nexas.UiTheme.forOwner(dialog));
            parent.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.F7, false, false, false, false));
            assertTrue(theme.dark());
            assertFalse(com.giga.nexas.UiTheme.forOwner(null).dark());
            return null;
        });
    }

    @Test
    void startupAndSwitchesKeepOneProjectAndNoArtwork() throws Exception {
        onFx(() -> {
            var mode = new SfwMode(List.of("--game=game", "--sfw"));
            var window = new Stage();
            var project = StageProject.example();
            var view = new StudioView(window, project, mode);
            try {
                window.setScene(new Scene(view, 1000, 620));
                assertTextOnly(view);
                assertTrue(window.getTitle().contains("SFW"));
                assertTrue(window.getIcons().isEmpty());
                assertNotNull(view.lookup("#deployment-table"));
                assertTrue(source(view).getText().contains("enemy attack "));
                view.pickUnit(2);
                f8(view);
                assertFalse(view.sfw());
                assertNotNull(view.lookup(".map-tools"));
                window.getScene().getStylesheets().add(StageStudioApplication.stylesheet());
                view.applyCss();
                view.layout();
                for (String id : List.of("#theme-toggle", "#sfw-toggle")) {
                    var toggle = (ToggleButton) view.lookup(id);
                    assertTrue(toggle.getWidth() >= toggle.prefWidth(-1) - 1, id);
                }
                assertFalse(window.getIcons().isEmpty());
                f8(view);
                assertTextOnly(view);
                assertEquals(2, view.unit());
                assertEquals(project, view.project());
                assertFalse(view.dirty());
            } finally {
                view.close();
            }
            return null;
        });
    }

    @Test
    void whiteByDefaultAndThemeSwitchDoesNotResetAnInlineDraft() throws Exception {
        onFx(() -> {
            var session = new SfwMode(List.of("--sfw"));
            assertFalse(session.theme().dark());
            var view = new StudioView(new Stage(), StageProject.example(), session);
            try {
                var scene = new Scene(view, 1440, 900);
                scene.getStylesheets().add(StageStudioApplication.stylesheet());
                assertTextOnly(view);
                var field = source(view);
                var toggle = (ToggleButton) view.lookup("#theme-toggle");
                var original = view.project();
                assertEquals(javafx.scene.paint.Color.WHITE,
                        field.getBackground().getFills().get(0).getFill());
                field.setText("// work in progress\n" + field.getText());
                field.selectRange(3, 7);
                String draft = field.getText();
                toggle.fire();
                assertTextOnly(view);
                assertTrue(session.theme().dark());
                assertEquals(javafx.scene.paint.Color.web("#101924"),
                        field.getBackground().getFills().get(0).getFill());
                assertEquals(draft, field.getText());
                assertEquals("work", field.getSelectedText());
                assertEquals(original, view.project());
                assertTrue(view.lookup("#export").isDisabled());
                view.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.F7,
                        false, false, false, false));
                assertFalse(toggle.isSelected());
                assertFalse(session.theme().dark());
                assertEquals(draft, field.getText());
                assertTrue(new SfwMode(List.of("--dark")).theme().dark());
            } finally {
                view.close();
            }
            return null;
        });
    }

    @Test
    void sharedToggleAndInlineDraftGuardBothWindows() throws Exception {
        onFx(() -> {
            var loader = new FXMLLoader(getClass().getResource("/fxml/MainView.fxml"));
            Parent root = loader.load();
            MainViewController main = loader.getController();
            new Scene(root);
            var view = new StudioView(new Stage(), StageProject.example(), main.getSfwMode());
            try {
                new Scene(view);
                assertFalse(view.sfw());
                f8(root);
                assertTextOnly(view);
                assertTextOnly(root);
                assertTrue(main.getSfwToggle().isSelected());
                main.getThemeToggle().fire();
                assertTrue(((ToggleButton) view.lookup("#theme-toggle")).isSelected());
                assertNull(main.getHellMapPreviewImageView().getImage());
                var before = view.project();
                var code = source(view);
                String original = code.getText();
                code.setText("bad code");
                button(view, "Low-level").fire();
                button(view, "Apply").fire();
                f8(root);
                assertTextOnly(view);
                assertEquals("bad code", code.getText());
                assertTrue(view.lookup("#export").isDisabled());
                assertEquals(before, view.project());
                code.setText(original.replace("level " + view.stage().level(), "level 93"));
                button(view, "Low-level").fire();
                assertTrue(code.getText().contains("InitDeployMek("));
                button(view, "Apply").fire();
                assertEquals(93, view.stage().level());
                assertFalse(view.lookup("#export").isDisabled());
                button(view, "↶").fire();
                assertEquals(before, view.project());
                button(view, "High-level").fire();
                assertEquals(original, code.getText());
                ((ToggleButton) view.lookup("#sfw-toggle")).fire();
                assertFalse(main.getSfwToggle().isSelected());
                assertNotNull(main.getHellMapPreviewImageView().getParent());
            } finally {
                view.close();
            }
            return null;
        });
    }

    @Test
    void tableTracksCoordinatesAndLeavesReinforcementsToTheGame() throws Exception {
        onFx(() -> {
            var view = new StudioView(new Stage(), StageProject.example(), new SfwMode(List.of("--sfw")));
            try {
                new Scene(view, 1450, 900);
                view.field(edit -> edit.setCenterX(2010));
                assertTextOnly(view);
                var table = view.lookup("#deployment-table");
                var enemy = view.members().get(0);
                assertTrue(table.lookupAll(".label").stream().anyMatch(node ->
                        node instanceof Label l && l.getText().equals(String.valueOf(2010 + enemy.x()))));
                assertTrue(source(view).getText().contains("at (2010,"));
                button(view, "+ Wave").fire();
                assertEquals(1, view.wave());
                assertTextOnly(view);
                assertEquals(2L * view.members().size(), table.lookupAll(".label").stream()
                        .filter(n -> n instanceof Label l && "auto".equals(l.getText())).count());
                var project = view.project();
                f8(view);
                f8(view);
                assertEquals(project, view.project());
                assertEquals(1, view.wave());
            } finally {
                view.close();
            }
            return null;
        });
    }

    @Test
    void editingTheDelayThenChangingTheTriggerKeepsTheNewValue() throws Exception {
        onFx(() -> {
            var view = new StudioView(new Stage(), StageProject.example(), new SfwMode(List.of("--sfw")));
            try {
                new Scene(view, 1450, 900);
                button(view, "+ Wave").fire();
                assertTextOnly(view);
                var delay = view.lookupAll(".numeric").stream().filter(javafx.scene.control.TextField.class::isInstance)
                        .map(javafx.scene.control.TextField.class::cast).filter(e -> e.getText().equals("60"))
                        .findFirst().orElseThrow();
                delay.setText("90");
                delay.fireEvent(new javafx.event.ActionEvent());
                assertEquals(90, view.stage().waves().get(0).delay());
                var selector = view.lookupAll(".combo-box").stream()
                        .filter(n -> n instanceof javafx.scene.control.ComboBox<?> c && c.getItems().contains("Timer"))
                        .map(javafx.scene.control.ComboBox.class::cast).findFirst().orElseThrow();
                selector.getSelectionModel().select(4);
                selector.fireEvent(new javafx.event.ActionEvent());
                assertEquals(3, view.stage().waves().get(0).remaining());
                assertEquals(90, view.stage().waves().get(0).delay());
            } finally { view.close(); }
            return null;
        });
    }

    @Test
    void replacementModeTravelsWithTheSavedProjectAndDoesNotLeakIntoTheNextOne(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path temp) throws Exception {
        onFx(() -> {
            var view = new StudioView(new Stage(), StageProject.example(), new SfwMode(List.of("--sfw")));
            try {
                new Scene(view, 1450, 900);
                view.append(false);
                view.rename("Replacement pack");
                var f = temp.resolve("pack.json");
                view.project().save(f);
                view.load(StageProject.example());
                assertTrue(view.append());
                view.load(StageProject.read(f));
                assertFalse(view.append());
                assertFalse(view.dirty());
                view.append(true);
                assertTrue(view.dirty());
            } finally { view.close(); }
            return null;
        });
    }

    private static void assertTextOnly(Parent root) {
        root.applyCss();
        root.layout();
        assertTrue(root.lookupAll("*").stream().noneMatch(n -> n instanceof Canvas || n instanceof ImageView));
    }

    private static void f8(Parent root) {
        root.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.F8, false, false, false, false));
    }

    private static TextArea source(StudioView view) {
        return (TextArea) view.lookup("#script-source");
    }

    private static Button button(Parent root, String text) {
        return root.lookupAll(".button").stream().filter(Button.class::isInstance)
                .map(Button.class::cast).filter(b -> text.equals(b.getText())).findFirst().orElseThrow();
    }

    private static void onFx(java.util.concurrent.Callable<Void> test) throws Exception {
        var task = new FutureTask<>(test);
        Platform.runLater(task);
        task.get(30, TimeUnit.SECONDS);
    }
}

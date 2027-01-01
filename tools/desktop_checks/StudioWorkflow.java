package com.giga.nexas.stage.studio;

import com.giga.nexas.SfwMode;
import com.giga.nexas.stage.archive.StageExporter;
import com.giga.nexas.stage.game.EquipmentPresets;
import com.giga.nexas.stage.project.StageProject;
import com.giga.nexas.stage.project.edit.Formation;
import com.giga.nexas.stage.project.edit.StageEdit;
import com.giga.nexas.stage.studio.map.DeploymentCanvas;
import com.giga.nexas.stage.studio.names.NameMode;
import com.giga.nexas.stage.studio.names.StageLabels;
import com.giga.nexas.stage.studio.script.ScriptEditor;

import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.input.*;
import javafx.stage.*;
import javafx.util.Duration;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Packaged Stage Studio workflow on a private desktop. Only native file selection is substituted. */
public final class StudioWorkflow {
    private final Path out, game, settings;
    private final Panels paths = new Panels();
    private final ArrayDeque<Prompt> prompts = new ArrayDeque<>();
    private final SfwMode mode = new SfwMode(List.of());
    private Stage window;
    private StudioView view;
    private volatile Throwable dialogFailure;
    private int checks;

    private record Prompt(String title, double delay, DialogStep action) {}
    @FunctionalInterface interface DialogStep { void run(DialogPane pane) throws Exception; }
    @FunctionalInterface interface Step { void run() throws Exception; }

    private static final class Panels extends StudioPaths {
        private record Request(String kind, Path file) { }
        private final ArrayDeque<Request> expected = new ArrayDeque<>();
        void expect(String kind, Path path) { expected.add(new Request(kind, path)); }
        private File choose(String kind, String title) {
            var next = expected.remove();
            if (!next.kind().equals(kind) || title == null || title.isBlank()) throw new AssertionError(title);
            return next.file() == null ? null : next.file().toFile();
        }
        @Override File open(FileChooser picker, Window owner) { return choose("open", picker.getTitle()); }
        @Override File save(FileChooser picker, Window owner) { return choose("save", picker.getTitle()); }
        @Override File folder(DirectoryChooser picker, Window owner) { return choose("folder", picker.getTitle()); }
    }

    private StudioWorkflow(Path out, Path game, Path settings) {
        this.out = out;
        this.game = game;
        this.settings = settings;
    }

    private void verify(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
        checks++;
    }

    private void open() throws Exception {
        window = new Stage();
        view = new StudioView(window, StageProject.example(), mode, paths);
        var scene = new Scene(view, 1480, 920);
        scene.getStylesheets().add(StageStudioApplication.stylesheet());
        window.setScene(scene);
        window.setOnCloseRequest(e -> { if (!view.requestClose()) e.consume(); });
        window.setOnHidden(e -> view.close());
        Window.getWindows().addListener((ListChangeListener<Window>) changes -> {
            while (changes.next()) {
                for (var item : changes.getAddedSubList()) {
                    if (item instanceof Stage child && child.getScene().getRoot() instanceof DialogPane pane) {
                        var prompt = prompts.poll();
                        var timer = new PauseTransition(Duration.millis(prompt == null ? 60 : prompt.delay()));
                        timer.setOnFinished(e -> Platform.runLater(() -> {
                            try {
                                if (prompt == null) throw new AssertionError("Unexpected dialog " + child.getTitle());
                                verify(child.getTitle().equals(prompt.title()),
                                        "Expected " + prompt.title() + ", got " + child.getTitle());
                                prompt.action().run(pane);
                            } catch (Throwable err) {
                                dialogFailure = err;
                                child.hide();
                            }
                        }));
                        timer.play();
                    }
                }
            }
        });
        window.show();
        shot(view, "start");
    }

    private void expect(String title, String button) {
        prompts.add(new Prompt(title, 80, pane -> confirm(pane, button)));
    }

    private static void confirm(DialogPane pane, String name) {
        for (var type : pane.getButtonTypes()) {
            var button = (Button) pane.lookupButton(type);
            if (name.equals(button.getText()) && !button.isDisabled()) {
                button.fire();
                return;
            }
        }
        throw new AssertionError("Unavailable dialog button " + name + " in " + pane.getButtonTypes());
    }

    private static <T> T call(Callable<T> action) throws Exception {
        var task = new FutureTask<>(action);
        Platform.runLater(task);
        try {
            return task.get(15, TimeUnit.SECONDS);
        } catch (java.util.concurrent.TimeoutException timeout) {
            Thread.getAllStackTraces().forEach((thread, trace) -> {
                if (thread.getName().startsWith("JavaFX") || thread.getName().startsWith("stage-")) {
                    System.err.println(thread.getName() + " " + thread.getState());
                    for (var frame : trace) System.err.println("  " + frame);
                }
            });
            throw timeout;
        }
    }

    private void step(String label, Step action) throws Exception {
        call(() -> {
            if (view != null) {
                view.applyCss();
                view.layout();
            }
            action.run();
            return null;
        });
        if (dialogFailure != null) throw new AssertionError(label, dialogFailure);
        System.out.println("OK " + label);
    }

    private void waitUntil(String title, BooleanSupplier done) throws Exception {
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(90);
        while (!call(done::getAsBoolean)) {
            if (dialogFailure != null) throw new AssertionError(title, dialogFailure);
            if (System.nanoTime() > limit) {
                String status = call(() -> ((Label) view.lookup(".status")).getText());
                throw new AssertionError(title + " timed out, last status " + status + ", pending " + prompts);
            }
            Thread.sleep(35);
        }
        if (dialogFailure != null) throw new AssertionError(title, dialogFailure);
    }

    private static boolean floorReady(StudioView editor) {
        return editor.floorReady();
    }

    private static ButtonBase button(Parent root, String text) {
        return root.lookupAll("*").stream().filter(ButtonBase.class::isInstance)
                .map(ButtonBase.class::cast).filter(b -> text.equals(b.getText()))
                .findFirst().orElseThrow(() -> new AssertionError("Missing control " + text));
    }

    private static void click(Parent root, String text) {
        var control = button(root, text);
        if (control.isDisabled()) throw new AssertionError("Disabled control " + text);
        control.fire();
    }

    private void menu(String label) { menu(view, "Project", label); }

    private static void menu(Parent root, String name, String label) {
        var control = (MenuButton) button(root, name);
        control.getItems().stream().filter(item -> label.equals(item.getText())).findFirst()
                .orElseThrow(() -> new AssertionError("Missing menu entry " + label)).fire();
    }

    private static void key(Node node, KeyCode code, boolean ctrl, boolean shift) {
        node.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, shift, ctrl, false, false));
    }

    private void shot(Parent root, String name) throws Exception {
        SceneCapture.save(root, out, name);
    }

    private static Parent script() {
        return Window.getWindows().stream().map(w -> w.getScene().getRoot()).filter(ScriptEditor.class::isInstance)
                .findFirst().orElseThrow(() -> new AssertionError("Missing script window"));
    }

    private void projects() throws Exception {
        var project = out.resolve("project.json");
        step("sample and file picker cancellation", () -> {
            verify(view.project().stages().size() == 50, "Wrong campaign");
            paths.expect("open", null);
            click(view, "Open");
            paths.expect("save", null);
            key(view, KeyCode.S, true, true);
            verify(!view.dirty(), "Cancelled picker changed the project");
        });
        step("new, rename, Save As, Save, Undo and Redo", () -> {
            prompts.add(new Prompt("Rename Project", 60, pane -> {
                ((TextField) pane.getContent()).setText("Regression");
                confirm(pane, "OK");
            }));
            menu("New Project");
            verify(view.project().name().equals("Regression") && view.project().stages().size() == 1, "New project");
            paths.expect("save", project);
            menu("Save As…");
            verify(StageProject.read(project).equals(view.project()), "Save As");
            click(view, "+ New");
            click(view, "Copy");
            verify(view.project().stages().size() == 3, "New and copy");
            click(view, "Delete");
            key(view, KeyCode.Z, true, false);
            verify(view.project().stages().size() == 3, "Undo");
            key(view, KeyCode.Y, true, false);
            verify(view.project().stages().size() == 2, "Redo");
            click(view, "Save");
            verify(!view.dirty() && StageProject.read(project).equals(view.project()), "Save");
        });
        step("numbering, draft cancellation and project reload", () -> {
            prompts.add(new Prompt("Stage numbering", 90, pane -> {
                click(pane, "Replace selected original slots (1–100)");
                shot(pane, "numbering");
                confirm(pane, "OK");
            }));
            menu("Stage numbering…");
            verify(!view.append(), "Replacement mode");
            menu("Renumber in List Order");
            prompts.add(new Prompt("Rename Project", 60, pane -> {
                ((TextField) pane.getContent()).setText("Unsaved");
                confirm(pane, "OK");
            }));
            menu("Rename Project…");
            expect("Unsaved changes", "Cancel");
            menu("Load OVERDRIVE Sample");
            verify(view.project().name().equals("Unsaved"), "Lost rename on cancellation");
            paths.expect("open", project);
            expect("Unsaved changes", "Discard");
            key(view, KeyCode.O, true, false);
            verify(view.project().name().equals("Regression") && view.append(), "Open saved project");
            Files.writeString(out.resolve("invalid.json"), "{bad");
            paths.expect("open", out.resolve("invalid.json"));
            menu("Open JSON…");
            verify(view.project().name().equals("Regression") && view.lookup(".status").getStyleClass().contains("error"),
                    "Invalid load changed project");
            menu("Load OVERDRIVE Sample");
            verify(!view.dirty() && view.project().stages().size() == 50, "Restored sample");
        });
    }

    private void connect() throws Exception {
        step("game connection and busy-close guard", () -> {
            paths.expect("folder", game);
            click(view, "Connect Game");
            verify(view.busy() && !view.requestClose(), "Close during connection");
        });
        waitUntil("map artwork", () -> !view.busy() && floorReady(view));
        step("visual stage, palette and EN / JP display", () -> {
            verify(view.library().compatibility().exportable(), "Wrong game");
            shot(view, "studio");
            click(view, "JP");
            verify(view.names() == NameMode.JP && !view.dirty(), "JP changed data");
            shot(view, "studio-jp");
            click(view, "EN");
            key(view, KeyCode.F7, false, false);
            shot(view, "studio-dark");
            key(view, KeyCode.F7, false, false);
            verify(!mode.theme().dark(), "Light");
            prompts.add(new Prompt("Game Compatibility", 100, pane -> {
                String camera = view.library().compatibility().combatCamera()
                        ? "Wide · Extra wide · Air tracking" : "Unavailable";
                var labels = pane.lookupAll(".label").stream().filter(Label.class::isInstance)
                        .map(Label.class::cast).map(Label::getText).toList();
                verify(labels.contains("Combat camera") && labels.contains(camera), "Missing camera capability");
                shot(pane, "compatibility");
                confirm(pane, "OK");
            }));
            menu("Game Compatibility…");
            prompts.add(new Prompt("Stage Studio Help", 100, pane -> {
                shot(pane, "help");
                confirm(pane, "OK");
            }));
            click(view, "Help");
        });
    }

    private static void mouse(Canvas canvas, javafx.event.EventType<MouseEvent> type,
                              double x, double y, boolean shift, int clicks) {
        var scene = canvas.localToScene(x, y);
        canvas.fireEvent(new MouseEvent(type, scene.getX(), scene.getY(), scene.getX(), scene.getY(),
                MouseButton.PRIMARY, clicks, shift, false, false, false, type != MouseEvent.MOUSE_RELEASED,
                false, false, false, false, false, new PickResult(canvas, scene.getX(), scene.getY())));
    }

    private static void drag(Canvas canvas, double x, double y, double dx, double dy, boolean shift) {
        mouse(canvas, MouseEvent.MOUSE_PRESSED, x, y, shift, 1);
        mouse(canvas, MouseEvent.MOUSE_DRAGGED, x + dx, y + dy, shift, 1);
        mouse(canvas, MouseEvent.MOUSE_RELEASED, x + dx, y + dy, shift, 1);
    }

    private void deployment() throws Exception {
        step("fit, zoom, flags, pan, drag, snap and double click", () -> {
            var canvas = (Canvas) view.lookupAll("*").stream().filter(Canvas.class::isInstance).findFirst().orElseThrow();
            var camera = (DeploymentCanvas) canvas.getParent();
            click(view, "Fit Map");
            var scale = camera.zoomLevel();
            click(view, "＋");
            verify(camera.zoomLevel() > scale, "Zoom in");
            click(view, "−");
            verify(Math.abs(camera.zoomLevel() - scale) < 1e-5, "Zoom out");
            click(view, "Grid");
            click(view, "Tile Flags");
            shot(view, "flags");
            click(view, "Tile Flags");
            click(view, "Grid");
            var cx = camera.centerX();
            drag(canvas, 36, 36, 44, 32, false);
            verify(camera.centerX() != cx, "Camera pan");
            click(view, "Fit Units");
            var before = view.stage();
            var enemy = before.opening().get(0);
            drag(canvas, camera.pixelX(before.centerX() + enemy.x()), camera.pixelY(before.centerY() + enemy.y()),
                    -50, 20, true);
            var moved = view.stage().opening().get(0);
            verify(!enemy.equals(moved) && (before.centerX() + moved.x()) % 16 == 0
                    && (before.centerY() + moved.y()) % 16 == 0, "Drag did not snap");
            click(view, "↶");
            verify(before.equals(view.stage()), "Undo snap");
            drag(canvas, camera.pixelX(before.centerX()), camera.pixelY(before.centerY() + 400), 16, -24, false);
            verify(before.centerX() != view.stage().centerX() && before.opening().equals(view.stage().opening()),
                    "Player drag changed offsets");
            click(view, "↶");
            click(view, "Enemies");
            mouse(canvas, MouseEvent.MOUSE_CLICKED, camera.pixelX(before.centerX() + 240),
                    camera.pixelY(before.centerY() + 130), false, 2);
            verify(view.members().size() == 5 && view.unit() == 4, "Double click");
            click(view, "Remove");
            verify(before.equals(view.stage()), "Remove");
            var formations = (MenuButton) button(view, "Formation");
            verify(formations.getItems().size() == Formation.values().length, "Formation count");
            for (var layout : Formation.values()) {
                menu(view, "Formation", layout.toString());
                var edit = new StageEdit(before);
                layout.arrange(edit);
                verify(edit.freeze().equals(view.stage()), layout.toString());
            }
            menu(view, "Formation", Formation.TRAPEZOID.toString());
            if (!before.equals(view.stage())) view.applyScript(before);
            verify(!view.dirty(), "Restore deployment");
        });
        step("stage fields, units and wave triggers", () -> {
            click(view, "Stage");
            shot(view, "details");
            click(view, "Edit in-game text");
            var title = view.lookupAll(".text-field").stream().filter(TextField.class::isInstance)
                    .map(TextField.class::cast).filter(t -> t.getText().equals(view.stage().title()))
                    .findFirst().orElseThrow();
            title.setText("Test stage");
            title.fireEvent(new ActionEvent());
            verify(view.stage().title().equals("Test stage"), "Stage title");
            click(view, "↶");
            click(view, "Enemies");
            click(view, "+ Wave");
            verify(view.wave() == 1, "First wave");
            // ComboBox dispatches its native action through the installed JavaFX skin.
            view.applyCss();
            view.layout();
            var trigger = view.lookupAll(".combo-box").stream().filter(n ->
                    n instanceof ComboBox<?> box && box.getItems().contains("Timer"))
                    .map(ComboBox.class::cast).findFirst().orElseThrow();
            trigger.getSelectionModel().select(1);
            verify(view.stage().waves().get(0).remaining() == 99, "Timer");
            click(view, "+ Add Enemy");
            verify(view.members().size() == 2, "Wave member");
            click(view, "+ Wave");
            verify(view.wave() == 2, "Second wave");
            click(view, "‹");
            verify(view.wave() == 1, "Move back");
            click(view, "›");
            verify(view.wave() == 2, "Move ahead");
            shot(view, "waves");
            click(view, "Delete Wave");
            click(view, "Delete Wave");
            verify(!view.dirty() && view.wave() == 0, "Restore after waves");
        });
    }

    private void scripts() throws Exception {
        Path sourceFile = out.resolve("draft.txt");
        step("script dialog, source save and guarded reset", () -> {
            click(view, "Script");
            var editor = script();
            var field = (TextArea) editor.lookup("#script-source");
            var text = field.getText();
            shot(editor, "high-level");
            field.setText("// round trip\n" + text);
            paths.expect("save", sourceFile);
            click(editor, "Save Source…");
            verify(Files.readString(sourceFile).startsWith("// round trip\r\n"), "Line endings");
            expect("Unsaved script", "Keep Editing");
            click(editor, "Reset");
            verify(field.getText().startsWith("// round trip"), "Cancelled reset");
            expect("Unsaved script", "Discard");
            click(editor, "Reset");
            verify(field.getText().equals(text), "Reset");
            paths.expect("open", sourceFile);
            click(editor, "Load…");
            verify(field.getText().contains("round trip"), "Read source");
            click(editor, "Low-level");
            verify(field.getText().contains("InitDeployMek("), "Low-level");
            shot(editor, "low-level");
            click(editor, "High-level");
            verify(field.getText().contains("round trip"), "Comments lost");
            click(editor, "Units");
            shot(editor, "unit-reference");
            click(editor, "Maps");
            shot(editor, "map-reference");
            click(editor, "Guide");
            field.setText("unknown keyword\n" + text);
            key(field, KeyCode.F5, false, false);
            verify(!field.getSelectedText().isEmpty(), "Syntax error selection");
            int before = view.stage().level();
            field.setText(text.replace("level " + before, "level 97"));
            key(field, KeyCode.ENTER, true, false);
            verify(view.stage().level() == 97, "Apply");
            click(view, "↶");
            verify(view.stage().level() == before, "Undo script");
            menu("Edit Stage Script…");
            click(script(), "Cancel");
        });
        step("inline SFW editor, shortcuts and losing-focus guards", () -> {
            key(view, KeyCode.F8, false, false);
            verify(view.sfw() && window.getIcons().isEmpty(), "Artwork hidden");
            var source = (TextArea) view.lookup("#script-source");
            key(view, KeyCode.E, true, false);
            shot(view, "studio-sfw-light");
            verify(view.lookupAll("*").stream().noneMatch(n -> n instanceof Canvas || n instanceof ImageView),
                    "SFW created artwork");
            prompts.add(new Prompt("High-level Script Reference", 90, pane -> {
                click(pane, "Units");
                var search = (TextField) pane.lookup("#reference-search");
                search.setText("tooru");
                shot(pane, "sfw-reference");
                confirm(pane, "Close");
            }));
            menu(view, "Source", "Script Reference…");
            var text = source.getText();
            paths.expect("open", sourceFile);
            menu(view, "Source", "Load…");
            verify(button(view, "SFW").isDisabled(), "Draft guard");
            key(view, KeyCode.F8, false, false);
            verify(view.sfw(), "Lost draft");
            paths.expect("save", out.resolve("draft-copy.txt"));
            menu(view, "Source", "Save Source…");
            verify(Files.mismatch(sourceFile, out.resolve("draft-copy.txt")) == -1, "Source copy");
            expect("Unsaved script", "Keep Editing");
            verify(!view.requestClose(), "Close guard");
            expect("Unsaved script", "Discard");
            click(view, "Reset");
            verify(source.getText().equals(text), "Inline reset");
            click(view, "Low-level");
            click(view, "Check");
            click(view, "High-level");
            click(view, "Apply");
            click(view, "Dark");
            shot(view, "studio-sfw");
            click(view, "Dark");
            click(view, "SFW");
            verify(!view.sfw() && !view.dirty(), "Visual restore");
        });
        waitUntil("visual map restoration", () -> floorReady(view));
    }

    private boolean done() {
        return !view.busy() && prompts.isEmpty() && Window.getWindows().stream()
                .noneMatch(w -> w.getScene().getRoot() instanceof DialogPane);
    }

    private void maps() throws Exception {
        var before = call(view::project);
        step("choose a BHE map and exercise the real thumbnail worker", () -> {
            prompts.add(new Prompt("Choose Map", 950, pane -> {
                verify(pane.lookupAll("*").stream().anyMatch(n -> n instanceof ImageView i && i.getImage() != null),
                        "No thumbnails");
                shot(pane, "maps");
                ((TextField) pane.lookup("#map-search")).setText("374");
                pane.applyCss();
                pane.layout();
                ((Button) pane.lookup("#map-374")).fire();
            }));
            ((Button) view.lookup(".map-button")).fire();
        });
        waitUntil("new map", () -> done() && floorReady(view));
        step("reset formation and check the map selection", () -> {
            verify(view.stage().mapId() == 374, "Map not applied");
            verify(view.members().equals(before.stages().get(0).opening()), "Map changed offsets");
            click(view, "Stage");
            click(view, "Reset Formation Position");
        });
        waitUntil("position reset", this::done);
        step("text-only map search and cancellation", () -> {
            if (view.dirty()) expect("Unsaved changes", "Discard");
            menu("Load OVERDRIVE Sample");
            click(view, "SFW");
            prompts.add(new Prompt("Choose Map", 110, pane -> {
                verify(pane.lookupAll("*").stream().noneMatch(n -> n instanceof ImageView), "SFW image");
                ((ComboBox<?>) pane.lookup("#map-source")).getSelectionModel().select(0);
                ((TextField) pane.lookup("#map-search")).setText("荒野");
                shot(pane, "maps-sfw");
                confirm(pane, "Cancel");
            }));
            click(view, "Stage");
            click(view, "Choose Map");
            verify(before.equals(view.project()), "Cancel map");
            click(view, "Enemies");
            click(view, "SFW");
        });
    }

    private void equipment() throws Exception {
        byte[] source = Files.readAllBytes(settings);
        var directory = Files.createDirectory(out.resolve("settings"));
        step("recommended equipment and protected preset copy", () -> {
            paths.expect("open", settings);
            paths.expect("folder", directory);
            prompts.add(new Prompt("Recommended Equipment", 150, pane -> {
                var set = (ComboBox<?>) pane.lookup("#set-number");
                verify(set.getSelectionModel().getSelectedIndex() == 19, "Default SET20");
                set.getSelectionModel().select(18);
                verify(pane.lookup("#preset-113") == null, "Sou must remain excluded");
                var akao = (CheckBox) pane.lookup("#preset-103");
                if (!akao.isSelected() && !akao.isDisabled()) akao.fire();
                shot(pane, "equipment");
                confirm(pane, "Save a Copy…");
            }));
            expect("Equipment Copy Verified", "OK");
            menu("Recommended Equipment…");
        });
        waitUntil("preset copy", this::done);
        verify(Arrays.equals(source, Files.readAllBytes(settings)), "Input settings changed");
        try (var files = Files.walk(directory)) {
            var output = files.filter(Files::isRegularFile).toList();
            verify(output.size() == 1 && output.get(0).getFileName().toString().equals("Config.dat"), "Extra settings");
            verify(!Arrays.equals(source, Files.readAllBytes(output.get(0))), "No preset written");
            EquipmentPresets.read(output.get(0));
        }
    }

    private void nightmare() throws Exception {
        step("open all NIGHTMARE rows and compare with the packaged project", () -> {
            menu("Load NIGHTMARE · 101–256");
            verify(!view.dirty() && view.append(), "Expected an unedited appended campaign");
            for (int id = 0; id < 127; ++id) verify(view.portrait(id) != null, "Missing unit icon " + id);
            verify(view.project().stages().equals(StageProject.nightmare().stages()), "Wrong NIGHTMARE sample");
        });
        for (int number : List.of(168, 180, 194, 200, 213, 217, 229, 230, 235, 250, 256)) {
            step("select NIGHTMARE " + number, () -> {
                var list = (ListView<?>) view.lookup("#stage-list");
                list.getSelectionModel().select(number - 101);
                list.scrollTo(number - 101);
                verify(view.stage().slot() == number - 100, "Unexpected NIGHTMARE slot " + number);
            });
            waitUntil("map " + number, () -> floorReady(view));
            step("check map and translated caption " + number, () -> {
                verify(!StageLabels.title(view.stage()).equals(view.stage().title()), "No EN title at " + number);
                if (view.stage().level() == 101) verify(view.lookupAll(".label").stream()
                        .anyMatch(node -> node instanceof Label l && "Hell  ∞".equals(l.getText())),
                        "Missing highest difficulty label " + number);
                if (number == 180 || number == 194) {
                    var units = view.stage().opening();
                    verify(units.size() == (number == 180 ? 5 : 4), "Wrong DX Nightmare opening count");
                    verify(units.stream().filter(e -> e.mekaId() == 18).count() == (number == 180 ? 2 : 1),
                            "Wrong Tranquilizer count");
                }
                if (List.of(213, 217, 229, 230).contains(number)) {
                    verify(StageInspector.cpuLabel(view.stage(), true, view.stage().opening().get(0).mekaId())
                            .startsWith("BFE_HELL"), "PS2 encounter uses the wrong tactics");
                }
                if (List.of(168, 180, 194, 213, 217, 229, 230, 235, 250).contains(number)) {
                    shot(view, "nightmare-" + number);
                }
                if (number != 235) return;
                verify(view.stage().mapId() == 509 && view.stage().bgm() == 115, "Incorrect PS2 Hell 35");
                verify(view.stage().opening().stream().map(unit -> unit.mekaId()).toList()
                        .equals(List.of(122, 114, 125)), "Wrong V3 finale lineup");
                for (int id : List.of(122, 114, 125)) {
                    String expected = id == 125 ? "BFE_HELL  ·  PS2 AI" : "DEFAULT  ·  V3 AI";
                    verify(expected.equals(StageInspector.cpuLabel(view.stage(), true, id)),
                            "Wrong V3 finale CPU label for " + id);
                }
                prompts.add(new Prompt("Choose Map", 800, pane -> {
                    var filter = (ComboBox<?>) pane.lookup("#map-source");
                    verify("BFE".equals(filter.getValue()), "Missing BFE map filter");
                    for (int id = 509; id < 514; id++) {
                        verify(pane.lookup("#map-" + id) != null, "Missing PS2 map " + id);
                    }
                    shot(pane, "nightmare-maps");
                    confirm(pane, "Cancel");
                }));
                ((Button) view.lookup(".map-button")).fire();
                click(view, "JP");
                click(view, "SFW");
                shot(view, "nightmare-sfw");
                click(view, "SFW");
                click(view, "EN");
                verify(!view.dirty(), "Switching presentation modes changed the campaign");
            });
        }
    }

    private void export(String directory) throws Exception {
        var folder = Files.createDirectory(out.resolve(directory));
        var project = call(view::project);
        var warnings = StageExporter.validateMapBounds(call(view::library), project.stages());
        if (directory.equals("nightmare-pack")) {
            // Nonzero is also used on legitimate native terrain, e.g. DX 100.
            // Only preserve confirmed positions. Out-of-map spawns remain errors.
            var flagged = warnings.stream().map(line -> Integer.parseInt(line.split(" ")[1]) + 100).toList();
            verify(flagged.equals(List.of(126, 129, 132, 136, 156, 160, 168, 171, 191, 196, 200, 215, 221, 249)),
                    "Unexpected NIGHTMARE terrain flags " + warnings);
        }
        step("append export, read-back and success dialog", () -> {
            paths.expect("folder", folder);
            prompts.add(new Prompt("Export Stage Pack", 100, pane -> {
                shot(pane, directory.equals("pack") ? "export" : "nightmare-export");
                confirm(pane, "Choose Folder");
            }));
            if (!warnings.isEmpty()) prompts.add(new Prompt("Review Spawn Positions", 100, pane -> {
                var text = (TextArea) pane.lookup(".text-area");
                verify(text != null && text.getText().equals(String.join("\n", warnings)), "Spawn warning list changed");
                shot(pane, "nightmare-terrain");
                confirm(pane, "Keep Positions");
            }));
            expect("Stage Pack Verified", "OK");
            click(view, "Export Pack");
        });
        waitUntil("export", this::done);
        Path file;
        try (var files = Files.walk(folder)) {
            var output = files.filter(Files::isRegularFile).toList();
            verify(output.size() == 1, "Extra pack outputs");
            file = output.get(0);
        }
        verify(file.getFileName().toString().equals("05ModBfe.pac") && Files.size(file) > 0, "Missing pack");
        step("import the generated PAC", () -> {
            paths.expect("open", file);
            menu("Import Stages from PAC…");
        });
        waitUntil("import", this::done);
        step("compare all stage fields and record the clean state", () -> {
            verify(view.project().name().equals("Imported Stages") && view.append(), "PAC import");
            verify(view.project().stages().equals(project.stages()), "Campaign changed during export");
            verify(view.requestClose(), "Unexpected dirty state after import");
            verify(paths.expected.isEmpty() && prompts.isEmpty(), "Missing prompt");
        });
        // Only remove this exact generated test file. Keep small images and text for inspection.
        if (file.toRealPath().startsWith(folder.toRealPath()) && !Files.isSymbolicLink(file)) Files.delete(file);
    }

    /** Screens used by the numbered guide. Change a real stage and undo all changes before export. */
    private void guide() throws Exception {
        step("guide stage selection", () -> {
            ((ListView<?>) view.lookup("#stage-list")).getSelectionModel().select(9);
            verify(view.stage().slot() == 10 && view.stage().mapId() == 434, "Stage 110");
        });
        waitUntil("stage 110", () -> floorReady(view));
        step("map, inspector and both script languages on stage 110", () -> {
            shot(view, "guide-studio");
            click(view, "Stage");
            shot(view, "guide-details");
            click(view, "Enemies");
            click(view, "Script");
            var editor = script();
            shot(editor, "guide-script");
            click(editor, "Low-level");
            shot(editor, "guide-native");
            click(editor, "Cancel");
            click(view, "+ Wave");
            view.change(draft -> {
                draft.condition(1, 3, 90);
                draft.enemy(1, 0, new com.giga.nexas.stage.model.HellStage.Enemy(119, 0, 0, 520, 0));
            });
            verify(view.members().get(0).mekaId() == 119, "Reinforcement edit");
            shot(view, "guide-waves");
            click(view, "Delete Wave");
            click(view, "SFW");
            click(view, "Dark");
            shot(view, "guide-sfw");
            click(view, "Dark");
            click(view, "SFW");
            verify(!view.dirty(), "Screenshots changed the project");
        });
        waitUntil("guide artwork", () -> floorReady(view));
    }

    private void run(boolean full) throws Exception {
        step("show window", this::open);
        projects();
        connect();
        deployment();
        scripts();
        maps();
        guide();
        if (full) {
            equipment();
            export("pack");
            if (call(() -> view.library().compatibility().paidUpgrades())) {
                nightmare();
                export("nightmare-pack");
            }
        }
        step("close and release window", () -> {
            verify(view.requestClose(), "Cannot close");
            window.close();
        });
        System.out.println("WORKFLOW_OK " + checks + " assertions, export=" + full);
    }

    public static void main(String[] args) throws Exception {
        if (!Boolean.getBoolean("nexas.privateDesktop")) throw new IllegalStateException("Use private_run.py");
        Locale.setDefault(Locale.ENGLISH);
        javax.imageio.ImageIO.setUseCache(false);
        var base = Path.of("target").toRealPath();
        var out = Path.of(args[0]).toAbsolutePath().normalize();
        if (!out.getParent().toRealPath().startsWith(base) || Files.exists(out)) throw new IllegalArgumentException("Fresh target output required");
        Files.createDirectory(out);
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> { error.printStackTrace(); System.exit(3); });
        Platform.startup(() -> Platform.setImplicitExit(false));
        try {
            var workflow = new StudioWorkflow(out, Path.of(args[1]).toRealPath(), Path.of(args[2]).toRealPath());
            workflow.run(args.length == 3 || !args[3].equals("--light"));
        } finally {
            Platform.exit();
        }
    }
}

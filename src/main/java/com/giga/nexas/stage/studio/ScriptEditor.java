package com.giga.nexas.stage.studio;

import com.giga.nexas.stage.ai.HellPilotAi;
import com.giga.nexas.stage.compiler.EncounterScript;
import com.giga.nexas.stage.compiler.HellStage;
import com.giga.nexas.stage.compiler.StageMaps;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Screen;
import javafx.stage.Stage;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.regex.Pattern;

import static com.giga.nexas.stage.studio.ScriptDraft.Language;
import static com.giga.nexas.stage.studio.StudioControls.*;

/** One draft and validation path for the visual editor dialog and the SFW workspace. */
final class ScriptEditor extends BorderPane {
    private static final Pattern LINE = Pattern.compile("^Line (\\d+)");
    private final Stage dialog;
    private final StudioView editor;
    private HellStage original;
    private ScriptDraft draft;
    private final TextArea source = new TextArea();
    private final Label result = label("", "hint");
    private final Label location = label("", "mono", "subtle");
    private final Button high = button("High-level", "Relative formations and wave rules",
            () -> switchTo(Language.HIGH), "tab-choice");
    private final Button low = button("Low-level", "Native calls with absolute coordinates",
            () -> switchTo(Language.LOW), "tab-choice");
    private final VBox reference = new VBox(10);

    ScriptEditor(StudioView editor) {
        this(editor, false);
    }

    ScriptEditor(StudioView editor, boolean inline) {
        this.editor = editor;
        dialog = inline ? null : new Stage();
        original = editor.stage();
        draft = new ScriptDraft(original);
        style(this, "studio", "script-editor");
        if (inline) {
            setupInline();
        } else {
            setupDialog();
        }
        source.setId("script-source");
        source.setWrapText(false);
        source.setStyle("-fx-font-family: Consolas; -fx-font-size: 15px;");
        source.caretPositionProperty().addListener((o, a, b) -> cursor());
        source.textProperty().addListener((o, a, b) -> {
            if (inline) editor.editing(draft.hasEdits(b));
            status("Draft changed. Press F5 to check.", false);
        });
        var code = new BorderPane(source);
        code.setMinSize(0, 0);
        code.setPadding(new Insets(inline ? 0 : 14));
        setCenter(code);
        addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.F5) check();
            else if (e.isShortcutDown() && e.getCode() == KeyCode.ENTER) apply();
            else if (inline) return;
            else if (e.isShortcutDown() && e.getCode() == KeyCode.S) saveSource();
            else if (e.getCode() == KeyCode.ESCAPE) {
                if (allowDiscard()) dialog.hide();
            } else return;
            e.consume();
        });
        render();
    }

    private void setupDialog() {
        editor.theme().follow(this);
        dialog.initOwner(editor.getScene().getWindow());
        dialog.initModality(Modality.WINDOW_MODAL);
        String title = editor.names().title(original);
        dialog.setTitle(title + " — Stage Script");
        dialog.setOnCloseRequest(event -> { if (!allowDiscard()) event.consume(); });
        var header = row(10, label("SCRIPT", "stage-no"), stretch(label(title, "section-title")),
                high, low, button("Load…", "Open a source file in the current language", this::openSource),
                button("Save Source…", "Keep comments and formatting in a text file", this::saveSource));
        setTop(style(header, "top-bar"));
        reference.setPadding(new Insets(17));
        var referenceView = scroll(reference);
        referenceView.setPrefWidth(290);
        referenceView.setMinWidth(255);
        setRight(style(referenceView, "inspector"));
        var actions = row(10, button("Reset", "Reload this stage from the project", this::reset, "quiet"),
                button("Check", "Check the draft without changing the stage · F5", this::check), spacer(),
                button("Cancel", "Return without applying the draft", () -> {
                    if (allowDiscard()) dialog.hide();
                }), button("Apply to Stage", "Update the stage · Ctrl+Enter", this::apply, "primary"));
        setBottom(style(new VBox(10, row(8, stretch(result), location), actions), "script-footer"));
    }

    private void setupInline() {
        var menu = new MenuButton("Source");
        var load = new MenuItem("Load…");
        var save = new MenuItem("Save Source…");
        var help = new MenuItem("Script Reference…");
        load.setOnAction(e -> openSource());
        save.setOnAction(e -> saveSource());
        help.setOnAction(e -> showReference());
        menu.getItems().addAll(load, save, help);
        setTop(style(row(5, high, low, menu, spacer(),
                button("Reset", "Reload the current stage", this::reset, "compact"),
                button("Check", "Validate this draft · F5", this::check, "compact"),
                button("Apply", "Apply to the project · Ctrl+Enter", this::apply, "primary")), "script-tools"));
        result.setMinWidth(0);
        setBottom(style(row(8, stretch(result), location), "script-status"));
    }

    private void showReference() {
        var help = new Dialog<Void>();
        help.initOwner(getScene().getWindow());
        help.setTitle(draft.language().label + " Script Reference");
        var pane = help.getDialogPane();
        pane.getStylesheets().add(StageStudioApplication.stylesheet());
        pane.getStyleClass().add("studio-dialog");
        editor.theme().follow(pane);
        pane.getButtonTypes().add(ButtonType.CLOSE);
        renderReference();
        var body = scroll(reference);
        body.setPrefViewportHeight(510);
        body.setPrefViewportWidth(390);
        pane.setContent(body);
        help.showAndWait();
        body.setContent(null);
    }

    void focusSource() { source.requestFocus(); }

    void sync(HellStage stage) {
        if (original.equals(stage)) return;
        original = stage;
        draft = new ScriptDraft(stage, draft.language());
        render();
    }

    void open() {
        var screen = Screen.getPrimary().getVisualBounds();
        var scene = new Scene(this, Math.min(1140, screen.getWidth() * .92), Math.min(805, screen.getHeight() * .90));
        scene.getStylesheets().add(StageStudioApplication.stylesheet());
        dialog.setMinWidth(840);
        dialog.setMinHeight(535);
        dialog.setScene(scene);
        dialog.setOnShown(e -> source.requestFocus());
        dialog.show();
    }

    private void cursor() {
        int position = Math.min(source.getCaretPosition(), source.getLength());
        String prefix = source.getText(0, position);
        long line = 1 + prefix.chars().filter(c -> c == '\n').count();
        location.setText("Ln " + line + "   Col " + (position - prefix.lastIndexOf('\n')));
    }

    private void render() {
        source.setText(draft.text());
        source.positionCaret(0);
        source.setScrollTop(0);
        cursor();
        boolean structured = draft.language() == Language.HIGH;
        high.getStyleClass().remove("active");
        low.getStyleClass().remove("active");
        style(structured ? high : low, "active");
        if (dialog == null) {
            editor.editing(draft.hasEdits(source.getText()));
            status("F5 checks the script. Ctrl+Enter applies it.", false);
        } else {
            renderReference();
            ((ScrollPane) getRight()).setVvalue(0);
            status("Check with F5. Apply with Ctrl+Enter. Save Source keeps comments and constants.", false);
        }
    }

    private void renderReference() {
        boolean structured = draft.language() == Language.HIGH;
        reference.getChildren().clear();
        if (structured) highHelp();
        else lowHelp();
        reference.getChildren().addAll(new Separator(), label("Pilot reference", "section-title"),
                note("Use an ID in either view. Aliases work in High-level."));
        for (int id : HellPilotAi.allIds()) {
            var idLabel = label("%03d".formatted(id), "mono", "subtle");
            var alias = label(EncounterScript.alias(id), "mono", "alias");
            var name = label(editor.unitName(id), "hint");
            var line = row(7, idLabel, alias, spacer(), name);
            Tooltip.install(line, new Tooltip("Click to insert " + (structured ? alias.getText() : id)));
            line.setOnMouseClicked(e -> {
                source.replaceSelection(structured ? alias.getText() : Integer.toString(id));
                source.requestFocus();
            });
            style(line, "script-reference");
            reference.getChildren().add(line);
        }
        reference.getChildren().addAll(new Separator(), label("Map reference", "section-title"));
        for (var map : StageMaps.all()) {
            String id = Integer.toString(map.id());
            var line = style(row(8, label(id, "mono", "alias"), label(editor.names().map(map.id()), "hint")), "script-reference");
            line.setOnMouseClicked(e -> { source.replaceSelection(id); source.requestFocus(); });
            reference.getChildren().add(line);
        }
    }

    private void highHelp() {
        reference.getChildren().addAll(label("Formations", "section-title"),
                note("Map coordinates are absolute. Opening offsets are relative to the center. The player starts 400 units below it."),
                syntax("let bulk = 640\nline tooru, genha\n  from (-60, 32) step (120, 0)\n  hp bulk energy 180"),
                note("Use line inside opening to place a row. A unit can also be specified by its number."),
                new Separator(), label("Wave triggers", "section-title"),
                syntax("when enemies <= 1 wait 90 {\n  unit 104 hp 400 energy 140\n}"),
                note("Delay is in frames. Use when clear after all enemies fall, or when timer to start a timed wave. A wave needs no coordinates."),
                note("Player choice, AI selection and victory checks are generated automatically."));
    }

    private void lowHelp() {
        reference.getChildren().addAll(label("Native calls", "section-title"),
                note("Entry 1002 uses the game's argument order and absolute coordinates. Unit 0 is the selected player. Opening slots start at 1."),
                syntax("InitDeployMek(\n  slot, team, unit, control,\n  x, y, height, angle\n)"),
                note("One call per line. Use 100 and above for reserves. Each reserve must have a matching deployment call."),
                new Separator(), label("Queue rules", "section-title"),
                syntax("MidDeployPreparedMek(\n  remaining, frames, slot,\n  spawn, height, delayFlag\n)"),
                note("0 means clear. 99 means timer. Use 99 and zero frames to join the preceding wave."),
                note("Camera, AI bindings, resources and victory rules are generated. Unsupported calls are flagged before you apply."));
    }

    private Label syntax(String text) {
        return style(label(text, "mono"), "script-example");
    }

    private void status(String text, boolean error) {
        result.setText(text.replace('\n', ' '));
        result.setTooltip(new Tooltip(text));
        result.getStyleClass().remove("error");
        if (error) style(result, "error");
    }

    private void problem(Exception error) {
        String text = errorText(error);
        status(text, true);
        var match = LINE.matcher(text);
        if (!match.find()) return;
        int line = Integer.parseInt(match.group(1));
        String value = source.getText();
        int start = 0;
        for (int i = 1; i < line; i++) {
            int end = value.indexOf('\n', start);
            if (end < 0) break;
            start = end + 1;
        }
        int end = value.indexOf('\n', start);
        source.requestFocus();
        source.selectRange(start, end < 0 ? value.length() : end);
    }

    private void switchTo(Language next) {
        if (next == draft.language()) return;
        try {
            draft.convert(next, source.getText());
            render();
        } catch (IOException | IllegalArgumentException e) {
            problem(e);
        }
    }

    private HellStage check() {
        try {
            var stage = draft.check(source.getText());
            if (editor.library() != null) {
                var warnings = StageExporter.validateMapBounds(editor.library(), List.of(stage));
                if (!warnings.isEmpty()) {
                    status(warnings.get(0) + " · Apply to keep the specified coordinates.", false);
                    return stage;
                }
            }
            int total = stage.waves().stream().mapToInt(w -> w.enemies().size()).sum();
            status("Valid    ·    " + editor.names().map(stage.mapId()) + "    ·    " + stage.opening().size()
                    + " starting    ·    " + total + " reinforcements    ·    " + stage.waves().size() + " waves", false);
            return stage;
        } catch (IOException | IllegalArgumentException e) {
            problem(e);
            return null;
        }
    }

    private void apply() {
        var stage = check();
        if (stage == null) return;
        if (dialog == null) {
            // Applying canonicalizes source. Save Source preserves comments and formatting separately.
            original = stage;
            draft = new ScriptDraft(stage, draft.language());
            render();
        }
        editor.applyScript(stage);
        if (dialog != null) dialog.hide();
    }

    boolean allowDiscard() {
        if (!draft.hasEdits(source.getText())) return true;
        var discard = new ButtonType("Discard", ButtonBar.ButtonData.YES);
        var stay = new ButtonType("Keep Editing", ButtonBar.ButtonData.CANCEL_CLOSE);
        var alert = new Alert(Alert.AlertType.NONE, "Discard the script edits you have not applied?", discard, stay);
        alert.getDialogPane().getStylesheets().add(StageStudioApplication.stylesheet());
        alert.getDialogPane().getStyleClass().add("studio-dialog");
        editor.theme().follow(alert.getDialogPane());
        alert.initOwner(getScene().getWindow());
        alert.setHeaderText(null);
        alert.setTitle("Unsaved script");
        return alert.showAndWait().orElse(stay) == discard;
    }

    private void reset() {
        if (!allowDiscard()) return;
        draft.reset();
        render();
    }

    private FileChooser chooser() {
        var chooser = new FileChooser();
        chooser.setTitle(draft.language().label + " source");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Stage source", "*.txt"));
        return chooser;
    }

    private void openSource() {
        var file = chooser().showOpenDialog(getScene().getWindow());
        if (file == null || !allowDiscard()) return;
        try {
            if (file.length() > 1024 * 1024) throw new IOException("Source exceeds 1 MB.");
            source.setText(Files.readString(file.toPath()).replaceFirst("^\\uFEFF", ""));
            source.positionCaret(0);
            check();
        } catch (IOException ex) {
            problem(ex);
        }
    }

    private void saveSource() {
        var chooser = chooser();
        chooser.setInitialFileName("Stage-%03d-%s.txt".formatted(original.slot(), draft.language().label));
        var file = chooser.showSaveDialog(getScene().getWindow());
        if (file == null) return;
        try {
            Files.writeString(file.toPath(), source.getText().replace("\r\n", "\n").replace("\n", "\r\n"));
            status("Saved source · " + file.getName(), false);
        } catch (IOException ex) {
            problem(ex);
        }
    }
}

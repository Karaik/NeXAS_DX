package com.giga.nexas.stage.studio;

import com.giga.nexas.stage.compiler.HellStageCompiler;
import com.giga.nexas.stage.compiler.StageMaps;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import static com.giga.nexas.stage.studio.StudioControls.*;

/** 编辑时只改变工程。发布动作显式导出到新目录，不覆盖已安装的游戏。 */
final class StudioFiles {
    private static final ButtonType OK = new ButtonType("OK", ButtonBar.ButtonData.OK_DONE);
    private static final ButtonType CANCEL = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);

    private final Stage window;
    private final StudioView editor;
    private Path file;

    StudioFiles(Stage window, StudioView editor) {
        this.window = window;
        this.editor = editor;
    }

    private <T> Dialog<T> dialog(String title, double width) {
        Dialog<T> dialog = new Dialog<>();
        dialog.setTitle(title);
        dialog.initOwner(window);
        dialog.getDialogPane().setPrefWidth(width);
        dialog.getDialogPane().getStylesheets().add(StageStudioApplication.stylesheet());
        dialog.getDialogPane().getStyleClass().add("studio-dialog");
        editor.theme().follow(dialog.getDialogPane());
        return dialog;
    }

    private FileChooser projectChooser(String title) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("NeXAS stage project", "*.json"));
        if (file != null && Files.isDirectory(file.getParent())) chooser.setInitialDirectory(file.getParent().toFile());
        return chooser;
    }

    boolean mayDiscard() {
        if (!editor.dirty()) return true;
        var dialog = this.<ButtonType>dialog("Unsaved changes", 425);
        dialog.setContentText("Save changes to “" + editor.project().name() + "”?");
        var save = new ButtonType("Save", ButtonBar.ButtonData.YES);
        var discard = new ButtonType("Discard", ButtonBar.ButtonData.NO);
        dialog.getDialogPane().getButtonTypes().addAll(save, discard, CANCEL);
        var answer = dialog.showAndWait().orElse(CANCEL);
        return answer == discard || answer == save && save(false);
    }

    void open() {
        var path = projectChooser("Open Stage Project").showOpenDialog(window);
        if (path != null) open(path.toPath());
    }

    void open(Path path) {
        if (path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pac")) {
            importPac(path);
            return;
        }
        if (!mayDiscard()) return;
        try {
            var project = StageProject.read(path);
            editor.load(project);
            file = path.toAbsolutePath();
            editor.message("Opened " + file.getFileName(), false);
        } catch (IOException | IllegalArgumentException e) {
            editor.message("Could not open project · " + errorText(e), true);
        }
    }

    void importPac(Path selected) {
        if (editor.library() == null) {
            editor.message("Connect the game folder containing the character mod first.", true);
            return;
        }
        if (selected == null) {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Import Stages from 05ModBfe.pac");
            chooser.setInitialDirectory(editor.library().game().toFile());
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("NeXAS PAC", "*.pac"));
            var choice = chooser.showOpenDialog(window);
            if (choice == null) return;
            selected = choice.toPath();
        }
        if (!mayDiscard()) return;
        var source = selected;
        var game = editor.library();
        var before = editor.project();
        editor.submit("Reading stages and reinforcements…",
                () -> StageImporter.read(game, source, Path.of(System.getProperty("java.io.tmpdir"))), value -> {
                    if (!before.equals(editor.project()) && !mayDiscard()) return;
                    file = null;
                    editor.load(value.project());
                    editor.message("Recovered " + value.project().stages().size() + " stages from PAC. Save to create a JSON project.", false);
                });
    }

    void example() {
        if (!mayDiscard()) return;
        try {
            editor.load(StageProject.example());
            file = null;
            editor.append(true);
            editor.message("Sample restored. Use Save to create your own project.", false);
        } catch (IOException e) {
            editor.message(errorText(e), true);
        }
    }

    void create() {
        if (!mayDiscard()) return;
        file = null;
        editor.load(new StageProject("Untitled Project", List.of(StageEdit.empty(1))));
        editor.append(true);
        rename();
    }

    void rename() {
        var d = dialog("Rename Project", 390);
        var input = new TextField(editor.project().name());
        d.getDialogPane().setContent(input);
        d.getDialogPane().getButtonTypes().addAll(OK, CANCEL);
        d.setOnShown(e -> { input.requestFocus(); input.selectAll(); });
        if (d.showAndWait().orElse(null) == OK) editor.rename(input.getText().strip());
    }

    boolean save(boolean as) {
        Path output = file;
        if (as || output == null) {
            var chooser = projectChooser("Save Stage Project");
            String stem = editor.project().name().replaceAll("[^\\p{L}\\p{N}_. -]", "_");
            chooser.setInitialFileName(stem + ".json");
            var chosen = chooser.showSaveDialog(window);
            if (chosen == null) return false;
            output = chosen.toPath().toAbsolutePath();
        }
        try {
            editor.project().save(output);
            file = output;
            editor.markSaved();
            editor.message("Saved " + file, false);
            return true;
        } catch (Exception ex) {
            editor.message("Save failed · " + errorText(ex), true);
            return false;
        }
    }

    void connect() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Choose the game folder containing 05ModBfe.pac");
        if (editor.library() != null) chooser.setInitialDirectory(editor.library().game().toFile());
        var chosen = chooser.showDialog(window);
        if (chosen != null) editor.attach(chosen.toPath());
    }

    void numbering() {
        var dialog = this.<ButtonType>dialog("Stage numbering", 455);
        var mode = new ToggleGroup();
        var add = new RadioButton("Append after the original stages (101–256)");
        var replace = new RadioButton("Replace selected original slots (1–100)");
        add.setToggleGroup(mode);
        replace.setToggleGroup(mode);
        mode.selectToggle(editor.append() ? add : replace);
        dialog.getDialogPane().setContent(new VBox(12, add, replace,
                note("Save the project to remember this choice. The game folder stays unchanged.")));
        dialog.getDialogPane().getButtonTypes().addAll(OK, CANCEL);
        if (dialog.showAndWait().orElse(CANCEL) == OK) editor.append(add.isSelected());
    }

    void export() {
        if (editor.library() == null) {
            connect();
            return;
        }
        if (!editor.library().compatibility().exportable()) {
            compatibility();
            return;
        }
        var snapshot = editor.project();
        var dlg = this.<ButtonType>dialog("Export Stage Pack", 475);
        var modes = new ToggleGroup();
        var append = new RadioButton("Append after the 100 original stages");
        var replace = new RadioButton("Replace the original stages at the selected slots");
        append.setToggleGroup(modes);
        replace.setToggleGroup(modes);
        modes.selectToggle(editor.append() ? append : replace);
        var destination = new ButtonType("Choose Folder", ButtonBar.ButtonData.OK_DONE);
        dlg.getDialogPane().getButtonTypes().addAll(destination, CANCEL);
        var pane = new VBox(12, label(snapshot.name() + "     " + StageLabels.count(snapshot.stages().size(), "stage"), "scene-title"),
                append, note("Keep all original stages. Number your stages consecutively from 1. You can add up to " + HellStageCompiler.MAX_APPENDED_STAGES + " stages. Beyond stage 139, use the matching 127-unit game executable."),
                replace, note("Replace matching slots in the original campaign. Existing scores stay with their slots."),
                new Separator(), note("The new 05ModBfe.pac includes the character mod and all stages in this project. It replaces any previously exported custom stages. Your installation stays unchanged."));
        pane.setPrefWidth(429);
        dlg.getDialogPane().setContent(pane);
        if (dlg.showAndWait().orElse(CANCEL) != destination) return;
        boolean add = append.isSelected();
        var compiler = new HellStageCompiler();
        var issues = add ? compiler.validateAppended(snapshot.stages()) : compiler.validate(snapshot.stages());
        if (!issues.isEmpty()) {
            editor.message(String.join("   ", issues), true);
            return;
        }
        GameLibrary source = editor.library();
        editor.submit("Checking spawn positions…", () -> StageExporter.validateMapBounds(source, snapshot.stages()), warnings -> {
            if (!warnings.isEmpty()) {
                var check = this.<ButtonType>dialog("Review Spawn Positions", 560);
                var details = new TextArea(String.join("\n", warnings));
                details.setEditable(false);
                details.setWrapText(true);
                details.setPrefRowCount(6);
                check.getDialogPane().setContent(new VBox(12, note("Some starting tiles have nonzero flags. "
                        + "Test movement in the game or use Reset Formation Position under Stage."), details));
                var keep = new ButtonType("Keep Positions", ButtonBar.ButtonData.OK_DONE);
                check.getDialogPane().getButtonTypes().addAll(keep, CANCEL);
                if (check.showAndWait().orElse(CANCEL) != keep) return;
            }
            chooseOutput(source, snapshot, add);
        });
    }

    private void chooseOutput(GameLibrary source, StageProject snapshot, boolean add) {
        var chooser = new DirectoryChooser();
        chooser.setTitle("Choose where to create the stage pack folder");
        var chosen = chooser.showDialog(window);
        if (chosen == null) return;
        Path out = chosen.toPath().resolve("NeXAS-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
        editor.submit("Compiling stages and verifying the pack…", () -> StageExporter.export(source, snapshot, out, add), path -> {
            // Commit the choice only when the export succeeded and the user
            // has not switched to another project while the worker was busy.
            if (editor.project() == snapshot) editor.append(add);
            editor.message("Exported to " + path, false);
            var done = this.<ButtonType>dialog("Stage Pack Verified", 490);
            var location = new TextField(path.toString());
            location.setEditable(false);
            done.getDialogPane().setContent(new VBox(12, label("05ModBfe.pac", "scene-title"), location,
                    note("Close the game and back up your existing 05ModBfe.pac. Copy the file above into the game folder for the same character mod. Leave all other files in place.")));
            done.getDialogPane().getButtonTypes().add(OK);
            done.showAndWait();
        });
    }

    void compatibility() {
        var data = editor.library();
        if (data == null) {
            editor.message("Connect a game folder first.", true);
            return;
        }
        var state = data.compatibility();
        var dialog = this.<ButtonType>dialog("Game Compatibility", 525);
        var summary = new VBox(10, label(state.exportable() ? "Stage export available" : "Browse only", "scene-title"),
                note(data.game().toString()), new Separator());
        var details = new GridPane();
        details.setHgap(32);
        details.setVgap(9);
        details.addRow(0, label("Executable / PAC", "subtle"), new Label(state.capacity() + " / " + state.units() + " units"));
        details.addRow(1, label("Unit selection", "subtle"), new Label(state.players() + (state.paged() ? " slots · two pages" : " slots")));
        details.addRow(2, label("Stage limit", "subtle"), new Label(state.stageLimit() == 0 ? "Unknown" : Integer.toString(state.stageLimit())));
        details.addRow(3, label("BHE radar files", "subtle"), new Label(state.radars() + " / " + state.radarMaps() + " sets"));
        details.addRow(4, label("Early exit", "subtle"), new Label(state.quickExit() ? "Available" : "Unavailable"));
        details.addRow(5, label("Replay setting", "subtle"), new Label(state.replayOption() ? "Recorded · NX v1" : "Legacy"));
        details.addRow(6, label("Battle voice groups", "subtle"), new Label(Integer.toString(state.voiceGroups())));
        details.addRow(7, label("Added voice files", "subtle"), new Label(state.foundClips() + " / " + state.registeredClips()));
        summary.getChildren().add(details);
        for (String message : state.errors()) summary.getChildren().add(style(note(message), "error"));
        for (String message : state.warnings()) summary.getChildren().add(note(message));
        summary.getChildren().add(note("Reconnect after changing game files. Export checks the installation again."));
        var scroller = scroll(summary);
        scroller.setPrefViewportHeight(Math.min(470, 380 + 32 * (state.errors().size() + state.warnings().size())));
        dialog.getDialogPane().setContent(scroller);
        dialog.getDialogPane().getButtonTypes().add(OK);
        dialog.showAndWait();
    }

    void equipment() {
        var game = editor.library();
        if (game == null) {
            editor.message("Connect the game before choosing equipment.", true);
            return;
        }
        if (!game.compatibility().exportable()) {
            compatibility();
            return;
        }
        var picker = new FileChooser();
        picker.setTitle("Open a 127-unit Config.dat · Close the game first");
        picker.getExtensionFilters().add(new FileChooser.ExtensionFilter("DX settings", "*.dat"));
        var source = picker.showOpenDialog(window);
        if (source == null) return;
        record Input(EquipmentPresets config, java.util.Map<Integer, List<Integer>> rows) {}
        editor.submit("Checking presets and weapon slots…", () -> new Input(
                EquipmentPresets.read(source.toPath()), EquipmentPresets.recommendations(game)), input -> {
            var dialog = this.<ButtonType>dialog("Recommended Equipment", 530);
            var view = new PresetPicker(editor::unitName, input.config()::available);
            var create = new ButtonType("Save a Copy…", ButtonBar.ButtonData.OK_DONE);
            var pane = dialog.getDialogPane();
            pane.setContent(view);
            pane.getButtonTypes().addAll(create, CANCEL);
            pane.lookupButton(create).disableProperty().bind(view.emptyProperty());
            if (dialog.showAndWait().orElse(CANCEL) != create) return;
            var chooser = new DirectoryChooser();
            chooser.setTitle("Choose a parent folder for a new settings copy");
            var parent = chooser.showDialog(window);
            if (parent == null) return;
            int set = view.set();
            var folder = parent.toPath().resolve("NeXAS-SET%02d-".formatted(set)
                    + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
            input.rows().keySet().retainAll(view.selected());
            editor.submit("Verifying equipment copy…", () -> input.config().writeCopy(folder, set, input.rows()), file -> {
                editor.message("Saved a separate settings copy · " + file, false);
                var done = this.<ButtonType>dialog("Equipment Copy Verified", 485);
                var path = new TextField(file.toString());
                path.setEditable(false);
                done.getDialogPane().setContent(new VBox(12, path,
                        note("Close the game. Back up your current Config.dat before installing this copy. "
                                + "Load SET %02d in Equipment for each selected unit.".formatted(set))));
                done.getDialogPane().getButtonTypes().add(OK);
                done.showAndWait();
            });
        });
    }

    void chooseMap() {
        GameLibrary library = editor.library();
        if (library == null) {
            connect();
            return;
        }
        var dialog = this.<GameLibrary.Arena>dialog("Choose Map", 745);
        var input = new TextField();
        input.setPromptText("Search by map number, name or filename");
        var source = new ComboBox<String>();
        source.getItems().addAll("All maps", "BHE", "DiveX");
        source.getSelectionModel().select(StageMaps.isBhe(editor.stage().mapId()) ? 1 : 0);
        var choices = new TilePane(10, 10);
        choices.setPrefColumns(editor.sfw() ? 1 : 4);
        choices.setPadding(new Insets(4));
        Runnable filter = () -> {
            choices.getChildren().clear();
            String text = input.getText().strip().toLowerCase(Locale.ROOT);
            for (var map : library.maps()) {
                boolean bhe = StageMaps.isBhe(map.id());
                int selected = source.getSelectionModel().getSelectedIndex();
                if (selected == 1 && !bhe || selected == 2 && bhe) continue;
                if (!(map + " " + NameMode.JP.map(map.id()) + " " + map.key()).toLowerCase(Locale.ROOT).contains(text)) continue;
                String caption = "%03d   %s".formatted(map.id(), editor.names().map(map.id()));
                var tile = new Button(caption);
                if (editor.sfw()) {
                    tile.setText(caption + "    ·    " + (bhe ? "BHE" : "DiveX") + "    ·    " + map.key());
                    tile.setAlignment(Pos.CENTER_LEFT);
                    tile.setPrefWidth(655);
                } else {
                    var icon = new ImageView(editor.preview(map.id()));
                    icon.setPreserveRatio(true);
                    icon.setFitHeight(58);
                    icon.setFitWidth(125);
                    tile.setGraphic(icon);
                    tile.setContentDisplay(ContentDisplay.TOP);
                    tile.setAlignment(Pos.CENTER);
                    tile.setGraphicTextGap(9);
                    tile.setPrefSize(159, 108);
                    tile.setWrapText(true);
                    tile.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
                }
                tile.setTooltip(new Tooltip((bhe ? "BHE · " : "DiveX · ") + caption));
                if (editor.stage().mapId() == map.id()) style(tile, "active");
                tile.setOnAction(e -> { dialog.setResult(map); dialog.close(); });
                choices.getChildren().add(tile);
            }
        };
        input.textProperty().addListener((o, a, b) -> filter.run());
        source.setOnAction(e -> filter.run());
        filter.run();
        var scroll = scroll(choices);
        scroll.setPrefViewportHeight(463);
        dialog.getDialogPane().setContent(new VBox(12, row(8, stretch(input), source), scroll,
                note("Map changes keep offsets and favor clear tiles. Adjust the center under Stage.")));
        dialog.getDialogPane().getButtonTypes().add(CANCEL);
        dialog.setResultConverter(button -> null);
        dialog.showAndWait().ifPresent(map -> {
            if (map.id() == editor.stage().mapId()) return;
            editor.placeOnMap(map.id());
        });
    }

    void help() {
        var dlg = this.<ButtonType>dialog("Stage Studio Help", 505);
        dlg.getDialogPane().getButtonTypes().add(OK);
        var content = new VBox(11,
                note("F7 toggles the dark theme. F8 toggles SFW in linked windows. Start with --dark for a dark window or use an SFW launcher for text and code only."),
                label("01    Select a stage", "section-title"),
                note("Pick a stage on the left or create a new one. Use Stage to edit the title, difficulty, music and formation center. Game text must fit Windows-31J."),
                label("02    Place units", "section-title"),
                note(editor.sfw() ? "Select a table row and edit its offsets under Enemies. X and Y in the table are world coordinates. Select P to move the formation under Stage."
                        : "Drag an enemy to move it. Hold Shift to snap to 16-unit tiles. Drag P to move the formation. Double-click empty space to add an enemy. Scroll to zoom and drag empty space to pan."),
                label("03    Plan reinforcements", "section-title"),
                note("Select a wave at the bottom. Edit its trigger, delay and units on the right. Each stage supports up to 8 enemy types and 11 reinforcements. Players choose their own unit."),
                label("04    Scripts and names", "section-title"),
                note("Names switches stage, map and unit labels between EN and JP. Ctrl+E goes to the stage script. Use High-level for formations or Low-level for native calls. Check with F5. Ctrl+Enter applies the edit. Apply or Reset before leaving SFW. Save Source keeps comments."),
                label("05    Save and export", "section-title"),
                note("Ctrl+S saves your JSON project. Ctrl+Z undoes a change and Ctrl+Y redoes it. Export Pack builds a new 05ModBfe.pac using your connected game folder."));
        content.setPrefWidth(450);
        var help = scroll(content);
        help.setPrefViewportHeight(475);
        dlg.getDialogPane().setContent(help);
        dlg.showAndWait();
    }
}

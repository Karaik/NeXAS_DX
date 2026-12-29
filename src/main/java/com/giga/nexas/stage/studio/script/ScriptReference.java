package com.giga.nexas.stage.studio.script;

import com.giga.nexas.stage.ai.HellPilotAi;
import com.giga.nexas.stage.compiler.EncounterScript;
import com.giga.nexas.stage.model.StageMaps;
import com.giga.nexas.stage.studio.names.NameMode;

import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import static com.giga.nexas.stage.studio.controls.StudioControls.*;
import static com.giga.nexas.stage.studio.script.ScriptDraft.Language;

/** A text-only reference shared by the docked panel and the SFW reference window. */
final class ScriptReference extends VBox {
    private enum Page { GUIDE, UNITS, MAPS }
    private record Entry(String id, String alias, String name, String key) {
        String token(Language language) {
            return language == Language.HIGH && !alias.isEmpty() ? alias : id;
        }
    }

    private final Button guide = tab("Guide", Page.GUIDE);
    private final Button units = tab("Units", Page.UNITS);
    private final Button maps = tab("Maps", Page.MAPS);
    private final TextField search = new TextField();
    private final ListView<Entry> results = new ListView<>();
    private final Label instruction = note("");
    private final ScrollPane help = scroll(null);
    private final ScriptWorkspace editor;
    private final Consumer<String> insert;
    private final List<Entry> pilots = new ArrayList<>();
    private final List<Entry> mapsById = new ArrayList<>();
    private Language language;
    private Page page = Page.GUIDE;
    private VBox highGuide, lowGuide;

    ScriptReference(ScriptWorkspace editor, Consumer<String> insert) {
        super(12);
        this.editor = editor;
        this.insert = insert;
        setMinWidth(245);
        setPrefWidth(300);
        style(this, "script-reference");
        search.setId("reference-search");
        search.textProperty().addListener((o, a, b) -> filter());
        search.setOnAction(e -> choose());
        results.setId("reference-results");
        results.setAccessibleText("Insert a unit or map");
        results.setCellFactory(view -> new EntryCell());
        results.setPlaceholder(note("No matches"));
        results.setFixedCellSize(45);
        results.setMinHeight(0);
        VBox.setVgrow(results, Priority.ALWAYS);
        results.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER) {
                choose();
                e.consume();
            }
        });
        search.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.DOWN) {
                results.requestFocus();
                e.consume();
            }
        });
        getChildren().addAll(style(row(3, guide, units, maps), "tabs"), help, search, results, instruction);
        switchPage(Page.GUIDE);
    }

    private Button tab(String text, Page target) {
        return stretch(button(text, "Show " + text.toLowerCase(Locale.ROOT), () -> switchPage(target), "tab-choice"));
    }

    void language(Language value) {
        if (value == language) return;
        language = value;
        updateHelp();
    }

    private void switchPage(Page next) {
        page = next;
        for (var tab : List.of(guide, units, maps)) tab.getStyleClass().remove("active");
        style(switch (page) { case GUIDE -> guide; case UNITS -> units; case MAPS -> maps; }, "active");
        boolean lookup = page != Page.GUIDE;
        help.setManaged(!lookup);
        help.setVisible(!lookup);
        for (var node : List.of(search, results, instruction)) {
            node.setManaged(lookup);
            node.setVisible(lookup);
        }
        if (lookup) {
            buildIndex();
            search.setPromptText(page == Page.MAPS ? "Find a map or ID" : "Find a name, alias or ID");
            if (search.getText().isEmpty()) filter();
            else search.clear();
            search.requestFocus();
        }
        updateHelp();
    }

    private void updateHelp() {
        if (language == null) return;
        if (page == Page.GUIDE) {
            if (language == Language.HIGH && highGuide == null) highGuide = highHelp();
            if (language == Language.LOW && lowGuide == null) lowGuide = lowHelp();
            help.setContent(language == Language.HIGH ? highGuide : lowGuide);
            help.setVvalue(0);
        } else {
            String what = page == Page.UNITS && language == Language.HIGH ? "an alias" : "an ID";
            instruction.setText("Click a row or press Enter to insert " + what + " at the cursor.");
        }
    }

    private void buildIndex() {
        if (page == Page.UNITS && pilots.isEmpty()) {
            for (int id : HellPilotAi.allIds()) {
                String alias = EncounterScript.alias(id);
                String key = id + " " + alias + " " + NameMode.EN.unit(editor.library(), id)
                        + " " + NameMode.JP.unit(editor.library(), id);
                pilots.add(new Entry(Integer.toString(id), alias, editor.names().unit(editor.library(), id), key.toLowerCase(Locale.ROOT)));
            }
        }
        if (page == Page.MAPS && mapsById.isEmpty()) {
            for (var map : StageMaps.all()) {
                String key = map.id() + " " + map.english() + " " + map.japanese() + " " + map.resource();
                mapsById.add(new Entry(Integer.toString(map.id()), "", editor.names().map(map.id()), key.toLowerCase(Locale.ROOT)));
            }
        }
    }

    private void filter() {
        String text = search.getText().strip().toLowerCase(Locale.ROOT);
        var options = page == Page.UNITS ? pilots : mapsById;
        results.getItems().setAll(options.stream().filter(e -> e.key().contains(text)).toList());
        if (!results.getItems().isEmpty()) {
            results.getSelectionModel().selectFirst();
            results.scrollTo(0);
        }
    }

    private void choose() {
        var entry = results.getSelectionModel().getSelectedItem();
        if (entry != null) insert.accept(entry.token(language));
    }

    private final class EntryCell extends ListCell<Entry> {
        private final Label id = label("", "mono", "subtle");
        private final Label name = label("", "reference-name");
        private final Label alias = label("", "mono", "alias");
        private final VBox details = stretch(new VBox(0, name, alias));
        private final HBox line = row(9, id, details);

        EntryCell() {
            id.setMinWidth(27);
            details.setMinWidth(0);
            line.prefWidthProperty().bind(widthProperty().subtract(18));
            setOnMouseClicked(e -> {
                if (!isEmpty() && e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 1) {
                    insert.accept(getItem().token(language));
                }
            });
        }

        @Override protected void updateItem(Entry entry, boolean empty) {
            super.updateItem(entry, empty);
            if (entry == null || empty) {
                setGraphic(null);
                setAccessibleText(null);
                return;
            }
            id.setText(entry.id());
            name.setText(entry.name());
            alias.setText(entry.alias());
            alias.setManaged(!entry.alias().isEmpty());
            alias.setVisible(alias.isManaged());
            setGraphic(line);
            setAccessibleText(entry.id() + " " + entry.name() + " " + entry.alias());
        }
    }

    private static VBox highHelp() {
        return new VBox(10, label("Formations", "section-title"),
                note("The map center uses world coordinates. Place enemies relative to it. The player starts 400 units below the center."),
                syntax("let bulk = 640\nline tooru, genha\n  from (-60, 32) step (120, 0)\n  hp bulk energy 180"),
                note("Use line inside opening for a row of units. Both aliases and numeric IDs work here."),
                new Separator(), label("Wave triggers", "section-title"),
                syntax("when enemies <= 1 wait 90 {\n  unit 104 hp 400 energy 140\n}"),
                note("Delay is in frames. Use when clear after all enemies fall, or when timer for a timed wave. Omit coordinates for reinforcements."),
                note("The compiler handles player choice, AI and victory checks."));
    }

    private static VBox lowHelp() {
        return new VBox(10, label("Native calls", "section-title"),
                note("Entry 1002 uses world coordinates. Unit 0 is the selected player. Opening slots start at 1."),
                syntax("InitDeployMek(\n  slot, team, unit, control,\n  x, y, height, angle\n)"),
                note("Write each call on one line. Reserves use slots 100 and above. Give each a matching deployment call."),
                new Separator(), label("Queue rules", "section-title"),
                syntax("MidDeployPreparedMek(\n  remaining, frames, slot,\n  spawn, height, delayFlag\n)"),
                note("0 means clear. 99 means timer. Use 99 and zero frames to join the preceding wave."),
                note("The compiler handles camera, AI, resources and victory rules. Check the draft to flag unsupported calls."));
    }

    private static Label syntax(String text) {
        var sample = label(text, "mono", "script-example");
        sample.setMaxWidth(Double.MAX_VALUE);
        sample.setMinHeight(USE_PREF_SIZE);
        return sample;
    }
}

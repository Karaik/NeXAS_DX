package com.giga.nexas.stage.studio;

import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.project.StageProject;
import com.giga.nexas.stage.studio.names.NameMode;
import com.giga.nexas.stage.studio.names.StageLabels;

import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

import static com.giga.nexas.stage.studio.controls.StudioControls.*;

/** List indices after filtering are unrelated to either project order or game slots. */
final class StageNavigator {
    private record Entry(int index, String code, String name, String location, String briefing, String searchKey) {
        static Entry from(HellStage row, int index, boolean append, NameMode names) {
            String code = code(row, append);
            String key = StageLabels.title(row) + " " + row.title() + " " + NameMode.JP.map(row.mapId())
                    + " " + NameMode.EN.map(row.mapId()) + " " + code;
            return new Entry(index, code, names.title(row), names.map(row.mapId()),
                    names.briefing(row).replace("@n", "\n"), key.toLowerCase(Locale.ROOT));
        }

        static String code(HellStage row, boolean append) {
            int value = row.slot() + (append ? 100 : 0);
            return (value < 10 ? "00" : value < 100 ? "0" : "") + value;
        }
    }

    private final TextField search = new TextField();
    private final ListView<Entry> entries = new ListView<>();
    private final List<Entry> all = new ArrayList<>();
    private StageProject previous;
    private NameMode language;
    private int current;
    private boolean syncing;

    StageNavigator(IntConsumer navigate) {
        search.setId("stage-search");
        search.setPromptText("Find stage, map or number");
        search.textProperty().addListener((o, a, b) -> filter());
        search.setOnAction(e -> {
            if (!entries.getItems().isEmpty()) {
                entries.getSelectionModel().selectFirst();
                entries.requestFocus();
            }
        });
        search.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ESCAPE) search.clear();
        });

        entries.setId("stage-list");
        entries.setAccessibleText("Project stages");
        entries.setFixedCellSize(58);
        entries.setMinSize(0, 0);
        entries.setPlaceholder(note("No matching stages"));
        entries.setCellFactory(view -> new StageCell());
        VBox.setVgrow(entries, Priority.ALWAYS);
        entries.getSelectionModel().selectedItemProperty().addListener((o, old, selected) -> {
            if (!syncing && selected != null && !entries.isDisabled()) navigate.accept(selected.index());
        });
    }

    TextField search() { return search; }
    ListView<?> list() { return entries; }
    void clearSearch() { search.clear(); }
    void reveal() { if (entries.getSelectionModel().getSelectedIndex() >= 0) entries.scrollTo(entries.getSelectionModel().getSelectedIndex()); }

    void update(StageProject project, int index, NameMode names) {
        boolean reset = previous == null || project.append() != previous.append() || language != names
                || previous.stages().size() != project.stages().size();
        boolean moved = current != index;
        current = index;
        language = names;
        if (reset) all.clear();
        boolean changed = reset;
        if (project != previous || reset) {
            for (int i = 0; i < project.stages().size(); i++) {
                var stage = project.stages().get(i);
                if (!reset && sameCaption(stage, previous.stages().get(i))) continue;
                var entry = Entry.from(stage, i, project.append(), names);
                if (reset) all.add(entry);
                else all.set(i, entry);
                changed = true;
            }
        }
        previous = project;
        if (changed) filter();
        else if (moved) selectCurrent();
    }

    static boolean sameCaption(HellStage a, HellStage b) {
        return a == b || a.slot() == b.slot() && a.mapId() == b.mapId()
                && a.title().equals(b.title()) && a.description().equals(b.description());
    }

    static String code(HellStage row, boolean append) { return Entry.code(row, append); }

    private void filter() {
        String key = search.getText().strip().toLowerCase(Locale.ROOT);
        syncing = true;
        try {
            entries.getItems().setAll(key.isEmpty() ? all : all.stream().filter(e -> e.searchKey().contains(key)).toList());
            selectCurrent();
        } finally {
            syncing = false;
        }
    }

    private void selectCurrent() {
        var selection = entries.getSelectionModel();
        int index = current < all.size() ? entries.getItems().indexOf(all.get(current)) : -1;
        if (index < 0) selection.clearSelection();
        else if (selection.getSelectedIndex() != index) selection.clearAndSelect(index);
    }

    private static final class StageCell extends ListCell<Entry> {
        private final Label number = label("", "mono", "entry-id");
        private final Label title = label("", "entry-name");
        private final Label map = label("", "entry-map");
        private final VBox details = stretch(new VBox(2, title, map));
        private final HBox content = style(row(9, number, details), "level-entry");
        private final Tooltip hint = new Tooltip();

        StageCell() {
            number.setMinWidth(30);
            details.setMinWidth(0);
            // Account for 2 x 8 px cell insets so long JP names ellipsize without a horizontal scrollbar.
            content.prefWidthProperty().bind(widthProperty().subtract(16));
            content.setMinWidth(0);
        }

        @Override protected void updateItem(Entry item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setGraphic(null);
                setTooltip(null);
                setAccessibleText(null);
                return;
            }
            number.setText(item.code());
            title.setText(item.name());
            map.setText(item.location());
            hint.setText(item.briefing());
            setGraphic(content);
            setAccessibleText(item.code() + " " + item.name() + " " + item.location());
            setTooltip(hint);
        }
    }
}

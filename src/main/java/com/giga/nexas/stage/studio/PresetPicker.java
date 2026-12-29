package com.giga.nexas.stage.studio;

import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.IntFunction;

import static com.giga.nexas.stage.studio.controls.StudioControls.*;

final class PresetPicker extends VBox {
    private final ComboBox<String> number = new ComboBox<>();
    private final List<CheckBox> pilots = new ArrayList<>();
    private final ReadOnlyBooleanWrapper empty = new ReadOnlyBooleanWrapper();

    PresetPicker(IntFunction<String> name, BiPredicate<Integer, Integer> available) {
        super(13);
        number.setId("set-number");
        for (int i = 1; i <= 20; i++) number.getItems().add("SET %02d".formatted(i));
        var grid = new GridPane();
        grid.setHgap(20);
        grid.setVgap(10);
        var summary = label("", "muted");
        for (int i = 0; i < 10; i++) {
            int id = 103 + i;
            var pilot = new CheckBox(id + "   " + name.apply(id));
            pilot.setId("preset-" + id);
            pilot.setSelected(id != 103);
            pilot.selectedProperty().addListener((o, a, b) -> empty.set(selected().isEmpty()));
            pilots.add(pilot);
            grid.add(pilot, i / 5, i % 5);
        }
        number.getSelectionModel().selectedIndexProperty().addListener((o, a, b) -> update(available, summary));
        number.getSelectionModel().select(19);
        getChildren().addAll(row(10, label("Destination", "subtle"), number), grid, summary,
                note("Akao is optional. His set includes Rebound Fall and Initializer. Sou is excluded."),
                note("Only the chosen set in a new Config.dat will change. Current equipment, other sets, unlocks and history stay intact."));
    }

    private void update(BiPredicate<Integer, Integer> available, javafx.scene.control.Label summary) {
        int protectedCount = 0;
        for (int i = 0; i < pilots.size(); i++) {
            boolean locked = !available.test(103 + i, set());
            pilots.get(i).setDisable(locked);
            if (locked) protectedCount++;
        }
        summary.setText(protectedCount == 0 ? "All units have a factory preset here."
                : protectedCount + " unavailable · Custom or renamed sets are protected.");
        empty.set(selected().isEmpty());
    }

    int set() { return number.getSelectionModel().getSelectedIndex() + 1; }
    ReadOnlyBooleanProperty emptyProperty() { return empty.getReadOnlyProperty(); }
    List<Integer> selected() {
        var ids = new ArrayList<Integer>();
        for (int i = 0; i < pilots.size(); i++) {
            var box = pilots.get(i);
            if (!box.isDisabled() && box.isSelected()) ids.add(103 + i);
        }
        return List.copyOf(ids);
    }
}

package com.giga.nexas.stage.studio;

import javafx.beans.binding.Bindings;
import javafx.geometry.Pos;
import javafx.scene.AccessibleRole;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import static com.giga.nexas.stage.studio.controls.StudioControls.*;

/** Read world coordinates from the same model as the canvas. Wave positions belong to the game. */
final class DeploymentTable extends VBox {
    private final StudioView editor;
    private final VBox rows = new VBox();
    private final ScrollPane list = scroll(rows);

    DeploymentTable(StudioView editor) {
        this.editor = editor;
        setId("deployment-table");
        var header = style(line("ID", "Deployment", "X", "Y", "HP", "EN"), "table-heading");
        list.prefViewportHeightProperty().bind(Bindings.when(editor.heightProperty().lessThan(730)).then(78).otherwise(130));
        list.setMinHeight(50);
        getChildren().addAll(header, list);
    }

    void refresh() {
        var stage = editor.stage();
        var units = editor.members();
        boolean opening = editor.wave() == 0;
        int first = opening ? -1 : 0;
        int count = units.size() - first;
        if (rows.getChildren().size() > count) rows.getChildren().remove(count, rows.getChildren().size());
        for (int i = first; i < units.size(); i++) {
            int row = i - first;
            if (row == rows.getChildren().size()) rows.getChildren().add(newLine());
            var entry = (HBox) rows.getChildren().get(row);
            entry.setUserData(i);
            if (i == -1) fill(entry, "P", "Player", stage.centerX(), stage.centerY() + 400, "—", stage.playerEnergy());
            else {
                var unit = units.get(i);
                fill(entry, "%03d".formatted(unit.mekaId()), editor.unitName(unit.mekaId()),
                        opening ? stage.centerX() + unit.x() : "auto", opening ? stage.centerY() + unit.y() : "auto",
                        unit.health(), unit.energy());
            }
            if (i == editor.unit()) {
                if (!entry.getStyleClass().contains("selected")) style(entry, "selected");
            } else entry.getStyleClass().remove("selected");
        }
    }

    private HBox newLine() {
        var entry = line("", "", "", "", "", "");
        entry.setFocusTraversable(true);
        entry.setAccessibleRole(AccessibleRole.BUTTON);
        Runnable select = () -> {
            int index = (int) entry.getUserData();
            if (index < 0) editor.select(index);
            else editor.pickUnit(index);
        };
        entry.setOnMouseClicked(e -> select.run());
        entry.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER || e.getCode() == KeyCode.SPACE) {
                select.run();
                e.consume();
            }
        });
        return entry;
    }

    private static void fill(HBox entry, Object... fields) {
        for (int column = 0; column < fields.length; column++) {
            ((Label) entry.getChildren().get(column)).setText(fields[column].toString());
        }
        entry.setAccessibleText(fields[0] + " " + fields[1]);
    }

    private HBox line(String id, String name, Object x, Object y, Object hp, Object energy) {
        var caption = stretch(label(name, "unit-name"));
        caption.setMinWidth(48);
        return style(row(8, cell(id, 34), caption, cell(x, 57), cell(y, 57), cell(hp, 56), cell(energy, 40)),
                "deployment-row");
    }

    private Label cell(Object value, int width) {
        var cell = label(value.toString(), "mono");
        cell.setMinWidth(width);
        cell.setAlignment(Pos.CENTER_RIGHT);
        return cell;
    }
}

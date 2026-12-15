package com.giga.nexas.stage.studio;

import javafx.beans.binding.Bindings;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import static com.giga.nexas.stage.studio.StudioControls.*;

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
        rows.getChildren().clear();
        if (opening) {
            var player = line("P", "Player", stage.centerX(), stage.centerY() + 400, "—", stage.playerEnergy());
            player.setOnMouseClicked(e -> editor.select(-1));
            if (editor.unit() == -1) style(player, "selected");
            rows.getChildren().add(player);
        }
        for (int i = 0; i < units.size(); i++) {
            var unit = units.get(i);
            var entry = line("%03d".formatted(unit.mekaId()), editor.unitName(unit.mekaId()),
                    opening ? stage.centerX() + unit.x() : "auto", opening ? stage.centerY() + unit.y() : "auto",
                    unit.health(), unit.energy());
            if (i == editor.unit()) style(entry, "selected");
            int index = i;
            entry.setOnMouseClicked(e -> editor.pickUnit(index));
            rows.getChildren().add(entry);
        }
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

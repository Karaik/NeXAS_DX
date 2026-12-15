package com.giga.nexas.stage.studio;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** 统一布局尺寸和按钮反馈。原生焦点与键盘导航由 JavaFX 控件保留。 */
final class StudioControls {
    private StudioControls() {}

    static <T extends Node> T style(T node, String... classes) {
        node.getStyleClass().addAll(classes);
        return node;
    }

    static Button button(String text, String tooltip, Runnable action, String... classes) {
        var b = style(new Button(text), classes);
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.setTooltip(new Tooltip(tooltip));
        b.setOnAction(e -> action.run());
        return b;
    }

    static Label label(String text, String... classes) {
        return style(new Label(text), classes);
    }

    static Label note(String text) {
        var info = label(text, "muted", "note");
        info.setWrapText(true);
        info.setMinHeight(Region.USE_PREF_SIZE);
        return info;
    }

    static HBox row(double gap, Node... nodes) {
        HBox box = new HBox(gap, nodes);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    static <T extends Region> T stretch(T node) {
        HBox.setHgrow(node, Priority.ALWAYS);
        node.setMaxWidth(Double.MAX_VALUE);
        return node;
    }

    static Region spacer() { return stretch(new Region()); }

    static ScrollPane scroll(Node content) {
        var view = new ScrollPane(content);
        view.setFitToWidth(true);
        view.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        view.setMinWidth(0);
        VBox.setVgrow(view, Priority.ALWAYS);
        return view;
    }
}

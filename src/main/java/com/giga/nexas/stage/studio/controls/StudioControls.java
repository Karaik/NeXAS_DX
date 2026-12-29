package com.giga.nexas.stage.studio.controls;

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
public final class StudioControls {
    private StudioControls() {}

    public static String stylesheet() {
        return StudioControls.class.getResource("/stage/studio.css").toExternalForm();
    }

    public static <T extends Node> T style(T node, String... classes) {
        node.getStyleClass().addAll(classes);
        return node;
    }

    public static Button button(String text, String tooltip, Runnable action, String... classes) {
        var b = style(new Button(text), classes);
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.setTooltip(new Tooltip(tooltip));
        b.setOnAction(e -> action.run());
        return b;
    }

    public static Label label(String text, String... classes) {
        return style(new Label(text), classes);
    }

    // The shared codecs and the operating system may supply localized text.
    // Keep diagnostics readable in the English UI without translating user data.
    public static String errorText(Throwable failure) {
        if (failure instanceof java.nio.file.NoSuchFileException e) return "File not found · " + e.getFile();
        if (failure instanceof java.nio.file.AccessDeniedException e) return "Access denied · " + e.getFile();
        if (failure instanceof java.nio.file.FileAlreadyExistsException e) return "File already exists · " + e.getFile();
        String text = failure.getMessage();
        if (text == null || text.isBlank()) return "Operation failed · " + failure.getClass().getSimpleName();
        if (text.codePoints().anyMatch(c -> c >= 0x3000 && c <= 0x9fff)) {
            return "Check the selected files and game version. The operation failed (" +
                    failure.getClass().getSimpleName() + ").";
        }
        return text;
    }

    public static void explain(javafx.scene.control.Control target, String text) {
        if (target.getTooltip() == null) target.setTooltip(new Tooltip(text));
        else target.getTooltip().setText(text);
    }

    public static Label note(String text) {
        var info = label(text, "muted", "note");
        info.setWrapText(true);
        info.setMinHeight(Region.USE_PREF_SIZE);
        return info;
    }

    public static HBox row(double gap, Node... nodes) {
        HBox box = new HBox(gap, nodes);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    public static <T extends Region> T stretch(T node) {
        HBox.setHgrow(node, Priority.ALWAYS);
        node.setMaxWidth(Double.MAX_VALUE);
        return node;
    }

    public static Region spacer() { return stretch(new Region()); }

    public static ScrollPane scroll(Node content) {
        var view = new ScrollPane(content);
        view.setFitToWidth(true);
        view.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        view.setMinWidth(0);
        VBox.setVgrow(view, Priority.ALWAYS);
        return view;
    }
}

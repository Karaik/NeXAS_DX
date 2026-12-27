package com.giga.nexas.controller.support;

import com.giga.nexas.UiTheme;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.stage.Window;

import java.awt.image.BufferedImage;

/** Shared presentation for the embedded Hell tools and their detached dialogs. */
public final class HellEditorUi {
    public static final String READY = "hell-ready";
    public static final String WARNING = "hell-warning";
    public static final String ERROR = "hell-error";

    private HellEditorUi() {}

    public static void attach(Dialog<?> dialog, Window owner) {
        if (owner != null && owner.getScene() != null) dialog.initOwner(owner);
        if (dialog instanceof Alert alert) alert.setGraphic(null);
        var pane = dialog.getDialogPane();
        pane.getStylesheets().addAll(
                HellEditorUi.class.getResource("/stage/base.css").toExternalForm(),
                HellEditorUi.class.getResource("/stage/converter.css").toExternalForm());
        pane.getStyleClass().add("converter");
        UiTheme.forOwner(owner).follow(pane);
        // Keep standard button identities for keyboard accelerators and dialog result conversion.
        if (pane.lookupButton(ButtonType.CANCEL) instanceof Button cancel) cancel.setText("Cancel");
        if (pane.lookupButton(ButtonType.OK) instanceof Button ok) ok.setText("OK");
    }

    public static void status(Label label, String message, String style) {
        label.getStyleClass().removeAll(READY, WARNING, ERROR);
        label.getStyleClass().add(style);
        label.setText(message);
    }

    /** Bulk transfer avoids a JavaFX pixel write per point in every preview. */
    public static Image preview(BufferedImage source) {
        int width = source.getWidth();
        int height = source.getHeight();
        var result = new WritableImage(width, height);
        int[] pixels = source.getRGB(0, 0, width, height, null, 0, width);
        result.getPixelWriter().setPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
        return result;
    }
}

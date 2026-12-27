package com.giga.nexas.controller;

import com.giga.nexas.UiTheme;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.stage.Window;

/** Keep the same three choices for switching either view, reloading and closing. */
class BinEditorDialogs {
    enum Decision { COMPILE, DISCARD, CANCEL }

    Decision confirm(Window owner, String name, String action) {
        ButtonType compile = new ButtonType("Compile Back", ButtonBar.ButtonData.OK_DONE);
        ButtonType discard = new ButtonType("Discard", ButtonBar.ButtonData.NO);
        ButtonType cancel = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert alert = dialog(owner, Alert.AlertType.CONFIRMATION);
        alert.setTitle("Unsaved script");
        alert.setHeaderText("Compile changes to " + name + "?");
        alert.setContentText("You have unsaved edits. Discarding them will " + action + " without saving.");
        alert.getButtonTypes().setAll(compile, discard, cancel);
        ButtonType chosen = alert.showAndWait().orElse(cancel);
        if (chosen == compile) return Decision.COMPILE;
        return chosen == discard ? Decision.DISCARD : Decision.CANCEL;
    }

    void error(Window owner, String header, String message) {
        Alert alert = dialog(owner, Alert.AlertType.ERROR);
        alert.setTitle("BIN script editor");
        alert.setHeaderText(header);
        alert.setContentText(message);
        alert.getButtonTypes().setAll(new ButtonType("Close", ButtonBar.ButtonData.CANCEL_CLOSE));
        alert.showAndWait();
    }

    private Alert dialog(Window owner, Alert.AlertType type) {
        Alert alert = new Alert(type);
        alert.setGraphic(null);
        if (owner != null) alert.initOwner(owner);
        var pane = alert.getDialogPane();
        pane.getStylesheets().add(getClass().getResource("/stage/base.css").toExternalForm());
        pane.getStyleClass().add("studio-dialog");
        UiTheme.forOwner(owner).follow(pane);
        return alert;
    }
}

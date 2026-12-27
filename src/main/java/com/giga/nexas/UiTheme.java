package com.giga.nexas;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.WeakChangeListener;
import javafx.css.PseudoClass;
import javafx.scene.Parent;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

import java.util.List;

/** Session-scoped palette. Opening a project cannot change appearance or SFW mode. */
public final class UiTheme {
    private static final PseudoClass DARK = PseudoClass.getPseudoClass("dark");
    private final BooleanProperty dark = new SimpleBooleanProperty();

    UiTheme(List<String> arguments) {
        dark.set(arguments.contains("--dark") || arguments.contains("--dark=true"));
    }

    public boolean dark() { return dark.get(); }

    /** Resolve the owning window's session without sharing settings between unrelated apps. */
    public static UiTheme forOwner(javafx.stage.Window owner) {
        while (owner != null) {
            var scene = owner.getScene();
            if (scene != null && scene.getRoot().getProperties().get(UiTheme.class) instanceof UiTheme theme) return theme;
            if (owner instanceof javafx.stage.Stage stage) owner = stage.getOwner();
            else if (owner instanceof javafx.stage.PopupWindow popup) owner = popup.getOwnerWindow();
            else break;
        }
        return new UiTheme(List.of());
    }

    /** Dialogs can be discarded without leaving their roots attached to the session. */
    public void follow(Parent root) {
        if (root.getProperties().get(UiTheme.class) == this) return;
        root.getProperties().put(UiTheme.class, this);
        root.pseudoClassStateChanged(DARK, dark());
        ChangeListener<Boolean> listener = (property, old, selected) -> root.pseudoClassStateChanged(DARK, selected);
        root.getProperties().put(DARK, listener);
        dark.addListener(new WeakChangeListener<>(listener));
        root.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.F7 && !event.isAltDown() && !event.isShortcutDown()) {
                dark.set(!dark());
                event.consume();
            }
        });
    }

    public void install(Parent root, ToggleButton toggle) {
        follow(root);
        toggle.setTooltip(new Tooltip("Toggle dark theme (F7)"));
        toggle.setAccessibleText("Dark theme");
        toggle.selectedProperty().bindBidirectional(dark);
    }
}

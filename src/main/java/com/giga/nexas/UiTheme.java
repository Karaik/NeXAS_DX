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

    /** Dialogs can be discarded without leaving their roots attached to the session. */
    public void follow(Parent root) {
        root.pseudoClassStateChanged(DARK, dark());
        ChangeListener<Boolean> listener = (property, old, selected) -> root.pseudoClassStateChanged(DARK, selected);
        root.getProperties().put(UiTheme.class, listener);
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

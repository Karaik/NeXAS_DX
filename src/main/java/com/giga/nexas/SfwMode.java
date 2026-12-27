package com.giga.nexas;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.value.ChangeListener;
import javafx.scene.Parent;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;

import java.util.List;
import java.util.function.Consumer;

/** One session shared by the converter and its Studio window. Never stored in a project. */
public final class SfwMode {
    private final UiTheme theme;
    private final BooleanProperty active = new SimpleBooleanProperty();
    private final BooleanProperty editing = new SimpleBooleanProperty();

    public SfwMode(List<String> arguments) {
        theme = new UiTheme(arguments);
        active.set(Boolean.getBoolean("nexas.sfw") || arguments.contains("--sfw") || arguments.contains("--sfw=true"));
    }

    public UiTheme theme() { return theme; }

    public boolean active() { return active.get(); }

    // Only the inline editor can hold a draft. Leaving SFW would remove it from both windows.
    public void editing(boolean pending) { editing.set(pending); }

    /** Returns the listener cleanup for a child window that can be closed and reopened. */
    public Runnable install(Parent root, ToggleButton button, Consumer<Boolean> refresh) {
        button.setTooltip(new Tooltip("Text and code only (F8). Apply or reset a draft before leaving SFW."));
        button.selectedProperty().bindBidirectional(active);
        button.disableProperty().bind(editing);
        root.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.F8) {
                button.fire();
                event.consume();
            }
        });
        ChangeListener<Boolean> listener = (o, before, now) -> refresh.accept(now);
        active.addListener(listener);
        refresh.accept(active());
        return () -> {
            active.removeListener(listener);
            button.selectedProperty().unbindBidirectional(active);
            button.disableProperty().unbind();
        };
    }

    /** Decode one small logo on first visual use. SFW startup never touches the image decoder. */
    private static final class Logo {
        static final Image ICON = new Image(SfwMode.class.getResource("/images/head.png").toExternalForm());
    }

    public Image logo() { return active() ? null : Logo.ICON; }

    public void updateIcon(Stage window) {
        if (active()) window.getIcons().clear();
        else window.getIcons().setAll(logo());
    }
}

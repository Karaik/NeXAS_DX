package com.giga.nexas.controller;

import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TextArea;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class LogContextMenuController {
    private static final int LOG_LIMIT = 512 * 1024;
    private final MainViewController view;

    public void setup() {
        var log = view.getLogArea();
        var copy = new MenuItem("Copy");
        copy.disableProperty().bind(log.lengthProperty().isEqualTo(0));
        copy.setOnAction(event -> {
            String text = log.getSelectedText();
            if (text.isEmpty()) text = log.getText();
            if (!text.isEmpty()) copyText(text);
        });

        var clear = new MenuItem("Clear log");
        clear.disableProperty().bind(copy.disableProperty());
        clear.setOnAction(event -> log.clear());
        log.setContextMenu(new ContextMenu(copy, clear));
    }

    protected void copyText(String value) {
        var content = new ClipboardContent();
        content.putString(value);
        Clipboard.getSystemClipboard().setContent(content);
    }

    /** Keep repeated large imports from growing the live text area and its undo history forever. */
    static void append(TextArea log, String chunk) {
        if (log.getLength() + chunk.length() <= LOG_LIMIT) {
            log.appendText(chunk);
            return;
        }
        String text = log.getText() + chunk;
        int offset = text.indexOf('\n', text.length() - LOG_LIMIT / 2);
        if (offset < 0 || offset == text.length() - 1) offset = text.length() - LOG_LIMIT / 2;
        log.setText("Earlier entries omitted\n" + text.substring(offset + 1));
        log.positionCaret(log.getLength());
    }
}

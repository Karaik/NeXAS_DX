package com.giga.nexas.controller;

import java.util.Arrays;

import javafx.scene.control.TextArea;

/** One search and viewport per source representation. Never rescan on Next or Previous. */
final class BinEditorSearch {
    private static final int[] NONE = {};
    private int[] hits = NONE;
    private int size;
    private int active = -1;
    private String query = "";
    private int anchor;
    private int caret;
    private double left;
    private double top;

    String query() {
        return query;
    }

    boolean hasMatches() {
        return size > 0;
    }

    String status() {
        if (query.isEmpty()) return "";
        if (active >= 0) return (active + 1) + " / " + size;
        return size + (size == 1 ? " match" : " matches");
    }

    void index(String text, String value) {
        query = value == null ? "" : value;
        active = -1;
        size = 0;
        if (query.isEmpty()) {
            hits = NONE;
            return;
        }
        int width = query.length();
        for (int i = 0, end = text.length() - width; i <= end; ) {
            if (text.regionMatches(true, i, query, 0, width)) {
                if (size == hits.length) hits = Arrays.copyOf(hits, Math.max(16, 2 * size));
                hits[size++] = i;
                i += width;
            } else {
                i++;
            }
        }
        if (hits.length > 1024 && size < hits.length / 4) hits = Arrays.copyOf(hits, size);
    }

    void navigate(TextArea area, boolean forward) {
        if (size == 0) return;
        var selection = area.getSelection();
        if (active >= 0 && selection.getStart() == hits[active] && selection.getLength() == query.length()) {
            active = Math.floorMod(active + (forward ? 1 : -1), size);
        } else {
            // A user click or an edit starts a new search at the caret.
            int at = Arrays.binarySearch(hits, 0, size, area.getCaretPosition());
            int insertion = at >= 0 ? at : -at - 1;
            active = Math.floorMod(insertion - (forward ? 0 : 1), size);
        }
        area.requestFocus();
        area.selectRange(hits[active], hits[active] + query.length());
    }

    void remember(TextArea area) {
        anchor = area.getAnchor();
        caret = area.getCaretPosition();
        left = area.getScrollLeft();
        top = area.getScrollTop();
    }

    void restore(TextArea area) {
        // A no-op selectRange still walks the full JavaFX document to update selected text.
        if (area.getAnchor() != anchor || area.getCaretPosition() != caret) area.selectRange(anchor, caret);
        if (area.getScrollLeft() != left) area.setScrollLeft(left);
        if (area.getScrollTop() != top) area.setScrollTop(top);
    }

    void clearPosition() {
        active = -1;
        anchor = caret = 0;
        top = left = 0;
    }
}

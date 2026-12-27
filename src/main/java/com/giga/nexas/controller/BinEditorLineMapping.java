package com.giga.nexas.controller;

import java.util.Arrays;

/**
 * Match visible lines to their original IR anchors in linear space.
 * Identical instructions can carry different metadata, so ties must follow the historical
 * longest-common-subsequence walk: match equals immediately, otherwise skip a draft line first.
 */
final class BinEditorLineMapping {
    private static final int OUTSIDE = Integer.MAX_VALUE / 2;
    private final String[] draft;
    private final String[] original;
    private final int[] mapping;
    private final int[] distance;
    private final int[] crossing;

    private BinEditorLineMapping(String[] draft, String[] original) {
        this.draft = draft;
        this.original = original;
        mapping = new int[draft.length];
        Arrays.fill(mapping, -1);
        // Two rolling rows shared by every recursive slice, never a lines-by-lines matrix.
        distance = new int[original.length + 1];
        crossing = new int[original.length + 1];
    }

    static int[] match(String[] draft, String[] original) {
        var matcher = new BinEditorLineMapping(draft, original);
        matcher.trace(0, draft.length, 0, original.length);
        return matcher.mapping;
    }

    private void trace(int start, int end, int from, int to) {
        while (start < end && from < to && draft[start].equals(original[from])) {
            mapping[start++] = from++;
        }
        if (start == end || from == to) return;
        if (end - start == 1) {
            for (int j = from; j < to; j++) {
                if (draft[start].equals(original[j])) {
                    mapping[start] = j;
                    return;
                }
            }
            return;
        }

        int rows = end - start;
        int columns = to - from;
        int middle = start + rows / 2;
        int band = Math.max(4, Math.abs(rows - columns));
        while (true) {
            findCrossing(start, from, rows, columns, band);
            // A path of at most k insertions/deletions cannot leave a k-wide diagonal band.
            // Widen only for larger edits. Once the full grid is covered no bound is needed.
            if (distance[0] <= band || band >= Math.max(rows, columns)) break;
            band *= 2;
        }
        int cut = from + crossing[0];
        trace(start, middle, from, cut);
        trace(middle, end, cut, to);
    }

    /**
     * Propagate where the chosen shortest edit path first crosses the middle row.
     * Each cell reads the old row below and the freshly updated cell on the right.
     */
    private void findCrossing(int start, int from, int rows, int columns, int band) {
        int middle = rows / 2;
        for (int i = rows; i >= 0; i--) {
            int low = Math.max(0, i - band);
            int high = Math.min(columns, i + band);
            int diagonal = high < columns ? distance[high + 1] : OUTSIDE;
            int diagonalCut = high < columns ? crossing[high + 1] : columns;
            for (int j = high; j >= low; j--) {
                int below = distance[j];
                int belowCut = crossing[j];
                if (i == rows || j == columns) {
                    distance[j] = rows - i + columns - j;
                    crossing[j] = columns;
                } else if (draft[start + i].equals(original[from + j])) {
                    distance[j] = diagonal;
                    crossing[j] = diagonalCut;
                } else {
                    int skipDraft = j < i + 1 - band ? OUTSIDE : below;
                    int skipOriginal = j == high ? OUTSIDE : distance[j + 1];
                    distance[j] = 1 + Math.min(skipDraft, skipOriginal);
                    if (skipDraft > skipOriginal) crossing[j] = crossing[j + 1];
                }
                if (i == middle) crossing[j] = j;
                diagonal = below;
                diagonalCut = belowCut;
            }
        }
    }
}

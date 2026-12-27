package com.giga.nexas.controller;

import com.giga.nexas.dto.bsdx.bin.pseudo.recognizer.BsdxBinRecognizer;

import java.util.Arrays;

/** Bridges the editable source and the renderer's hidden per-line IR annotations. */
final class BinEditorSource {
    private BinEditorSource() { }

    static String visible(String lossless, String newline) {
        StringBuilder text = new StringBuilder();
        for (String line : lines(lossless)) text.append(withoutMetadata(line)).append(newline);
        return text.toString();
    }

    static String forCompile(String draft, String lossless) {
        if (lossless == null || lossless.isEmpty()) return draft == null ? "" : draft;
        var current = lines(draft);
        var original = lines(lossless);
        var visible = Arrays.stream(original).map(BinEditorSource::withoutMetadata).toArray(String[]::new);
        if (Arrays.equals(current, visible)) return lossless;

        var mapping = BinEditorLineMapping.match(current, visible);
        StringBuilder merged = new StringBuilder(lossless.length());
        int source = 0;
        for (int i = 0; i < current.length; ) {
            if (mapping[i] >= 0) {
                source = mapping[i];
                merged.append(original[source++]).append("\r\n");
                i++;
                continue;
            }

            // Pair replacements with the old source positions, stopping before the next
            // untouched line. Insertions have no old anchors. Deleted lines are skipped.
            int end = i + 1;
            while (end < current.length && mapping[end] < 0) end++;
            int limit = end < current.length ? mapping[end] : original.length;
            while (i < end) {
                String line = current[i++];
                merged.append(source < limit ? withMetadata(line, original[source++]) : line).append("\r\n");
            }
        }
        return merged.toString();
    }

    private static String withoutMetadata(String line) {
        int marker = BsdxBinRecognizer.pseudoMetadataStart(line);
        return marker < 0 ? line : line.substring(0, marker).stripTrailing();
    }

    private static String withMetadata(String draft, String original) {
        int marker = BsdxBinRecognizer.pseudoMetadataStart(original);
        if (marker < 0) return draft;
        String suffix = original.substring(marker);
        String content = draft.stripTrailing();
        return content.isEmpty() ? suffix : content + " " + suffix;
    }

    private static String[] lines(String text) {
        if (text == null || text.isEmpty()) return new String[0];
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        if (normalized.endsWith("\n")) normalized = normalized.substring(0, normalized.length() - 1);
        return normalized.split("\n", -1);
    }
}

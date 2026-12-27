package com.giga.nexas.controller;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

/** The old matcher is the oracle for small scripts with ambiguous duplicate lines. */
class BinPseudoEditorLineMappingTest {
    @Test
    void matchesOriginalTieBreakingForDuplicateInstructionsAndMixedEdits() {
        var random = new Random(145);
        for (int i = 0; i < 2500; i++) {
            var current = lines(random);
            var original = lines(random);
            assertArrayEquals(reference(current, original),
                    BinPseudoEditorController.mapPreservedLines(current, original),
                    () -> Arrays.toString(current) + " vs " + Arrays.toString(original));
        }
    }

    private static String[] lines(Random random) {
        return random.ints(random.nextInt(40), 0, 5).mapToObj(Integer::toString).toArray(String[]::new);
    }

    private static int[] reference(String[] current, String[] original) {
        int[][] lengths = new int[current.length + 1][original.length + 1];
        for (int i = current.length - 1; i >= 0; i--) {
            for (int j = original.length - 1; j >= 0; j--) {
                lengths[i][j] = current[i].equals(original[j]) ? lengths[i + 1][j + 1] + 1
                        : Math.max(lengths[i + 1][j], lengths[i][j + 1]);
            }
        }
        int[] mapping = new int[current.length];
        Arrays.fill(mapping, -1);
        int i = 0;
        int j = 0;
        while (i < current.length && j < original.length) {
            if (current[i].equals(original[j])) mapping[i++] = j++;
            else if (lengths[i + 1][j] >= lengths[i][j + 1]) i++;
            else j++;
        }
        return mapping;
    }

    @Test
    void largeScriptWithEditsNearBothEndsPreservesTheAnchorsBetweenThem() {
        // A full int LCS grid for this fixture alone would require more than 13 GiB.
        var original = IntStream.range(0, 60_000).mapToObj(i -> "marker " + i).toArray(String[]::new);
        var current = original.clone();
        current[2] = "marker 96000";
        current[59_997] = "marker 97000";
        System.arraycopy(original, 1000, current, 1001, 48_000);
        current[1000] = "marker 98000";
        var mapping = BinPseudoEditorController.mapPreservedLines(current, original);
        for (int i = 0; i < current.length; i++) {
            int expected = i == 2 || i == 1000 || i == 59_997 ? -1 : i > 1000 && i <= 49_000 ? i - 1 : i;
            assertEquals(expected, mapping[i]);
        }
    }
}

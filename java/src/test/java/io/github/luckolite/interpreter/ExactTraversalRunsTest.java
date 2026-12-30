// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class ExactTraversalRunsTest {
    private static ExactComponentMembers.Budget budget() {
        return new ExactComponentMembers.Budget(64_000_000, 128L * 1024 * 1024);
    }

    private boolean sealed(int rows, boolean overlap, boolean mutate,
            ExactComponentMembers.Budget membership) {
        int width = 9;
        byte[] labels = new byte[rows * width], raw = new byte[labels.length];
        Arrays.fill(labels, (byte) 5);
        var collector = new ExactComponentMembers.Collector(raw, labels, width, rows, budget(), membership);
        assertTrue(collector.bindInput(labels, raw, width, rows));
        var runs = collector.begin();
        // Adjacent spans, in reverse order within a row and separated in traversal.
        for (int y = 0; y < rows; y++) runs.add(y, 4, 8);
        for (int y = rows - 1; y >= 0; y--) {
            // Duplicating the middle row this way preserves area, bounds and both centroids.
            int row = overlap && (y == 3 || y == 7) ? 5 : y;
            runs.add(row, 0, 3);
        }
        collector.record(new Object(), new ExactComponentMembers.Stats(
                labels.length, 0, width - 1, 0, rows - 1, 4, (rows - 1) * .5f), (byte) 5, runs);
        if (mutate) labels[99] = 4;
        return collector.seal(budget());
    }

    @Test public void authenticatesLargeTraversalWithExistingBudget() {
        assertTrue(sealed(4096, false, false, budget()));
    }

    @Test public void rejectsNonAdjacentDuplicatesDespiteMatchingMoments() {
        for (int rows : new int[] {63, 64, 65, 4096})
            assertFalse(sealed(rows, true, false, budget()));
    }

    @Test public void sealStillDetectsChangedPlane() {
        assertFalse(sealed(4096, false, true, budget()));
    }

    @Test public void indexCannotExceedPrepaidWorkOrStorage() {
        assertFalse(sealed(64, false, false, new ExactComponentMembers.Budget(1024, 100000)));
        assertFalse(sealed(64, false, false, new ExactComponentMembers.Budget(100000, 13000)));
    }
}

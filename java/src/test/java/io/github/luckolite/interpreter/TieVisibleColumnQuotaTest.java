// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import org.junit.Test;

public class TieVisibleColumnQuotaTest {
    @Test
    public void countsRepeatedVotesAndExcludesStraightRulesAndNoteheads() {
        int width = 60;
        byte[] gray = new byte[width * 4], labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 255);
        Arrays.fill(gray, width, 2 * width, (byte) 0);
        gray[2 * width + 3] = gray[2 * width + 5] = 0;
        var rows = new DenseTieArcContinuity.StraightRows(gray, width, 1, 55, 180, 0, 3);
        int[] columns = new int[50];
        Arrays.fill(columns, 0, 10, 3);
        Arrays.fill(columns, 10, 27, 4);
        Arrays.fill(columns, 27, columns.length, 5);
        assertFalse(rows.canSupplyVisibleVotes(labels, columns, 0, 3, 4, null));
        columns[26] = 5;
        assertTrue(rows.canSupplyVisibleVotes(labels, columns, 0, 3, 4, null));
        Arrays.fill(columns, 0, 8, 1);
        Arrays.fill(columns, 10, columns.length, 5);
        assertFalse(rows.canSupplyVisibleVotes(labels, columns, 0, 3, 4, null));
        columns[7] = 3;
        assertTrue(rows.canSupplyVisibleVotes(labels, columns, 0, 3, 4, null));
        labels[2 * width + 3] = OmrMeasurePostProcessor.NOTEHEAD;
        assertFalse(rows.canSupplyVisibleVotes(labels, columns, 0, 3, 4, null));
    }

    @Test
    public void measuresStrokeThicknessPastTheVoteWindowAndIncludesTheLimit() {
        int width = 12, height = 12, x = 5;
        byte[] gray = new byte[width * height], labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 255);
        for (int y = 1; y <= 9; y++) gray[y * width + x] = 0;
        int[] columns = new int[50];
        Arrays.fill(columns, x);
        var rows = new DenseTieArcContinuity.StraightRows(gray, width, 0, 11, 180, 0, 11);
        assertFalse(rows.canSupplyVisibleVotes(labels, columns, 5, 5, 5, null));

        gray[7 * width + x] = (byte) 255;
        rows = new DenseTieArcContinuity.StraightRows(gray, width, 0, 11, 180, 0, 11);
        assertTrue(rows.canSupplyVisibleVotes(labels, columns, 5, 5, 5, null));
    }

    @Test
    public void strictArcRequiresContrastEvenOnRepeatedColumns() {
        int width = 60;
        byte[] gray = new byte[width * 5], labels = new byte[gray.length];
        Arrays.fill(gray, (byte) 189);
        gray[2 * width + 3] = (byte) 170;
        int[] columns = new int[50];
        Arrays.fill(columns, 3);
        var rows = new DenseTieArcContinuity.StraightRows(gray, width, 1, 55, 180, 0, 4);
        int[] offsets = {1, 2};
        assertTrue(rows.canSupplyVisibleVotes(labels, columns, 2, 2, 4, null));
        assertFalse(rows.canSupplyVisibleVotes(labels, columns, 2, 2, 4, offsets));
        gray[width + 3] = (byte) 190;
        assertTrue(rows.canSupplyVisibleVotes(labels, columns, 2, 2, 4, offsets));
    }
}

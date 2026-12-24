// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class RegionalStaffEdgeTest {
    private static final int W = 200, H = 160;
    private final byte[] ink = new byte[W * H];
    private final int[] strength = new int[H];
    private final int[] rows = {24, 40, 56, 72, 87};

    private void draw(int shift) {
        Arrays.fill(ink, (byte) 255);
        for (int i = 0; i < 5; i++) {
            int p = (24 + 16 * i - shift + 6) * W;
            Arrays.fill(ink, p + 25, p + 175, (byte) 8);
        }
        rows[4] = 88 - shift;
        strength[rows[4]] = 121;
        strength[88] = 120;
    }

    private int[] resolve() {
        var lines = new RawStaffLineDetector.StaffLines(rows, (rows[4] - rows[0]) / 4f);
        return RegionalStaffSeeds.alignLowerRule(lines, strength, ink, W, 6, 0f).rows();
    }

    @Test public void recoversAdjacentOrSeparatedPeaksWithoutChangingInputs() {
        for (int shift : new int[] {1, 2}) {
            draw(shift);
            if (shift == 2) strength[87] = 70;
            int[] before = rows.clone();
            assertEquals(88, resolve()[4]);
            assertArrayEquals(before, rows);
        }
    }

    @Test public void preservesStrongestPeakWhenItWinsClearly() {
        draw(1);
        strength[88] = 110;
        assertEquals(87, resolve()[4]);
        draw(2);
        strength[87] = 110;
        assertEquals(86, resolve()[4]);
    }

    @Test public void missingInteriorInkCannotExplainAChangedOffset() {
        draw(1);
        Arrays.fill(ink, 35 * W, 70 * W, (byte) 255);
        assertEquals(87, resolve()[4]);
    }

    @Test public void exactTieCanUseFiveEquallySpacedPrintedRows() {
        draw(1);
        for (int i = 1; i < 4; i++) rows[i]--;
        assertEquals(87, resolve()[4]);
        strength[88] = 121;
        assertEquals(88, resolve()[4]);
        // Even when resampling rounds back to the same rows on this short
        // strip, a sloping frame still needs agreement across three rules.
        var lines = new RawStaffLineDetector.StaffLines(rows, 15.75f);
        assertSame(lines, RegionalStaffSeeds.alignLowerRule(lines, strength, ink, W, 6, .004f));
    }

    @Test public void truncatedProjectionIsUnchanged() {
        draw(1);
        var lines = new RawStaffLineDetector.StaffLines(rows, 15.75f);
        assertSame(lines, RegionalStaffSeeds.alignLowerRule(lines, new int[88], ink, W, 6, 0));
    }
}

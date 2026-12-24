// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PageHeadConsensusTest {
    private static final int W = 416, H = 120;
    private final byte[] labels = new byte[W * H], ink = new byte[W * H];

    private void row(int examples, int missing) {
        Arrays.fill(ink, (byte) 246);
        for (int i = 0; i < examples + missing; i++) {
            int center = H / 2 * W + 28 + 36 * i;
            for (int y = -8; y <= 8; y++) {
                for (int x = -11; x <= 11; x++) {
                    if ((x + .5 * y) * (x + .5 * y) + 1.8 * y * y > 100) continue;
                    ink[center + y * W + x] = 18;
                    if (i < examples) labels[center + y * W + x] = OmrMeasurePostProcessor.NOTEHEAD;
                }
            }
        }
    }

    @Test public void repairsRepeatedIslandsWithoutMutatingOriginalOrBorrowingStaffInk() {
        row(7, 3);
        int center = H / 2 * W + 28 + 36 * 7;
        labels[center + 6] = OmrMeasurePostProcessor.STAFF;
        byte[] old = labels.clone(), gray = ink.clone();
        var fixed = PageHeadConsensus.recover(labels, ink, W, H, 16);
        for (int i = 0; i < 3; i++)
            assertEquals(OmrMeasurePostProcessor.NOTEHEAD, fixed[center + i * 36]);
        assertEquals(OmrMeasurePostProcessor.STAFF, fixed[center + 6]);
        assertArrayEquals(old, labels);
        assertArrayEquals(gray, ink);
        assertSame(fixed, PageHeadConsensus.recover(fixed, ink, W, H, 16));
    }

    @Test public void noRepairWithOnlyOneOrTwoOmissions() {
        row(7, 2);
        assertSame(labels, PageHeadConsensus.recover(labels, ink, W, H, 16));
    }

    @Test public void requireIndependentEvidenceAndValidRaster() {
        row(1, 8);
        assertSame(labels, PageHeadConsensus.recover(labels, ink, W, H, 16));
        assertSame(labels, PageHeadConsensus.recover(labels, null, W, H, 16));
        assertSame(labels, PageHeadConsensus.recover(labels, ink, W, H - 1, 16));
        assertSame(labels, PageHeadConsensus.recover(labels, ink, W, H, Float.NaN));
    }

    @Test public void printedBandAndBlankStaffDoNotCompleteHeads() {
        row(8, 0);
        Arrays.fill(ink, W * 80, W * 94, (byte) 15);
        assertSame(labels, PageHeadConsensus.recover(labels, ink, W, H, 16));
    }
}

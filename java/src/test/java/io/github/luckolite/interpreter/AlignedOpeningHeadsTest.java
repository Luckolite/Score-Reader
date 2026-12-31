// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class AlignedOpeningHeadsTest {
    private static final int W = 160, H = 260;
    private final byte[] labels = new byte[W * H];

    private static OmrMeasurePostProcessor.StaffRun staff(int y) {
        return new OmrMeasurePostProcessor.StaffRun(y, y + 40, 10, 10, W - 1, List.of(), 0);
    }

    private void patch(int x, int y, int width, int height, byte value) {
        for (int row = y; row < y + height; row++)
            java.util.Arrays.fill(labels, row * W + x, row * W + x + width, value);
    }

    private void header() {
        for (int y : new int[]{20, 110, 200}) patch(15, y, 13, 40, (byte) 3);
        patch(73, 2, 7, 13, (byte) 3);
        patch(72, 120, 9, 27, (byte) 3);
        patch(70, 30, 12, 9, (byte) 2);
    }

    private int recover() {
        return MeasureHeaderEvidence.alignedOpeningHeads(labels, W, H, 10, 90,
                List.of(staff(20), staff(110), staff(200)));
    }

    @Test public void unrelatedHeaderMarksCannotMaskTwoSeparateStaffAttacks() {
        header();
        patch(68, 212, 13, 9, (byte) 2);
        assertEquals(-1, MeasureHeaderEvidence.firstHeaderHead(labels, W, H, 10, 90, 0, H - 1, 10));
        assertEquals(68, recover());
    }

    @Test public void aDisplacedMiddleStaffDoesNotVetoTheOuterPair() {
        header();
        patch(72, 120, 9, 27, (byte) 0);
        patch(81, 120, 12, 9, (byte) 2);
        patch(68, 212, 13, 9, (byte) 2);
        assertEquals(68, recover());
    }

    @Test public void requireIndependentStaffColumnsAndClefs() {
        header();
        assertEquals(-1, recover());
        patch(57, 212, 12, 9, (byte) 2);
        assertEquals(-1, recover());
        patch(57, 212, 12, 9, (byte) 0);
        patch(68, 212, 13, 9, (byte) 2);
        patch(15, 200, 13, 40, (byte) 0);
        assertEquals(-1, recover());
    }
}

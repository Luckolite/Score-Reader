// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class AlignedUpperPartTest {
    private static final int W = 1200, H = 560;
    private static final List<Integer> TOP = List.of(18, 423, 821, 1181);
    private static final List<Integer> MIDDLE = List.of(20, 426, 819, 1180);
    private final byte[] gray = new byte[W * H];

    private void rule(int x, int depth) {
        for (int y = 324; y < 324 + depth; y++)
            for (int k = -1; k <= 1; k++) gray[y * W + x + k] = 0;
    }

    private boolean aligned(List<Integer> upper, List<Integer> lower) {
        return OmrMeasurePostProcessor.alignedUpperPart(upper, lower, gray, W, H, 324, 20);
    }

    @Test public void aDetachedUpperPartNeedsTwoLongIndependentConnectorsBelow() {
        Arrays.fill(gray, (byte) 255);
        assertFalse(aligned(TOP, MIDDLE));
        rule(425, 160);
        rule(820, 55);
        assertFalse(aligned(TOP, MIDDLE));
        rule(820, 160);
        assertTrue(aligned(TOP, MIDDLE));
        assertTrue(aligned(TOP, List.of(20, 94, 426, 819, 1180)));
    }

    @Test public void rejectDifferentBarPatternsAndShortFrames() {
        Arrays.fill(gray, (byte) 255);
        rule(425, 160);
        rule(820, 160);
        assertFalse(aligned(List.of(18, 412, 821, 1181), MIDDLE));
        assertFalse(aligned(TOP, List.of(20, 240, 426, 819, 1180)));
        assertFalse(aligned(List.of(18, 423, 1181), List.of(20, 426, 1180)));
        assertFalse(OmrMeasurePostProcessor.alignedUpperPart(TOP, MIDDLE, gray, W, H, 509, 20));
    }
    @Test public void bothClefsCanLeaveCutsWithoutWeakeningTheRemainingBarlines() {
        Arrays.fill(gray, (byte) 255);
        var top = List.of(18, 70, 423, 821, 1181);
        var middle = List.of(20, 101, 426, 819, 1180);
        rule(425, 160);
        assertFalse(aligned(top, middle));
        rule(820, 160);
        assertTrue(aligned(top, middle));
        assertFalse(aligned(List.of(18, 172, 423, 821, 1181), middle));
        assertFalse(aligned(List.of(18, 70, 404, 821, 1181), middle));
    }
}

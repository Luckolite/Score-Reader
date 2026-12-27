// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClippedLowerEndTest {
    private static final int W = 800, H = 260;
    private final byte[] ink = new byte[W * H];

    private void bar(int x, int from, int to) {
        for (int y = from; y <= to; y++) ink[y * W + x] = 10;
    }

    private boolean clipped(int top) {
        return OmrMeasurePostProcessor.clippedLowerEnd(ink, W, H, 690, 783, 26, top, 16);
    }

    @Test public void sharedClosingRuleRequiredAndVisibleShortBarVetoes() {
        Arrays.fill(ink, (byte) 245);
        assertFalse(clipped(209));
        bar(789, 26, 192);
        assertFalse(clipped(209));
        bar(789, 193, 259);
        assertTrue(clipped(209));
        assertFalse(clipped(170));
        assertFalse(clipped(239));
        bar(695, 209, 259);
        assertFalse(clipped(209));
    }
}

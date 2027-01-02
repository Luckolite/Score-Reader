// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class StackedFlecksTest {
    private static final int W = 100, H = 100;
    private final byte[] labels = new byte[W*H], ink = new byte[W*H], raw = new byte[W*H];

    public StackedFlecksTest() {
        Arrays.fill(ink, (byte)230);
        Arrays.fill(raw, (byte)145);
    }

    private void mark(int x, int y, int w, int h, byte label) {
        for (int j = y; j < y+h; j++)
            for (int i = x; i < x+w; i++) {
                labels[j*W+i] = label;
                ink[j*W+i] = raw[j*W+i] = 24;
            }
    }

    private boolean lower() {
        return FragmentedHeadRecovery.lowerSymbolHead(labels, ink, raw, W, H, 50, 30, 10);
    }

    private boolean tie() {
        return LedgerSpaceOwnership.incomingTieCell(labels, ink, raw, W, H, 50, 30, 10);
    }

    @Test public void darkPaperTieNeedsRuleShaftAndReceivingHead() {
        mark(40, 31, 11, 2, OmrMeasurePostProcessor.SYMBOL);
        mark(45, 36, 10, 8, OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(tie());
        mark(55, 20, 2, 20, OmrMeasurePostProcessor.STEM_OR_REST);
        assertFalse(tie());
        mark(40, 26, 11, 1, OmrMeasurePostProcessor.STAFF);
        assertTrue(tie());
        mark(47, 28, 7, 2, OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(tie());
    }

    @Test public void descendingDyadNeedsPreviousPairSharedStemAndInkOnBothPlanes() {
        mark(45, 26, 11, 9, OmrMeasurePostProcessor.NOTEHEAD);
        mark(46, 47, 9, 7, OmrMeasurePostProcessor.SYMBOL);
        mark(26, 26, 9, 8, OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(lower());
        mark(26, 41, 9, 8, OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(lower());
        mark(45, 30, 1, 35, OmrMeasurePostProcessor.STEM_OR_REST);
        assertTrue(lower());
        Arrays.fill(raw, 47*W, 54*W, (byte)220);
        assertFalse(lower());
    }

    @Test public void staggeredPairCanAnchorFragmentedLowerCore() {
        mark(45, 26, 11, 9, OmrMeasurePostProcessor.NOTEHEAD);
        mark(45, 46, 11, 9, OmrMeasurePostProcessor.SYMBOL);
        mark(44, 30, 2, 35, OmrMeasurePostProcessor.STEM_OR_REST);
        mark(50, 49, 3, 3, OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(lower());
        mark(50, 49, 3, 3, OmrMeasurePostProcessor.SYMBOL);
        mark(52, 48, 3, 3, OmrMeasurePostProcessor.NOTEHEAD);
        mark(32, 19, 2, 21, OmrMeasurePostProcessor.CLEF_OR_KEY);
        mark(38, 21, 2, 21, OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertFalse(lower());
        mark(22, 39, 2, 21, OmrMeasurePostProcessor.CLEF_OR_KEY);
        mark(28, 41, 2, 21, OmrMeasurePostProcessor.CLEF_OR_KEY);
        assertTrue(lower());
        Arrays.fill(raw, 40*W, 46*W, (byte) 220);
        assertFalse(lower());
    }
}

// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class StackedSymbolThirdTest {
    private static final int W = 100, H = 100;
    private final byte[] labels = new byte[W*H], ink = new byte[W*H], raw = new byte[W*H];

    public StackedSymbolThirdTest() {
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

    private boolean third() {
        return FragmentedHeadRecovery.stackedSymbolThird(labels,ink,raw,W,H,45,60,10);
    }

    @Test public void needsTwoBodiesAndSharedShaft() {
        mark(40,56,11,9,OmrMeasurePostProcessor.NOTEHEAD);
        mark(40,46,11,9,OmrMeasurePostProcessor.SYMBOL);
        assertFalse(third());
        mark(50,30,1,31,OmrMeasurePostProcessor.STEM_OR_REST);
        assertTrue(third());
        Arrays.fill(raw,46*W,54*W,(byte)255);
        assertFalse(third());
    }

    @Test public void railNeedsPrintedPrimaryAndSharedShaft() {
        mark(25,30,26,5,OmrMeasurePostProcessor.SYMBOL);
        mark(43,38,6,5,OmrMeasurePostProcessor.NOTEHEAD);
        assertFalse(rail());
        mark(49,30,2,28,OmrMeasurePostProcessor.STEM_OR_REST);
        assertTrue(rail());
        Arrays.fill(raw,30*W,35*W,(byte)230);
        assertFalse(rail());
    }

    private boolean rail() {
        return FragmentedHeadRecovery.backwardStackRail(labels,ink,raw,W,H,45,40,10);
    }
}

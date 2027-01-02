// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class CaptionFragmentTest {
    private static final int W = 100, H = 100;
    private final byte[] labels = new byte[W*H], ink = new byte[W*H], raw = new byte[W*H];

    public CaptionFragmentTest() {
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

    private boolean fragment() {
        return FragmentedHeadRecovery.captionFragment(labels, ink, raw, W, H, 30, 30, 10);
    }

    @Test public void letterNeedsCaptionInkAndClearRowsOnBothRasters() {
        mark(27, 27, 7, 6, OmrMeasurePostProcessor.NOTEHEAD);
        mark(27, 33, 7, 2, OmrMeasurePostProcessor.SYMBOL);
        assertFalse(fragment());
        mark(46, 27, 7, 7, OmrMeasurePostProcessor.SYMBOL);
        mark(65, 26, 8, 8, OmrMeasurePostProcessor.SYMBOL);
        assertTrue(fragment());
        for (int y = 30; y < 60; y++) raw[y*W+27] = 20;
        assertFalse(fragment());
        Arrays.fill(raw, (byte)145);
        assertTrue(fragment());
        mark(21, 30, 19, 1, OmrMeasurePostProcessor.STAFF);
        assertFalse(fragment());
    }
}

// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class LowerSpaceOctaveTest {
    private static final int W = 100, H = 100;
    private final byte[] labels = new byte[W*H], ink = new byte[W*H], raw = new byte[W*H];

    public LowerSpaceOctaveTest() {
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

    private boolean supported() {
        return OmrScoreInterpreter.lowerOctaveInk(ink, W, H, 40, 75, 46, 40);
    }

    @Test public void inclinedOctaveNeedsBothShortRulesAndAnAttachedShaft() {
        mark(36, 73, 10, 5, OmrMeasurePostProcessor.NOTEHEAD);
        mark(42, 38, 10, 5, OmrMeasurePostProcessor.NOTEHEAD);
        mark(30, 50, 32, 2, OmrMeasurePostProcessor.STAFF);
        mark(34, 69, 18, 2, OmrMeasurePostProcessor.STAFF);
        mark(36, 59, 18, 2, OmrMeasurePostProcessor.STAFF);
        assertFalse(supported());
        for (int j = 40; j < 75; j++)
            mark(45+Math.round((75-j)*6/35f), j, 2, 1, OmrMeasurePostProcessor.STEM_OR_REST);
        assertTrue(supported());
        Arrays.fill(ink, 59*W, 61*W, (byte)230);
        assertFalse(supported());
    }
}

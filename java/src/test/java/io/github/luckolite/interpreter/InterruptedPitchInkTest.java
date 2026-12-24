// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class InterruptedPitchInkTest {
    private static final int W = 180, H = 140;
    private final byte[] g = new byte[W * H], labels = new byte[W * H];

    private void ink(int x, int y, int width, int height) {
        for (int j = y; j < y + height; j++) {
            Arrays.fill(g, j * W + x, j * W + x + width, (byte) 0);
            Arrays.fill(labels, j * W + x, j * W + x + width, OmrMeasurePostProcessor.CLEF_OR_KEY);
        }
    }

    @Test public void aShortLedgerNeedsTheNextStaffRuleAndNoSecondLedger() {
        Arrays.fill(g, (byte) 255);
        ink(75, 54, 31, 4);
        assertFalse(LedgerPitchInk.shortLedger(g, W, H, 90, 70, 20, 1));
        ink(20, 35, 140, 2);
        assertTrue(LedgerPitchInk.shortLedger(g, W, H, 90, 70, 20, 1));
        ink(74, 69, 33, 3);
        assertFalse(LedgerPitchInk.shortLedger(g, W, H, 90, 70, 20, 1));
    }

    @Test public void interruptedSharpRequiresTwoCrossbarsAndIndependentMask() {
        Arrays.fill(g, (byte) 255);
        ink(66, 46, 4, 49);
        ink(77, 46, 4, 49);
        for (int x = 63; x <= 83; x++) ink(x, 58 + Math.round((73 - x) * .32f), 1, 5);
        assertFalse(BowlAccidental.brokenSharp(labels, g, W, H, 100, 70, 20));
        for (int x = 63; x <= 83; x++) ink(x, 78 + Math.round((73 - x) * .32f), 1, 5);
        Arrays.fill(g, 69 * W, 72 * W, (byte) 255);
        assertTrue(BowlAccidental.brokenSharp(labels, g, W, H, 100, 70, 20));
        var rows = java.util.List.of(new PlayingTechniqueDetector.Staff(10,90,20,0,2),
                new PlayingTechniqueDetector.Staff(50,130,20,1,2));
        var end = new ScoreNoteEvent(0, 100f/W, 2, 0, 2, 70f/H, false, 0, 2, 2, 0).withStemDirection(1);
        var bars = java.util.List.of(new MeasureRegion(0,1,0,1));
        var single = new ScorePageInterpretation(bars, java.util.List.of(end));
        assertEquals(1,BowlAccidental.apply(single,labels,g,W,H,rows).notes().get(0).writtenAccidental());
        var crowded = new ScorePageInterpretation(bars, java.util.List.of(end.withStaffStep(4),end));
        assertEquals(2,BowlAccidental.apply(crowded,labels,g,W,H,rows).notes().get(0).writtenAccidental());
        Arrays.fill(labels, (byte) 0);
        assertFalse(BowlAccidental.brokenSharp(labels, g, W, H, 100, 70, 20));
    }
}

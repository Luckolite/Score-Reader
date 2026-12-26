// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public final class FlagSlotTest {
    @Test public void oneShaftAndLabelledReturnMustSurviveOnBothPlanes() {
        for (int sign : new int[]{-1, 1}) {
            byte[] ink = new byte[10000], labels = new byte[ink.length];
            Arrays.fill(ink, (byte) 255);
            for (int d = 9; d <= 22; d++) {
                int at = (50 - sign * d) * 100 + 50;
                ink[at] = ink[at + 8] = 60;
                labels[at] = OmrMeasurePostProcessor.STEM_OR_REST;
                labels[at + 8] = OmrMeasurePostProcessor.SYMBOL;
            }
            byte[] raw = ink.clone();
            assertTrue(PairedTremoloInk.flagSlot(labels, ink, raw, 100, 100, 51, 50, 10, sign));
            assertFalse(PairedTremoloInk.flagSlot(labels, ink, raw, 100, 100, 51, 50, 10, -sign));
            assertFalse(PairedTremoloInk.flagSlot(labels, ink, raw, 100, 100, 51, 2, 10, sign));
            assertFalse(PairedTremoloInk.flagSlot(new byte[10000], ink, raw, 100, 100, 51, 50, 10, sign));
            raw[(50 - sign * 19) * 100 + 50] = (byte) 255;
            assertFalse(PairedTremoloInk.flagSlot(labels, ink, raw, 100, 100, 51, 50, 10, sign));
            raw = ink.clone();
            for (int d = 10; d <= 19; d++) raw[(50 - sign * d) * 100 + 53] = 30;
            assertFalse(PairedTremoloInk.flagSlot(labels, ink, raw, 100, 100, 51, 50, 10, sign));
        }
    }

    @Test public void twoPaleFringesCountOnlyOnAnExistingThinReturn() {
        byte[] ink = new byte[120 * 120];
        Arrays.fill(ink, (byte) 255);
        var frame = new StaffGeometryReview.Pair(.4f, .8f, .1f, .1f, 60, 120, ink);
        var note = new ScoreNoteEvent(0, .5f, 3, 0, 2, .5f, false, 0, 2,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1);
        for (int y = 57; y <= 60; y++) ink[y * 120 + 74] = 40;
        ink[60 * 120 + 73] = ink[60 * 120 + 75] = (byte) 205;
        assertTrue(RecognitionReview.clearDotSpace(frame, .5, note));
        ink[60 * 120 + 75] = 40;
        assertFalse(RecognitionReview.clearDotSpace(frame, .5, note));
        ink[60 * 120 + 75] = (byte) 205;
        ink[59 * 120 + 74] = (byte) 255;
        assertFalse(RecognitionReview.clearDotSpace(frame, .5, note));
    }
}

// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class RegisteredOpenMeterTest {
    private static final int W = 320, H = 184, X = 90, GAP = 8;
    private static final List<PlayingTechniqueDetector.Staff> PAIR = List.of(
            new PlayingTechniqueDetector.Staff(30, 62, GAP, 0, 2),
            new PlayingTechniqueDetector.Staff(110, 142, GAP, 1, 2));
    private static final MeasureRegion BAR = new MeasureRegion(.25f, .95f, .06f, .9f);
    private static final ScoreNoteEvent HEAD = new ScoreNoteEvent(
            0, .25f, 4, 1, 2, 126f / H, false, 0, 2);

    private static byte[] page(boolean joined, boolean last) {
        byte[] ink = new byte[W * H];
        Arrays.fill(ink, (byte) 255);
        if (joined) for (int y = 30; y <= 142; y++) ink[y * W + 40] = 0;
        for (int base : new int[]{30, 62, 110, 142}) {
            if (base == 142 && !last) continue;
            for (int y = -6; y <= 12; y++) ink[(base+y)*W+X] = 0;
            for (int y = -14; y <= 3; y++) {
                int x = X - 11 - Math.round(.5f * y);
                ink[(base+y)*W+x] = ink[(base+y)*W+x+1] = 0;
            }
            for (int y = 1; y <= 3; y++)
                Arrays.fill(ink, (base+y)*W+X-11, (base+y)*W+X+4, (byte) 0);
        }
        return ink;
    }

    private static boolean accepts(byte[] a, byte[] b, ScoreNoteEvent attack) {
        return PairedOpeningFourInk.pairedOpenFours(a, b, W, H,
                List.of(BAR), List.of(attack), PAIR);
    }

    @Test public void silentUpperVoiceStillHasAnIndependentPrintedCopy() {
        var ink = page(true, true);
        assertTrue(accepts(ink, ink.clone(), HEAD));
        assertFalse(accepts(ink, page(false, true), HEAD));
        assertFalse(accepts(page(true, false), ink, HEAD));
        assertFalse(accepts(ink, ink.clone(), HEAD.withPositionInMeasure(.02f)));
    }

    @Test public void shiftedBarEdgeMustPreserveAbsoluteHeadAndPitch() throws Exception {
        var compare = DenseFlagClosure.class.getDeclaredMethod("sameOwner",
                ScoreNoteEvent.class, ScoreNoteEvent.class, MeasureRegion.class, MeasureRegion.class);
        compare.setAccessible(true);
        var shifted = new MeasureRegion(.27f, .95f, .06f, .9f);
        var aligned = HEAD.withPositionInMeasure((.425f - .27f) / .68f);
        assertTrue((boolean) compare.invoke(null, HEAD, aligned, BAR, shifted));
        assertFalse((boolean) compare.invoke(null, HEAD, aligned.withPositionInMeasure(.21f), BAR, shifted));
        assertFalse((boolean) compare.invoke(null, HEAD, aligned.withWrittenAccidental(1), BAR, shifted));
        var vertical = new ScoreNoteEvent(0, aligned.positionInMeasure(), 4, 1, 2,
                128f / H, false, 0, 2);
        assertFalse((boolean) compare.invoke(null, HEAD, vertical, BAR, shifted));
    }
}

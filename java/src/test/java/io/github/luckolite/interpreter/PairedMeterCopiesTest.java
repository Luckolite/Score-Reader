// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairedMeterCopiesTest {
    private static final int W = 520, H = 500;
    private final byte[] g = new byte[W * H];

    public PairedMeterCopiesTest() {
        Arrays.fill(g, (byte)255);
    }

    private void sign(int y) {
        for (int v = -31; v <= 31; v++) {
            int r = Math.abs(v) % 16;
            Arrays.fill(g, (y+v)*W+66, (y+v)*W+78+r, (byte)0);
        }
    }

    private ScorePageInterpretation page(int stem) {
        var p = new ScorePageInterpretation(List.of(new MeasureRegion(.1f,.9f,0,1)), List.of(
                new ScoreNoteEvent(0, .06f, 1, 0, 2, .248f, false, 0, 0, 2, 1).withStemDirection(stem),
                new ScoreNoteEvent(0, .06f, 1, 1, 2, .688f, false, 0, 0, 2, 1),
                new ScoreNoteEvent(0, .29f, 5, 0, 2, .192f, false, 0, 1).withStemDirection(-1),
                new ScoreNoteEvent(0, .29f, 4, 1, 2, .64f, false, 0, 1).withStemDirection(1)));
        return p.withMeterChanges(List.of(new ScoreMeterChange(0,3,4)));
    }

    private ScorePageInterpretation apply(ScorePageInterpretation page) {
        return PairedMeterCopies.apply(page, g, W, H, List.of(
                new PlayingTechniqueDetector.Staff(68,132,16,0,2),
                new PlayingTechniqueDetector.Staff(288,352,16,1,2)));
    }

    @Test public void rejectMatchedDigitsOnly() {
        sign(100);
        sign(320);
        var out = apply(page(0));
        assertEquals(2, out.notes().size());
        assertEquals(2, out.clockContextSource().noteCount());
        assertSame(out, apply(out));
    }

    @Test public void retainStemmedAttack() {
        sign(100);
        sign(320);
        var p = page(1);
        assertSame(p, apply(p));
    }

    @Test public void oneCopyDoesNotCount() {
        sign(100);
        var p = page(0);
        assertSame(p, apply(p));
    }

    @Test public void paperIsNotEvidence() {
        var p = page(0);
        assertSame(p, apply(p));
    }

    @Test public void requireShaftAndBothFilledCenters() {
        for (int y = 106; y <= 170; y++) g[y*W+149] = 0;
        for (int y = 122; y <= 134; y++) Arrays.fill(g, y*W+152, y*W+169, (byte)0);
        assertFalse(PairedMeterCopies.stack(g, W, H, 160, 112, 16));
        for (int y = 138; y <= 150; y++) Arrays.fill(g, y*W+152, y*W+169, (byte)0);
        assertTrue(PairedMeterCopies.stack(g, W, H, 160, 112, 16));
        for (int y = 106; y <= 170; y++) g[y*W+149] = (byte)255;
        assertFalse(PairedMeterCopies.stack(g, W, H, 160, 112, 16));
    }

    @Test public void singleHollowCounterRequiresTwoSignsAndImpossibleDuration() {
        var base = page(0).notes();
        var events = List.of(
                new ScoreNoteEvent(0, .06f, 1, 0, 2, .248f, false, 0, 0,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 4),
                base.get(2), base.get(3), base.get(3).withStemDirection(-1));
        var p = new ScorePageInterpretation(page(0).measures(), events)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 6, 8)));
        sign(100);
        assertSame(p, apply(p));
        sign(320);
        var full = p.withMeterChanges(List.of(new ScoreMeterChange(0, 12, 8)));
        assertSame(full, apply(full));
        var out = apply(p);
        assertEquals(events.subList(1, 4), out.notes());
        assertEquals(3, out.clockContextSource().noteCount());
    }
}

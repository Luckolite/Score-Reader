// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RestingRowGraceTest {
    private static final int W = 400, H = 500, X = 140, Y = 296, S = 16;
    private final byte[] g = new byte[W * H];

    public RestingRowGraceTest() {
        Arrays.fill(g, (byte) 255);
        for (int j = 0; j <= 43; j++) g[(Y-j)*W+X+5] = 0;
        flag(36);
    }

    private void flag(int height) {
        for (int j = 0; j <= 4; j++)
            for (int k = 0; k <= 7; k++) g[(Y-height+j)*W+X+5+k] = 0;
    }

    private ScorePageInterpretation input(int step, double rest) {
        var high = new ScoreNoteEvent(0, (float)X/W, -6, 1, 3, (float)Y/H, false, 0, 1)
                .withClef(30).withStemDirection(1).withFollowingRest(4);
        var low = new ScoreNoteEvent(0, (X+24f)/W, step, 2, 3, (Y+8f)/H, false, 0, 1)
                .withClef(24).withStemDirection(-1);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), List.of(high, low))
                .withRests(List.of(new ScoreRestEvent(0, .5f, .44f, .02f, 1, 3, rest)));
    }

    private ScorePageInterpretation apply(ScorePageInterpretation p) {
        return RestingRowGrace.apply(p, g, W, H, List.of(
                new PlayingTechniqueDetector.Staff(80, 144, S, 0, 3),
                new PlayingTechniqueDetector.Staff(184, 248, S, 1, 3),
                new PlayingTechniqueDetector.Staff(328, 392, S, 2, 3)));
    }

    @Test public void keepSingleFlag() {
        var p = input(11, 4);
        assertSame(p, apply(p));
    }

    @Test public void requireWholeRest() {
        flag(24);
        var p = input(11, 2);
        assertSame(p, apply(p));
    }

    @Test public void requireLedgerAnchor() {
        flag(24);
        var p = input(7, 4);
        assertSame(p, apply(p));
    }

    @Test public void attachToLowerVoice() {
        flag(24);
        var p = apply(input(11, 4));
        var n = p.notes().get(0);
        assertTrue(ScoreNoteTiming.grace(n));
        assertEquals(2, n.staffIndex());
        assertEquals(2, n.beamCount());
        assertEquals(12, n.staffStep());
        assertEquals(24, n.clefBottomDiatonic());
        assertEquals(0, n.followingRestBeats(), 0);
        assertEquals(1, p.rests().size());
        assertSame(p, apply(p));
    }
}

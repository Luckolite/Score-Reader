// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class LedgerSharpRestTest {
    private static ScoreNoteEvent head(int measure, int x, int step, int accidental, int rest) {
        return new ScoreNoteEvent(measure, x / 200f, step, 1, 2, .7f, false, 0, 1, accidental, 0, 1,
                rest, 0, 18, false, 0, false, 0, 0, 1, -1, ScoreNoteEvent.Kind.PITCHED,
                ScoreNoteEvent.VisualSize.FULL);
    }

    private static void check(float slope, boolean secondBar, boolean peer, boolean attached,
            boolean otherRest, boolean expect) {
        byte[] pixels = new byte[200 * 200];
        Arrays.fill(pixels, (byte) 255);
        for (int x = -10; x <= 10; x++) {
            int top = 140 - Math.round(slope * x);
            for (int dy = 7; dy <= 15; dy++) {
                pixels[(top - dy) * 200 + 100 + x] = 0;
                if (secondBar) pixels[(top + dy) * 200 + 100 + x] = 0;
            }
        }
        var prior = head(0, 40, -5, 2, attached ? 1 : 0);
        var next = head(0, 136, -4, 2, 0);
        var neighbor = head(1, 136, -4, peer ? 1 : 2, 0);
        var mark = new ScoreRestEvent(0, .5f, .7f, .28f, 1, 2, 1, ScoreRestEvent.Kind.LITERAL);
        var extra = new ScoreRestEvent(0, .4f, .6f, .12f, 1, 2, .5, ScoreRestEvent.Kind.LITERAL);
        var silence = new CenteredWholeMeasureRest.OwnedSilence(List.of(prior, next, neighbor),
                otherRest ? List.of(extra, mark) : List.of(mark));
        var bar = new MeasureRegion(0, 1, 0, 1);
        var result = CenteredWholeMeasureRest.ledgerSharp(silence, List.of(bar, bar),
                List.of(new PlayingTechniqueDetector.Staff(20, 100, 20, 1, 2)), pixels, 200, 200);
        if (!expect) {
            assertSame(silence, result);
            return;
        }
        assertTrue(result.rests().isEmpty());
        assertEquals(prior.withFollowingRest(0), result.notes().get(0));
        assertEquals(next.withWrittenAccidental(1), result.notes().get(1));
        assertSame(neighbor, result.notes().get(2));
    }

    @Test public void brokenShaftsLeaveBothRisingBars() {
        check(.4f, true, true, true, false, true);
    }
    @Test public void horizontalLedgerLinesAreNotSharpBars() {
        check(0, true, true, true, false, false);
    }
    @Test public void oneBarIsNotEnough() {
        check(.4f, false, true, true, false, false);
    }
    @Test public void noExplicitNeighbor() {
        check(.4f, true, false, true, false, false);
    }
    @Test public void independentRestSurvives() {
        check(.4f, true, true, false, false, false);
    }
    @Test public void competingRestSurvives() {
        check(.4f, true, true, true, true, false);
    }
}

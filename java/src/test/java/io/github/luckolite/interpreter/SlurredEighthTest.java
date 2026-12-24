// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SlurredEighthTest {
    private static boolean arc(boolean extension, int reach) {
        byte[] ink = new byte[160 * 160];
        Arrays.fill(ink, (byte) 255);
        for (int dx = -10; dx <= reach; dx++) {
            int center = 53 - Math.round(.15f * dx);
            for (int row = center - 2; row <= center + 2; row++)
                ink[row * 160 + 80 + dx] = 0;
        }
        for (int y = extension ? 31 : 53; y <= 110; y++) ink[y * 160 + 80] = 0;
        return PrintedRuleInkOwnership.matchesLedgerStack(ink, 160, 160, 80, 53, 60, 20, 0, 170);
    }

    @Test public void longOuterCurveEndsAtStemTip() {
        assertTrue(arc(false, 62));
        assertFalse(arc(true, 62));
        assertFalse(arc(false, 19));
    }

    private static ScorePageInterpretation phrase(int stem, float offset) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 6; i++) {
            float x = .1f + i * .16f;
            notes.add(new ScoreNoteEvent(0, x, i, 0, 2, .25f, false, 0, 1,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(-1));
            if (i != 2)
                notes.add(new ScoreNoteEvent(0, i == 1 ? x + offset : x, i, 1, 2, .75f,
                        false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                        .withStemDirection(i < 2 ? 1 : stem));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
    }

    @Test public void durationRequiresAlignedGridAndReversal() {
        assertEquals(1, ScoreNoteTiming.writtenDurationBeats(
                AlignedStaffDurations.apply(phrase(-1, 0)).notes().get(3)), 0);
        var straight = phrase(1, 0);
        var shifted = phrase(-1, .05f);
        assertSame(straight, AlignedStaffDurations.apply(straight));
        assertSame(shifted, AlignedStaffDurations.apply(shifted));
    }
}

// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedEnsembleGraceTest {
    private static ScorePageInterpretation passage(boolean grace, int shift, int size) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int m = 0; m < 2; m++) {
            if (grace) {
                var pickup = new ScoreNoteEvent(m, .05f, 7, 2, 3, .75f, false, 0, m == 0 ? 1 : 0,
                        ScoreNoteEvent.ACCIDENTAL_FROM_KEY, m == 0 ? 0 : 1);
                notes.add(m == 0 ? pickup.withArticulations(NoteOrnament.GRACE | NoteOrnament.GRACE_SLASH) : pickup);
            }
            for (int i = 0; i < 3; i++)
                notes.add(new ScoreNoteEvent(m, .25f + .28f * i, 6 - i + shift * m, 2, 3, .75f, false,
                        0, m == 1 && i == 1 && !grace ? 2 : 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                        .withStemDirection(-1));
        }
        var bars = List.of(new MeasureRegion(0, .5f, 0, 1), new MeasureRegion(.5f, 1, 0, 1));
        var score = new ScorePageInterpretation(bars, notes).withMeterChanges(List.of(new ScoreMeterChange(0, 3, 8)));
        byte[] labels = new byte[400 * 120];
        for (int x : new int[]{210, 250}) {
            int r = x == 210 ? size : 9;
            for (int y = 90 - r; y <= 90 + r; y++)
                Arrays.fill(labels, y * 400 + x - r, y * 400 + x + r + 1, OmrMeasurePostProcessor.NOTEHEAD);
        }
        return RepeatedGraceFigure.betweenBeams(score, labels, 400, 120);
    }

    @Test public void repeatedGraceStillNeedsIndependentSizeEvidence() {
        assertTrue(ScoreNoteTiming.grace(passage(true, 0, 5).notes().get(4)));
        assertFalse(ScoreNoteTiming.grace(passage(true, 0, 9).notes().get(4)));
        assertFalse(ScoreNoteTiming.grace(passage(true, 2, 5).notes().get(4)));
    }

    @Test public void loneShortValueRequiresMatchingContour() {
        assertEquals(1, passage(false, 0, 5).notes().get(4).beamCount());
        assertEquals(2, passage(false, 2, 5).notes().get(4).beamCount());
    }
}

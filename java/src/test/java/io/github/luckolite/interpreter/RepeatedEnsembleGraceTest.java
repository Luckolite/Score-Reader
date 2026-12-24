// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import static io.github.luckolite.interpreter.ScoreBeamSource.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class RepeatedEnsembleGraceTest {
    private static ScorePageInterpretation passage(boolean grace, int shift, int size) {
        return passage(grace, shift, size, null);
    }

    private static ScorePageInterpretation passage(boolean grace, int shift, int size, ScoreBeamSource source) {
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
        if (source != null) score = score.withBeamSource(source);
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

    private static ScoreBeamSource link(int mask, boolean hook, boolean skip) {
        var left = new Anchor(0, 3);
        var right = new Anchor(0, 4);
        var columns = List.of(new Column(List.of(left)), new Column(List.of(right)));
        var group = new Group("run", columns, List.of(mask),
                hook ? List.of(new Hook(1, 2, Direction.BACKWARD)) : List.of());
        var origins = new ArrayList<>(ScoreBeamSource.empty(6).noteOrigins());
        origins.set(skip ? 2 : 3, Optional.of(left));
        origins.set(4, Optional.of(right));
        return new ScoreBeamSource(List.of(group), List.of(), origins);
    }

    @Test public void retainPrimaryLinkButRespectHigherLevelsAndNonlocalOwners() {
        var source = link(1, false, false);
        var fixed = passage(false, 0, 5, source);
        assertEquals(1, fixed.notes().get(4).beamCount());
        assertEquals(source, fixed.beamSource());
        assertEquals(2, passage(false, 0, 5, link(3, false, false)).notes().get(4).beamCount());
        assertEquals(2, passage(false, 0, 5, link(1, true, false)).notes().get(4).beamCount());
        assertEquals(2, passage(false, 0, 5, link(1, false, true)).notes().get(4).beamCount());
    }
}

// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class NestedDivisionsTest {
    private static ScoreNoteEvent note(int staff, float x, int step, boolean tie, int duration) {
        return new ScoreNoteEvent(1, x, step, staff, 2, .25f + staff * .4f, tie, 0, duration == 0 ? 1 : 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, duration);
    }

    private static ScorePageInterpretation score(boolean tie, float chord, boolean adjacent) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var context = new ScoreNoteEvent(0, .75f, 4, 0, 2, .25f, false, 0, 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0);
        notes.add(adjacent ? context.withTupletRatio(3, 2) : context);
        notes.add(note(0, .14f, 3, false, 0));
        notes.add(note(0, .14f, 6, false, 0));
        notes.add(note(1, .14f, 5, false, 1));
        notes.add(note(0, chord, 4, false, 2));
        notes.add(note(0, chord, 7, false, 2));
        notes.add(note(1, .56f, 5, tie, 0));
        notes.add(note(1, .70f, 4, false, 0));
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, .5f, 0, 1),
                new MeasureRegion(.5f, 1, 0, 1)), notes).withMeterChanges(List.of(new ScoreMeterChange(1, 2, 4)));
    }

    @Test public void tiedBassAndOverfullChordsSupportNestedTriplets() {
        var s = PairedWrittenTriplets.apply(score(true, .42f, true), null);
        double[] durations = {0, 2./3, 2./3, 1, 4./3, 4./3, 1./3, 2./3};
        for (int i = 1; i < durations.length; i++)
            assertEquals(durations[i], ScoreNoteTiming.writtenDurationBeats(s.notes().get(i)), .00001);
        assertSame(s, PairedWrittenTriplets.apply(s, null));
    }

    @Test public void requirePitchContinuationSpacingAndContext() {
        for (var s : List.of(score(false, .42f, true), score(true, .56f, true), score(true, .42f, false)))
            assertSame(s, PairedWrittenTriplets.apply(s, null));
    }
}

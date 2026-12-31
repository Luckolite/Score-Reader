// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class RestUnderWholeTest {
    private static ScoreNoteEvent note(float x, int step, int direction, float value) {
        return new ScoreNoteEvent(0, x, step, 1, 2, .7f - step * .012f, false,
                value == 1.5f ? 1 : 0, value == .5f ? 1 : 0, 2,
                value == .5f ? 0 : value == 1.5f ? 1 : value).withStemDirection(direction);
    }

    @Test public void restOnHoldAdvancesOnlyMovingLine() {
        var hold = note(.08f, 7, 0, 4).withLeadingRest(.5f);
        var a = note(.23f, 2, -1, 1.5f);
        var b = note(.57f, 1, -1, 2);
        var notes = List.of(hold, a, b);
        assertEquals(0, ScoreNoteTiming.beatInMeasure(hold, notes, 4), 0);
        assertEquals(.5, ScoreNoteTiming.beatInMeasure(a, notes, 4), 0);
        assertEquals(2, ScoreNoteTiming.beatInMeasure(b, notes, 4), 0);
        assertEquals(1.5, ScoreNoteTiming.resolvedWrittenDurationBeats(a, notes, 4), 0);
    }

    @Test public void coincidentRestWitnessesCountOnce() {
        var hold = note(.05f, 0, 0, 4).withFollowingRest(.5f);
        var a = note(.16f, 6, 1, 1).withLeadingRest(.5f);
        var b = note(.34f, 8, 1, .5f);
        var c = note(.47f, 7, 1, 2);
        var notes = List.of(hold, a, b, c);
        assertEquals(1.5, ScoreNoteTiming.beatInMeasure(b, notes, 4), 0);
        for (var bad : List.of(c.withStemDirection(-1), c.withLeadingRest(.5f),
                note(.47f, 7, 1, 1), c.withPositionInMeasure(.8f)))
            assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.onsetBesideHold(b, List.of(hold, a, b, bad), 4)));
    }

    @Test public void lastQuarterKeepsFullDurationAfterEighthRun() {
        var held = note(.08f, 0, 0, 4).withLeadingRest(.5f);
        var end = note(.87f, 5, 1, 1);
        var notes = List.of(held, note(.2f, 3, 1, .5f), note(.35f, 7, 1, .5f), note(.48f, 3, 1, .5f),
                note(.61f, 8, 1, .5f), note(.74f, 3, 1, .5f), end);
        assertEquals(2.5, ScoreNoteTiming.beatInMeasure(notes.get(5), notes, 4), 0);
        assertEquals(1, ScoreNoteTiming.resolvedWrittenDurationBeats(end, notes, 4), 0);
    }
}

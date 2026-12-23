// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class SplitOffbeatChordsTest {
    private static ScoreNoteEvent note(int bar, float x, int hand, int step, int beams, int stem) {
        return new ScoreNoteEvent(bar, x, step, hand, 2, hand == 0 ? .3f : .7f, false, 0, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withStemDirection(stem);
    }

    private static ScorePageInterpretation score(int bars, boolean split, float last) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        var regions = new ArrayList<MeasureRegion>();
        for (int i = 0; i < bars; i++) {
            regions.add(new MeasureRegion(.3f * i, .3f * (i + 1), 0, 1));
            rests.add(new ScoreRestEvent(i, .1f, .3f, .04f, 0, 2, .5));
            notes.add(note(i, .1f, 1, 1, 1, 1));
            notes.add(note(i, .32f, 1, 5, 0, -1));
            notes.add(note(i, .76f, 1, 3, 1, 1));
            notes.add(note(i, .32f, 0, 7, i == 1 ? 1 : 0, 1));
            notes.add(note(i, .32f, 0, 4, i == 2 || !split ? 0 : 1, i == 2 ? 1 : -1));
            notes.add(note(i, last, 0, 1, 1, -1));
        }
        return new ScorePageInterpretation(regions, notes).withRests(rests)
                .withMeterChanges(List.of(new ScoreMeterChange(0, 2, 4)));
    }

    @Test public void preserveTheTopQuarterOnly() {
        var s = score(3, true, .54f);
        var result = GrandStaffPulseClock.resolve(s);
        assertEquals(1, result.get(s.notes().get(15)).duration(), 0);
        assertEquals(.5, result.get(s.notes().get(16)).duration(), 0);
        assertEquals(1, result.get(s.notes().get(17)).onset(), 0);
    }

    @Test public void requireRepeatedGridAndIndependentSplitEvidence() {
        for (var s : List.of(score(2, true, .54f), score(3, false, .54f), score(3, true, .69f)))
            assertFalse(GrandStaffPulseClock.resolve(s).containsKey(s.notes().get(4)));
    }
}

// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class TiedApproachTest {
    private static ScoreNoteEvent note(int bar, float x, int step, int stem, int beam, int duration, int dots) {
        return new ScoreNoteEvent(bar, x, step, 1, 2, .7f, false, dots, beam,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, duration).withStemDirection(stem);
    }

    private static ScorePageInterpretation score(int tiedStep, boolean sustain) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(note(0, .1f, 9, 1, 0, 2, 1));
        notes.add(note(0, .1f, 6, 1, 0, 2, sustain ? 1 : 0));
        notes.add(note(0, .35f, 0, -1, 2, 0, 0).withLeadingRest(.5f));
        notes.add(note(0, .49f, 2, -1, 0, 2, 0));
        notes.add(note(1, .08f, tiedStep, -1, 0, 2, 0).withIncomingTie(ScoreNoteEvent.ACCIDENTAL_FROM_KEY));
        var rest = new ScoreRestEvent(0, .1f, .8f, .04f, 1, 2, .5);
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, .5f, 0, 1),
                new MeasureRegion(.5f, 1, 0, 1)), notes).withRests(List.of(rest))
                .withMeterChanges(List.of(new ScoreMeterChange(0, 3, 4)));
    }

    @Test public void matchingTieFixesTheReleaseOfTheMovingVoice() {
        var s = score(2, true);
        var out = GrandStaffPulseClock.resolve(s);
        assertEquals(.75, out.get(s.notes().get(2)).onset(), 0);
        assertEquals(1, out.get(s.notes().get(3)).onset(), 0);
        assertEquals(2, out.get(s.notes().get(3)).duration(), 0);
    }

    @Test public void wrongTieOrShorterChordDoesNotShiftTheVoice() {
        for (var s : List.of(score(3, true), score(2, false)))
            assertFalse(GrandStaffPulseClock.resolve(s).containsKey(s.notes().get(2)));
    }
}

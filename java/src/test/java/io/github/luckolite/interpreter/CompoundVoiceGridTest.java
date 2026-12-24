// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class CompoundVoiceGridTest {
    private static ScoreNoteEvent note(int hand, int direction, float x, int step, int beams, int dots) {
        return new ScoreNoteEvent(0, x, step, hand, 2, .2f + hand * .45f, false, dots, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1 : 0).withStemDirection(direction);
    }

    private static ScorePageInterpretation score(int hand, int count, float shift, boolean missing) {
        var notes = new ArrayList<ScoreNoteEvent>();
        var rests = new ArrayList<ScoreRestEvent>();
        for (int i = 0; i < count; i++) {
            float x = (i + .5f) / count;
            if (i == 2) {
                if (!missing) rests.add(new ScoreRestEvent(0, x, .2f, .04f, 1 - hand, 2, .5));
            } else notes.add(note(1 - hand, 1, x, i, 1, 0));
        }
        float start = .5f / count;
        rests.add(new ScoreRestEvent(0, start, .3f, .04f, hand, 2, count == 6 ? .5 : 1.5));
        if (count == 6) {
            notes.add(note(hand, -1, start, 2, 1, 0).withFollowingRest(.5f));
            notes.add(note(hand, -1, 1.5f / count, 3, 0, 0));
            notes.add(note(hand, 1, 2.5f / count + shift, 6, 1, 0));
            notes.add(note(hand, -1, 3.5f / count, 4, 1, 0));
            notes.add(note(hand, -1, 4.5f / count, 5, 0, 0));
        } else {
            notes.add(note(hand, 1, start, 8, 1, 1));
            notes.add(note(hand, 1, 3.5f / count, 6, 1, 0));
            notes.add(note(hand, -1, 3.5f / count, 2, 1, 0));
        }
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, count, 8))).withRests(rests);
    }

    @Test public void simultaneousRestDoesNotDelayTheOtherVoice() {
        for (int hand = 0; hand < 2; hand++) {
            var s = score(hand, 6, 0, false);
            var out = GrandStaffPulseClock.resolve(s);
            assertEquals(.5, out.get(s.notes().get(6)).onset(), 0);
            assertEquals(1, out.get(s.notes().get(6)).duration(), 0);
            assertEquals(1, out.get(s.notes().get(7)).onset(), 0);
        }
    }

    @Test public void opposingRestAndNextAttackConfirmDottedQuarter() {
        var s = score(1, 9, 0, false);
        var out = GrandStaffPulseClock.resolve(s);
        assertEquals(1.5, out.get(s.notes().get(8)).duration(), 0);
    }

    @Test public void incompletePulseOrUnalignedAttackVetoesTransfer() {
        for (var s : List.of(score(0, 6, .06f, false), score(1, 6, 0, true)))
            assertFalse(GrandStaffPulseClock.resolve(s).containsKey(s.notes().get(6)));
    }
}

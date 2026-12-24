// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class CompactChordEndTest {
    private static ScoreNoteEvent note(int staff, int step, float x, int duration) {
        return new ScoreNoteEvent(0, x, step, staff, 2, .25f + .4f * staff,
                false, duration == 3 ? 1 : 0, 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                duration == 3 ? 2 : duration).withStemDirection(duration == 4 ? 0 : 1);
    }

    private static ScorePageInterpretation score(List<ScoreNoteEvent> notes, int beats) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes)
                .withMeterChanges(List.of(new ScoreMeterChange(0, beats, 4)));
    }

    private static List<ScoreNoteEvent> chords(float x, float shift, int duration) {
        var row = new ArrayList<ScoreNoteEvent>();
        for (int hand = 0; hand < 2; hand++) {
            for (int step : new int[]{1, 4, 6}) row.add(note(hand, step, x + hand * shift, duration));
        }
        return row;
    }

    @Test public void pairedQuarterChordsLeaveTrailingSilence() {
        var row = chords(.26f, .01f, 1);
        var out = GrandStaffPulseClock.resolve(score(row, 2));
        assertEquals(0, out.get(row.get(0)).onset(), 0);
        assertEquals(0, out.get(row.get(5)).onset(), 0);
    }

    @Test public void independentDottedChordConfirmsTheReleaseInEitherHand() {
        for (int hand : new int[]{0, 1}) {
            var row = List.of(note(hand, 3, .12f, 2), note(hand, 1, .53f, 1),
                    note(hand, 4, .53f, 1), note(1 - hand, 2, .13f, 3), note(1 - hand, 6, .13f, 4));
            var out = GrandStaffPulseClock.resolve(score(row, 4));
            assertEquals(2, out.get(row.get(1)).onset(), 0);
            assertEquals(3, out.get(row.get(4)).duration(), 0);
        }
    }

    @Test public void overlongStemlessDetectionDoesNotPushHalfNotesOutsideTheBar() {
        var row = chords(.5f, .01f, 2);
        row.add(note(0, 7, .44f, 4));
        var out = GrandStaffPulseClock.resolve(score(row, 2));
        assertEquals(0, out.get(row.get(2)).onset(), 0);
        assertFalse(out.containsKey(row.get(6)));
    }

    @Test public void displacedHandsAndLateAttacksAreNotDownbeats() {
        for (var row : List.of(chords(.17f, .11f, 1), chords(.57f, .01f, 1))) {
            var out = GrandStaffPulseClock.resolve(score(row, 2));
            assertFalse(out.containsKey(row.get(0)));
        }
    }
}

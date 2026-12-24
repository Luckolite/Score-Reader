// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class CrossStaffTupletRunTest {
    private static ScoreNoteEvent note(int hand, float x, int beams) {
        return new ScoreNoteEvent(0, x, 4, hand, 2, hand == 0 ? .3f : .7f, false,
                0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1);
    }

    private static ScoreClockContextSource.NumberRead number(int id, int value, float x) {
        float left = .1f + .8f * x;
        return new ScoreClockContextSource.NumberRead(id, -1, String.valueOf(value), value, 0,
                new ScoreClockContextSource.Box(left - .01f, .2f, left + .01f, .24f),
                ScoreClockContextSource.NumberRoute.OUTSIDE_HEADER, ScoreClockContextSource.Status.OBSERVATION);
    }

    private static ScorePageInterpretation page(List<ScoreNoteEvent> notes, List<ScoreRestEvent> rests,
            List<ScoreClockContextSource.NumberRead> digits) {
        var base = ScoreClockContextSource.unavailable(notes.size(), 1, rests.size());
        var source = new ScoreClockContextSource(base.origin(), notes.size(), 1, rests.size(),
                List.of(), digits, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), base.missing());
        return new ScorePageInterpretation(List.of(new MeasureRegion(.1f, .9f, .1f, .9f)), List.copyOf(notes))
                .withRests(rests).withMeterChanges(List.of(new ScoreMeterChange(0, 4, 4))).withClockContextSource(source);
    }

    @Test public void repeatedFivesNeedACompleteTailAndAConfirmedHandoff() {
        var digits = List.of(number(0, 5, .36f), number(1, 5, .76f));
        var rests = List.of(new ScoreRestEvent(0, .2f, .7f, .05f, 1, 2, .25));
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 1; i < 10; i++) notes.add(note(i < 4 ? 1 : 0, .2f + .08f * i, 2));
        assertTrue(GrandStaffPulseClock.resolve(page(notes, rests, digits)).isEmpty());
        for (int i : new int[]{2, 3}) notes.set(i, notes.get(i).withCrossStaffBeam());
        var placed = GrandStaffPulseClock.resolve(page(notes, rests, digits));
        assertEquals(notes.size(), placed.size());
        for (int i = 0; i < notes.size(); i++) {
            assertEquals(2 + (i + 1) / 5.0, placed.get(notes.get(i)).onset(), .00001);
            assertEquals(.2, placed.get(notes.get(i)).duration(), .00001);
        }
        assertTrue(GrandStaffPulseClock.resolve(page(notes, rests, digits.subList(0, 1))).isEmpty());
        notes.remove(6);
        assertTrue(GrandStaffPulseClock.resolve(page(notes, rests, digits)).isEmpty());
    }

    @Test public void sixteenthTripletsCloseAgainstTheTrailingEighths() {
        var digits = List.of(number(0, 3, .30f));
        var rests = List.of(new ScoreRestEvent(0, .25f, .3f, .05f, 0, 2, .25));
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 1; i < 6; i++) {
            var n = note(i < 3 ? 0 : 1, .25f + .05f * i, 2);
            notes.add(i == 2 || i == 3 ? n.withCrossStaffBeam() : n);
        }
        for (int i = 0; i < 4; i++) notes.add(note(1, .55f + .11f * i, 1));
        var placed = GrandStaffPulseClock.resolve(page(notes, rests, digits));
        assertEquals(9, placed.size());
        assertEquals(7.0 / 6, placed.get(notes.get(0)).onset(), .00001);
        assertEquals(1.0 / 6, placed.get(notes.get(4)).duration(), .00001);
        assertEquals(2, placed.get(notes.get(5)).onset(), .00001);
        assertTrue(GrandStaffPulseClock.resolve(page(notes, List.of(), digits)).isEmpty());
    }
}

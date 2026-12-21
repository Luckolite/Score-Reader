// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class PairedChordSequenceTest {
    private static void chord(List<ScoreNoteEvent> notes, int hand, double beat, double duration, int stem) {
        for (int step : new int[]{3, 5})
            notes.add(new ScoreNoteEvent(0, (float) (.08 + beat * .23), step, hand, 2, hand == 0 ? .3f : .7f,
                    false, 0, duration < 1 ? 1 : 0, ScoreNoteEvent.ACCIDENTAL_FROM_KEY,
                    duration < 1 ? 0 : (float) duration).withStemDirection(stem));
    }

    private static List<ScoreNoteEvent> replies(boolean opposed) {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int hand = 0; hand < 2; hand++) for (int part = 0; part < 4; part += 2) {
            int stem = hand == 0 ? -1 : 1;
            chord(notes, hand, part, 2, stem);
            chord(notes, hand, part + .5, .5, opposed ? -stem : stem);
            chord(notes, hand, part + 1, 1, -stem);
        }
        return notes;
    }

    @Test public void repliesStartAfterAnEighthAndCloseAtTheNextSustain() {
        var map = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        var notes = replies(true);
        PairedChordSequence.place(notes, map);
        assertEquals(notes.size(), map.size());
        for (var n : notes) {
            double beat = Math.round((n.positionInMeasure() - .08) / .23 * 2) / 2.0;
            assertEquals(beat, map.get(n).onset(), .00001);
            assertEquals(beat % 2 == 0 ? 2 : beat % 2 == 1 ? 1 : .5, map.get(n).duration(), .00001);
        }
        map.clear();
        PairedChordSequence.place(replies(false), map);
        assertTrue(map.isEmpty());
    }

    @Test public void oppositeVoicePinsThirdsAndHalvesInEitherHand() {
        for (int hand = 0; hand < 2; hand++) {
            var notes = new ArrayList<ScoreNoteEvent>();
            for (double beat : new double[]{0, .5, 1.5, 2, 3})
                chord(notes, hand, beat, beat == 0 || beat == 1.5 ? .5 : 1, 1);
            for (int beat = 0; beat < 4; beat++) {
                int count = beat == 0 ? 3 : beat == 1 ? 2 : 1;
                for (int j = 0; j < count; j++)
                    chord(notes, 1 - hand, beat + j / (double) count, 1.0 / count, -1);
            }
            var map = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            PairedChordSequence.place(notes, map);
            assertEquals(notes.size(), map.size());
            assertEquals(1.0 / 3, map.get(notes.get(12)).onset(), .00001);
            assertEquals(1.0 / 3, map.get(notes.get(12)).duration(), .00001);
            assertEquals(1.5, map.get(notes.get(18)).onset(), .00001);
            map.clear();
            notes.subList(0, 2).clear();
            PairedChordSequence.place(notes, map);
            assertTrue(map.isEmpty());
        }
    }

    @Test public void pairedQuarterMajoritiesNeedOneUnambiguousHand() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int hand = 0; hand < 2; hand++)
            for (int beat = 0; beat < 3; beat++) chord(notes, hand, beat * 1.4, 1, 1);
        for (int hand = 0; hand < 2; hand++) {
            notes.add(new ScoreNoteEvent(0, .08f, 7, hand, 2, .3f, false, 0, 1,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0).withStemDirection(1));
            var map = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            PairedChordSequence.place(notes, map, 3);
            if (hand == 0) {
                assertEquals(notes.size(), map.size());
                assertEquals(1, map.get(notes.get(2)).onset(), 0);
                assertEquals(1, map.get(notes.get(12)).duration(), 0);
            } else assertTrue(map.isEmpty());
        }
    }

    @Test public void lateEighthRequiresSpaceAndNoFollowingAttack() {
        var notes = new ArrayList<ScoreNoteEvent>();
        chord(notes, 0, 3, .5, 1);
        chord(notes, 0, 3.6, .5, 1);
        var last = notes.get(2);
        assertEquals(3.5, ScoreNoteTiming.terminalEighth(last, notes, 4, 3.75), 0);
        assertEquals(3.25, ScoreNoteTiming.terminalEighth(last, notes, 4, 3.25), 0);
        chord(notes, 0, 3.95, .5, 1);
        assertEquals(3.75, ScoreNoteTiming.terminalEighth(last, notes, 4, 3.75), 0);
    }
}

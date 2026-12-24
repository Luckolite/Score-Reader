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

    @Test public void lateEighthCannotReuseAStemlessNeighborsBeat() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (float x : new float[]{.02f, .26f, .556f, .58f, .636f, .716f, .8f, .92f, .98f})
            notes.add(new ScoreNoteEvent(0, x, 0, 0, 1, .3f, false, 0, 1,
                    ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0));
        assertEquals(3.5, ScoreNoteTiming.beatInMeasure(notes.get(7), notes, 4), 0);
        assertEquals(3.75, ScoreNoteTiming.beatInMeasure(notes.get(8), notes, 4), 0);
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

    private static List<ScoreNoteEvent> afterRest(int beats, boolean independent) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(new ScoreNoteEvent(0, .08f, -2, 1, 2, .74f, false, 0, 0,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 1).withStemDirection(-1));
        for (int i = 1; i < 2 * beats; i++) for (int hand = 0; hand < 2; hand++)
            for (int step : new int[]{3, 5, 7}) {
                float x = .08f + i * .94f / (2 * beats) + (step == 5 ? .018f : 0);
                boolean missingBeam = step == 7 && i == 2 * beats - 1;
                notes.add(new ScoreNoteEvent(0, x, step, hand, 2, hand == 0 ? .3f : .7f, false, 0,
                        missingBeam ? 0 : 1, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, missingBeam ? 1 : 0)
                        .withStemDirection(independent && step == 3 && i == 2 ? -1 : 1));
            }
        return notes;
    }

    @Test public void openingEighthAndRepeatedColumnsCloseBothHands() {
        for (int beats : new int[]{3, 4, 5}) {
            var map = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            var notes = afterRest(beats, false);
            var rest = new ScoreRestEvent(0, .08f, .3f, .07f, 0, 2, .5);
            RestClosedPulses.separatedChords(notes, List.of(rest), beats, map);
            assertFalse(map.containsKey(notes.get(0)));
            for (int i = 1; i < notes.size(); i++) {
                var p = map.get(notes.get(i));
                assertEquals(((i - 1) / 6 + 1) * .5, p.onset(), .00001);
                assertEquals(.5, p.duration(), .00001);
            }
            map.clear();
            RestClosedPulses.separatedChords(afterRest(beats, true), List.of(rest), beats, map);
            assertTrue(map.isEmpty());
            RestClosedPulses.separatedChords(notes, List.of(rest), beats + 1, map);
            assertTrue(map.isEmpty());
            notes.subList(1, 4).clear();
            RestClosedPulses.separatedChords(notes, List.of(rest), beats, map);
            assertTrue(map.isEmpty());
        }
    }
}

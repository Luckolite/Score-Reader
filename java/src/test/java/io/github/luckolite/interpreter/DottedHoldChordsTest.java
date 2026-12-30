// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class DottedHoldChordsTest {
    private static ScoreNoteEvent note(float x, int pitch, int stem, int beams, int dots) {
        return new ScoreNoteEvent(4, x, pitch, 1, 3, .5f - pitch * .004f, false, dots, beams,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, beams == 0 ? 1f : 0f).withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> pattern(int stem, boolean longChord) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(note(.09f, 7, stem, 0, 1));
        notes.add(note(.093f, 0, stem, 0, 1));
        for (int i = 0; i < 3; i++) {
            int beams = i < 2 ? 2 : longChord ? 0 : 1;
            notes.add(note(.31f + .16f * i, 2, -stem, beams, 0));
            notes.add(note(.313f + .16f * i, 4, -stem, beams, 0));
        }
        notes.add(note(.83f, 6, stem, 1, 0));
        return notes;
    }

    @Test public void clocksTheRestLedChordsWithoutCompressingTheHold() {
        for (int stem : new int[]{-1, 1}) {
            for (boolean longChord : new boolean[]{true, false}) {
                var notes = pattern(stem, longChord);
                double[] beats = {0, 0, .5, .5, .75, .75, 1, 1, 1.5};
                for (int i = 0; i < notes.size(); i++) {
                    var n = notes.get(i);
                    assertEquals(beats[i], ScoreNoteTiming.beatInMeasure(n, notes, 2), .0001);
                    assertEquals(ScoreNoteTiming.writtenDurationBeats(n),
                            ScoreNoteTiming.resolvedWrittenDurationBeats(n, notes, 2), .0001);
                }
            }
        }
    }

    @Test public void acceptsExplicitRestAndSubdividedMelodyRelease() {
        var notes = pattern(1, false);
        notes.set(8, note(.80f, 6, 1, 2, 0));
        notes.add(note(.91f, 5, 1, 2, 0));
        notes.set(6, notes.get(6).withFollowingRest(.5f));
        assertEquals(1.75, ScoreWrittenVoiceClocks.onsetBesideHold(notes.get(9), notes, 2), .0001);
        assertEquals(.75, ScoreWrittenVoiceClocks.onsetBesideHold(notes.get(4), notes, 2), .0001);
    }

    private static void refuse(List<ScoreNoteEvent> notes) {
        assertTrue(Double.isNaN(ScoreWrittenVoiceClocks.onsetBesideHold(notes.get(1), notes, 2)));
    }

    @Test public void refusesConflictingStemsTimingAndIncompleteVoices() {
        var notes = pattern(1, false);
        notes.set(3, notes.get(3).withStemDirection(1));
        refuse(notes);
        notes = pattern(1, true);
        notes.set(6, notes.get(6).withFollowingRest(.5f));
        refuse(notes);
        notes = pattern(1, false);
        notes.set(2, notes.get(2).withLeadingRest(.25f));
        refuse(notes);
        notes = pattern(1, false);
        notes.remove(3);
        refuse(notes);
        notes = pattern(1, false);
        notes.set(8, note(.54f, 7, 1, 1, 0));
        refuse(notes);
        notes = pattern(1, false);
        notes.set(8, note(.84f, 7, 1, 2, 0));
        refuse(notes);
    }
}

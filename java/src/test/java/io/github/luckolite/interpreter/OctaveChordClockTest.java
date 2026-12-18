// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class OctaveChordClockTest {
    private static ScoreNoteEvent note(float x, int step, int staff, int dots, int flags, int stem) {
        return new ScoreNoteEvent(0, x, step, staff, 2, .5f, false, dots, flags,
                ScoreNoteEvent.ACCIDENTAL_FROM_KEY, flags == 0 ? 1 : 0, 1, 0, 0,
                ScoreNoteEvent.CLEF_UNKNOWN, false, 0, false, 0, 0, 1, stem,
                ScoreNoteEvent.Kind.PITCHED, ScoreNoteEvent.VisualSize.FULL);
    }

    private static List<ScoreNoteEvent> notes() {
        return new ArrayList<>(List.of(note(.07f, 5, 0, 1, 0, -1),
                note(.07f, 9, 1, 1, 1, -1), note(.072f, 2, 1, 1, 0, -1),
                note(.40f, 6, 1, 0, 1, -1), note(.401f, -1, 1, 0, 0, -1),
                note(.51f, 8, 1, 0, 1, -1), note(.511f, 1, 1, 0, 0, 0),
                note(.62f, 4, 1, 0, 1, -1), note(.74f, 2, 1, 0, 1, 0)));
    }

    private static ScorePageInterpretation page(List<ScoreNoteEvent> notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes);
    }

    @Test public void sharedFlagsAndIndependentDottedAttackFillBar() {
        var notes = notes();
        var result = DottedPianoClock.clock(page(notes));
        assertEquals(8, result.size());
        double[] onset = {0, 0, 1.5, 1.5, 2, 2, 2.5, 3};
        for (int i = 0; i < onset.length; i++)
            assertEquals(new DottedPianoClock.Slot(onset[i], i < 2 ? 1.5 : i == 7 ? 1 : .5),
                    result.get(notes.get(i + 1)));
    }

    @Test public void rejectConflictsRestsAndMissingSupport() {
        var notes = notes();
        var previous = Map.of(notes.get(3), new DottedPianoClock.Slot(2, 1));
        assertSame(previous, OctaveChordClock.complete(page(notes), previous));
        assertNull(OctaveChordClock.complete(page(notes).withRests(
                List.of(new ScoreRestEvent(0, .55f, .5f, .1f, 1, 2, .5))), null));
        notes.remove(0);
        assertNull(OctaveChordClock.complete(page(notes), null));
    }

    @Test public void rejectDividedVoicesIrregularPulsesAndOtherIntervals() {
        var notes = notes();
        notes.set(4, note(.401f, -1, 1, 0, 0, 1));
        assertNull(OctaveChordClock.complete(page(notes), null));
        notes = notes();
        notes.set(7, note(.68f, 4, 1, 0, 1, -1));
        assertNull(OctaveChordClock.complete(page(notes), null));
        notes = notes();
        notes.set(1, note(.07f, 6, 1, 1, 1, -1));
        assertNull(OctaveChordClock.complete(page(notes), null));
    }
}

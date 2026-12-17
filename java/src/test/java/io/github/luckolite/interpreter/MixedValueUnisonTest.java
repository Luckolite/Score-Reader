// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class MixedValueUnisonTest {
    private static ScoreNoteEvent note(float x, int step, int stem, int beams, int beats) {
        return new ScoreNoteEvent(0, x, step, 0, 2, .4f - step * .01f,
                false, 0, beams, ScoreNoteEvent.ACCIDENTAL_FROM_KEY, 0)
                .withBeamAndStem(beams, stem, beats);
    }

    private static ArrayList<ScoreNoteEvent> music(int step, float x) {
        var notes = new ArrayList<ScoreNoteEvent>();
        notes.add(note(.06f, 6, 1, 0, 1));
        notes.add(note(.06f, 2, -1, 0, 2));
        notes.add(note(x, step, 1, 0, 2));
        notes.add(note(x, 0, 1, 0, 2));
        notes.add(note(.29f, 7, 1, 1, 0));
        notes.add(note(.29f, -1, -1, 0, 2));
        notes.add(note(.4f, 4, 1, 1, 0));
        for (int i = 0; i < 8; i++) notes.add(note(.51f + i * .06f, i % 2, -1, 2, 0));
        return notes;
    }

    private static ScorePageInterpretation page(List<ScoreNoteEvent> notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)), notes);
    }

    @Test public void preserveBothDurationsAtSameAttack() {
        var notes = music(6, .12f);
        var clock = GrandStaffPulseClock.resolve(page(notes));
        assertEquals(0, clock.get(notes.get(0)).onset(), 0);
        assertEquals(0, clock.get(notes.get(2)).onset(), 0);
        assertEquals(1, clock.get(notes.get(0)).duration(), 0);
        assertEquals(2, clock.get(notes.get(2)).duration(), 0);
        assertEquals(1, clock.get(notes.get(4)).onset(), 0);
        assertEquals(3.75, clock.get(notes.get(notes.size() - 1)).onset(), 0);
    }

    @Test public void distinctPitchIsNotAUnison() {
        var notes = music(5, .12f);
        assertFalse(GrandStaffPulseClock.resolve(page(notes)).containsKey(notes.get(2)));
    }

    @Test public void aRemoteRepetitionIsANewAttack() {
        var notes = music(6, .21f);
        assertFalse(GrandStaffPulseClock.resolve(page(notes)).containsKey(notes.get(2)));
    }

    @Test public void closingGapCannotBeFilledByGuessing() {
        var notes = music(6, .12f);
        notes.remove(notes.size() - 1);
        assertFalse(GrandStaffPulseClock.resolve(page(notes)).containsKey(notes.get(2)));
    }

    @Test public void keepExplicitSilence() {
        var notes = music(6, .12f);
        notes.set(4, notes.get(4).withLeadingRest(.25f));
        assertFalse(GrandStaffPulseClock.resolve(page(notes)).containsKey(notes.get(2)));
    }
}

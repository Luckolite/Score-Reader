// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import org.junit.Test;

public class OpposedMelodyClockTest {
    private static ScoreNoteEvent note(int staff, float x, int step, int stem, int beams, float beats) {
        return new ScoreNoteEvent(0, x, step, staff, 2, staff == 0 ? .3f : .7f,
                false, 0, beams, 2, beats).withStemDirection(stem);
    }

    private static List<ScoreNoteEvent> row() {
        var notes = new ArrayList<ScoreNoteEvent>();
        for (int i = 0; i < 4; i++) {
            notes.add(note(1, .08f + i * .24f, 3, 1, 0, 1));
            notes.add(note(0, .08f + i * .24f, 5, -1, 0, 1));
        }
        notes.add(note(0, .08f, 12, 1, 0, 1).withBeamDotsAndStem(0, 1, 1));
        notes.add(note(0, .44f, 13, 1, 2, 0));
        notes.add(note(0, .56f, 12, 1, 1, 0));
        notes.add(note(0, .68f, 11, 1, 0, 1));
        notes.add(note(0, .90f, 12, 1, 1, 0));
        return notes;
    }

    @Test public void isolatedFlagErrorKeepsTheDotBetweenTwoQuarterLines() {
        var row = row();
        row.set(8, row.get(8).withBeamDotsAndStem(1, 1, 1, 0));
        assertFalse(AlignedStaffDurations.opposedMelody(row, List.of(), new IdentityHashMap<>()));
        row.set(9, row.get(9).withBeamCount(1));
        var source = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                row, 0, List.of(), List.of(), List.of(new ScoreMeterChange(0, 2, 2)));
        var repaired = AlignedStaffDurations.apply(source);
        var first = repaired.notes().get(8);
        assertEquals(0, first.beamCount());
        assertEquals(1, first.augmentationDots());
        assertEquals(1.5, ScoreNoteTiming.writtenDurationBeats(first), 0);
        assertSame(repaired, AlignedStaffDurations.apply(repaired));
        row.set(8, row.get(8).withBeamDotsAndStem(1, 0, 1, 0));
        assertFalse(AlignedStaffDurations.opposedMelody(row, List.of(), new IdentityHashMap<>()));
    }

    @Test public void dottedVoiceIsIndependentOfBothQuarterLines() {
        var source = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, 0, 1)),
                row(), 0, List.of(), List.of(), List.of(new ScoreMeterChange(0, 2, 2)));
        var repaired = AlignedStaffDurations.apply(source);
        assertEquals(1, repaired.notes().get(9).beamCount());
        var plan = GrandStaffPulseClock.resolve(repaired);
        var expected = new double[]{0, 1.5, 2, 2.5, 3.5};
        for (int i = 0; i < expected.length; i++) {
            var pulse = plan.get(repaired.notes().get(8 + i));
            assertEquals(expected[i], pulse.onset(), 0);
            assertEquals(i == 0 ? 1.5 : i == 3 ? 1 : .5, pulse.duration(), 0);
        }
        for (int i = 0; i < 8; i++) {
            var pulse = plan.get(repaired.notes().get(i));
            assertEquals(i / 2, pulse.onset(), 0);
            assertEquals(1, pulse.duration(), 0);
        }
    }

    @Test public void incompleteBassOrAnExtraSubdivisionCannotRewriteTheMelody() {
        for (int omitted : new int[]{0, 2, 7, 11}) {
            var row = row();
            row.remove(omitted);
            var result = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
            assertFalse(AlignedStaffDurations.opposedMelody(row, List.of(), result));
            assertTrue(result.isEmpty());
        }
        var row = row();
        row.add(note(0, .38f, 11, 1, 2, 0));
        assertFalse(AlignedStaffDurations.opposedMelody(row, List.of(), new IdentityHashMap<>()));
    }

    @Test public void anOpeningRestInTheLowerVoiceDoesNotDelayTheHalfNote() {
        var row = row();
        row.subList(8, row.size()).clear();
        row.subList(0, 2).clear();
        row.add(note(0, .08f, 11, 1, 0, 2));
        row.add(note(0, .56f, 12, 1, 0, 1));
        row.add(note(0, .80f, 13, 1, 1, 0));
        row.add(note(0, .90f, 14, 1, 1, 0));
        var rests = List.of(new ScoreRestEvent(0, .08f, .3f, .1f, 0, 2, 1),
                new ScoreRestEvent(0, .08f, .7f, .1f, 1, 2, 1));
        var plan = new IdentityHashMap<ScoreNoteEvent, GrandStaffPulseClock.Placement>();
        assertTrue(AlignedStaffDurations.opposedMelody(row, rests, plan));
        assertEquals(0, plan.get(row.get(6)).onset(), 0);
        assertEquals(1, plan.get(row.get(0)).onset(), 0);
    }
}

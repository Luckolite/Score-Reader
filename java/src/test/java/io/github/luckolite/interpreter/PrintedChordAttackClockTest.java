// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class PrintedChordAttackClockTest {
    @Test public void printedColumnSharesOneAttackAndOneClockAdvance() {
        var notes = List.of(note(.12f, 0, 0), note(.16f, 3, 0), note(.43f, 2, 0), note(.70f, 2, 0));
        var score = score(notes).withBeamSource(source(notes.size(), 0, 1, 2));
        try (var timing = ScoreNoteTiming.beginTimingSession(score)) {
            var groups = ScoreNoteTiming.rhythmGroups(ScoreNoteTiming.measureVoice(notes.get(0), notes));
            assertEquals(3, groups.size());
            assertEquals(notes.subList(0, 2), groups.get(0).notes);
            double first = ScoreNoteTiming.beatInMeasure(notes.get(0), notes, 2);
            assertEquals(first, ScoreNoteTiming.beatInMeasure(notes.get(1), notes, 2), .0001);
        }
    }

    @Test public void anUnrelatedAttackBetweenColumnMembersKeepsItsOwnGroup() {
        var notes = List.of(note(.12f, 0, 0), note(.16f, 2, 0), note(.20f, 3, 0), note(.55f, 2, 0));
        var score = score(notes).withBeamSource(source(notes.size(), 0, 2, 3));
        try (var timing = ScoreNoteTiming.beginTimingSession(score)) {
            assertEquals(4, ScoreNoteTiming.rhythmGroups(ScoreNoteTiming.measureVoice(notes.get(0), notes)).size());
        }
    }

    @Test public void noProvedColumnPreservesSeparatedAttacks() {
        var notes = List.of(note(.12f, 0, 0), note(.16f, 3, 0), note(.43f, 2, 0), note(.70f, 2, 0));
        try (var timing = ScoreNoteTiming.beginTimingSession(score(notes))) {
            assertEquals(4, ScoreNoteTiming.rhythmGroups(ScoreNoteTiming.measureVoice(notes.get(0), notes)).size());
        }
    }

    @Test public void unknownDirectionOnEitherMemberKeepsAProvenSingleStaffColumn() {
        for (int unknown = 0; unknown < 2; unknown++) {
            var notes = List.of(note(.12f, 0, 0).withStemDirection(unknown),
                    note(.16f, 3, 0).withStemDirection(1 - unknown), note(.43f, 2, 0), note(.70f, 2, 0));
            var page = score(notes).withBeamSource(source(notes.size(), 0, 1, 2));
            try (var timing = ScoreNoteTiming.beginTimingSession(page)) {
                assertEquals(3, ScoreNoteTiming.rhythmGroups(ScoreNoteTiming.measureVoice(notes.get(0), notes)).size());
                assertEquals(ScoreNoteTiming.beatInMeasure(notes.get(0), notes, 2),
                        ScoreNoteTiming.beatInMeasure(notes.get(1), notes, 2), .0001);
            }
        }
    }

    @Test public void opposedDirectionsStillSeparateProvenNeighbors() {
        var notes = List.of(note(.12f, 0, 0), note(.16f, 3, 0).withStemDirection(-1),
                note(.43f, 2, 0), note(.70f, 2, 0));
        var page = score(notes).withBeamSource(source(notes.size(), 0, 1, 2));
        try (var timing = ScoreNoteTiming.beginTimingSession(page)) {
            assertEquals(4, ScoreNoteTiming.rhythmGroups(ScoreNoteTiming.measureVoice(notes.get(0), notes)).size());
        }
    }

    private static ScoreNoteEvent note(float x, int step, int measure) {
        return new ScoreNoteEvent(measure, x, step, 0, 1, .5f - step * .02f, false, 0, 1).withStemDirection(1);
    }

    private static ScorePageInterpretation score(List<ScoreNoteEvent> notes) {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .2f, .8f)), notes);
    }

    private static ScoreBeamSource source(int size, int a, int b, int neighbor) {
        var chord = new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, a), new ScoreBeamSource.Anchor(0, b)));
        var next = new ScoreBeamSource.Column(List.of(new ScoreBeamSource.Anchor(0, neighbor)));
        var group = new ScoreBeamSource.Group("original-chord", List.of(chord, next), List.of(1), List.of());
        return ScoreBeamSource.capture(0, size, List.of(group), List.of());
    }
}

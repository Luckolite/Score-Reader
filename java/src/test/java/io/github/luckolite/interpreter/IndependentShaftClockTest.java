// Copyright 2026 Luckolite
// SPDX-License-Identifier: Apache-2.0
package io.github.luckolite.interpreter;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

public final class IndependentShaftClockTest {
    @Test public void sharedShaftChangesAttackWithoutChangingInferredDurations() {
        var original = original();
        var notes = original.notes();
        double a, b, last;
        try (var session = ScoreNoteTiming.beginTimingSession(original)) {
            double first = ScoreNoteTiming.beatInMeasure(notes.get(0), notes, 2);
            assertNotEquals(first, ScoreNoteTiming.beatInMeasure(notes.get(1), notes, 2), .0001);
            a = ScoreNoteTiming.resolvedWrittenDurationBeats(notes.get(0), notes, 2);
            b = ScoreNoteTiming.resolvedWrittenDurationBeats(notes.get(1), notes, 2);
            last = ScoreNoteTiming.resolvedWrittenDurationBeats(notes.get(3), notes, 2);
        }
        var resolved = withContact(original, ScoreClockContextSource.Status.SOURCE_PREMISE);
        try (var session = ScoreNoteTiming.beginTimingSession(resolved)) {
            double first = ScoreNoteTiming.beatInMeasure(notes.get(0), notes, 2);
            assertEquals(first, ScoreNoteTiming.beatInMeasure(notes.get(1), notes, 2), .0001);
            assertEquals(a, ScoreNoteTiming.resolvedWrittenDurationBeats(notes.get(0), notes, 2), .0001);
            assertEquals(b, ScoreNoteTiming.resolvedWrittenDurationBeats(notes.get(1), notes, 2), .0001);
            assertEquals(last, ScoreNoteTiming.resolvedWrittenDurationBeats(notes.get(3), notes, 2), .0001);
        }
    }

    @Test public void anUnprovedShaftObservationCannotRewriteTheClock() {
        var resolved = withContact(original(), ScoreClockContextSource.Status.OBSERVATION);
        var notes = resolved.notes();
        try (var session = ScoreNoteTiming.beginTimingSession(resolved)) {
            double first = ScoreNoteTiming.beatInMeasure(notes.get(0), notes, 2);
            assertNotEquals(first, ScoreNoteTiming.beatInMeasure(notes.get(1), notes, 2), .0001);
        }
    }

    @Test public void completeShaftContactsKeepTheClosingChordInsideItsBar() {
        var notes = List.of(
                note(.09f, 4, 0).withBeamDotsAndStem(0, 0, 1, 1),
                note(.112f, -1, 0).withBeamDotsAndStem(0, 1, 1, 1),
                note(.595f, 4, 1), note(.619f, 0, 1));
        var score = new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .2f, .8f)), notes);
        var complete = withContacts(score, ScoreClockContextSource.Status.SOURCE_PREMISE,
                List.of(List.of(0, 1), List.of(2, 3)));
        try (var session = ScoreNoteTiming.beginTimingSession(complete)) {
            assertEquals(0, ScoreNoteTiming.beatInMeasure(notes.get(1), notes, 2), .0001);
            for (var note : notes.subList(2, 4)) {
                assertEquals(1.5, ScoreNoteTiming.beatInMeasure(note, notes, 2), .0001);
                assertEquals(.5, ScoreNoteTiming.resolvedWrittenDurationBeats(note, notes, 2), .0001);
            }
        }
    }

    private static ScorePageInterpretation original() {
        return new ScorePageInterpretation(List.of(new MeasureRegion(0, 1, .2f, .8f)),
                List.of(note(.12f, 0, 1), note(.17f, 3, 2), note(.43f, 2, 1), note(.70f, 2, 1)));
    }

    private static ScoreNoteEvent note(float x, int step, int beams) {
        return new ScoreNoteEvent(0, x, step, 0, 1, .5f - step * .02f, false, 0, beams)
                .withStemDirection(1);
    }

    private static ScorePageInterpretation withContact(ScorePageInterpretation score,
            ScoreClockContextSource.Status status) {
        return withContacts(score, status, List.of(List.of(0, 1)));
    }

    private static ScorePageInterpretation withContacts(ScorePageInterpretation score,
            ScoreClockContextSource.Status status, List<List<Integer>> contacts) {
        var groups = contacts.stream().map(members -> new ScoreClockContextSource.VoiceGroup(
                0, 0, 1, "verified-staff", members.get(0), ScoreClockContextSource.GroupKind.ATTACK_CHORD,
                members, List.of(), "a".repeat(64), PrintedBeamSource.CHORD_CONTACT_ROUTE, status)).toList();
        var c = score.clockContextSource();
        return score.withClockContextSource(new ScoreClockContextSource(c.origin(), c.noteCount(), c.measureCount(),
                c.restCount(), c.partWords(), c.numbers(), c.meters(), c.printedValues(),
                c.glyphLedgers(), c.restValues(), groups, c.syncAnchors(), c.missing()));
    }
}
